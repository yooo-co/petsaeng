package com.petlifecycle.member;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/** 확인이 끝난 회원을 로그인시킨다. 기존 세션을 버리고 새 세션에 저장한다(세션 고정 공격 방지). */
@Component
class MemberSignIn {

    private final SecurityContextRepository contexts;
    private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

    MemberSignIn(SecurityContextRepository contexts) {
        this.contexts = contexts;
    }

    void signIn(Authentication member, HttpServletRequest request, HttpServletResponse response) {
        var previousSession = request.getSession(false);
        if (previousSession != null) {
            previousSession.invalidate();
        }
        request.getSession(true);
        var context = holder.createEmptyContext();
        context.setAuthentication(member);
        holder.setContext(context);
        contexts.saveContext(context, request, response);
    }
}
