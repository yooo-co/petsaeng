package com.petlifecycle.security;

import java.util.Locale;
import java.util.Optional;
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
        return database.query("SELECT id, email, password_hash, session_version FROM members WHERE email = ?",
                        (row, index) -> new MemberPrincipal(row.getObject("id", UUID.class), row.getString("email"),
                                row.getString("password_hash"), row.getInt("session_version")), email)
                .stream().findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("member not found"));
    }

    /** 소셜 로그인처럼 비밀번호 없이 확인한 회원을 로그인시킬 때 쓴다. */
    public Optional<MemberPrincipal> findById(UUID id) {
        return database.query("SELECT id, email, session_version FROM members WHERE id = ?",
                        (row, index) -> new MemberPrincipal(row.getObject("id", UUID.class), row.getString("email"),
                                null, row.getInt("session_version")), id)
                .stream().findFirst();
    }

    /** 로그인한 뒤 비밀번호를 재설정하지 않았는지. 회원이 없어졌으면 false */
    boolean isCurrent(MemberPrincipal member) {
        return database.query("SELECT session_version FROM members WHERE id = ?",
                        (row, index) -> row.getInt("session_version"), member.id())
                .stream().anyMatch(version -> version == member.sessionVersion());
    }
}
