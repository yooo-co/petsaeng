package com.petlifecycle.trial;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;
import com.petlifecycle.security.OperatorDetailsService;

/** 비밀번호 없이 체험 계정으로 로그인한다. 할 수 있는 일은 {@link TrialGuardFilter}가 제한한다. */
@RestController
class TrialController {

    private final TrialData trial;
    private final OperatorDetailsService operators;
    private final SecurityContextRepository contexts;

    TrialController(TrialData trial, OperatorDetailsService operators, SecurityContextRepository contexts) {
        this.trial = trial;
        this.operators = operators;
        this.contexts = contexts;
    }

    /**
     * @param role 지금 체험 중인 역할. 체험 계정으로 로그인하지 않았으면 null
     * @param transferToken 보호자 체험에서 기록을 넘겨받아 볼 수 있는 링크의 토큰. 이미 받았거나 다른 역할이면 null
     */
    record TrialState(boolean enabled, TrialAccounts.Role role, String transferToken) {}

    record TrialLogin(TrialAccounts.Role role) {}

    @GetMapping("/api/trial")
    TrialState state() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        var role = authentication == null ? null : TrialAccounts.roleOf(authentication.getPrincipal());
        return new TrialState(trial.enabled(), role,
                role == TrialAccounts.Role.guardian && trial.transferWaiting() ? TrialAccounts.MOVING_TOKEN : null);
    }

    @PostMapping("/api/trial/login")
    TrialState login(@RequestBody TrialLogin input, HttpServletRequest request, HttpServletResponse response) {
        if (!trial.enabled()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (input == null || input.role() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        trial.refreshIfStale();
        UserDetails principal = switch (input.role()) {
            case guardian -> member(TrialAccounts.GUARDIAN);
            case hospital -> member(TrialAccounts.HOSPITAL);
            case operator -> operators.findActive(TrialAccounts.OPERATOR)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        };
        // 일반 로그인처럼 기존 세션을 버리고 새 세션을 만든다(세션 고정 공격 방지).
        var previous = request.getSession(false);
        if (previous != null) previous.invalidate();
        request.getSession(true);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null,
                principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return new TrialState(true, input.role(), null);
    }

    private static MemberPrincipal member(UUID id) {
        return MemberPrincipal.of(id);
    }
}
