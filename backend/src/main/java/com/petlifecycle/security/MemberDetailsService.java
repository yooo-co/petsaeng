package com.petlifecycle.security;

import java.util.Locale;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** 이메일로 회원을 찾는다. 운영자는 회원이 아니라 operators에 따로 있다(OperatorDetailsService). */
@Service
public class MemberDetailsService implements UserDetailsService {

    private final JdbcTemplate database;

    MemberDetailsService(JdbcTemplate database) {
        this.database = database;
    }

    @Override
    public MemberPrincipal loadUserByUsername(String username) {
        var email = username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
        return database.query("SELECT id, email, password_hash FROM members WHERE email = ?",
                        (row, index) -> new MemberPrincipal(row.getObject("id", UUID.class), row.getString("email"),
                                row.getString("password_hash")), email)
                .stream().findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("member not found"));
    }
}
