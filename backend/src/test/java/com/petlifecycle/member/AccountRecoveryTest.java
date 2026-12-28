package com.petlifecycle.member;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.common.Sha256;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 본인확인한 사람만 자기 이메일을 찾고 비밀번호를 한 번 재설정한다. 필터 체인까지 포함해 확인한다. */
@SpringBootTest
@Transactional
class AccountRecoveryTest {

    private static final String EMAIL = "recover@example.test";
    private static final String OLD = "old-password";
    private static final String NEW = "new-password";

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate database;
    @Autowired PasswordEncoder passwords;
    @MockitoBean IdentityVerificationController verification;

    MockMvc mvc;
    MockHttpSession browser;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        browser = new MockHttpSession();
        member(EMAIL, "recover-ci");
        member("other@example.test", "other-ci");
    }

    @Test
    void findsTheEmailByCiEvenWhenThePhoneNumberChanged() throws Exception {
        verifiedAs("recover-ci");
        find().andExpect(status().isOk()).andExpect(jsonPath("$.email").value(EMAIL));
    }

    @Test
    void needsAVerifiedIdentity() throws Exception {
        when(verification.findSignupCustomer(any()))
                .thenThrow(new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED));
        find().andExpect(status().isPreconditionRequired());
        reset(NEW).andExpect(status().isPreconditionRequired());
        login(OLD).andExpect(status().isNoContent());
    }

    @Test
    void anUnknownPersonFindsNothingAndCannotReset() throws Exception {
        verifiedAs("recover-ci");
        find().andExpect(status().isOk());
        // 같은 브라우저에서 다른 사람이 본인확인하면 앞사람의 재설정 권한도 사라진다.
        verifiedAs("nobody-ci");
        find().andExpect(status().isNotFound());
        reset(NEW).andExpect(status().isPreconditionRequired());
    }

    @Test
    void resetsOnlyTheVerifiedMembersPasswordAndOnlyOnce() throws Exception {
        verifiedAs("recover-ci");
        find().andExpect(status().isOk());
        reset("short").andExpect(status().isBadRequest());
        reset(NEW).andExpect(status().isNoContent());

        login(OLD).andExpect(status().isUnauthorized());
        login(NEW).andExpect(status().isNoContent());
        login("other@example.test", OLD).andExpect(status().isNoContent());
        reset("another-password").andExpect(status().isPreconditionRequired());
    }

    @Test
    void anExpiredRecoveryCannotReset() throws Exception {
        var id = database.queryForObject("SELECT id FROM members WHERE email = ?", UUID.class, EMAIL);
        browser.setAttribute(AccountRecoveryController.RECOVERY,
                new AccountRecoveryController.Recovery(id, Instant.now().minusSeconds(1)));
        reset(NEW).andExpect(status().isPreconditionRequired());
        login(OLD).andExpect(status().isNoContent());
    }

    @Test
    void resettingLogsOutOtherDevicesOfThatMemberOnly() throws Exception {
        var phone = session(login(OLD));
        var other = session(login("other@example.test", OLD));
        mvc.perform(get("/api/me").session(phone)).andExpect(status().isOk());

        verifiedAs("recover-ci");
        find().andExpect(status().isOk());
        reset(NEW).andExpect(status().isNoContent());

        mvc.perform(get("/api/me").session(phone)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").session(other)).andExpect(status().isOk());
        mvc.perform(get("/api/me").session(session(login(NEW)))).andExpect(status().isOk());
    }

    private void verifiedAs(String ci) {
        when(verification.findSignupCustomer(any())).thenReturn(
                new IdentityVerificationController.VerifiedCustomer("Demo", "1990-01-01", "01099999999", ci));
    }

    private ResultActions find() throws Exception {
        return mvc.perform(post("/api/account-recovery/account").session(browser).with(csrf()));
    }

    private ResultActions reset(String password) throws Exception {
        return mvc.perform(post("/api/account-recovery/password").session(browser).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"%s\"}".formatted(password)));
    }

    private ResultActions login(String password) throws Exception {
        return login(EMAIL, password);
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/login").session(new MockHttpSession()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    private static MockHttpSession session(ResultActions login) {
        return (MockHttpSession) login.andReturn().getRequest().getSession(false);
    }

    private void member(String email, String ci) {
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, 'Demo', ?, '01000000000')
                """, UUID.randomUUID(), email, passwords.encode(OLD), Sha256.hex(ci), LocalDate.of(1990, 1, 1));
    }
}
