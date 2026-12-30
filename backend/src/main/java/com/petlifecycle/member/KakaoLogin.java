package com.petlifecycle.member;

import java.time.Duration;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 카카오 로그인(REST API). 회원번호와 이메일만 쓰고, 받은 토큰은 저장하지 않는다.
 * https://developers.kakao.com/docs/ko/kakaologin/rest-api
 */
@Component
class KakaoLogin implements SocialProvider {

    private static final Logger log = LoggerFactory.getLogger(KakaoLogin.class);
    private static final String AUTH = "https://kauth.kakao.com";
    private static final String API = "https://kapi.kakao.com";

    private final String clientId;
    private final String clientSecret;
    private final RestClient http;

    @Autowired
    KakaoLogin(@Value("${KAKAO_REST_API_KEY:}") String clientId,
            @Value("${KAKAO_CLIENT_SECRET:}") String clientSecret) {
        this(clientId, clientSecret, client());
    }

    KakaoLogin(String clientId, String clientSecret, RestClient http) {
        this.clientId = clientId.strip();
        this.clientSecret = clientSecret.strip();
        this.http = http;
    }

    private static RestClient client() {
        var requests = new JdkClientHttpRequestFactory();
        requests.setReadTimeout(Duration.ofSeconds(8));
        return RestClient.builder().requestFactory(requests).build();
    }

    @Override
    public String id() {
        return "kakao";
    }

    @Override
    public boolean configured() {
        return !clientId.isEmpty() && !clientSecret.isEmpty();
    }

    @Override
    public String authorizeUrl(String redirectUri, String state) {
        return UriComponentsBuilder.fromUriString(AUTH + "/oauth/authorize")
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
        form.add("redirect_uri", redirectUri);
        form.add("code", code);
        try {
            var token = http.post().uri(AUTH + "/oauth/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(Token.class);
            if (token == null || token.accessToken() == null) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            var user = http.get().uri(API + "/v2/user/me")
                    .header("Authorization", "Bearer " + token.accessToken())
                    .retrieve().body(User.class);
            if (user == null || user.id() == null) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            return new SocialUser(user.id().toString(), user.account() == null ? null : user.account().usableEmail());
        } catch (RestClientResponseException exception) {
            // 카카오가 알려 준 오류 코드(KOE...)가 있어야 설정이 틀린 곳을 찾을 수 있다. 키와 토큰은 담기지 않는다.
            log.warn("카카오 로그인 실패: {} {}", exception.getStatusCode(), exception.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        } catch (RestClientException exception) {
            log.warn("카카오에 연결하지 못했다", exception);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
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
