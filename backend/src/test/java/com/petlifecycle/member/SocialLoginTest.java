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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.common.Sha256;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 카카오로 로그인·가입·기존 계정 연결. 카카오와 포트원만 가짜로 두고 필터 체인까지 포함해 확인한다. */
@SpringBootTest
@Transactional
class SocialLoginTest {

    private static final String CALLBACK = "https://petsaeng.example/login/kakao";
    private static final String KAKAO_EMAIL = "kakao@example.test";
    private static final String PASSWORD = "old-password";

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate database;
    @Autowired PasswordEncoder passwords;
    @MockitoBean IdentityVerificationController verification;
    @MockitoBean KakaoLogin kakao;

    MockMvc mvc;
    MockHttpSession browser;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        browser = new MockHttpSession();
        when(kakao.id()).thenReturn("kakao");
        when(kakao.configured()).thenReturn(true);
        when(kakao.authorizeUrl(any(), any())).thenReturn("https://kauth.kakao.com/oauth/authorize");
    }

    @Test
    void aNewPersonSignsUpWithTheVerifiedNameAndNoPassword() throws Exception {
        kakaoLogin("12345", "Kakao@Example.test").andExpect(jsonPath("$.signedIn").value(false));
        mvc.perform(get("/api/me").session(browser)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/social-login/pending").session(browser))
                .andExpect(jsonPath("$.provider").value("kakao")).andExpect(jsonPath("$.email").value(KAKAO_EMAIL));

        verifiedAs("new-ci");
        var signedIn = session(finish("").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("created")));
        assertNotSame(browser, signedIn);
        mvc.perform(get("/api/me").session(signedIn)).andExpect(jsonPath("$.name").value("본인확인 이름"));
        mvc.perform(get("/api/me/account").session(signedIn))
                .andExpect(jsonPath("$.email").value(KAKAO_EMAIL))
                .andExpect(jsonPath("$.hasPassword").value(false))
                .andExpect(jsonPath("$.socialProviders[0]").value("kakao"));
        assertNull(database.queryForObject("SELECT password_hash FROM members WHERE email = ?", String.class, KAKAO_EMAIL));

        // 다음부터는 본인확인 없이 회원번호로 로그인한다. 카카오에서 이메일을 바꿔도 같다.
        reset(verification);
        browser = new MockHttpSession();
        var again = session(kakaoLogin("12345", "changed@example.test").andExpect(jsonPath("$.signedIn").value(true)));
        mvc.perform(get("/api/me").session(again)).andExpect(status().isOk());
    }

    @Test
    void anExistingMemberIsLinkedAndKeepsThePassword() throws Exception {
        var id = member("mine@example.test", "my-ci");
        kakaoLogin("12345", KAKAO_EMAIL).andExpect(jsonPath("$.signedIn").value(false));
        verifiedAs("my-ci");
        finish("").andExpect(jsonPath("$.status").value("linked")).andExpect(jsonPath("$.email").value("mine@example.test"));
        assertEquals(id, database.queryForObject(
                "SELECT member_id FROM member_social_accounts WHERE provider = 'kakao' AND provider_user_id = '12345'", UUID.class));
        login("mine@example.test", PASSWORD).andExpect(status().isNoContent());

        // 다른 카카오 계정으로 다시 본인확인하면 새 계정으로 바뀐다.
        browser = new MockHttpSession();
        kakaoLogin("67890", KAKAO_EMAIL).andExpect(jsonPath("$.signedIn").value(false));
        finish("").andExpect(jsonPath("$.status").value("linked"));
        browser = new MockHttpSession();
        kakaoLogin("12345", KAKAO_EMAIL).andExpect(jsonPath("$.signedIn").value(false));
    }

    @Test
    void theSameEmailAloneNeverLinksAnotherPersonsAccount() throws Exception {
        member(KAKAO_EMAIL, "owner-ci");
        kakaoLogin("12345", KAKAO_EMAIL).andExpect(jsonPath("$.signedIn").value(false));
        verifiedAs("stranger-ci");
        finish("").andExpect(jsonPath("$.status").value("email_taken"));
        mvc.perform(get("/api/me").session(browser)).andExpect(status().isUnauthorized());
        finish("stranger@example.test").andExpect(jsonPath("$.status").value("created"));
    }

    @Test
    void asksForAnEmailWhenKakaoGaveNone() throws Exception {
        kakaoLogin("12345", null);
        verifiedAs("new-ci");
        finish("").andExpect(jsonPath("$.status").value("email_required"));
        finish("not-an-email").andExpect(status().isBadRequest());
        finish("typed@example.test").andExpect(jsonPath("$.status").value("created"));
    }

    @Test
    void cannotFinishWithoutIdentityVerificationOrKakao() throws Exception {
        verifiedAs("new-ci");
        finish("a@example.test").andExpect(status().isPreconditionFailed());
        when(verification.findSignupCustomer(any())).thenThrow(new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED));
        kakaoLogin("12345", KAKAO_EMAIL);
        finish("").andExpect(status().isPreconditionRequired());
        assertEquals(0, database.queryForObject("SELECT COUNT(*) FROM member_social_accounts", Integer.class));

        browser.setAttribute(SocialLoginController.PENDING,
                new SocialLoginController.Pending("kakao", "12345", KAKAO_EMAIL, Instant.now().minusSeconds(1)));
        finish("").andExpect(status().isPreconditionFailed());
        mvc.perform(get("/api/social-login/pending").session(browser)).andExpect(status().isNotFound());
    }

    @Test
    void theCodeOnlyWorksInTheBrowserThatStartedAndOnlyOnce() throws Exception {
        when(kakao.fetchUser(any(), any(), any())).thenReturn(new SocialProvider.SocialUser("12345", null));
        complete("code", "state").andExpect(status().isBadRequest());
        start(CALLBACK).andExpect(status().isOk());
        complete("code", "someone-elses-state").andExpect(status().isBadRequest());
        complete("code", state()).andExpect(status().isOk());
        complete("code", "state").andExpect(status().isBadRequest());
        // CSRF 토큰 없이는 시작할 수 없다.
        mvc.perform(json("/api/social-login/start", "{}").session(browser)).andExpect(status().isForbidden());
    }

    @Test
    void startsOnlyWithAKnownConfiguredProviderAndOurCallback() throws Exception {
        start("https://petsaeng.example/other").andExpect(status().isBadRequest());
        start("javascript:alert(1)").andExpect(status().isBadRequest());
        post("/api/social-login/start", "{\"provider\":\"unknown\",\"redirectUri\":\"https://petsaeng.example/login/unknown\"}")
                .andExpect(status().isNotFound());
        when(kakao.configured()).thenReturn(false);
        start(CALLBACK).andExpect(status().isServiceUnavailable());
    }

    @Test
    void aMemberWithoutAPasswordCannotLogInWithOneUntilTheyMakeIt() throws Exception {
        kakaoLogin("12345", KAKAO_EMAIL);
        verifiedAs("new-ci");
        var phone = session(finish(""));
        login(KAKAO_EMAIL, "guess-password").andExpect(status().isUnauthorized());
        login(KAKAO_EMAIL, "null").andExpect(status().isUnauthorized());
        mvc.perform(json("/api/me/account/password",
                "{\"currentPassword\":\"\",\"newPassword\":\"new-password\"}").session(phone).with(csrf()))
                .andExpect(status().isBadRequest());

        browser = new MockHttpSession();
        post("/api/account-recovery/account", "{}").andExpect(jsonPath("$.email").value(KAKAO_EMAIL))
                .andExpect(jsonPath("$.hasPassword").value(false)).andExpect(jsonPath("$.socialProviders[0]").value("kakao"));
        post("/api/account-recovery/password", "{\"newPassword\":\"new-password\"}").andExpect(status().isNoContent());
        login(KAKAO_EMAIL, "new-password").andExpect(status().isNoContent());
        // 비밀번호를 만들어도 카카오 로그인은 그대로다.
        browser = new MockHttpSession();
        var again = session(kakaoLogin("12345", KAKAO_EMAIL).andExpect(jsonPath("$.signedIn").value(true)));
        mvc.perform(get("/api/me").session(again)).andExpect(status().isOk());
    }

    private ResultActions kakaoLogin(String userId, String email) throws Exception {
        start(CALLBACK).andExpect(status().isOk());
        when(kakao.fetchUser(eq("code"), eq(CALLBACK), eq(state()))).thenReturn(new SocialProvider.SocialUser(userId, email));
        return complete("code", state()).andExpect(status().isOk());
    }

    private String state() {
        return ((SocialLoginController.Started) browser.getAttribute(SocialLoginController.STARTED)).state();
    }

    private ResultActions start(String redirectUri) throws Exception {
        return post("/api/social-login/start",
                "{\"provider\":\"kakao\",\"redirectUri\":\"%s\"}".formatted(redirectUri));
    }

    private ResultActions complete(String code, String state) throws Exception {
        return post("/api/social-login/complete", "{\"code\":\"%s\",\"state\":\"%s\"}".formatted(code, state));
    }

    private ResultActions finish(String email) throws Exception {
        return post("/api/social-login/finish", "{\"email\":\"%s\"}".formatted(email));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(json("/api/login",
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password))
                .session(new MockHttpSession()).with(csrf()));
    }

    private ResultActions post(String path, String body) throws Exception {
        return mvc.perform(json(path, body).session(browser).with(csrf()));
    }

    private static MockHttpServletRequestBuilder json(String path, String body) {
        return MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpSession session(ResultActions result) {
        return (MockHttpSession) result.andReturn().getRequest().getSession(false);
    }

    private void verifiedAs(String ci) {
        when(verification.findSignupCustomer(any())).thenReturn(
                new IdentityVerificationController.VerifiedCustomer("본인확인 이름", "1990-01-01", "01099999999", ci));
    }

    private UUID member(String email, String ci) {
        var id = UUID.randomUUID();
        database.update("""
                INSERT INTO members (id, email, password_hash, ci_hash, full_name, birth_date, phone_number)
                VALUES (?, ?, ?, ?, 'Demo', ?, '01000000000')
                """, id, email, passwords.encode(PASSWORD), Sha256.hex(ci), LocalDate.of(1990, 1, 1));
        return id;
    }
}
