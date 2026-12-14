package com.attendiq.security;

import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import io.jsonwebtoken.Claims;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public CustomUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        return UserPrincipal.from(user);
    }

    @Transactional(readOnly = true)
    public UserPrincipal loadSessionUser(Claims claims) {
        User user = userRepository.findById(Long.valueOf(claims.getSubject()))
                .orElseThrow(() -> new BadCredentialsException("Session is invalid"));
        UserPrincipal principal = UserPrincipal.from(user);
        Number version = claims.get("sessionVersion", Number.class);
        Number institutionId = claims.get("institutionId", Number.class);
        if (!principal.isEnabled() || !principal.isAccountNonLocked()
                || principal.getSessionVersion() != (version == null ? 0 : version.longValue())
                || institutionId == null || !principal.getInstitutionId().equals(institutionId.longValue())
                || !principal.getRole().name().equals(claims.get("role", String.class))) {
            throw new BadCredentialsException("Session is invalid");
        }
        return principal;
    }
}
