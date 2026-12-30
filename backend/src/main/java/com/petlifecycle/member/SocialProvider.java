package com.petlifecycle.member;

/** 소셜 로그인 업체 하나. 구글·네이버를 더할 때는 이 인터페이스를 구현한 {@code @Component}를 추가한다. */
interface SocialProvider {

    /** 화면과 DB에서 쓰는 이름(kakao 등) */
    String id();

    /** 키가 설정되어 있는지. 아니면 로그인을 시작할 수 없다. */
    boolean configured();

    /** 사용자를 보낼 업체의 로그인 주소 */
    String authorizeUrl(String redirectUri, String state);

    /** 업체가 돌려준 인가 코드로 누구인지 확인한다. 실패하면 ResponseStatusException(502) */
    SocialUser fetchUser(String code, String redirectUri, String state);

    /**
     * @param id 업체가 준 바뀌지 않는 회원번호
     * @param email 업체가 확인한 이메일. 받지 못했거나 확인되지 않았으면 null
     */
    record SocialUser(String id, String email) {}
}
