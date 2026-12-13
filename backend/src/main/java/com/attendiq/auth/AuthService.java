package com.attendiq.auth;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.parent.Parent;
import com.attendiq.parent.ParentRepository;
import com.attendiq.security.JwtService;
import com.attendiq.security.Role;
import com.attendiq.security.UserPrincipal;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherRepository;
import com.attendiq.user.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int LOCK_MINUTES = 15;

    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final TeacherRepository teacherRepository;
    private final ParentRepository parentRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final VerificationTokenRepository verificationTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final String unavailablePasswordHash;
    private final JwtService jwtService;
    private final RateLimitService rateLimitService;
    private final AuditService auditService;
    private final AttendIQProperties properties;
    private final AccountMailService mail;

    public AuthService(UserRepository userRepository,
                       StudentRepository studentRepository,
                       TeacherRepository teacherRepository,
                       ParentRepository parentRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       VerificationTokenRepository verificationTokenRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       RateLimitService rateLimitService,
                       AuditService auditService,
                       AttendIQProperties properties,
                       AccountMailService mail) {
        this.userRepository = userRepository;
        this.studentRepository = studentRepository;
        this.teacherRepository = teacherRepository;
        this.parentRepository = parentRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.verificationTokenRepository = verificationTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.unavailablePasswordHash = passwordEncoder.encode(CryptoUtil.randomToken(32));
        this.jwtService = jwtService;
        this.rateLimitService = rateLimitService;
        this.auditService = auditService;
        this.properties = properties;
        this.mail = mail;
    }

    public record AuthTokens(String accessToken, String refreshToken, UserProfileDto user, boolean mfaRequired) {}

    public record UserProfileDto(
            Long id,
            Long institutionId,
            String institutionName,
            String fullName,
            String email,
            Role role,
            boolean emailVerified,
            boolean mfaEnabled,
            boolean mustChangePassword,
            boolean campusSetupCompleted,
            boolean demoMode,
            Long studentId,
            Long teacherId,
            Long parentId
    ) {}

    @Transactional(noRollbackFor = BusinessException.class)
    public AuthTokens login(String email, String password, String totpCode, String userAgent, String ip) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        rateLimitService.checkLimit("login-ip:" + ip, 100, 60);
        rateLimitService.checkLimit("login:" + normalizedEmail + ":" + ip, 10, 60);

        User user = userRepository.lockByEmail(normalizedEmail).orElse(null);
        boolean passwordMatches = password.getBytes(StandardCharsets.UTF_8).length <= 72
                && passwordEncoder.matches(password, user == null ? unavailablePasswordHash : user.getPasswordHash());
        if (user == null) {
            auditService.logExplicit(null, null, normalizedEmail, "UNKNOWN", "AUTH_LOGIN_FAILED", "USER", null, "FAILURE", "Unknown email");
            throw new BusinessException("Invalid email or password.", HttpStatus.UNAUTHORIZED);
        }

        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now())) {
            if (passwordMatches) throw new BusinessException("Account temporarily locked. Try again later or contact your administrator.", HttpStatus.LOCKED);
            throw new BusinessException("Invalid email or password.", HttpStatus.UNAUTHORIZED);
        }

        if (!passwordMatches) {
            boolean protectDemo = properties.isDemoMode() && user.getEmail().endsWith("@attendiq.dev");
            if (!protectDemo) {
                int attempts = user.getLockedUntil() != null ? 1 : user.getFailedLoginAttempts() + 1;
                user.setFailedLoginAttempts(attempts);
                if (attempts >= MAX_FAILED_ATTEMPTS) {
                    user.setLockedUntil(Instant.now().plus(LOCK_MINUTES, ChronoUnit.MINUTES));
                }
                userRepository.save(user);
                auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                        "AUTH_LOGIN_FAILED", "USER", String.valueOf(user.getId()), "FAILURE", "Bad password attempt #" + attempts);
            } else {
                auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                        "AUTH_LOGIN_FAILED", "USER", String.valueOf(user.getId()), "FAILURE", "Demo bad password attempt");
            }
            throw new BusinessException("Invalid email or password.", HttpStatus.UNAUTHORIZED);
        }

        if (!user.isEnabled() || user.isArchived() || !user.isPasswordAccessReady() || !user.getInstitution().isActive()) {
            throw new BusinessException("Account is disabled. Contact your administrator.", HttpStatus.FORBIDDEN);
        }

        if (user.isMfaEnabled()) {
            if (totpCode == null || totpCode.isBlank()) {
                return new AuthTokens(null, null, toProfile(user), true);
            }
            String secret = CryptoUtil.decryptAesGcm(user.getMfaSecretEncrypted(), properties.getBiometric().getEncryptionKey());
            if (!CryptoUtil.verifyTotp(secret, totpCode.trim())) {
                auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                        "AUTH_MFA_FAILED", "USER", String.valueOf(user.getId()), "FAILURE", "Invalid TOTP code");
                throw new BusinessException("Invalid MFA verification code.", HttpStatus.UNAUTHORIZED);
            }
        }

        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);

        UserPrincipal principal = toPrincipal(user);
        String accessToken = jwtService.generateAccessToken(principal);
        String refreshToken = issueRefreshToken(user, CryptoUtil.randomToken(16), userAgent, ip);

        auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                "AUTH_LOGIN_SUCCESS", "USER", String.valueOf(user.getId()), "SUCCESS", "Logged in");

        return new AuthTokens(accessToken, refreshToken, toProfile(user), false);
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public AuthTokens refresh(String rawRefreshToken, String userAgent, String ip) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new BusinessException("Refresh token is missing.", HttpStatus.UNAUTHORIZED);
        }
        String hash = CryptoUtil.sha256Hex(rawRefreshToken);
        User user = userRepository.lockByRefreshTokenHash(hash)
                .orElseThrow(() -> new BusinessException("Invalid refresh token.", HttpStatus.UNAUTHORIZED));
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new BusinessException("Invalid refresh token.", HttpStatus.UNAUTHORIZED));

        if (existing.isRevoked()) {
            refreshTokenRepository.revokeFamily(existing.getFamilyId());
            auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                    "AUTH_REFRESH_REUSE_DETECTED", "REFRESH_TOKEN", existing.getFamilyId(), "FAILURE",
                    "Revoked token reuse detected; revoked entire token family");
            throw new BusinessException("Session invalidated due to token reuse.", HttpStatus.UNAUTHORIZED);
        }

        if (existing.getExpiresAt().isBefore(Instant.now())) {
            existing.setRevoked(true);
            refreshTokenRepository.save(existing);
            throw new BusinessException("Refresh token expired.", HttpStatus.UNAUTHORIZED);
        }

        if (!user.isEnabled() || user.isArchived() || !user.isPasswordAccessReady() || !user.getInstitution().isActive()) {
            throw new BusinessException("Account is disabled.", HttpStatus.FORBIDDEN);
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now())) {
            throw new BusinessException("Account is temporarily locked.", HttpStatus.LOCKED);
        }

        String nextRefreshToken = issueRefreshToken(user, existing.getFamilyId(), userAgent, ip);
        existing.setRevoked(true);
        existing.setReplacedByTokenHash(CryptoUtil.sha256Hex(nextRefreshToken));
        refreshTokenRepository.save(existing);

        String accessToken = jwtService.generateAccessToken(toPrincipal(user));
        return new AuthTokens(accessToken, nextRefreshToken, toProfile(user), false);
    }

    @Transactional
    public void logout(String rawRefreshToken, Long userId) {
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            String hash = CryptoUtil.sha256Hex(rawRefreshToken);
            userRepository.lockByRefreshTokenHash(hash).ifPresent(user ->
                    refreshTokenRepository.findByTokenHash(hash).ifPresent(rt -> {
                        refreshTokenRepository.revokeFamily(rt.getFamilyId());
                    }));
        }
        if (userId != null) {
            auditService.log("AUTH_LOGOUT", "USER", String.valueOf(userId), "SUCCESS", "User logged out");
        }
    }

    @Transactional
    public void logoutAll(Long userId) {
        User user = userRepository.lockById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        revokeSessions(user);
        auditService.log("AUTH_LOGOUT_ALL", "USER", String.valueOf(userId), "SUCCESS", "Revoked all active sessions");
    }

    @Transactional
    public void changePassword(Long userId, String currentPassword, String newPassword) {
        PasswordPolicy.validate(newPassword);
        User user = userRepository.lockById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        guardDemoCredentialMutation(user);
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BusinessException("Current password is incorrect.");
        }
        if (currentPassword.equals(newPassword)) {
            throw new BusinessException("Choose a different password from your current password.");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        verificationTokenRepository.invalidateUnused(userId, VerificationToken.TokenType.PASSWORD_RESET, Instant.now());
        revokeSessions(user);
        auditService.log("AUTH_PASSWORD_CHANGED", "USER", String.valueOf(userId), "SUCCESS", "Password changed and sessions revoked");
    }

    @Transactional
    public void requestPasswordReset(String email, String ip) {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        rateLimitService.checkLimit("password-reset-ip:" + ip, 20, 3600);
        rateLimitService.checkLimit("password-reset-email:" + normalizedEmail, 4, 3600);
        if (!mail.available()) return;
        userRepository.lockByEmail(normalizedEmail).filter(user -> user.isEnabled() && !user.isArchived()
                && user.isEmailVerified() && !user.isInvitationPending() && !user.isMustChangePassword()).ifPresent(user -> {
            String token = CryptoUtil.randomToken(32);
            try {
                mail.send(user.getEmail(), "Reset your AttendIQ password",
                        "You can reset your AttendIQ password within 30 minutes using this link.\n\n"
                                + mail.applicationUrl("/reset-password#token=" + token)
                                + "\n\nIf you did not request a password reset, you can disregard this email.");
            } catch (BusinessException ex) {
                auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                        "AUTH_PASSWORD_RESET_EMAIL_FAILED", "USER", String.valueOf(user.getId()), "FAILURE", "Email service unavailable");
                return;
            }
            verificationTokenRepository.invalidateUnused(user.getId(), VerificationToken.TokenType.PASSWORD_RESET, Instant.now());
            storeVerificationToken(user, VerificationToken.TokenType.PASSWORD_RESET, token, 30);
            auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                    "AUTH_PASSWORD_RESET_REQUESTED", "USER", String.valueOf(user.getId()), "SUCCESS", "Reset token issued");
        });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordPolicy.validate(newPassword);
        String hash = CryptoUtil.sha256Hex(rawToken.trim());
        User user = lockVerificationUser(hash, VerificationToken.TokenType.PASSWORD_RESET);
        VerificationToken vt = validVerificationToken(hash, VerificationToken.TokenType.PASSWORD_RESET);
        if (!user.isEnabled() || user.isArchived() || user.isInvitationPending() || !user.isEmailVerified()) {
            throw new BusinessException("Account recovery is unavailable. Contact your administrator.");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        user.setMustChangePassword(false);
        vt.setUsedAt(Instant.now());
        revokeSessions(user);
        auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                "AUTH_PASSWORD_RESET", "USER", String.valueOf(user.getId()), "SUCCESS", "Password reset completed");
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        String hash = CryptoUtil.sha256Hex(rawToken.trim());
        User user = lockVerificationUser(hash, VerificationToken.TokenType.EMAIL_VERIFY);
        VerificationToken vt = validVerificationToken(hash, VerificationToken.TokenType.EMAIL_VERIFY);
        user.setEmailVerified(true);
        userRepository.save(user);

        vt.setUsedAt(Instant.now());
        verificationTokenRepository.save(vt);
        auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                "AUTH_EMAIL_VERIFIED", "USER", String.valueOf(user.getId()), "SUCCESS", "Email verified");
    }

    @Transactional
    public String setupMfa(Long userId) {
        User user = userRepository.lockById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        guardDemoCredentialMutation(user);
        if (user.isMfaEnabled()) throw new BusinessException("Disable your current authenticator before starting another setup.");
        String base32Secret = CryptoUtil.generateBase32Secret();
        user.setMfaSecretEncrypted(CryptoUtil.encryptAesGcm(base32Secret, properties.getBiometric().getEncryptionKey()));
        user.setMfaEnabled(false);
        userRepository.save(user);
        return base32Secret;
    }

    @Transactional
    public void enableMfa(Long userId, String code) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getMfaSecretEncrypted() == null) {
            throw new BusinessException("MFA setup has not been initiated.");
        }
        String secret = CryptoUtil.decryptAesGcm(user.getMfaSecretEncrypted(), properties.getBiometric().getEncryptionKey());
        if (!CryptoUtil.verifyTotp(secret, code)) {
            throw new BusinessException("Invalid verification code.");
        }
        user.setMfaEnabled(true);
        userRepository.save(user);
        auditService.log("AUTH_MFA_ENABLED", "USER", String.valueOf(userId), "SUCCESS", "TOTP MFA enabled");
    }

    @Transactional
    public void disableMfa(Long userId, String password) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        guardDemoCredentialMutation(user);
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BusinessException("Password is incorrect.");
        }
        user.setMfaEnabled(false);
        user.setMfaSecretEncrypted(null);
        userRepository.save(user);
        auditService.log("AUTH_MFA_DISABLED", "USER", String.valueOf(userId), "SUCCESS", "TOTP MFA disabled");
    }

    @Transactional(readOnly = true)
    public UserProfileDto getProfile(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return toProfile(user);
    }

    public UserProfileDto toProfile(User user) {
        Long studentId = studentRepository.findByUserId(user.getId()).map(Student::getId).orElse(null);
        Long teacherId = teacherRepository.findByUserId(user.getId()).map(Teacher::getId).orElse(null);
        Long parentId = parentRepository.findByUserId(user.getId()).map(Parent::getId).orElse(null);
        return new UserProfileDto(
                user.getId(),
                user.getInstitution().getId(),
                user.getInstitution().getName(),
                user.getFullName(),
                user.getEmail(),
                user.getRole(),
                user.isEmailVerified(),
                user.isMfaEnabled(),
                user.isMustChangePassword(),
                user.getInstitution().getCampusSetupCompletedAt() != null,
                properties.isDemoMode(),
                studentId,
                teacherId,
                parentId
        );
    }

    private void guardDemoCredentialMutation(User user) {
        if (properties.isDemoMode() && user.getEmail().endsWith("@attendiq.dev")) {
            throw new BusinessException("Shared demonstration credentials cannot be modified in demo mode.");
        }
    }

    private String issueRefreshToken(User user, String familyId, String userAgent, String ip) {
        String raw = CryptoUtil.randomToken(32);
        RefreshToken rt = new RefreshToken();
        rt.setUser(user);
        rt.setTokenHash(CryptoUtil.sha256Hex(raw));
        rt.setFamilyId(familyId);
        rt.setExpiresAt(Instant.now().plusSeconds(properties.getJwt().getRefreshExpirationSeconds()));
        rt.setUserAgent(userAgent != null && userAgent.length() > 290 ? userAgent.substring(0, 290) : userAgent);
        rt.setIpAddress(ip);
        refreshTokenRepository.save(rt);
        return raw;
    }

    public String createVerificationToken(User user, VerificationToken.TokenType type, long ttlMinutes) {
        String raw = CryptoUtil.randomToken(32);
        storeVerificationToken(user, type, raw, ttlMinutes);
        return raw;
    }

    private void storeVerificationToken(User user, VerificationToken.TokenType type, String raw, long ttlMinutes) {
        VerificationToken vt = new VerificationToken();
        vt.setUser(user);
        vt.setTokenHash(CryptoUtil.sha256Hex(raw));
        vt.setTokenType(type);
        vt.setExpiresAt(Instant.now().plus(ttlMinutes, ChronoUnit.MINUTES));
        verificationTokenRepository.save(vt);
    }

    public User lockVerificationUser(String hash, VerificationToken.TokenType type) {
        return userRepository.lockByVerificationToken(hash, type)
                .orElseThrow(() -> new BusinessException("Invalid or expired verification link."));
    }

    public VerificationToken validVerificationToken(String hash, VerificationToken.TokenType type) {
        VerificationToken token = verificationTokenRepository.findByTokenHashAndTokenType(hash, type)
                .orElseThrow(() -> new BusinessException("Invalid or expired verification link."));
        if (token.getUsedAt() != null || !token.getExpiresAt().isAfter(Instant.now())) {
            throw new BusinessException("This link is expired or has already been used.");
        }
        return token;
    }

    public void revokeSessions(User user) {
        user.invalidateSessions();
        refreshTokenRepository.revokeAllByUserId(user.getId());
    }

    private static UserPrincipal toPrincipal(User user) {
        return UserPrincipal.from(user);
    }
}
