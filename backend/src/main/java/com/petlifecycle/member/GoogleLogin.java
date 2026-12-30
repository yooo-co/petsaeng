package com.petlifecycle.member;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 구글 로그인(OpenID Connect). 회원번호(sub)와 이메일만 쓰고, 받은 토큰은 저장하지 않는다.
 * https://developers.google.com/identity/openid-connect/openid-connect
 */
@Component
class GoogleLogin implements SocialProvider {

    private static final Logger log = LoggerFactory.getLogger(GoogleLogin.class);

    private final String clientId;
    private final String clientSecret;
    private final RestClient http;

    @Autowired
    GoogleLogin(@Value("${GOOGLE_CLIENT_ID:}") String clientId, @Value("${GOOGLE_CLIENT_SECRET:}") String clientSecret) {
        this(clientId, clientSecret, SocialProvider.client());
    }

    GoogleLogin(String clientId, String clientSecret, RestClient http) {
        this.clientId = clientId.strip();
        this.clientSecret = clientSecret.strip();
        this.http = http;
    }

    @Override
    public String id() {
        return "google";
    }

    @Override
    public boolean configured() {
        return !clientId.isEmpty() && !clientSecret.isEmpty();
    }

    @Override
    public String authorizeUrl(String redirectUri, String state) {
        return UriComponentsBuilder.fromUriString("https://accounts.google.com/o/oauth2/v2/auth")
                .queryParam("response_type", "code")
                .queryParam("client_id", "{clientId}")
                .queryParam("redirect_uri", "{redirectUri}")
                .queryParam("scope", "{scope}")
                .queryParam("state", "{state}")
                .encode().buildAndExpand(clientId, redirectUri, "openid email", state).toUriString();
    }

    @Override
    public SocialUser fetchUser(String code, String redirectUri, String state) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("redirect_uri", redirectUri);
        form.add("code", code);
        try {
            var token = http.post().uri("https://oauth2.googleapis.com/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(Token.class);
            if (token == null || token.accessToken() == null) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            var user = http.get().uri("https://openidconnect.googleapis.com/v1/userinfo")
                    .header("Authorization", "Bearer " + token.accessToken())
                    .retrieve().body(User.class);
            if (user == null || user.sub() == null || user.sub().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            }
            return new SocialUser(user.sub(), Boolean.TRUE.equals(user.emailVerified()) ? user.email() : null);
        } catch (RestClientResponseException exception) {
            log.warn("구글 로그인 실패: {} {}", exception.getStatusCode(), exception.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        } catch (RestClientException exception) {
            log.warn("구글에 연결하지 못했다", exception);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }

    private record Token(@JsonProperty("access_token") String accessToken) {}

    private record User(String sub, String email, @JsonProperty("email_verified") Boolean emailVerified) {}
}
