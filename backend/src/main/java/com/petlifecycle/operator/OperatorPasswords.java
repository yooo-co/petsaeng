package com.petlifecycle.operator;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 운영자 비밀번호 규칙. 운영 데이터를 바꾸는 계정이라 회원보다 길게 받는다. */
final class OperatorPasswords {

    static final int MIN_LENGTH = 10;

    private OperatorPasswords() {}

    static void check(String password, String loginId) {
        if (password == null || password.length() < MIN_LENGTH || password.length() > 128) {
            throw invalid("비밀번호는 " + MIN_LENGTH + "자 이상 128자 이하로 넣어 주세요.");
        }
        if (password.isBlank() || password.chars().distinct().count() < 4) {
            throw invalid("같은 글자를 반복하지 말고 여러 글자를 섞어 주세요.");
        }
        if (loginId != null && password.toLowerCase().contains(loginId.toLowerCase())) {
            throw invalid("비밀번호에 아이디를 넣을 수 없어요.");
        }
    }

    static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
