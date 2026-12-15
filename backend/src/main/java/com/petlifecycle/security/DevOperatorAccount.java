package com.petlifecycle.security;

import java.time.LocalDate;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 로컬 개발용 운영자 계정. DEV_OPERATOR_LOGIN과 DEV_OPERATOR_PASSWORD가 둘 다 있을 때만 만든다.
 *
 * <p>본인확인 없이 아이디(예: admin)로 로그인하는 계정이라 <b>배포 환경에는 절대 설정하지 않는다</b>.
 * 값은 git에 올라가지 않는 .env.nts.properties에만 둔다. 서버가 뜰 때마다 비밀번호를 설정값으로 맞춘다.
 */
@Component
public class DevOperatorAccount {

    /** 개발용 운영자의 고정 회원 ID. MemberDetailsService가 이 계정에 운영자 권한을 준다. */
    public static final UUID ID = UUID.fromString("00000000-0000-0000-0000-00000000ad01");

    private static final Logger log = LoggerFactory.getLogger(DevOperatorAccount.class);

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;
    private final String login;
    private final String password;

    DevOperatorAccount(JdbcTemplate database, PasswordEncoder passwords,
            @Value("${DEV_OPERATOR_LOGIN:}") String login, @Value("${DEV_OPERATOR_PASSWORD:}") String password) {
        this.database = database;
        this.passwords = passwords;
        this.login = login.strip().toLowerCase(java.util.Locale.ROOT);
        this.password = password;
    }

    public boolean enabled() {
        return !login.isEmpty() && !password.isEmpty();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ensure() {
        if (!enabled()) return;
        var hash = passwords.encode(password);
        var updated = database.update("UPDATE members SET email = ?, password_hash = ? WHERE id = ?", login, hash, ID);
        if (updated == 0) {
            database.update("""
                    INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                    VALUES (?, ?, ?, ?, '운영자', ?, '00000000000')
                    """, ID, login, hash, "0".repeat(60) + "ad01", LocalDate.of(2000, 1, 1));
        }
        log.warn("개발용 운영자 계정 '{}'을 켰어요. 배포 환경에서는 DEV_OPERATOR_LOGIN을 설정하지 마세요.", login);
    }
}
