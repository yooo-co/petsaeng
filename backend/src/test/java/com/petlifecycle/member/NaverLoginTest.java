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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class NaverLoginTest {

    private static final String CALLBACK = "http://localhost:5173/login/naver";

    MockRestServiceServer naver;
    NaverLogin login;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        naver = MockRestServiceServer.bindTo(builder).build();
        login = new NaverLogin("client", "secret", builder.build());
    }

    @Test
    void sendsThePersonToNaverWithAnEncodedCallback() {
        assertEquals("https://nid.naver.com/oauth2.0/authorize?response_type=code&client_id=client"
                + "&redirect_uri=http%3A%2F%2Flocalhost%3A5173%2Flogin%2Fnaver&state=the-state",
                login.authorizeUrl(CALLBACK, "the-state"));
    }

    @Test
    void exchangesTheCodeAndReadsTheIdAndEmail() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", "client");
        form.add("client_secret", "secret");
        form.add("code", "the-code");
        form.add("state", "the-state");
        naver.expect(requestTo("https://nid.naver.com/oauth2.0/token")).andExpect(content().formData(form))
                .andRespond(json("{\"access_token\":\"token\",\"token_type\":\"bearer\",\"expires_in\":\"3600\"}"));
        profile("{\"resultcode\":\"00\",\"message\":\"success\",\"response\":{\"id\":\"abc_-1\",\"email\":\"me@example.test\"}}");
        assertEquals(new SocialProvider.SocialUser("abc_-1", "me@example.test"),
                login.fetchUser("the-code", CALLBACK, "the-state"));
        naver.verify();
    }

    @Test
    void theEmailMayBeMissing() {
        naver.expect(requestTo("https://nid.naver.com/oauth2.0/token")).andRespond(json("{\"access_token\":\"token\"}"));
        profile("{\"resultcode\":\"00\",\"response\":{\"id\":\"abc\"}}");
        assertNull(login.fetchUser("code", CALLBACK, "state").email());
    }

    /** 네이버는 잘못된 코드에도 200으로 답한다. */
    @Test
    void anErrorWithStatus200IsStillRejected() {
        naver.expect(requestTo("https://nid.naver.com/oauth2.0/token"))
                .andRespond(json("{\"error\":\"invalid_request\",\"error_description\":\"no valid data in session\"}"));
        assertEquals(HttpStatus.BAD_GATEWAY, assertThrows(ResponseStatusException.class,
                () -> login.fetchUser("used", CALLBACK, "state")).getStatusCode());
    }

    private void profile(String body) {
        naver.expect(requestTo("https://openapi.naver.com/v1/nid/me")).andExpect(header("Authorization", "Bearer token"))
                .andRespond(json(body));
    }

    private static org.springframework.test.web.client.ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }
}
