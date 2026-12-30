package com.petlifecycle.member;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberDetailsService;
import com.petlifecycle.security.MemberPrincipal;

/**
 * 확인이 끝난 회원을 로그인시킨다. 기존 세션을 버리고 새 세션에 저장한다(세션 고정 공격 방지).
 * 탈퇴하고 보관 중인 회원은 로그인시키지 않고 410으로 알린다. 화면은 복구(/restore-account)로 안내한다.
 */
@Component
class MemberSignIn {

    private final SecurityContextRepository contexts;
    private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

    private final MemberDetailsService members;
    private final JdbcTemplate database;

    MemberSignIn(SecurityContextRepository contexts, MemberDetailsService members, JdbcTemplate database) {
        this.contexts = contexts;
        this.members = members;
        this.database = database;
    }

    void signIn(UUID id, HttpServletRequest request, HttpServletResponse response) {
        signIn(members.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)),
                request, response);
    }

    void signIn(MemberPrincipal member, HttpServletRequest request, HttpServletResponse response) {
        if (isWithdrawn(database, member.id())) throw new ResponseStatusException(HttpStatus.GONE);
        var previousSession = request.getSession(false);
        if (previousSession != null) {
            previousSession.invalidate();
        }
        request.getSession(true);
        var context = holder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(member, null,
                member.getAuthorities()));
        holder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    /** 탈퇴하고 아직 지워지지 않은 회원인지 */
    static boolean isWithdrawn(JdbcTemplate database, UUID id) {
        return !database.queryForList("SELECT 1 FROM members WHERE id = ? AND delete_after IS NOT NULL", id).isEmpty();
    }
}
