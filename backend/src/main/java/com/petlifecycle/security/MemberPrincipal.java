package com.petlifecycle.security;

import java.io.Serial;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * 로그인한 회원(ROLE_MEMBER). 세션의 SecurityContext에 저장되며 컨트롤러에서는
 * {@code @AuthenticationPrincipal MemberPrincipal member}로 받는다.
 */
public final class MemberPrincipal implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String MEMBER = "MEMBER";

    private final UUID id;
    private final String email;
    private String passwordHash;
    private final int sessionVersion;
    private final List<GrantedAuthority> authorities;

    public MemberPrincipal(UUID id, String email, String passwordHash) {
        this(id, email, passwordHash, 0);
    }

    /** @param sessionVersion 로그인할 때의 members.session_version. 비밀번호를 재설정하면 DB 값이 올라 이 세션이 끊긴다. */
    public MemberPrincipal(UUID id, String email, String passwordHash, int sessionVersion) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.sessionVersion = sessionVersion;
        this.authorities = List.of(new SimpleGrantedAuthority("ROLE_" + MEMBER));
    }

    /** 이미 인증된 회원을 나타낼 때(테스트 등) 비밀번호 없이 만든다. */
    public static MemberPrincipal of(UUID id) {
        return new MemberPrincipal(id, "", null);
    }

    public UUID id() {
        return id;
    }

    int sessionVersion() {
        return sessionVersion;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof MemberPrincipal member && id.equals(member.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "MemberPrincipal[" + id + "]";
    }
}
