package com.petlifecycle.member;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

/**
 * 이메일·비밀번호 로그인. 인증은 Spring Security의 {@link AuthenticationManager}가 맡고,
 * 성공하면 {@link MemberSignIn}이 새 세션을 만든다. 소셜 가입으로 비밀번호가 없는 회원은 여기로 로그인할 수 없다.
 * 로그아웃은 Spring Security가 {@code POST /api/logout}에서 처리한다.
 */
@RestController
class LoginController {

    private final AuthenticationManager authentication;
    private final MemberSignIn signIn;

    LoginController(AuthenticationManager authentication, MemberSignIn signIn) {
        this.authentication = authentication;
        this.signIn = signIn;
    }

    @PostMapping(value = "/api/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void login(@RequestBody LoginRequest credentials, HttpServletRequest request, HttpServletResponse response) {
        var email = credentials.email() == null ? "" : credentials.email().trim().toLowerCase(Locale.ROOT);
        var password = credentials.password();
        if (email.isBlank() || email.length() > 254 || password == null
                || password.isBlank() || password.length() > 128) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        try {
            var result = authentication.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, password));
            signIn.signIn((MemberPrincipal) result.getPrincipal(), request, response);
        } catch (AuthenticationException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }

    record LoginRequest(String email, String password) {}
}
