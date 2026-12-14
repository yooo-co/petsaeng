package com.petlifecycle.security;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 프런트엔드가 상태를 바꾸는 요청을 보내기 전에 CSRF 토큰을 받아 간다.
 * 토큰은 세션에 묶여 있어서, 로그인·로그아웃으로 세션이 바뀌면 다시 받아야 한다.
 */
@RestController
class CsrfController {

    @GetMapping("/api/csrf")
    ResponseEntity<CsrfResponse> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new CsrfResponse(token.getHeaderName(), token.getToken()));
    }

    record CsrfResponse(String headerName, String token) {}
}
