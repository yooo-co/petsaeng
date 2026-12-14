package com.petlifecycle.member;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 이메일·비밀번호 로그인. 인증은 Spring Security의 {@link AuthenticationManager}가 맡고,
 * 성공하면 기존 세션을 버리고 새 세션에 SecurityContext를 저장한다(세션 고정 공격 방지).
 * 로그아웃은 Spring Security가 {@code POST /api/logout}에서 처리한다.
 */
@RestController
class LoginController {

    private final AuthenticationManager authentication;
    private final SecurityContextRepository contexts;
    private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

    LoginController(AuthenticationManager authentication, SecurityContextRepository contexts) {
        this.authentication = authentication;
        this.contexts = contexts;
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
            var previousSession = request.getSession(false);
            if (previousSession != null) {
                previousSession.invalidate();
            }
            request.getSession(true);
            var context = holder.createEmptyContext();
            context.setAuthentication(result);
            holder.setContext(context);
            contexts.saveContext(context, request, response);
        } catch (AuthenticationException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }

    record LoginRequest(String email, String password) {}
}
