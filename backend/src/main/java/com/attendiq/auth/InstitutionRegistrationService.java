package com.attendiq.auth;

import com.attendiq.audit.AuditService;
import com.attendiq.common.BusinessException;
import com.attendiq.common.ConflictException;
import com.attendiq.common.CryptoUtil;
import com.attendiq.common.RateLimitService;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.security.Role;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

@Service
public class InstitutionRegistrationService {
    private final InstitutionRegistrationRepository requests;
    private final InstitutionRepository institutions;
    private final InstitutionSettingsRepository settings;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final AccountMailService mail;
    private final AuditService audit;
    private final RateLimitService rateLimit;

    public InstitutionRegistrationService(InstitutionRegistrationRepository requests, InstitutionRepository institutions,
                                          InstitutionSettingsRepository settings, UserRepository users,
                                          PasswordEncoder passwords, AccountMailService mail, AuditService audit,
                                          RateLimitService rateLimit) {
        this.requests = requests;
        this.institutions = institutions;
        this.settings = settings;
        this.users = users;
        this.passwords = passwords;
        this.mail = mail;
        this.audit = audit;
        this.rateLimit = rateLimit;
    }

    public boolean available() {
        return mail.available();
    }

    @Transactional
    public void begin(AuthController.RegisterRequest registration, String remoteAddress) {
        if (!available()) {
            throw new BusinessException("Institution registration requires email verification. Email delivery is currently unavailable.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (registration.role() != null && registration.role() != Role.ADMIN) {
            throw new BusinessException("Public registration is only available for a new institution.");
        }
        if (!registration.acceptedTerms()) {
            throw new BusinessException("Accept the privacy policy and terms to continue.");
        }
        PasswordPolicy.validate(registration.password());
        if (!registration.password().equals(registration.confirmPassword())) {
            throw new BusinessException("Passwords must match.");
        }
        String timezone = registration.timezone().trim();
        if (!ZoneId.getAvailableZoneIds().contains(timezone)) {
            throw new BusinessException("Select a valid institution timezone.");
        }
        String email = registration.email().trim().toLowerCase(Locale.ROOT);
        String code = normalizeCode(registration.institutionCode(), registration.institutionName());
        rateLimit.checkLimit("institution-register-ip:" + remoteAddress, 20, 3600);
        rateLimit.checkLimit("institution-register-email:" + email, 4, 3600);
        if (institutions.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("This institution code is already in use.");
        }
        if (users.existsByEmailIgnoreCase(email)) {
            mail.send(email, "AttendIQ institution registration request",
                    "Your email already has an AttendIQ account. Sign in to your existing account.\n\n"
                            + mail.applicationUrl("/login")
                            + "\n\nIf you did not request registration, you can disregard this email.");
            return;
        }

        Instant now = Instant.now();
        InstitutionRegistration pending = requests.findByEmail(email).orElseGet(InstitutionRegistration::new);
        String rawToken = CryptoUtil.randomToken(32);
        pending.fullName = registration.fullName().trim();
        pending.email = email;
        pending.passwordHash = passwords.encode(registration.password());
        pending.institutionName = registration.institutionName().trim();
        pending.institutionCode = code;
        pending.institutionType = registration.institutionType();
        pending.timezone = timezone;
        pending.tokenHash = CryptoUtil.sha256Hex(rawToken);
        pending.expiresAt = now.plus(1, ChronoUnit.DAYS);
        pending.termsAcceptedAt = now;
        requests.saveAndFlush(pending);

        mail.send(email, "Verify your AttendIQ institution registration",
                "Confirm the new AttendIQ institution " + pending.institutionName + " within 24 hours.\n\n"
                        + mail.applicationUrl("/verify-email#token=" + rawToken)
                        + "\n\nIf you did not request this registration, you can disregard this email.");
    }

    @Scheduled(cron = "0 15 2 * * *", zone = "UTC")
    @Transactional
    public void removeExpiredRequests() {
        requests.deleteByExpiresAtBefore(Instant.now());
    }

    @Transactional
    public boolean verify(String rawToken, String password) {
        var matching = requests.findByTokenHash(CryptoUtil.sha256Hex(rawToken.trim()));
        if (matching.isEmpty()) return false;
        InstitutionRegistration pending = matching.get();
        if (!pending.expiresAt.isAfter(Instant.now())) {
            throw new BusinessException("The registration link has expired. Start registration again to get a new link.");
        }
        PasswordPolicy.validate(password);
        if (!passwords.matches(password, pending.passwordHash)) {
            throw new BusinessException("Enter the password you chose when registering the institution.");
        }
        assertAvailable(pending.email, pending.institutionCode);

        Institution institution = new Institution();
        institution.setName(pending.institutionName);
        institution.setCode(pending.institutionCode);
        institution.setInstitutionType(pending.institutionType);
        institution.setTimezone(pending.timezone);
        institutions.save(institution);

        InstitutionSettings defaults = new InstitutionSettings();
        defaults.setInstitution(institution);
        settings.save(defaults);

        User administrator = new User();
        administrator.setInstitution(institution);
        administrator.setFullName(pending.fullName);
        administrator.setEmail(pending.email);
        administrator.setPasswordHash(pending.passwordHash);
        administrator.setRole(Role.ADMIN);
        administrator.setEmailVerified(true);
        users.save(administrator);
        requests.delete(pending);

        audit.logExplicit(institution.getId(), administrator.getId(), administrator.getEmail(), Role.ADMIN.name(),
                "AUTH_INSTITUTION_REGISTERED", "INSTITUTION", institution.getId().toString(), "SUCCESS",
                "Verified administrator email. Terms accepted at " + pending.termsAcceptedAt);
        return true;
    }

    private void assertAvailable(String email, String code) {
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("An account with this email already exists.");
        }
        if (institutions.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("This institution code is already in use.");
        }
    }

    private static String normalizeCode(String value, String institutionName) {
        if (value != null && !value.isBlank()) {
            String code = value.trim().toUpperCase(Locale.ROOT);
            if (!code.matches("[A-Z0-9][A-Z0-9-]{2,63}")) {
                throw new BusinessException("Institution codes must contain 3–64 letters, digits, or hyphens and start with a letter or digit.");
            }
            return code;
        }
        String prefix = institutionName.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        prefix = prefix.isEmpty() ? "INST" : prefix.substring(0, Math.min(8, prefix.length()));
        return prefix + "-" + CryptoUtil.sha256Hex(CryptoUtil.randomToken(12)).substring(0, 10).toUpperCase(Locale.ROOT);
    }
}
