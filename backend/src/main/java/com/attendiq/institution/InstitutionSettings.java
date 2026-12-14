package com.attendiq.institution;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "institution_settings")
public class InstitutionSettings {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "institution_id", nullable = false, unique = true)
    private Institution institution;

    @Column(name = "required_attendance_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal requiredAttendancePercentage = new BigDecimal("75.00");

    @Column(name = "late_counts_as_present", nullable = false)
    private boolean lateCountsAsPresent = true;

    @Column(name = "late_weight", nullable = false, precision = 4, scale = 2)
    private BigDecimal lateWeight = new BigDecimal("1.00");

    @Column(name = "excused_counts_as_present", nullable = false)
    private boolean excusedCountsAsPresent = true;

    @Column(name = "late_window_minutes", nullable = false)
    private int lateWindowMinutes = 15;

    @Column(name = "early_opening_minutes", nullable = false)
    private int earlyOpeningMinutes = 15;

    @Column(name = "auto_close_sessions", nullable = false)
    private boolean autoCloseSessions;

    @Column(name = "finalize_unmarked_as_absent", nullable = false)
    private boolean finalizeUnmarkedAsAbsent;

    @Column(name = "qr_rotation_seconds", nullable = false)
    private int qrRotationSeconds = 30;

    @Column(name = "max_biometric_attempts_per_session", nullable = false)
    private int maxBiometricAttemptsPerSession = 3;

    @Column(name = "biometric_retention_days", nullable = false)
    private int biometricRetentionDays = 365;

    @Column(name = "document_retention_days", nullable = false)
    private int documentRetentionDays = 365;

    @Column(name = "require_admin_mfa", nullable = false)
    private boolean requireAdminMfa = false;

    @Column(name = "teacher_student_onboarding_enabled", nullable = false)
    private boolean teacherStudentOnboardingEnabled;

    @Column(name = "automatic_biometric_checkin_enabled", nullable = false)
    private boolean automaticBiometricCheckInEnabled = false;

    @Column(name = "allow_parent_excuse_view", nullable = false)
    private boolean allowParentExcuseView = false;

    @Column(name = "smtp_from_email", length = 200)
    private String smtpFromEmail;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public Institution getInstitution() { return institution; }
    public void setInstitution(Institution institution) { this.institution = institution; }
    public BigDecimal getRequiredAttendancePercentage() { return requiredAttendancePercentage; }
    public void setRequiredAttendancePercentage(BigDecimal requiredAttendancePercentage) { this.requiredAttendancePercentage = requiredAttendancePercentage; }
    public boolean isLateCountsAsPresent() { return lateCountsAsPresent; }
    public void setLateCountsAsPresent(boolean lateCountsAsPresent) { this.lateCountsAsPresent = lateCountsAsPresent; }
    public BigDecimal getLateWeight() { return lateWeight; }
    public void setLateWeight(BigDecimal lateWeight) { this.lateWeight = lateWeight; }
    public boolean isExcusedCountsAsPresent() { return excusedCountsAsPresent; }
    public void setExcusedCountsAsPresent(boolean excusedCountsAsPresent) { this.excusedCountsAsPresent = excusedCountsAsPresent; }
    public int getLateWindowMinutes() { return lateWindowMinutes; }
    public void setLateWindowMinutes(int lateWindowMinutes) { this.lateWindowMinutes = lateWindowMinutes; }
    public int getEarlyOpeningMinutes() { return earlyOpeningMinutes; }
    public void setEarlyOpeningMinutes(int earlyOpeningMinutes) { this.earlyOpeningMinutes = earlyOpeningMinutes; }
    public boolean isAutoCloseSessions() { return autoCloseSessions; }
    public void setAutoCloseSessions(boolean autoCloseSessions) { this.autoCloseSessions = autoCloseSessions; }
    public boolean isFinalizeUnmarkedAsAbsent() { return finalizeUnmarkedAsAbsent; }
    public void setFinalizeUnmarkedAsAbsent(boolean value) { this.finalizeUnmarkedAsAbsent = value; }
    public int getQrRotationSeconds() { return qrRotationSeconds; }
    public void setQrRotationSeconds(int qrRotationSeconds) { this.qrRotationSeconds = qrRotationSeconds; }
    public int getMaxBiometricAttemptsPerSession() { return maxBiometricAttemptsPerSession; }
    public void setMaxBiometricAttemptsPerSession(int maxBiometricAttemptsPerSession) { this.maxBiometricAttemptsPerSession = maxBiometricAttemptsPerSession; }
    public int getBiometricRetentionDays() { return biometricRetentionDays; }
    public void setBiometricRetentionDays(int biometricRetentionDays) { this.biometricRetentionDays = biometricRetentionDays; }
    public int getDocumentRetentionDays() { return documentRetentionDays; }
    public void setDocumentRetentionDays(int documentRetentionDays) { this.documentRetentionDays = documentRetentionDays; }
    public boolean isRequireAdminMfa() { return requireAdminMfa; }
    public void setRequireAdminMfa(boolean requireAdminMfa) { this.requireAdminMfa = requireAdminMfa; }
    public boolean isTeacherStudentOnboardingEnabled() { return teacherStudentOnboardingEnabled; }
    public void setTeacherStudentOnboardingEnabled(boolean enabled) { this.teacherStudentOnboardingEnabled = enabled; }
    public boolean isAutomaticBiometricCheckInEnabled() { return automaticBiometricCheckInEnabled; }
    public void setAutomaticBiometricCheckInEnabled(boolean enabled) { this.automaticBiometricCheckInEnabled = enabled; }
    public boolean isAllowParentExcuseView() { return allowParentExcuseView; }
    public void setAllowParentExcuseView(boolean allowParentExcuseView) { this.allowParentExcuseView = allowParentExcuseView; }
    public String getSmtpFromEmail() { return smtpFromEmail; }
    public void setSmtpFromEmail(String smtpFromEmail) { this.smtpFromEmail = smtpFromEmail; }
    public Instant getUpdatedAt() { return updatedAt; }
}
