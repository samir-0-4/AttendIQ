package com.attendiq.auth;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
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
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

@Service
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int LOCK_MINUTES = 15;

    private final UserRepository userRepository;
    private final InstitutionRepository institutionRepository;
    private final InstitutionSettingsRepository settingsRepository;
    private final StudentRepository studentRepository;
    private final TeacherRepository teacherRepository;
    private final ParentRepository parentRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final VerificationTokenRepository verificationTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RateLimitService rateLimitService;
    private final AuditService auditService;
    private final AttendIQProperties properties;
    private final Optional<JavaMailSender> mailSender;

    public AuthService(UserRepository userRepository,
                       InstitutionRepository institutionRepository,
                       InstitutionSettingsRepository settingsRepository,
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
                       Optional<JavaMailSender> mailSender) {
        this.userRepository = userRepository;
        this.institutionRepository = institutionRepository;
        this.settingsRepository = settingsRepository;
        this.studentRepository = studentRepository;
        this.teacherRepository = teacherRepository;
        this.parentRepository = parentRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.verificationTokenRepository = verificationTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.rateLimitService = rateLimitService;
        this.auditService = auditService;
        this.properties = properties;
        this.mailSender = mailSender;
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
            Long studentId,
            Long teacherId,
            Long parentId
    ) {}

    @Transactional
    public AuthTokens login(String email, String password, String totpCode, String userAgent, String ip) {
        String normalizedEmail = email.trim().toLowerCase();
        rateLimitService.checkLimit("login:" + normalizedEmail + ":" + ip, 10, 60);

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        if (user == null) {
            auditService.logExplicit(null, null, normalizedEmail, "UNKNOWN", "AUTH_LOGIN_FAILED", "USER", null, "FAILURE", "Unknown email");
            throw new BusinessException("Invalid email or password.", HttpStatus.UNAUTHORIZED);
        }

        if (!user.isEnabled()) {
            throw new BusinessException("Account is disabled. Contact your administrator.", HttpStatus.FORBIDDEN);
        }

        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now())) {
            throw new BusinessException("Account temporarily locked due to repeated failed attempts. Try again later.", HttpStatus.LOCKED);
        }

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            int attempts = user.getFailedLoginAttempts() + 1;
            user.setFailedLoginAttempts(attempts);
            if (attempts >= MAX_FAILED_ATTEMPTS) {
                user.setLockedUntil(Instant.now().plus(LOCK_MINUTES, ChronoUnit.MINUTES));
            }
            userRepository.save(user);
            auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                    "AUTH_LOGIN_FAILED", "USER", String.valueOf(user.getId()), "FAILURE", "Bad password attempt #" + attempts);
            throw new BusinessException("Invalid email or password.", HttpStatus.UNAUTHORIZED);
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

    @Transactional
    public UserProfileDto register(String fullName, String email, String password, Role role,
                                   String institutionCode, String institutionName, String rollOrEmployeeCode) {
        String normalizedEmail = email.trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists.");
        }

        Institution institution;
        if (role == Role.ADMIN) {
            if (institutionName == null || institutionName.isBlank()) {
                throw new BusinessException("Institution name is required when registering an institution admin.");
            }
            String code = (institutionCode != null && !institutionCode.isBlank())
                    ? institutionCode.trim().toUpperCase()
                    : generateInstitutionCode(institutionName);
            if (institutionRepository.existsByCodeIgnoreCase(code)) {
                throw new ConflictException("Institution code already exists: " + code);
            }
            institution = new Institution();
            institution.setCode(code);
            institution.setName(institutionName.trim());
            institution = institutionRepository.save(institution);

            InstitutionSettings settings = new InstitutionSettings();
            settings.setInstitution(institution);
            settingsRepository.save(settings);
        } else {
            if (institutionCode == null || institutionCode.isBlank()) {
                throw new BusinessException("Institution code is required.");
            }
            institution = institutionRepository.findByCodeIgnoreCase(institutionCode.trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Institution not found for code: " + institutionCode));
        }

        User user = new User();
        user.setInstitution(institution);
        user.setFullName(fullName.trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role);
        user.setEmailVerified(false);
        user.setEnabled(true);
        user = userRepository.save(user);

        if (role == Role.STUDENT) {
            Student student = new Student();
            student.setInstitution(institution);
            student.setUser(user);
            student.setRollNumber(rollOrEmployeeCode != null && !rollOrEmployeeCode.isBlank()
                    ? rollOrEmployeeCode.trim()
                    : "STU-" + user.getId());
            studentRepository.save(student);
        } else if (role == Role.TEACHER) {
            Teacher teacher = new Teacher();
            teacher.setInstitution(institution);
            teacher.setUser(user);
            teacher.setEmployeeCode(rollOrEmployeeCode != null && !rollOrEmployeeCode.isBlank()
                    ? rollOrEmployeeCode.trim()
                    : "FAC-" + user.getId());
            teacherRepository.save(teacher);
        } else if (role == Role.PARENT) {
            Parent parent = new Parent();
            parent.setInstitution(institution);
            parent.setUser(user);
            parentRepository.save(parent);
        }

        String rawVerifyToken = createVerificationToken(user, VerificationToken.TokenType.EMAIL_VERIFY, 24 * 60);
        sendEmailIfEnabled(user.getEmail(), "Verify your AttendIQ account",
                "Welcome to AttendIQ.\n\nVerify your email using token: " + rawVerifyToken +
                        "\nOr visit: " + properties.getFrontendUrl() + "/verify-email?token=" + rawVerifyToken);

        auditService.logExplicit(institution.getId(), user.getId(), user.getEmail(), role.name(),
                "AUTH_REGISTER", "USER", String.valueOf(user.getId()), "SUCCESS", "Registered new user");

        return toProfile(user);
    }

    @Transactional
    public AuthTokens refresh(String rawRefreshToken, String userAgent, String ip) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new BusinessException("Refresh token is missing.", HttpStatus.UNAUTHORIZED);
        }
        String hash = CryptoUtil.sha256Hex(rawRefreshToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new BusinessException("Invalid refresh token.", HttpStatus.UNAUTHORIZED));

        if (existing.isRevoked()) {
            refreshTokenRepository.revokeFamily(existing.getFamilyId());
            User user = existing.getUser();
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

        User user = existing.getUser();
        if (!user.isEnabled()) {
            throw new BusinessException("Account is disabled.", HttpStatus.FORBIDDEN);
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
            refreshTokenRepository.findByTokenHash(CryptoUtil.sha256Hex(rawRefreshToken)).ifPresent(rt -> {
                rt.setRevoked(true);
                refreshTokenRepository.save(rt);
            });
        }
        if (userId != null) {
            auditService.log("AUTH_LOGOUT", "USER", String.valueOf(userId), "SUCCESS", "User logged out");
        }
    }

    @Transactional
    public void logoutAll(Long userId) {
        refreshTokenRepository.revokeAllByUserId(userId);
        auditService.log("AUTH_LOGOUT_ALL", "USER", String.valueOf(userId), "SUCCESS", "Revoked all active sessions");
    }

    @Transactional
    public void changePassword(Long userId, String currentPassword, String newPassword) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BusinessException("Current password is incorrect.");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        refreshTokenRepository.revokeAllByUserId(userId);
        auditService.log("AUTH_PASSWORD_CHANGED", "USER", String.valueOf(userId), "SUCCESS", "Password changed and sessions revoked");
    }

    @Transactional
    public void requestPasswordReset(String email) {
        userRepository.findByEmailIgnoreCase(email.trim()).ifPresent(user -> {
            String token = createVerificationToken(user, VerificationToken.TokenType.PASSWORD_RESET, 30);
            sendEmailIfEnabled(user.getEmail(), "AttendIQ Password Reset",
                    "Reset your password using token: " + token +
                            "\nOr visit: " + properties.getFrontendUrl() + "/reset-password?token=" + token);
            auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                    "AUTH_PASSWORD_RESET_REQUESTED", "USER", String.valueOf(user.getId()), "SUCCESS", "Reset token issued");
        });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        String hash = CryptoUtil.sha256Hex(rawToken.trim());
        VerificationToken vt = verificationTokenRepository
                .findByTokenHashAndTokenType(hash, VerificationToken.TokenType.PASSWORD_RESET)
                .orElseThrow(() -> new BusinessException("Invalid or expired password reset token."));

        if (vt.getUsedAt() != null || vt.getExpiresAt().isBefore(Instant.now())) {
            throw new BusinessException("Password reset token has expired or already been used.");
        }

        User user = vt.getUser();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);

        vt.setUsedAt(Instant.now());
        verificationTokenRepository.save(vt);
        refreshTokenRepository.revokeAllByUserId(user.getId());
        auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                "AUTH_PASSWORD_RESET", "USER", String.valueOf(user.getId()), "SUCCESS", "Password reset completed");
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        String hash = CryptoUtil.sha256Hex(rawToken.trim());
        VerificationToken vt = verificationTokenRepository
                .findByTokenHashAndTokenType(hash, VerificationToken.TokenType.EMAIL_VERIFY)
                .orElseThrow(() -> new BusinessException("Invalid verification token."));

        if (vt.getUsedAt() != null || vt.getExpiresAt().isBefore(Instant.now())) {
            throw new BusinessException("Verification token has expired or already been used.");
        }

        User user = vt.getUser();
        user.setEmailVerified(true);
        userRepository.save(user);

        vt.setUsedAt(Instant.now());
        verificationTokenRepository.save(vt);
        auditService.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                "AUTH_EMAIL_VERIFIED", "USER", String.valueOf(user.getId()), "SUCCESS", "Email verified");
    }

    @Transactional
    public String setupMfa(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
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
                studentId,
                teacherId,
                parentId
        );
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

    private String createVerificationToken(User user, VerificationToken.TokenType type, long ttlMinutes) {
        String raw = CryptoUtil.randomToken(24);
        VerificationToken vt = new VerificationToken();
        vt.setUser(user);
        vt.setTokenHash(CryptoUtil.sha256Hex(raw));
        vt.setTokenType(type);
        vt.setExpiresAt(Instant.now().plus(ttlMinutes, ChronoUnit.MINUTES));
        verificationTokenRepository.save(vt);
        return raw;
    }

    private void sendEmailIfEnabled(String to, String subject, String body) {
        if (!properties.getMail().isEnabled() || mailSender.isEmpty()) {
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(properties.getMail().getFrom());
            msg.setTo(to);
            msg.setSubject(subject);
            msg.setText(body);
            mailSender.get().send(msg);
        } catch (Exception ignored) {
        }
    }

    private static String generateInstitutionCode(String name) {
        String base = name.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        if (base.length() > 6) base = base.substring(0, 6);
        if (base.isEmpty()) base = "INST";
        return base + "-" + (1000 + (int) (Math.random() * 9000));
    }

    private static UserPrincipal toPrincipal(User user) {
        return new UserPrincipal(
                user.getId(),
                user.getInstitution().getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPasswordHash(),
                user.getRole(),
                user.isEnabled(),
                user.getLockedUntil()
        );
    }
}
