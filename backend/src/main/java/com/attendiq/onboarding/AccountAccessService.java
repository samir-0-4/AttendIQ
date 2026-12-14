package com.attendiq.onboarding;

import com.attendiq.audit.AuditService;
import com.attendiq.auth.AccountMailService;
import com.attendiq.auth.AuthService;
import com.attendiq.auth.PasswordPolicy;
import com.attendiq.common.BusinessException;
import com.attendiq.common.CryptoUtil;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.user.User;
import com.attendiq.user.VerificationToken;
import com.attendiq.user.VerificationTokenRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AccountAccessService {
    public enum ActivationMethod { EMAIL_INVITATION, TEMPORARY_PASSWORD }

    public record CredentialSummary(String institution, String role, String loginEmail,
                                    String temporaryPassword, String loginUrl) {}

    private final AuthService auth;
    private final AccountMailService mail;
    private final VerificationTokenRepository tokens;
    private final PasswordEncoder passwords;
    private final AttendIQProperties properties;
    private final AuditService audit;

    public AccountAccessService(AuthService auth, AccountMailService mail, VerificationTokenRepository tokens,
                                PasswordEncoder passwords, AttendIQProperties properties, AuditService audit) {
        this.auth = auth;
        this.mail = mail;
        this.tokens = tokens;
        this.passwords = passwords;
        this.properties = properties;
        this.audit = audit;
    }

    public boolean mailConfigured() { return mail.available(); }

    public String unusablePassword() { return passwords.encode(CryptoUtil.randomToken(32)); }

    @Transactional
    public CredentialSummary issue(User user, ActivationMethod method) {
        if (user.isArchived()) throw new BusinessException("Restore the archived account before issuing access.");
        invalidateLinks(user);
        auth.revokeSessions(user);
        user.setLockedUntil(null);
        user.setFailedLoginAttempts(0);
        if (method == ActivationMethod.TEMPORARY_PASSWORD) {
            String temporaryPassword = "T9!" + CryptoUtil.randomToken(24);
            user.setPasswordHash(passwords.encode(temporaryPassword));
            user.setMustChangePassword(true);
            user.setInvitationPending(false);
            user.setPasswordAccessReady(true);
            user.setEnabled(true);
            audit.log("ACCOUNT_TEMPORARY_PASSWORD_ISSUED", "USER", user.getId().toString(), "SUCCESS", null);
            return new CredentialSummary(user.getInstitution().getName(), user.getRole().name(), user.getEmail(),
                    temporaryPassword, mail.applicationUrl("/login"));
        }

        user.setPasswordHash(unusablePassword());
        user.setMustChangePassword(false);
        user.setInvitationPending(true);
        user.setPasswordAccessReady(false);
        user.setEnabled(false);
        int ttl = properties.getMail().getInvitationTtlMinutes();
        String rawToken = auth.createVerificationToken(user, VerificationToken.TokenType.ACCOUNT_ACTIVATION, ttl);
        String institution = user.getInstitution().getName();
        mail.send(user.getEmail(), "Activate your AttendIQ account",
                "Hello " + user.getFullName() + ",\n\n" + institution + " has invited you to AttendIQ as "
                        + user.getRole().name().toLowerCase(java.util.Locale.ROOT) + ". Choose your password within "
                        + ttl + " minutes using this link.\n\n" + mail.applicationUrl("/activate-account#token=" + rawToken)
                        + "\n\nIf you were not expecting this invitation, contact your institution.");
        audit.log("ACCOUNT_INVITATION_SUBMITTED", "USER", user.getId().toString(), "SUCCESS", "SMTP accepted invitation");
        return null;
    }

    @Transactional
    public void activate(String rawToken, String password) {
        PasswordPolicy.validate(password);
        String hash = CryptoUtil.sha256Hex(rawToken.trim());
        User user = auth.lockVerificationUser(hash, VerificationToken.TokenType.ACCOUNT_ACTIVATION);
        VerificationToken token = auth.validVerificationToken(hash, VerificationToken.TokenType.ACCOUNT_ACTIVATION);
        if (!user.isInvitationPending() || user.isArchived() || !user.getInstitution().isActive()) {
            throw new BusinessException("This invitation is no longer active.");
        }
        user.setPasswordHash(passwords.encode(password));
        user.setEmailVerified(true);
        user.setEnabled(true);
        user.setInvitationPending(false);
        user.setPasswordAccessReady(true);
        token.setUsedAt(Instant.now());
        audit.logExplicit(user.getInstitution().getId(), user.getId(), user.getEmail(), user.getRole().name(),
                "ACCOUNT_ACTIVATED", "USER", user.getId().toString(), "SUCCESS", "Invitation consumed");
    }

    @Transactional
    public void disable(User user) {
        auth.revokeSessions(user);
        invalidateLinks(user);
        user.setInvitationPending(false);
        user.setEnabled(false);
    }

    private void invalidateLinks(User user) {
        Instant now = Instant.now();
        tokens.invalidateUnused(user.getId(), VerificationToken.TokenType.ACCOUNT_ACTIVATION, now);
        tokens.invalidateUnused(user.getId(), VerificationToken.TokenType.PASSWORD_RESET, now);
    }
}
