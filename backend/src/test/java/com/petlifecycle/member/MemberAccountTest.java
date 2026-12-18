package com.petlifecycle.member;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 가입 이메일과 비밀번호는 지금 비밀번호를 확인한 뒤에만 바꾼다. */
@SpringBootTest
@Transactional
class MemberAccountTest {

    @Autowired JdbcTemplate database;
    @Autowired PasswordEncoder passwords;
    @Autowired MemberAccountController accounts;

    @Test
    void changesEmailAndPasswordOnlyWithTheCurrentPassword() {
        var me = member("owner@example.test", "old-password");
        member("taken@example.test", "whatever-1");
        var principal = MemberPrincipal.of(me);

        assertEquals("owner@example.test", accounts.account(principal).email());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> accounts.changeEmail(
                new MemberAccountController.EmailChange("wrong-password", "new@example.test"), principal)).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> accounts.changeEmail(
                new MemberAccountController.EmailChange("old-password", "Taken@example.test"), principal)).getStatusCode());
        assertEquals("new@example.test", accounts.changeEmail(
                new MemberAccountController.EmailChange("old-password", " New@Example.test "), principal).email());

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> accounts.changePassword(
                new MemberAccountController.PasswordChange("old-password", "short"), principal)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> accounts.changePassword(
                new MemberAccountController.PasswordChange("old-password", "old-password"), principal)).getStatusCode());
        accounts.changePassword(new MemberAccountController.PasswordChange("old-password", "new-password-1"), principal);
        var hash = database.queryForObject("SELECT password_hash FROM members WHERE id = ?", String.class, me);
        assertTrue(passwords.matches("new-password-1", hash));
    }

    private UUID member(String email, String password) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, '김대표', ?, '01000000000')
                """, id, email, passwords.encode(password), id.toString().replace("-", "").repeat(2),
                LocalDate.of(1980, 1, 1));
        return id;
    }
}
