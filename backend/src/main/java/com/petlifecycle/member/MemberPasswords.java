package com.petlifecycle.member;

/** 회원 비밀번호 규칙. 가입, 비밀번호 바꾸기, 재설정이 같이 쓴다. */
final class MemberPasswords {

    private MemberPasswords() {}

    /** 8자 이상 128자 이하이고 빈칸만은 아닌지 */
    static boolean acceptable(String password) {
        return password != null && !password.isBlank() && password.length() >= 8 && password.length() <= 128;
    }
}
