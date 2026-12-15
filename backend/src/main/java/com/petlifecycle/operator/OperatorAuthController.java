package com.petlifecycle.operator;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.OperatorDetailsService;
import com.petlifecycle.security.OperatorPermission;
import com.petlifecycle.security.OperatorPrincipal;

/**
 * 운영자 로그인, 내 정보, 비밀번호 변경. 로그아웃은 회원과 같은 {@code POST /api/logout}이다.
 * 로그인하면 기존 세션을 버리고 새 세션을 만든다(세션 고정 공격 방지). 회원으로 로그인해 있었다면 그 로그인도 끝난다.
 */
@RestController
class OperatorAuthController {

    private final AuthenticationManager authentication;
    private final SecurityContextRepository contexts;
    private final OperatorDetailsService operators;
    private final PasswordEncoder passwords;
    private final JdbcTemplate database;
    private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

    OperatorAuthController(@Qualifier("operatorAuthenticationManager") AuthenticationManager authentication,
            SecurityContextRepository contexts, OperatorDetailsService operators, PasswordEncoder passwords,
            JdbcTemplate database) {
        this.authentication = authentication;
        this.contexts = contexts;
        this.operators = operators;
        this.passwords = passwords;
        this.database = database;
    }

    @PostMapping(value = "/api/operator/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    OperatorMe login(@RequestBody LoginRequest credentials, HttpServletRequest request,
            HttpServletResponse response) {
        var loginId = OperatorDetailsService.normalize(credentials.loginId());
        var password = credentials.password();
        if (loginId.isEmpty() || loginId.length() > 30 || password == null || password.isEmpty()
                || password.length() > 128) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        Authentication result;
        try {
            result = authentication.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(loginId, password));
        } catch (AuthenticationException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        var operator = (OperatorPrincipal) result.getPrincipal();
        signIn(result, request, response, true);
        database.update("UPDATE operators SET last_login_at = ? WHERE id = ?", Timestamp.from(Instant.now()),
                operator.id());
        return OperatorMe.of(operator);
    }

    @GetMapping("/api/operator/me")
    OperatorMe me(@AuthenticationPrincipal OperatorPrincipal operator) {
        return OperatorMe.of(operator);
    }

    /** 내 비밀번호 변경. 임시 비밀번호로 로그인했다면 이걸 마쳐야 다른 메뉴를 쓸 수 있다. */
    @PostMapping(value = "/api/operator/password", consumes = MediaType.APPLICATION_JSON_VALUE)
    OperatorMe changePassword(@RequestBody PasswordChange change, @AuthenticationPrincipal OperatorPrincipal operator,
            HttpServletRequest request, HttpServletResponse response) {
        var stored = database.queryForObject("SELECT password_hash FROM operators WHERE id = ?", String.class,
                operator.id());
        if (change.currentPassword() == null || !passwords.matches(change.currentPassword(), stored)) {
            throw OperatorPasswords.invalid("지금 비밀번호가 맞지 않아요.");
        }
        OperatorPasswords.check(change.newPassword(), operator.loginId());
        if (passwords.matches(change.newPassword(), stored)) {
            throw OperatorPasswords.invalid("지금과 다른 비밀번호를 넣어 주세요.");
        }
        database.update("UPDATE operators SET password_hash = ?, must_change_password = FALSE WHERE id = ?",
                passwords.encode(change.newPassword()), operator.id());
        var fresh = operators.findActive(operator.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        fresh.eraseCredentials();
        signIn(UsernamePasswordAuthenticationToken.authenticated(fresh, null, fresh.getAuthorities()), request,
                response, true);
        return OperatorMe.of(fresh);
    }

    private void signIn(Authentication result, HttpServletRequest request, HttpServletResponse response,
            boolean newSession) {
        if (newSession) {
            var previous = request.getSession(false);
            if (previous != null) previous.invalidate();
            request.getSession(true);
        }
        var context = holder.createEmptyContext();
        context.setAuthentication(result);
        holder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    record LoginRequest(String loginId, String password) {}

    record PasswordChange(String currentPassword, String newPassword) {}

    /**
     * 화면이 메뉴를 고르는 데 쓰는 내 정보.
     *
     * @param permissions 쓸 수 있는 메뉴 코드. 비밀번호를 바꿔야 하면 비어 있다.
     */
    record OperatorMe(UUID id, String loginId, String name, boolean superAdmin, List<String> permissions,
            boolean mustChangePassword) {

        static OperatorMe of(OperatorPrincipal operator) {
            var codes = operator.mustChangePassword() ? List.<String>of()
                    : operator.permissions().stream().map(OperatorPermission::code).toList();
            return new OperatorMe(operator.id(), operator.loginId(), operator.name(), operator.superAdmin(), codes,
                    operator.mustChangePassword());
        }
    }
}
