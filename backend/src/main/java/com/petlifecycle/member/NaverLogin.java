package com.petlifecycle.member;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 네이버 로그인. 이용자 식별자와 연락처 이메일만 쓰고, 받은 토큰은 저장하지 않는다.
 * https://developers.naver.com/docs/login/devguide/devguide.md
 */
@Component
class NaverLogin extends OAuthLogin {

    private static final String AUTH = "https://nid.naver.com";
    private static final String API = "https://openapi.naver.com";

    @Autowired
    NaverLogin(@Value("${NAVER_CLIENT_ID:}") String clientId, @Value("${NAVER_CLIENT_SECRET:}") String clientSecret) {
        this(clientId, clientSecret, SocialProvider.client());
    }

    NaverLogin(String clientId, String clientSecret, RestClient http) {
        super("naver", "네이버", clientId, clientSecret, http);
    }

    @Override
    public String authorizeUrl(String redirectUri, String state) {
        return authorizeUrl(AUTH + "/oauth2.0/authorize", redirectUri, state, null);
    }

    @Override
    public SocialUser fetchUser(String code, String redirectUri, String state) {
        var form = tokenForm(code);
        form.add("state", state);
        return guarded(() -> {
            var token = requestToken(AUTH + "/oauth2.0/token", form, Token.class);
            // 네이버는 거절할 때도 200으로 답하고 본문에 error를 담는다.
            if (token == null || token.accessToken() == null) {
                log.warn("네이버 로그인 실패: {} {}", token == null ? null : token.error(),
                        token == null ? null : token.description());
                throw failed();
            }
            var profile = requestUser(API + "/v1/nid/me", token.accessToken(), Profile.class);
            var user = profile == null ? null : profile.response();
            if (user == null || user.id() == null || user.id().isBlank()) {
                log.warn("네이버 회원 정보를 받지 못했다: {}", profile == null ? null : profile.resultCode());
                throw failed();
            }
            return new SocialUser(user.id(), user.email());
        });
    }

    private record Token(@JsonProperty("access_token") String accessToken, String error,
            @JsonProperty("error_description") String description) {}

    private record Profile(@JsonProperty("resultcode") String resultCode, User response) {}

    private record User(String id, String email) {}
}
