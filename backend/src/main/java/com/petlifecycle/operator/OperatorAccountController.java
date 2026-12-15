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

    private static final RowMapper<OperatorAccount> ACCOUNT = (row, n) -> new OperatorAccount(
            row.getObject("id", UUID.class), row.getString("login_id"), row.getString("name"),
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
        return database.query("""
                SELECT id, login_id, name, role, permissions, active, must_change_password, created_at, last_login_at
                FROM operators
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
        var permissions = permissions(account.permissions());
        OperatorPasswords.check(account.temporaryPassword(), loginId);
        var taken = database.queryForObject("SELECT COUNT(*) FROM operators WHERE login_id = ?", Integer.class,
                loginId);
        if (taken != null && taken > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 쓰고 있는 아이디예요.");
        }
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO operators (id, login_id, password_hash, name, role, permissions, must_change_password,
                    created_by, created_at)
                VALUES (?, ?, ?, ?, 'operator', ?, TRUE, ?, ?)
                """, id, loginId, passwords.encode(account.temporaryPassword()), name,
                OperatorPermission.join(permissions), admin.id(), Timestamp.from(Instant.now()));
        return find(id);
    }

    /** 이름·권한·사용 여부를 바꾼다. 최고 관리자 계정은 여기서 바꿀 수 없다. */
    @PatchMapping("/{id}")
    OperatorAccount update(@PathVariable UUID id, @RequestBody AccountChange change) {
        var account = find(id);
        if (account.superAdmin()) throw OperatorPasswords.invalid("최고 관리자 계정은 바꿀 수 없어요.");
        database.update("UPDATE operators SET name = ?, permissions = ?, active = ? WHERE id = ?",
                cleanName(change.name()), OperatorPermission.join(permissions(change.permissions())), change.active(),
                id);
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
        return database.query("""
                SELECT id, login_id, name, role, permissions, active, must_change_password, created_at, last_login_at
                FROM operators WHERE id = ?
                """, ACCOUNT, id).stream().findFirst()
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

    record NewAccount(String loginId, String name, List<String> permissions, String temporaryPassword) {}

    record AccountChange(String name, List<String> permissions, boolean active) {}

    record PasswordReset(String temporaryPassword) {}

    /** @param mustChangePassword 임시 비밀번호를 아직 안 바꿨는지 */
    record OperatorAccount(UUID id, String loginId, String name, boolean superAdmin, List<String> permissions,
            boolean active, boolean mustChangePassword, OffsetDateTime createdAt, OffsetDateTime lastLoginAt) {}
}
