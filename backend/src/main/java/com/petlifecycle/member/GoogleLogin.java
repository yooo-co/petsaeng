package com.petlifecycle.member;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 구글 로그인(OpenID Connect). 회원번호(sub)와 이메일만 쓰고, 받은 토큰은 저장하지 않는다.
 * https://developers.google.com/identity/openid-connect/openid-connect
 */
@Component
class GoogleLogin extends OAuthLogin {

    @Autowired
    GoogleLogin(@Value("${GOOGLE_CLIENT_ID:}") String clientId, @Value("${GOOGLE_CLIENT_SECRET:}") String clientSecret) {
        this(clientId, clientSecret, SocialProvider.client());
    }

    GoogleLogin(String clientId, String clientSecret, RestClient http) {
        super("google", "구글", clientId, clientSecret, http);
    }

    @Override
    public String authorizeUrl(String redirectUri, String state) {
        return authorizeUrl("https://accounts.google.com/o/oauth2/v2/auth", redirectUri, state, "openid email");
    }

    @Override
    public SocialUser fetchUser(String code, String redirectUri, String state) {
        var form = tokenForm(code);
        form.add("redirect_uri", redirectUri);
        return guarded(() -> {
            var token = requestToken("https://oauth2.googleapis.com/token", form, Token.class);
            if (token == null || token.accessToken() == null) throw failed();
            var user = requestUser("https://openidconnect.googleapis.com/v1/userinfo", token.accessToken(), User.class);
            if (user == null || user.sub() == null || user.sub().isBlank()) throw failed();
            return new SocialUser(user.sub(), Boolean.TRUE.equals(user.emailVerified()) ? user.email() : null);
        });
    }

    private record Token(@JsonProperty("access_token") String accessToken) {}

    private record User(String sub, String email, @JsonProperty("email_verified") Boolean emailVerified) {}
}
