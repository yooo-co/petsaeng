package com.petlifecycle.security;

import java.io.Serial;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * 로그인한 회원. 세션의 SecurityContext에 저장되며 컨트롤러에서는
 * {@code @AuthenticationPrincipal MemberPrincipal member}로 받는다.
 */
public final class MemberPrincipal implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String OPERATOR = "OPERATOR";

    private final UUID id;
    private final String email;
    private String passwordHash;
    private final List<GrantedAuthority> authorities;

    public MemberPrincipal(UUID id, String email, String passwordHash, boolean operator) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        var roles = new ArrayList<GrantedAuthority>();
        roles.add(new SimpleGrantedAuthority("ROLE_MEMBER"));
        if (operator) roles.add(new SimpleGrantedAuthority("ROLE_" + OPERATOR));
        this.authorities = List.copyOf(roles);
    }

    /** 이미 인증된 회원을 나타낼 때(테스트 등) 비밀번호 없이 만든다. */
    public static MemberPrincipal of(UUID id) {
        return new MemberPrincipal(id, "", null, false);
    }

    public UUID id() {
        return id;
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
