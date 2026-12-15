package com.petlifecycle.operator;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.petlifecycle.security.OperatorDetailsService;

/**
 * 최고 관리자 계정을 처음 한 번 만든다. SUPER_ADMIN_LOGIN, SUPER_ADMIN_PASSWORD가 있고
 * 아직 최고 관리자가 없을 때만 만든다. 이미 있으면 아무것도 바꾸지 않는다(설정값을 바꿔도 비밀번호는 그대로).
 * 다른 운영자는 최고 관리자가 운영자 콘솔에서 만든다.
 */
@Component
class OperatorBootstrap {

    private static final Logger log = LoggerFactory.getLogger(OperatorBootstrap.class);

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;
    private final String loginId;
    private final String password;
    private final String name;

    OperatorBootstrap(JdbcTemplate database, PasswordEncoder passwords,
            @Value("${SUPER_ADMIN_LOGIN:}") String loginId, @Value("${SUPER_ADMIN_PASSWORD:}") String password,
            @Value("${SUPER_ADMIN_NAME:최고 관리자}") String name) {
        this.database = database;
        this.passwords = passwords;
        this.loginId = OperatorDetailsService.normalize(loginId);
        this.password = password;
        this.name = name.strip();
    }

    @EventListener(ApplicationReadyEvent.class)
    void createSuperAdminIfMissing() {
        var existing = database.queryForObject("SELECT COUNT(*) FROM operators WHERE role = 'super_admin'",
                Integer.class);
        if (existing != null && existing > 0) return;
        if (loginId.isEmpty() || password.isEmpty()) {
            log.warn("최고 관리자 계정이 없어요. SUPER_ADMIN_LOGIN과 SUPER_ADMIN_PASSWORD를 설정하고 서버를 다시 켜 주세요.");
            return;
        }
        database.update("""
                INSERT INTO operators (id, login_id, password_hash, name, role, permissions, created_at)
                VALUES (?, ?, ?, ?, 'super_admin', '', ?)
                """, UUID.randomUUID(), loginId, passwords.encode(password), name, Timestamp.from(Instant.now()));
        if (password.length() < OperatorPasswords.MIN_LENGTH) {
            log.warn("최고 관리자 '{}'의 비밀번호가 짧아요. 로컬 개발에서만 쓰고, 배포 전에는 운영자 콘솔에서 바꿔 주세요.", loginId);
        } else {
            log.info("최고 관리자 '{}' 계정을 만들었어요.", loginId);
        }
    }
}
