package com.attendiq.user;

import com.attendiq.common.ApiResponse;
import com.attendiq.common.PageResponse;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {
    private final UserRepository users;

    public UserController(UserRepository users) {
        this.users = users;
    }

    public record UserDto(Long id, String fullName, String email, Role role, String phone, boolean enabled,
                          boolean emailVerified, boolean mfaEnabled, boolean locked, Instant createdAt) {}

    @GetMapping
    public ApiResponse<PageResponse<UserDto>> list(@RequestParam(required = false) Role role,
            @RequestParam(required = false) String query, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Long institutionId = SecurityUtils.currentInstitutionId();
        var pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)), Sort.by("createdAt").descending());
        String search = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Page<User> result = users.searchDirectory(institutionId, role, search, "%" + search + "%", pageable);
        return ApiResponse.ok(PageResponse.from(result.map(UserController::toDto)));
    }

    private static UserDto toDto(User user) {
        boolean locked = user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now());
        return new UserDto(user.getId(), user.getFullName(), user.getEmail(), user.getRole(), user.getPhone(),
                user.isEnabled(), user.isEmailVerified(), user.isMfaEnabled(), locked, user.getCreatedAt());
    }
}
