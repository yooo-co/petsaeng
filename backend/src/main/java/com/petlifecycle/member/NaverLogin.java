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
 * 네이버 로그인. 이용자 식별자와 연락처 이메일만 쓰고, 받은 토큰은 저장하지 않는다.
 * https://developers.naver.com/docs/login/devguide/devguide.md
 */
@Component
class NaverLogin implements SocialProvider {

    private static final Logger log = LoggerFactory.getLogger(NaverLogin.class);
    private static final String AUTH = "https://nid.naver.com";
    private static final String API = "https://openapi.naver.com";

    private final String clientId;
    private final String clientSecret;
    private final RestClient http;

    @Autowired
    NaverLogin(@Value("${NAVER_CLIENT_ID:}") String clientId, @Value("${NAVER_CLIENT_SECRET:}") String clientSecret) {
        this(clientId, clientSecret, SocialProvider.client());
    }

    NaverLogin(String clientId, String clientSecret, RestClient http) {
        this.clientId = clientId.strip();
        this.clientSecret = clientSecret.strip();
        this.http = http;
    }

    @Override
    public String id() {
        return "naver";
    }

    @Override
    public boolean configured() {
        return !clientId.isEmpty() && !clientSecret.isEmpty();
    }

    @Override
    public String authorizeUrl(String redirectUri, String state) {
        return UriComponentsBuilder.fromUriString(AUTH + "/oauth2.0/authorize")
                .queryParam("response_type", "code")
                .queryParam("client_id", "{clientId}")
                .queryParam("redirect_uri", "{redirectUri}")
                .queryParam("state", "{state}")
                .encode().buildAndExpand(clientId, redirectUri, state).toUriString();
    }

    @Override
    public SocialUser fetchUser(String code, String redirectUri, String state) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("code", code);
        form.add("state", state);
        try {
            var token = http.post().uri(AUTH + "/oauth2.0/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(Token.class);
            // 네이버는 거절할 때도 200으로 답하고 본문에 error를 담는다.
            if (token == null || token.accessToken() == null) {
                log.warn("네이버 로그인 실패: {} {}", token == null ? null : token.error(),
                        token == null ? null : token.description());
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            }
            var profile = http.get().uri(API + "/v1/nid/me")
                    .header("Authorization", "Bearer " + token.accessToken())
                    .retrieve().body(Profile.class);
            var user = profile == null ? null : profile.response();
            if (user == null || user.id() == null || user.id().isBlank()) {
                log.warn("네이버 회원 정보를 받지 못했다: {}", profile == null ? null : profile.resultCode());
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            }
            return new SocialUser(user.id(), user.email());
        } catch (RestClientResponseException exception) {
            log.warn("네이버 로그인 실패: {} {}", exception.getStatusCode(), exception.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        } catch (RestClientException exception) {
            log.warn("네이버에 연결하지 못했다", exception);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }

    private record Token(@JsonProperty("access_token") String accessToken, String error,
            @JsonProperty("error_description") String description) {}

    private record Profile(@JsonProperty("resultcode") String resultCode, User response) {}

    private record User(String id, String email) {}
}
