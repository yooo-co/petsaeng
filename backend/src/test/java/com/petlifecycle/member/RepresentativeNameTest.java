package com.petlifecycle.member;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepresentativeNameTest {

    @Test
    void verifiedPersonMustBeTheRepresentative() {
        assertTrue(SignupController.isRepresentative("홍길동", "홍길동"));
        assertTrue(SignupController.isRepresentative("홍 길동", " 홍길동 "));
        assertTrue(SignupController.isRepresentative("김철수", "홍길동, 김철수"));
        assertTrue(SignupController.isRepresentative("김철수", "홍길동·김철수"));
        assertFalse(SignupController.isRepresentative("김철수", "홍길동"));
        assertFalse(SignupController.isRepresentative("홍길", "홍길동"));
        assertFalse(SignupController.isRepresentative(null, "홍길동"));
        assertFalse(SignupController.isRepresentative(" ", "홍길동"));
    }
}
