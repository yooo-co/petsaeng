package com.petlifecycle.security;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 운영자 세션의 권한을 매 요청마다 DB와 맞춘다.
 * 최고 관리자가 권한을 바꾸거나 계정을 끄면 그 운영자가 이미 로그인해 있어도 다음 요청부터 바로 반영된다.
 * 꺼진 계정은 로그아웃시켜 401을 받는다.
 */
class OperatorSessionFilter extends OncePerRequestFilter {

    private final OperatorDetailsService operators;
    private final SecurityContextRepository contexts;
    private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

    OperatorSessionFilter(OperatorDetailsService operators, SecurityContextRepository contexts) {
        this.operators = operators;
        this.contexts = contexts;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = holder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof OperatorPrincipal signedIn) {
            var current = operators.findActive(signedIn.id());
            if (current.isEmpty()) {
                holder.clearContext();
                var session = request.getSession(false);
                if (session != null) session.invalidate();
            } else if (!current.get().getAuthorities().equals(signedIn.getAuthorities())
                    || !current.get().name().equals(signedIn.name())) {
                var fresh = current.get();
                fresh.eraseCredentials();
                var context = holder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(fresh, null,
                        fresh.getAuthorities()));
                holder.setContext(context);
                contexts.saveContext(context, request, response);
            }
        }
        chain.doFilter(request, response);
    }
}
