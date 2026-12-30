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
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleLoginTest {

    private static final String CALLBACK = "http://localhost:5173/login/google";
    private static final String TOKEN = "https://oauth2.googleapis.com/token";

    MockRestServiceServer google;
    GoogleLogin login;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        google = MockRestServiceServer.bindTo(builder).build();
        login = new GoogleLogin("client", "secret", builder.build());
    }

    @Test
    void asksOnlyForTheIdAndEmail() {
        assertEquals("https://accounts.google.com/o/oauth2/v2/auth?response_type=code&client_id=client"
                + "&redirect_uri=http%3A%2F%2Flocalhost%3A5173%2Flogin%2Fgoogle&scope=openid%20email&state=the-state",
                login.authorizeUrl(CALLBACK, "the-state"));
    }

    @Test
    void exchangesTheCodeAndReadsTheIdAndEmail() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", "client");
        form.add("client_secret", "secret");
        form.add("redirect_uri", CALLBACK);
        form.add("code", "the-code");
        google.expect(requestTo(TOKEN)).andExpect(content().formData(form))
                .andRespond(withSuccess("{\"access_token\":\"token\"}", MediaType.APPLICATION_JSON));
        // sub는 숫자로 보이지만 long에 담기지 않을 만큼 길 수 있어 글자로 다룬다.
        user("{\"sub\":\"110169484474386276334\",\"email\":\"me@example.test\",\"email_verified\":true}");
        assertEquals(new SocialProvider.SocialUser("110169484474386276334", "me@example.test"),
                login.fetchUser("the-code", CALLBACK, "the-state"));
        google.verify();
    }

    @Test
    void ignoresAnUnverifiedEmail() {
        google.expect(requestTo(TOKEN)).andRespond(withSuccess("{\"access_token\":\"token\"}", MediaType.APPLICATION_JSON));
        user("{\"sub\":\"1\",\"email\":\"me@example.test\",\"email_verified\":false}");
        assertNull(login.fetchUser("code", CALLBACK, "state").email());
    }

    @Test
    void aRejectedCodeIsABadGateway() {
        google.expect(requestTo(TOKEN)).andRespond(withBadRequest().body("{\"error\":\"invalid_grant\"}"));
        assertEquals(HttpStatus.BAD_GATEWAY, assertThrows(ResponseStatusException.class,
                () -> login.fetchUser("used", CALLBACK, "state")).getStatusCode());
    }

    private void user(String body) {
        google.expect(requestTo("https://openidconnect.googleapis.com/v1/userinfo"))
                .andExpect(header("Authorization", "Bearer token"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }
}
