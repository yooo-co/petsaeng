package com.petlifecycle.member;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 카카오 로그인(REST API). 회원번호와 이메일만 쓰고, 받은 토큰은 저장하지 않는다.
 * https://developers.kakao.com/docs/ko/kakaologin/rest-api
 */
@Component
class KakaoLogin extends OAuthLogin {

    private static final String AUTH = "https://kauth.kakao.com";
    private static final String API = "https://kapi.kakao.com";

    @Autowired
    KakaoLogin(@Value("${KAKAO_REST_API_KEY:}") String clientId,
            @Value("${KAKAO_CLIENT_SECRET:}") String clientSecret) {
        this(clientId, clientSecret, SocialProvider.client());
    }

    KakaoLogin(String clientId, String clientSecret, RestClient http) {
        super("kakao", "카카오", clientId, clientSecret, http);
    }

    @Override
    public String authorizeUrl(String redirectUri, String state) {
        return authorizeUrl(AUTH + "/oauth/authorize", redirectUri, state, null);
    }

    @Override
    public SocialUser fetchUser(String code, String redirectUri, String state) {
        var form = tokenForm(code);
        form.add("redirect_uri", redirectUri);
        return guarded(() -> {
            var token = requestToken(AUTH + "/oauth/token", form, Token.class);
            if (token == null || token.accessToken() == null) throw failed();
            var user = requestUser(API + "/v2/user/me", token.accessToken(), User.class);
            if (user == null || user.id() == null) throw failed();
            return new SocialUser(user.id().toString(), user.account() == null ? null : user.account().usableEmail());
        });
    }

    private record Token(@JsonProperty("access_token") String accessToken) {}

    private record User(Long id, @JsonProperty("kakao_account") Account account) {}

    private record Account(String email, @JsonProperty("is_email_valid") Boolean valid,
            @JsonProperty("is_email_verified") Boolean verified) {

        String usableEmail() {
            return Boolean.TRUE.equals(valid) && Boolean.TRUE.equals(verified) ? email : null;
        }
    }
}
