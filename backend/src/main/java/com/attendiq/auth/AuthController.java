package com.attendiq.auth;

import com.attendiq.common.ApiResponse;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.common.RateLimitService;
import com.attendiq.institution.Institution;
import com.attendiq.onboarding.AccountAccessService;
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
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    public static final String REFRESH_COOKIE_NAME = "attendiq_refresh";

    private final AuthService authService;
    private final AttendIQProperties properties;

    private final InstitutionRegistrationService registrations;
    private final AccountAccessService accountAccess;
    private final RateLimitService rateLimit;

    public AuthController(AuthService authService, AttendIQProperties properties,
                          InstitutionRegistrationService registrations, AccountAccessService accountAccess,
                          RateLimitService rateLimit) {
        this.authService = authService;
        this.properties = properties;
        this.registrations = registrations;
        this.accountAccess = accountAccess;
        this.rateLimit = rateLimit;
    }

    public record LoginRequest(@NotBlank @Email @Size(max = 200) String email,
                               @NotBlank @Size(max = 100) String password, @Size(max = 10) String totpCode) {}
    public record RegisterRequest(
            @NotBlank @Size(min = 2, max = 150) String fullName,
            @NotBlank @Email @Size(max = 200) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(min = 8, max = 72) String confirmPassword,
            @Size(max = 64) String institutionCode,
            @NotBlank @Size(max = 200) String institutionName,
            @NotNull Institution.Type institutionType,
            @NotBlank @Size(max = 64) String timezone,
            boolean acceptedTerms,
            Role role
    ) {}
    public record ActivateAccountRequest(@NotBlank @Size(max = 128) String token,
                                         @NotBlank @Size(min = 8, max = 72) String password) {}
    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 100) String newPassword) {}
    public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 200) String email) {}
    public record ResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 8, max = 100) String newPassword) {}
    public record VerifyEmailRequest(@NotBlank @Size(max = 128) String token, @Size(max = 72) String password) {}
    public record MfaCodeRequest(@NotBlank String code) {}
    public record DisableMfaRequest(@NotBlank String password) {}
    public record LoginResponse(AuthService.UserProfileDto user, boolean mfaRequired, String accessToken) {}
    public record RegistrationStatus(boolean available) {}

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
    public ApiResponse<Void> register(@Valid @RequestBody RegisterRequest req, HttpServletRequest request) {
        registrations.begin(req, request.getRemoteAddr());
        return ApiResponse.ok("Check your email to verify and create your institution.", null);
    }

    @GetMapping("/registration-status")
    public ResponseEntity<ApiResponse<RegistrationStatus>> registrationStatus() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(new RegistrationStatus(registrations.available())));
    }

    @PostMapping("/activate-account")
    public ApiResponse<Void> activateAccount(@Valid @RequestBody ActivateAccountRequest req, HttpServletRequest request) {
        rateLimit.checkLimit("account-activation:" + request.getRemoteAddr(), 40, 3600);
        accountAccess.activate(req.token(), req.password());
        return ApiResponse.ok("Account activated. You can now sign in.", null);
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
    public ApiResponse<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest req, HttpServletRequest request) {
        authService.requestPasswordReset(req.email(), request.getRemoteAddr());
        return ApiResponse.ok("If this account is eligible for email recovery, please check your inbox.", null);
    }

    @PostMapping("/reset-password")
    public ApiResponse<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        authService.resetPassword(req.token(), req.newPassword());
        return ApiResponse.ok("Password reset successful.", null);
    }

    @PostMapping("/verify-email")
    public ApiResponse<Void> verifyEmail(@Valid @RequestBody VerifyEmailRequest req, HttpServletRequest request) {
        rateLimit.checkLimit("email-verification:" + request.getRemoteAddr(), 40, 3600);
        if (!registrations.verify(req.token(), req.password())) {
            authService.verifyEmail(req.token());
        }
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
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        ResponseCookie accessCookie = ResponseCookie.from(JwtAuthenticationFilter.ACCESS_COOKIE_NAME, accessToken)
                .httpOnly(true)
                .secure(properties.isCookieSecure())
                .sameSite(properties.getCookieSameSite())
                .path("/")
                .maxAge(properties.getJwt().getAccessExpirationSeconds())
                .build();
        ResponseCookie refreshCookie = ResponseCookie.from(REFRESH_COOKIE_NAME, refreshToken)
                .httpOnly(true)
                .secure(properties.isCookieSecure())
                .sameSite(properties.getCookieSameSite())
                .path("/api/v1/auth")
                .maxAge(properties.getJwt().getRefreshExpirationSeconds())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
    }

    private void clearAuthCookies(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(JwtAuthenticationFilter.ACCESS_COOKIE_NAME, "")
                .httpOnly(true).secure(properties.isCookieSecure()).sameSite(properties.getCookieSameSite()).path("/").maxAge(0).build().toString());
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true).secure(properties.isCookieSecure()).sameSite(properties.getCookieSameSite()).path("/api/v1/auth").maxAge(0).build().toString());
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
