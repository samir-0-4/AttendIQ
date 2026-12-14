package com.attendiq.security;

import com.attendiq.user.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public class UserPrincipal implements UserDetails {

    private final Long id;
    private final Long institutionId;
    private final String fullName;
    private final String email;
    private final String passwordHash;
    private final Role role;
    private final boolean enabled;
    private final Instant lockedUntil;
    private final boolean mustChangePassword;
    private final long sessionVersion;

    public UserPrincipal(Long id, Long institutionId, String fullName, String email,
                         String passwordHash, Role role, boolean enabled, Instant lockedUntil) {
        this(id, institutionId, fullName, email, passwordHash, role, enabled, lockedUntil, false, 0);
    }

    public UserPrincipal(Long id, Long institutionId, String fullName, String email, String passwordHash,
                         Role role, boolean enabled, Instant lockedUntil, boolean mustChangePassword, long sessionVersion) {
        this.id = id;
        this.institutionId = institutionId;
        this.fullName = fullName;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.enabled = enabled;
        this.lockedUntil = lockedUntil;
        this.mustChangePassword = mustChangePassword;
        this.sessionVersion = sessionVersion;
    }

    public static UserPrincipal from(User user) {
        return new UserPrincipal(user.getId(), user.getInstitution().getId(), user.getFullName(), user.getEmail(),
                user.getPasswordHash(), user.getRole(), user.isEnabled() && !user.isArchived()
                && user.isPasswordAccessReady() && !user.isInvitationPending() && user.getInstitution().isActive(), user.getLockedUntil(),
                user.isMustChangePassword(), user.getSessionVersion());
    }

    public Long getId() { return id; }
    public Long getInstitutionId() { return institutionId; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public Role getRole() { return role; }
    public boolean isMustChangePassword() { return mustChangePassword; }
    public long getSessionVersion() { return sessionVersion; }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(mustChangePassword ? "ROLE_PASSWORD_CHANGE_ONLY" : "ROLE_" + role.name()));
    }

    @Override
    public String getPassword() { return passwordHash; }

    @Override
    public String getUsername() { return email; }

    @Override
    public boolean isAccountNonExpired() { return true; }

    @Override
    public boolean isAccountNonLocked() {
        return lockedUntil == null || lockedUntil.isBefore(Instant.now());
    }

    @Override
    public boolean isCredentialsNonExpired() { return true; }

    @Override
    public boolean isEnabled() { return enabled; }
}
