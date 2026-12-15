package com.petlifecycle.security;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** 운영자 아이디로 계정을 찾는다. 꺼지거나 삭제된 계정은 없는 것처럼 다룬다. */
@Service
public class OperatorDetailsService implements UserDetailsService {

    private static final RowMapper<OperatorPrincipal> OPERATOR = (row, n) -> new OperatorPrincipal(
            row.getObject("id", UUID.class), row.getString("login_id"), row.getString("name"),
            "super_admin".equals(row.getString("role")), OperatorPermission.parse(row.getString("permissions")),
            row.getBoolean("must_change_password"), row.getString("password_hash"));

    private static final String COLUMNS =
            "id, login_id, name, role, permissions, must_change_password, password_hash FROM operators";

    private final JdbcTemplate database;

    OperatorDetailsService(JdbcTemplate database) {
        this.database = database;
    }

    public static String normalize(String loginId) {
        return loginId == null ? "" : loginId.strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public OperatorPrincipal loadUserByUsername(String loginId) {
        return database.query("SELECT " + COLUMNS + " WHERE login_id = ? AND active = TRUE AND deleted_at IS NULL", OPERATOR,
                        normalize(loginId))
                .stream().findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("operator not found"));
    }

    /** 지금 DB 상태 그대로의 운영자. 비활성이거나 없으면 비어 있다. 세션 권한을 새로 맞출 때 쓴다. */
    public Optional<OperatorPrincipal> findActive(UUID id) {
        return database.query("SELECT " + COLUMNS + " WHERE id = ? AND active = TRUE AND deleted_at IS NULL", OPERATOR, id)
                .stream().findFirst();
    }
}
