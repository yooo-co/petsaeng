package com.petlifecycle.member;

import java.time.Duration;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** 소셜 로그인 업체 하나. 다른 업체를 더할 때는 {@link OAuthLogin}을 이어받은 {@code @Component}를 추가한다. */
interface SocialProvider {

    /** 화면과 DB에서 쓰는 이름(kakao, naver, google) */
    String id();

    /** 키가 설정되어 있는지. 아니면 로그인을 시작할 수 없다. */
    boolean configured();

    /** 사용자를 보낼 업체의 로그인 주소 */
    String authorizeUrl(String redirectUri, String state);

    /** 업체가 돌려준 인가 코드로 누구인지 확인한다. 실패하면 ResponseStatusException(502) */
    SocialUser fetchUser(String code, String redirectUri, String state);

    static RestClient client() {
        var requests = new JdkClientHttpRequestFactory();
        requests.setReadTimeout(Duration.ofSeconds(8));
        return RestClient.builder().requestFactory(requests).build();
    }

    /**
     * @param id 업체가 준 바뀌지 않는 회원번호
     * @param email 가입에 쓸 이메일. 받지 못했으면 null. 본인 것인지 보장하지 않으므로 회원을 찾는 데 쓰지 않는다.
     */
    record SocialUser(String id, String email) {}
}
