package com.petlifecycle.security;

import java.io.Serial;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * 로그인한 운영자. 회원(MemberPrincipal)과 따로 로그인하며 회원 API는 쓸 수 없다.
 * 컨트롤러에서는 {@code @AuthenticationPrincipal OperatorPrincipal operator}로 받는다.
 *
 * <p>권한: 모두 ROLE_OPERATOR, 최고 관리자는 ROLE_SUPER_ADMIN과 모든 PERM_*, 일반 운영자는 받은 PERM_*만.
 * 임시 비밀번호를 아직 바꾸지 않았으면 PERM_*을 주지 않아서 비밀번호 변경 외에는 아무것도 못 한다.
 */
public final class OperatorPrincipal implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String OPERATOR = "OPERATOR";
    public static final String SUPER_ADMIN = "SUPER_ADMIN";

    private final UUID id;
    private final String loginId;
    private final String name;
    private final boolean superAdmin;
    private final Set<OperatorPermission> permissions;
    private final boolean mustChangePassword;
    private String passwordHash;
    private final List<GrantedAuthority> authorities;

    public OperatorPrincipal(UUID id, String loginId, String name, boolean superAdmin,
            Set<OperatorPermission> permissions, boolean mustChangePassword, String passwordHash) {
        this.id = id;
        this.loginId = loginId;
        this.name = name;
        this.superAdmin = superAdmin;
        this.permissions = superAdmin ? EnumSet.allOf(OperatorPermission.class)
                : permissions.isEmpty() ? EnumSet.noneOf(OperatorPermission.class) : EnumSet.copyOf(permissions);
        this.mustChangePassword = mustChangePassword;
        this.passwordHash = passwordHash;
        var granted = new ArrayList<GrantedAuthority>();
        granted.add(new SimpleGrantedAuthority("ROLE_" + OPERATOR));
        if (!mustChangePassword) {
            if (superAdmin) granted.add(new SimpleGrantedAuthority("ROLE_" + SUPER_ADMIN));
            for (var permission : this.permissions) granted.add(new SimpleGrantedAuthority(permission.authority()));
        }
        this.authorities = List.copyOf(granted);
    }

    public UUID id() {
        return id;
    }

    public String loginId() {
        return loginId;
    }

    public String name() {
        return name;
    }

    public boolean superAdmin() {
        return superAdmin;
    }

    public Set<OperatorPermission> permissions() {
        return EnumSet.copyOf(permissions.isEmpty() ? EnumSet.noneOf(OperatorPermission.class) : permissions);
    }

    public boolean mustChangePassword() {
        return mustChangePassword;
    }

    @Override
    public String getUsername() {
        return loginId;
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
        return other instanceof OperatorPrincipal operator && id.equals(operator.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "OperatorPrincipal[" + id + "]";
    }
}
