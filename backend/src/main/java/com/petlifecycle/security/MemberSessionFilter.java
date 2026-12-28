package com.petlifecycle.security;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 비밀번호를 재설정하기 전에 로그인한 회원 세션을 끊는다.
 * 다른 기기에 로그인되어 있던 세션도 다음 요청에서 로그아웃되어 401을 받는다.
 */
class MemberSessionFilter extends OncePerRequestFilter {

    private final MemberDetailsService members;
    private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

    MemberSessionFilter(MemberDetailsService members) {
        this.members = members;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = holder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof MemberPrincipal signedIn
                && !members.isCurrent(signedIn)) {
            holder.clearContext();
            var session = request.getSession(false);
            if (session != null) session.invalidate();
        }
        chain.doFilter(request, response);
    }
}
