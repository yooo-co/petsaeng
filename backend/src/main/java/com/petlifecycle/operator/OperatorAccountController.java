package com.petlifecycle.operator;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.OperatorDetailsService;
import com.petlifecycle.security.OperatorPermission;
import com.petlifecycle.security.OperatorPrincipal;

/**
 * 운영자 계정 관리. 최고 관리자(ROLE_SUPER_ADMIN)만 쓸 수 있고 검사는 SecurityConfig가 맡는다.
 * 새 운영자는 최고 관리자가 정한 임시 비밀번호로 처음 로그인한 뒤 자기 비밀번호로 바꿔야 한다.
 * 권한을 바꾸거나 계정을 끄면 그 운영자의 다음 요청부터 바로 반영된다(OperatorSessionFilter).
 */
@RestController
@RequestMapping("/api/operator/accounts")
class OperatorAccountController {

    private static final Pattern LOGIN_ID = Pattern.compile("[a-z0-9][a-z0-9._-]{2,29}");

    private static final String COLUMNS = """
            id, login_id, name, email, phone, department, job_grade, job_title, role, permissions, active,
            must_change_password, created_at, last_login_at FROM operators""";

    private static final RowMapper<OperatorAccount> ACCOUNT = (row, n) -> new OperatorAccount(
            row.getObject("id", UUID.class), row.getString("login_id"), row.getString("name"),
            new Profile(row.getString("email"), row.getString("phone"), row.getString("department"),
                    row.getString("job_grade"), row.getString("job_title")),
            "super_admin".equals(row.getString("role")),
            OperatorPermission.parse(row.getString("permissions")).stream().map(OperatorPermission::code).toList(),
            row.getBoolean("active"), row.getBoolean("must_change_password"),
            row.getObject("created_at", OffsetDateTime.class), row.getObject("last_login_at", OffsetDateTime.class));

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;

    OperatorAccountController(JdbcTemplate database, PasswordEncoder passwords) {
        this.database = database;
        this.passwords = passwords;
    }

    /** 최고 관리자가 맨 위, 그다음 켜진 계정, 이름순 */
    @GetMapping
    List<OperatorAccount> list() {
        return database.query("SELECT " + COLUMNS + """
                 ORDER BY CASE WHEN role = 'super_admin' THEN 0 ELSE 1 END, CASE WHEN active THEN 0 ELSE 1 END, name
                """, ACCOUNT);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    OperatorAccount create(@RequestBody NewAccount account, @AuthenticationPrincipal OperatorPrincipal admin) {
        var loginId = OperatorDetailsService.normalize(account.loginId());
        if (!LOGIN_ID.matcher(loginId).matches()) {
            throw OperatorPasswords.invalid("아이디는 영문 소문자·숫자·. _ - 로 3~30자, 영문이나 숫자로 시작해야 해요.");
        }
        var name = cleanName(account.name());
        var profile = Profile.cleaned(account.profile());
        var permissions = permissions(account.permissions());
        OperatorPasswords.check(account.temporaryPassword(), loginId);
        var taken = database.queryForObject("SELECT COUNT(*) FROM operators WHERE login_id = ?", Integer.class,
                loginId);
        if (taken != null && taken > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 쓰고 있는 아이디예요.");
        }
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO operators (id, login_id, password_hash, name, email, phone, department, job_grade,
                    job_title, role, permissions, must_change_password, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'operator', ?, TRUE, ?, ?)
                """, id, loginId, passwords.encode(account.temporaryPassword()), name, profile.email(),
                profile.phone(), profile.department(), profile.jobGrade(), profile.jobTitle(),
                OperatorPermission.join(permissions), admin.id(), Timestamp.from(Instant.now()));
        return find(id);
    }

    /**
     * 이름·인사 정보·권한·사용 여부를 바꾼다.
     * 최고 관리자는 이름과 인사 정보만 바꿀 수 있고, 권한은 늘 전체이며 끌 수 없다.
     */
    @PatchMapping("/{id}")
    OperatorAccount update(@PathVariable UUID id, @RequestBody AccountChange change) {
        var account = find(id);
        var name = cleanName(change.name());
        var profile = Profile.cleaned(change.profile());
        if (account.superAdmin()) {
            if (!change.active()) throw OperatorPasswords.invalid("최고 관리자 계정은 끌 수 없어요.");
            database.update("""
                    UPDATE operators SET name = ?, email = ?, phone = ?, department = ?, job_grade = ?, job_title = ?
                    WHERE id = ?
                    """, name, profile.email(), profile.phone(), profile.department(), profile.jobGrade(),
                    profile.jobTitle(), id);
            return find(id);
        }
        database.update("""
                UPDATE operators SET name = ?, email = ?, phone = ?, department = ?, job_grade = ?, job_title = ?,
                    permissions = ?, active = ?
                WHERE id = ?
                """, name, profile.email(), profile.phone(), profile.department(), profile.jobGrade(),
                profile.jobTitle(), OperatorPermission.join(permissions(change.permissions())), change.active(), id);
        return find(id);
    }

    /** 임시 비밀번호를 새로 정한다. 그 운영자는 다음 로그인 때 비밀번호를 바꿔야 한다. */
    @PostMapping("/{id}/password-reset")
    OperatorAccount resetPassword(@PathVariable UUID id, @RequestBody PasswordReset reset,
            @AuthenticationPrincipal OperatorPrincipal admin) {
        var account = find(id);
        if (account.id().equals(admin.id())) {
            throw OperatorPasswords.invalid("내 비밀번호는 비밀번호 변경 메뉴에서 바꿔 주세요.");
        }
        OperatorPasswords.check(reset.temporaryPassword(), account.loginId());
        database.update("UPDATE operators SET password_hash = ?, must_change_password = TRUE WHERE id = ?",
                passwords.encode(reset.temporaryPassword()), id);
        return find(id);
    }

    private OperatorAccount find(UUID id) {
        return database.query("SELECT " + COLUMNS + " WHERE id = ?", ACCOUNT, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static String cleanName(String name) {
        var cleaned = name == null ? "" : name.strip();
        if (cleaned.isEmpty() || cleaned.length() > 40) throw OperatorPasswords.invalid("이름은 1~40자로 넣어 주세요.");
        return cleaned;
    }

    private static EnumSet<OperatorPermission> permissions(List<String> codes) {
        var parsed = EnumSet.noneOf(OperatorPermission.class);
        for (var code : codes == null ? List.<String>of() : codes) {
            parsed.add(OperatorPermission.of(code)
                    .orElseThrow(() -> OperatorPasswords.invalid("알 수 없는 권한이에요: " + code)));
        }
        return parsed;
    }

    record NewAccount(String loginId, String name, Profile profile, List<String> permissions,
            String temporaryPassword) {}

    record AccountChange(String name, Profile profile, List<String> permissions, boolean active) {}

    /**
     * 회사에서 쓰는 운영자 정보. 모두 선택이다.
     *
     * @param phone 숫자만 저장한다(예: 01012345678)
     * @param jobGrade 직급(사원, 대리, 과장…)
     * @param jobTitle 직책(팀장, 파트장…)
     */
    record Profile(String email, String phone, String department, String jobGrade, String jobTitle) {

        private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

        static Profile cleaned(Profile input) {
            if (input == null) return new Profile(null, null, null, null, null);
            var email = optional(input.email(), 254, "업무 이메일");
            if (email != null) {
                email = email.toLowerCase(java.util.Locale.ROOT);
                if (!EMAIL.matcher(email).matches()) throw OperatorPasswords.invalid("업무 이메일 형식을 확인해 주세요.");
            }
            var phone = optional(input.phone(), 20, "휴대폰 번호");
            if (phone != null) {
                phone = phone.replaceAll("[^0-9]", "");
                if (!phone.matches("01[0-9]{8,9}")) throw OperatorPasswords.invalid("휴대폰 번호를 확인해 주세요.");
            }
            return new Profile(email, phone, optional(input.department(), 40, "부서"),
                    optional(input.jobGrade(), 30, "직급"), optional(input.jobTitle(), 30, "직책"));
        }

        private static String optional(String value, int max, String label) {
            if (value == null || value.isBlank()) return null;
            var cleaned = value.strip();
            if (cleaned.length() > max) throw OperatorPasswords.invalid(label + "은(는) " + max + "자까지 넣을 수 있어요.");
            return cleaned;
        }
    }

    record PasswordReset(String temporaryPassword) {}

    /** @param mustChangePassword 임시 비밀번호를 아직 안 바꿨는지 */
    record OperatorAccount(UUID id, String loginId, String name, Profile profile, boolean superAdmin,
            List<String> permissions,
            boolean active, boolean mustChangePassword, OffsetDateTime createdAt, OffsetDateTime lastLoginAt) {}
}
