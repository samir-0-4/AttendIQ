package com.attendiq.security;

import com.attendiq.common.ForbiddenException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {}

    public static UserPrincipal currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            throw new ForbiddenException("Authentication required.");
        }
        return principal;
    }

    public static Long currentInstitutionId() {
        return currentUser().getInstitutionId();
    }

    public static void assertSameInstitution(Long resourceInstitutionId) {
        if (resourceInstitutionId == null || !resourceInstitutionId.equals(currentInstitutionId())) {
            throw new ForbiddenException("Access denied for this institution resource.");
        }
    }
}
