package com.attendiq.auth;

import com.attendiq.common.ApiResponse;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.security.JwtAuthenticationFilter;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    public static final String REFRESH_COOKIE_NAME = "attendiq_refresh";

    private final AuthService authService;
    private final AttendIQProperties properties;

    public AuthController(AuthService authService, AttendIQProperties properties) {
        this.authService = authService;
        this.properties = properties;
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password, String totpCode) {}
    public record RegisterRequest(
            @NotBlank @Size(min = 2, max = 150) String fullName,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotNull Role role,
            String institutionCode,
            String institutionName,
            String identifierCode
    ) {}
    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 100) String newPassword) {}
    public record ForgotPasswordRequest(@NotBlank @Email String email) {}
    public record ResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 8, max = 100) String newPassword) {}
    public record VerifyEmailRequest(@NotBlank String token) {}
    public record MfaCodeRequest(@NotBlank String code) {}
    public record DisableMfaRequest(@NotBlank String password) {}
    public record LoginResponse(AuthService.UserProfileDto user, boolean mfaRequired, String accessToken) {}

    @GetMapping("/csrf")
    public ApiResponse<Map<String, String>> csrf(CsrfToken token) {
        return ApiResponse.ok(Map.of("token", token.getToken()));
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest req,
                                            HttpServletRequest request,
                                            HttpServletResponse response) {
        AuthService.AuthTokens tokens = authService.login(
                req.email(), req.password(), req.totpCode(),
                request.getHeader("User-Agent"), request.getRemoteAddr());

        if (tokens.mfaRequired()) {
            return ApiResponse.ok("MFA verification required", new LoginResponse(tokens.user(), true, null));
        }

        setAuthCookies(response, tokens.accessToken(), tokens.refreshToken());
        return ApiResponse.ok("Login successful", new LoginResponse(tokens.user(), false, tokens.accessToken()));
    }

    @PostMapping("/register")
    public ApiResponse<AuthService.UserProfileDto> register(@Valid @RequestBody RegisterRequest req) {
        AuthService.UserProfileDto profile = authService.register(
                req.fullName(), req.email(), req.password(), req.role(),
                req.institutionCode(), req.institutionName(), req.identifierCode());
        return ApiResponse.ok("Registration successful", profile);
    }

    @PostMapping("/refresh")
    public ApiResponse<LoginResponse> refresh(HttpServletRequest request, HttpServletResponse response) {
        String rawRefresh = extractCookie(request, REFRESH_COOKIE_NAME);
        AuthService.AuthTokens tokens = authService.refresh(rawRefresh, request.getHeader("User-Agent"), request.getRemoteAddr());
        setAuthCookies(response, tokens.accessToken(), tokens.refreshToken());
        return ApiResponse.ok("Session refreshed", new LoginResponse(tokens.user(), false, tokens.accessToken()));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        String rawRefresh = extractCookie(request, REFRESH_COOKIE_NAME);
        Long userId = null;
        try { userId = SecurityUtils.currentUser().getId(); } catch (Exception ignored) {}
        authService.logout(rawRefresh, userId);
        clearAuthCookies(response);
        return ApiResponse.ok("Logged out", null);
    }

    @PostMapping("/logout-all")
    public ApiResponse<Void> logoutAll(HttpServletResponse response) {
        authService.logoutAll(SecurityUtils.currentUser().getId());
        clearAuthCookies(response);
        return ApiResponse.ok("All sessions revoked", null);
    }

    @GetMapping("/me")
    public ApiResponse<AuthService.UserProfileDto> me() {
        return ApiResponse.ok(authService.getProfile(SecurityUtils.currentUser().getId()));
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest req, HttpServletResponse response) {
        authService.changePassword(SecurityUtils.currentUser().getId(), req.currentPassword(), req.newPassword());
        clearAuthCookies(response);
        return ApiResponse.ok("Password changed. Please sign in again.", null);
    }

    @PostMapping("/forgot-password")
    public ApiResponse<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest req) {
        authService.requestPasswordReset(req.email());
        return ApiResponse.ok("If the email exists, password reset instructions have been sent.", null);
    }

    @PostMapping("/reset-password")
    public ApiResponse<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        authService.resetPassword(req.token(), req.newPassword());
        return ApiResponse.ok("Password reset successful.", null);
    }

    @PostMapping("/verify-email")
    public ApiResponse<Void> verifyEmail(@Valid @RequestBody VerifyEmailRequest req) {
        authService.verifyEmail(req.token());
        return ApiResponse.ok("Email verified.", null);
    }

    @PostMapping("/mfa/setup")
    public ApiResponse<Map<String, String>> setupMfa() {
        var user = SecurityUtils.currentUser();
        String secret = authService.setupMfa(user.getId());
        String otpAuthUri = "otpauth://totp/AttendIQ:" + user.getEmail() + "?secret=" + secret + "&issuer=AttendIQ";
        return ApiResponse.ok(Map.of("secret", secret, "otpAuthUri", otpAuthUri));
    }

    @PostMapping("/mfa/enable")
    public ApiResponse<Void> enableMfa(@Valid @RequestBody MfaCodeRequest req) {
        authService.enableMfa(SecurityUtils.currentUser().getId(), req.code());
        return ApiResponse.ok("MFA enabled", null);
    }

    @PostMapping("/mfa/disable")
    public ApiResponse<Void> disableMfa(@Valid @RequestBody DisableMfaRequest req) {
        authService.disableMfa(SecurityUtils.currentUser().getId(), req.password());
        return ApiResponse.ok("MFA disabled", null);
    }

    private void setAuthCookies(HttpServletResponse response, String accessToken, String refreshToken) {
        ResponseCookie accessCookie = ResponseCookie.from(JwtAuthenticationFilter.ACCESS_COOKIE_NAME, accessToken)
                .httpOnly(true)
                .secure(properties.isCookieSecure())
                .sameSite("Lax")
                .path("/")
                .maxAge(properties.getJwt().getAccessExpirationSeconds())
                .build();
        ResponseCookie refreshCookie = ResponseCookie.from(REFRESH_COOKIE_NAME, refreshToken)
                .httpOnly(true)
                .secure(properties.isCookieSecure())
                .sameSite("Lax")
                .path("/api/v1/auth")
                .maxAge(properties.getJwt().getRefreshExpirationSeconds())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
    }

    private void clearAuthCookies(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(JwtAuthenticationFilter.ACCESS_COOKIE_NAME, "")
                .httpOnly(true).secure(properties.isCookieSecure()).sameSite("Lax").path("/").maxAge(0).build().toString());
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true).secure(properties.isCookieSecure()).sameSite("Lax").path("/api/v1/auth").maxAge(0).build().toString());
    }

    private static String extractCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) return cookie.getValue();
        }
        return null;
    }
}
