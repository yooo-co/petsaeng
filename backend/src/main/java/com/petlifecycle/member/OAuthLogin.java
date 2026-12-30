package com.petlifecycle.member;

import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

/** 카카오·네이버·구글 로그인이 같이 쓰는 OAuth 2.0 인가 코드 방식. 업체마다 다른 주소와 응답만 각 클래스가 맡는다. */
abstract class OAuthLogin implements SocialProvider {

    protected final Logger log = LoggerFactory.getLogger(getClass());

    private final String id;
    /** 서버 로그에 쓰는 업체 이름 */
    private final String name;
    private final String clientId;
    private final String clientSecret;
    private final RestClient http;

    OAuthLogin(String id, String name, String clientId, String clientSecret, RestClient http) {
        this.id = id;
        this.name = name;
        this.clientId = clientId.strip();
        this.clientSecret = clientSecret.strip();
        this.http = http;
    }

    @Override
    public final String id() {
        return id;
    }

    @Override
    public final boolean configured() {
        return !clientId.isEmpty() && !clientSecret.isEmpty();
    }

    /** @param scope 업체에 요청할 범위. 업체 설정을 따르면 null */
    protected final String authorizeUrl(String address, String redirectUri, String state, String scope) {
        var url = UriComponentsBuilder.fromUriString(address)
                .queryParam("response_type", "code")
                .queryParam("client_id", "{clientId}")
                .queryParam("redirect_uri", "{redirectUri}");
        if (scope != null) url.queryParam("scope", "{scope}");
        return url.queryParam("state", "{state}").encode()
                .buildAndExpand(scope == null ? new Object[] {clientId, redirectUri, state}
                        : new Object[] {clientId, redirectUri, scope, state}).toUriString();
    }

    /** 토큰을 받을 때 모든 업체에 보내는 값 */
    protected final MultiValueMap<String, String> tokenForm(String code) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("code", code);
        return form;
    }

    protected final <T> T requestToken(String address, MultiValueMap<String, String> form, Class<T> type) {
        return http.post().uri(address).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(type);
    }

    protected final <T> T requestUser(String address, String accessToken, Class<T> type) {
        return http.get().uri(address).header("Authorization", "Bearer " + accessToken).retrieve().body(type);
    }

    /** 업체가 거절하거나 연결되지 않으면 이유를 로그에 남기고 502로 바꾼다. */
    protected final SocialUser guarded(Supplier<SocialUser> work) {
        try {
            return work.get();
        } catch (RestClientResponseException exception) {
            // 업체가 알려 준 오류 코드(카카오의 KOE... 등)가 있어야 설정이 틀린 곳을 찾을 수 있다. 키와 토큰은 담기지 않는다.
            log.warn("{} 로그인 실패: {} {}", name, exception.getStatusCode(), exception.getResponseBodyAsString());
            throw failed();
        } catch (RestClientException exception) {
            log.warn("{} 로그인 서버에 연결하지 못했다", name, exception);
            throw failed();
        }
    }

    protected static ResponseStatusException failed() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY);
    }
}
