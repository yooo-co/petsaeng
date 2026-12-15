package com.petlifecycle.security;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * 이메일로 회원을 찾는다. {@code OPERATOR_MEMBER_IDS}에 있는 회원은 운영자 권한을 받는다.
 */
@Service
class MemberDetailsService implements UserDetailsService {

    private final JdbcTemplate database;
    private final Set<UUID> operators;

    MemberDetailsService(JdbcTemplate database, @Value("${OPERATOR_MEMBER_IDS:}") String operatorIds,
            @Value("${DEV_OPERATOR_LOGIN:}") String devOperatorLogin) {
        this.database = database;
        var ids = Arrays.stream(operatorIds.split(","))
                .map(String::strip)
                .filter(id -> !id.isEmpty())
                .map(UUID::fromString);
        // 로컬 개발용 운영자 계정(DevOperatorAccount)이 켜져 있으면 그 계정도 운영자다.
        if (!devOperatorLogin.isBlank()) ids = java.util.stream.Stream.concat(ids, java.util.stream.Stream.of(DevOperatorAccount.ID));
        this.operators = ids.collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public MemberPrincipal loadUserByUsername(String username) {
        var email = username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
        return database.query("SELECT id, email, password_hash FROM members WHERE email = ?",
                        (row, index) -> {
                            var id = row.getObject("id", UUID.class);
                            return new MemberPrincipal(id, row.getString("email"),
                                    row.getString("password_hash"), operators.contains(id));
                        }, email)
                .stream().findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("member not found"));
    }
}
