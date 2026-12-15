package com.petlifecycle.security;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 테스트용 운영자 계정을 DB에 넣고 로그인한 것과 같은 OperatorPrincipal을 돌려준다. */
public final class TestOperators {

    private TestOperators() {}

    public static OperatorPrincipal create(JdbcTemplate database, PasswordEncoder passwords, String loginId,
            String password, boolean superAdmin, boolean mustChangePassword, OperatorPermission... permissions) {
        var id = UUID.randomUUID();
        var granted = permissions.length == 0 ? EnumSet.noneOf(OperatorPermission.class)
                : EnumSet.copyOf(List.of(permissions));
        database.update("""
                INSERT INTO operators (id, login_id, password_hash, name, role, permissions, must_change_password,
                    created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, loginId, passwords == null ? "unused" : passwords.encode(password), "테스트 " + loginId,
                superAdmin ? "super_admin" : "operator", OperatorPermission.join(granted), mustChangePassword,
                Timestamp.from(Instant.now()));
        return new OperatorPrincipal(id, loginId, "테스트 " + loginId, superAdmin, granted, mustChangePassword, null);
    }

    /** 모든 권한을 가진 일반 운영자 */
    public static OperatorPrincipal any(JdbcTemplate database) {
        return create(database, null, "op-" + UUID.randomUUID().toString().substring(0, 8), "unused", false, false,
                OperatorPermission.values());
    }
}
