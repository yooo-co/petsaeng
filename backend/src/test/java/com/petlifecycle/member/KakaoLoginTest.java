package com.petlifecycle.member;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class KakaoLoginTest {

    private static final String CALLBACK = "http://localhost:5173/login/kakao";

    MockRestServiceServer kakao;
    KakaoLogin login;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        kakao = MockRestServiceServer.bindTo(builder).build();
        login = new KakaoLogin("rest-key", "secret", builder.build());
    }

    @Test
    void needsBothKeys() {
        assertFalse(new KakaoLogin("rest-key", "", RestClient.create()).configured());
        assertFalse(new KakaoLogin("", "secret", RestClient.create()).configured());
    }

    @Test
    void sendsThePersonToKakaoWithAnEncodedCallback() {
        assertEquals("https://kauth.kakao.com/oauth/authorize?response_type=code&client_id=rest-key"
                + "&redirect_uri=http%3A%2F%2Flocalhost%3A5173%2Flogin%2Fkakao&state=the-state",
                login.authorizeUrl(CALLBACK, "the-state"));
    }

    @Test
    void exchangesTheCodeAndReadsTheMemberNumberAndEmail() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", "rest-key");
        form.add("client_secret", "secret");
        form.add("redirect_uri", CALLBACK);
        form.add("code", "the-code");
        kakao.expect(requestTo("https://kauth.kakao.com/oauth/token")).andExpect(content().formData(form))
                .andRespond(withSuccess("{\"token_type\":\"bearer\",\"access_token\":\"token\"}", MediaType.APPLICATION_JSON));
        user("""
                {"id":12345,"connected_at":"2026-12-30T00:00:00Z","kakao_account":{
                    "email":"kakao@example.test","is_email_valid":true,"is_email_verified":true}}
                """);
        assertEquals(new SocialProvider.SocialUser("12345", "kakao@example.test"),
                login.fetchUser("the-code", CALLBACK, "the-state"));
        kakao.verify();
    }

    @Test
    void ignoresAnEmailKakaoDidNotVerifyOrGive() {
        token();
        user("""
                {"id":1,"kakao_account":{"email":"kakao@example.test","is_email_valid":true,"is_email_verified":false}}
                """);
        assertNull(login.fetchUser("code", CALLBACK, "state").email());
        kakao.reset();
        token();
        user("{\"id\":1}");
        assertNull(login.fetchUser("code", CALLBACK, "state").email());
    }

    @Test
    void aRejectedCodeIsABadGateway() {
        kakao.expect(requestTo("https://kauth.kakao.com/oauth/token"))
                .andRespond(withBadRequest().body("{\"error_code\":\"KOE320\"}"));
        assertEquals(HttpStatus.BAD_GATEWAY, assertThrows(ResponseStatusException.class,
                () -> login.fetchUser("used", CALLBACK, "state")).getStatusCode());
    }

    private void token() {
        kakao.expect(requestTo("https://kauth.kakao.com/oauth/token"))
                .andRespond(withSuccess("{\"access_token\":\"token\"}", MediaType.APPLICATION_JSON));
    }

    private void user(String body) {
        kakao.expect(requestTo("https://kapi.kakao.com/v2/user/me")).andExpect(header("Authorization", "Bearer token"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }
}
