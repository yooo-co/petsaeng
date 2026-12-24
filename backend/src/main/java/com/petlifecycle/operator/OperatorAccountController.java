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
import org.springframework.web.bind.annotation.DeleteMapping;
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
import com.petlifecycle.trial.TrialAccounts;

/**
 * 운영자 계정 관리. 운영자 관리 권한(PERM_operator_admin)이 있어야 쓸 수 있고(SecurityConfig),
 * 누가 누구를 어디까지 관리할 수 있는지는 {@link OperatorAccountPolicy}가 정한다.
 * 새 운영자는 정해 준 임시 비밀번호로 처음 로그인한 뒤 자기 비밀번호로 바꿔야 한다.
 * 권한을 바꾸거나 계정을 끄거나 지우면 그 운영자의 다음 요청부터 바로 반영된다(OperatorSessionFilter).
 */
@RestController
@RequestMapping("/api/operator/accounts")
class OperatorAccountController {

    private static final Pattern LOGIN_ID = Pattern.compile("[a-z0-9][a-z0-9._-]{2,29}");

    private static final String COLUMNS = """
            id, login_id, name, email, phone, department, job_grade, job_title, role, permissions, active,
            must_change_password, created_at, last_login_at FROM operators""";

    /** DB에 있는 그대로의 계정. 응답할 때 보는 사람 기준의 허용 범위를 붙인다. */
    private record Stored(UUID id, String loginId, String name, Profile profile, boolean superAdmin,
            EnumSet<OperatorPermission> permissions, boolean active, boolean mustChangePassword,
            OffsetDateTime createdAt, OffsetDateTime lastLoginAt) {

        OperatorAccountPolicy.Target target() {
            return new OperatorAccountPolicy.Target(id, superAdmin, permissions);
        }

        OperatorAccount view(OperatorPrincipal viewer) {
            return new OperatorAccount(id, loginId, name, profile, superAdmin,
                    permissions.stream().map(OperatorPermission::code).toList(), active, mustChangePassword,
                    createdAt, lastLoginAt, OperatorAccountPolicy.access(viewer, target()));
        }
    }

    private static final RowMapper<Stored> STORED = (row, n) -> {
        var permissions = EnumSet.noneOf(OperatorPermission.class);
        permissions.addAll(OperatorPermission.parse(row.getString("permissions")));
        return new Stored(row.getObject("id", UUID.class), row.getString("login_id"), row.getString("name"),
                new Profile(row.getString("email"), row.getString("phone"), row.getString("department"),
                        row.getString("job_grade"), row.getString("job_title")),
                "super_admin".equals(row.getString("role")), permissions, row.getBoolean("active"),
                row.getBoolean("must_change_password"), row.getObject("created_at", OffsetDateTime.class),
                row.getObject("last_login_at", OffsetDateTime.class));
    };

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;

    OperatorAccountController(JdbcTemplate database, PasswordEncoder passwords) {
        this.database = database;
        this.passwords = passwords;
    }

    /** 삭제하지 않은 운영자. 최고 관리자가 맨 위, 그다음 켜진 계정, 이름순 */
    @GetMapping
    List<OperatorAccount> list(@AuthenticationPrincipal OperatorPrincipal viewer) {
        return database.query("SELECT " + COLUMNS + """
                 WHERE deleted_at IS NULL
                 ORDER BY CASE WHEN role = 'super_admin' THEN 0 ELSE 1 END, CASE WHEN active THEN 0 ELSE 1 END, name
                """, STORED).stream().filter(account -> TrialAccounts.showsOperator(viewer.id(), account.id()))
                .map(account -> account.view(viewer)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    OperatorAccount create(@RequestBody NewAccount account, @AuthenticationPrincipal OperatorPrincipal actor) {
        var loginId = OperatorDetailsService.normalize(account.loginId());
        if (!LOGIN_ID.matcher(loginId).matches()) {
            throw OperatorPasswords.invalid("아이디는 영문 소문자·숫자·. _ - 로 3~30자, 영문이나 숫자로 시작해야 해요.");
        }
        var name = cleanName(account.name());
        var profile = Profile.cleaned(account.profile());
        var permissions = permissions(account.permissions());
        OperatorAccountPolicy.checkPermissionChange(actor, EnumSet.noneOf(OperatorPermission.class), permissions);
        OperatorPasswords.check(account.temporaryPassword(), loginId);
        var taken = database.queryForObject("SELECT COUNT(*) FROM operators WHERE login_id = ?", Integer.class,
                loginId);
        if (taken != null && taken > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 쓰고 있거나 삭제된 계정의 아이디예요.");
        }
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO operators (id, login_id, password_hash, name, email, phone, department, job_grade,
                    job_title, role, permissions, must_change_password, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'operator', ?, TRUE, ?, ?)
                """, id, loginId, passwords.encode(account.temporaryPassword()), name, profile.email(),
                profile.phone(), profile.department(), profile.jobGrade(), profile.jobTitle(),
                OperatorPermission.join(permissions), actor.id(), Timestamp.from(Instant.now()));
        return find(id).view(actor);
    }

    /**
     * 이름·인사 정보·권한·사용 여부를 바꾼다. 권한과 사용 여부는 바꿀 수 있는 사람일 때만 바뀌고,
     * 바꿀 수 없는 사람이 다른 값을 보내면 403이다.
     */
    @PatchMapping("/{id}")
    OperatorAccount update(@PathVariable("id") UUID id, @RequestBody AccountChange change,
            @AuthenticationPrincipal OperatorPrincipal actor) {
        var account = find(id);
        var access = OperatorAccountPolicy.access(actor, account.target());
        if (!access.editProfile()) throw OperatorAccountPolicy.forbidden("이 계정은 고칠 수 없어요.");
        if (account.superAdmin() && !change.active()) {
            throw OperatorAccountPolicy.forbidden("최고 관리자 계정은 끌 수 없어요.");
        }
        var name = cleanName(change.name());
        var profile = Profile.cleaned(change.profile());
        var permissions = account.superAdmin() ? account.permissions() : permissions(change.permissions());
        var active = account.superAdmin() || change.active();
        if (!permissions.equals(account.permissions()) || active != account.active()) {
            if (!access.changeAccess()) {
                throw OperatorAccountPolicy.forbidden(account.superAdmin() ? "최고 관리자 계정은 끌 수 없어요."
                        : actor.id().equals(id) ? "내 권한과 사용 여부는 바꿀 수 없어요."
                        : "운영자 관리 권한이 있는 계정은 정보만 고칠 수 있어요.");
            }
            OperatorAccountPolicy.checkPermissionChange(actor, account.permissions(), permissions);
        }
        database.update("""
                UPDATE operators SET name = ?, email = ?, phone = ?, department = ?, job_grade = ?, job_title = ?,
                    permissions = ?, active = ?
                WHERE id = ?
                """, name, profile.email(), profile.phone(), profile.department(), profile.jobGrade(),
                profile.jobTitle(), OperatorPermission.join(permissions), active, id);
        return find(id).view(actor);
    }

    /** 임시 비밀번호를 새로 정한다. 그 운영자는 다음 로그인 때 비밀번호를 바꿔야 한다. */
    @PostMapping("/{id}/password-reset")
    OperatorAccount resetPassword(@PathVariable("id") UUID id, @RequestBody PasswordReset reset,
            @AuthenticationPrincipal OperatorPrincipal actor) {
        var account = find(id);
        if (!OperatorAccountPolicy.access(actor, account.target()).resetPassword()) {
            throw OperatorAccountPolicy.forbidden(actor.id().equals(id)
                    ? "내 비밀번호는 비밀번호 변경 메뉴에서 바꿔 주세요."
                    : "이 계정의 비밀번호는 정할 수 없어요.");
        }
        OperatorPasswords.check(reset.temporaryPassword(), account.loginId());
        database.update("UPDATE operators SET password_hash = ?, must_change_password = TRUE WHERE id = ?",
                passwords.encode(reset.temporaryPassword()), id);
        return find(id).view(actor);
    }

    /** 삭제 표시를 하고 끈다. 로그인해 있던 세션도 다음 요청에서 끝난다. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable("id") UUID id, @AuthenticationPrincipal OperatorPrincipal actor) {
        var account = find(id);
        if (!OperatorAccountPolicy.access(actor, account.target()).delete()) {
            throw OperatorAccountPolicy.forbidden(account.superAdmin() ? "최고 관리자 계정은 지울 수 없어요."
                    : actor.id().equals(id) ? "내 계정은 지울 수 없어요."
                    : "운영자 관리 권한이 있는 계정은 최고 관리자만 지울 수 있어요.");
        }
        database.update("UPDATE operators SET deleted_at = ?, deleted_by = ?, active = FALSE WHERE id = ?",
                Timestamp.from(Instant.now()), actor.id(), id);
    }

    private Stored find(UUID id) {
        return database.query("SELECT " + COLUMNS + " WHERE id = ? AND deleted_at IS NULL", STORED, id)
                .stream().findFirst()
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

    record PasswordReset(String temporaryPassword) {}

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

    /**
     * @param mustChangePassword 임시 비밀번호를 아직 안 바꿨는지
     * @param access 지금 보는 사람이 이 계정에 할 수 있는 일
     */
    record OperatorAccount(UUID id, String loginId, String name, Profile profile, boolean superAdmin,
            List<String> permissions, boolean active, boolean mustChangePassword, OffsetDateTime createdAt,
            OffsetDateTime lastLoginAt, OperatorAccountPolicy.Access access) {}
}
