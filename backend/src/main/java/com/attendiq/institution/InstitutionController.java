package com.attendiq.institution;

import com.attendiq.audit.AuditService;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.BusinessException;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.ZoneId;

@RestController
@RequestMapping("/api/v1")
public class InstitutionController {

    private final InstitutionRepository institutionRepository;
    private final InstitutionSettingsRepository settingsRepository;
    private final AuditService auditService;

    public InstitutionController(InstitutionRepository institutionRepository,
                                 InstitutionSettingsRepository settingsRepository,
                                 AuditService auditService) {
        this.institutionRepository = institutionRepository;
        this.settingsRepository = settingsRepository;
        this.auditService = auditService;
    }

    public record InstitutionDto(Long id, String code, String name, String timezone, String domain, boolean active) {}
    public record UpdateInstitutionRequest(@NotBlank @Size(max = 200) String name,
                                           @NotBlank @Size(max = 64) String timezone,
                                           @Size(max = 150) String domain) {}

    public record SettingsDto(
            BigDecimal requiredAttendancePercentage,
            boolean lateCountsAsPresent,
            BigDecimal lateWeight,
            boolean excusedCountsAsPresent,
            int lateWindowMinutes,
            int earlyOpeningMinutes,
            boolean autoCloseSessions,
            boolean finalizeUnmarkedAsAbsent,
            boolean teacherStudentOnboardingEnabled,
            boolean automaticBiometricCheckInEnabled,
            int qrRotationSeconds,
            int maxBiometricAttemptsPerSession,
            int biometricRetentionDays,
            int documentRetentionDays,
            boolean requireAdminMfa,
            boolean allowParentExcuseView,
            String smtpFromEmail
    ) {}

    public record UpdateSettingsRequest(
            @NotNull @DecimalMin("10.0") @DecimalMax("100.0") BigDecimal requiredAttendancePercentage,
            boolean lateCountsAsPresent,
            @NotNull @DecimalMin("0.0") @DecimalMax("1.0") BigDecimal lateWeight,
            boolean excusedCountsAsPresent,
            @Min(0) @Max(120) int lateWindowMinutes,
            @Min(0) @Max(120) Integer earlyOpeningMinutes,
            Boolean autoCloseSessions,
            Boolean finalizeUnmarkedAsAbsent,
            Boolean teacherStudentOnboardingEnabled,
            Boolean automaticBiometricCheckInEnabled,
            @Min(10) @Max(300) int qrRotationSeconds,
            @Min(1) @Max(10) int maxBiometricAttemptsPerSession,
            @Min(7) @Max(3650) int biometricRetentionDays,
            @Min(7) @Max(3650) int documentRetentionDays,
            boolean requireAdminMfa,
            boolean allowParentExcuseView,
            @Size(max = 200) String smtpFromEmail
    ) {}

    @GetMapping("/institutions/current")
    public ApiResponse<InstitutionDto> getCurrentInstitution() {
        Institution inst = institutionRepository.findById(SecurityUtils.currentInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
        return ApiResponse.ok(new InstitutionDto(inst.getId(), inst.getCode(), inst.getName(),
                inst.getTimezone(), inst.getDomain(), inst.isActive()));
    }

    @PutMapping("/institutions/current")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<InstitutionDto> updateCurrentInstitution(@Valid @RequestBody UpdateInstitutionRequest req) {
        Institution inst = institutionRepository.findById(SecurityUtils.currentInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
        inst.setName(req.name().trim());
        try {
            inst.setTimezone(ZoneId.of(req.timezone().strip()).getId());
        } catch (DateTimeException error) {
            throw new BusinessException("Select a valid institution timezone.");
        }
        inst.setDomain(req.domain() != null ? req.domain().trim() : null);
        institutionRepository.save(inst);
        auditService.log("INSTITUTION_UPDATED", "INSTITUTION", String.valueOf(inst.getId()), "SUCCESS", inst.getName());
        return ApiResponse.ok("Institution updated", new InstitutionDto(inst.getId(), inst.getCode(), inst.getName(),
                inst.getTimezone(), inst.getDomain(), inst.isActive()));
    }

    @GetMapping("/settings")
    public ApiResponse<SettingsDto> getSettings() {
        InstitutionSettings s = settingsRepository.findByInstitutionId(SecurityUtils.currentInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Institution settings not found"));
        return ApiResponse.ok(toDto(s));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<SettingsDto> updateSettings(@Valid @RequestBody UpdateSettingsRequest req) {
        InstitutionSettings s = settingsRepository.findByInstitutionId(SecurityUtils.currentInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Institution settings not found"));
        s.setRequiredAttendancePercentage(req.requiredAttendancePercentage());
        s.setLateCountsAsPresent(req.lateCountsAsPresent());
        s.setLateWeight(req.lateWeight());
        s.setExcusedCountsAsPresent(req.excusedCountsAsPresent());
        s.setLateWindowMinutes(req.lateWindowMinutes());
        if (req.earlyOpeningMinutes() != null) s.setEarlyOpeningMinutes(req.earlyOpeningMinutes());
        if (req.autoCloseSessions() != null) s.setAutoCloseSessions(req.autoCloseSessions());
        if (req.finalizeUnmarkedAsAbsent() != null) s.setFinalizeUnmarkedAsAbsent(req.finalizeUnmarkedAsAbsent());
        if (req.teacherStudentOnboardingEnabled() != null) {
            s.setTeacherStudentOnboardingEnabled(req.teacherStudentOnboardingEnabled());
        }
        if (req.automaticBiometricCheckInEnabled() != null) {
            s.setAutomaticBiometricCheckInEnabled(req.automaticBiometricCheckInEnabled());
        }
        s.setQrRotationSeconds(req.qrRotationSeconds());
        s.setMaxBiometricAttemptsPerSession(req.maxBiometricAttemptsPerSession());
        s.setBiometricRetentionDays(req.biometricRetentionDays());
        s.setDocumentRetentionDays(req.documentRetentionDays());
        s.setRequireAdminMfa(req.requireAdminMfa());
        s.setAllowParentExcuseView(req.allowParentExcuseView());
        s.setSmtpFromEmail(req.smtpFromEmail());
        settingsRepository.save(s);
        auditService.log("SETTINGS_UPDATED", "INSTITUTION_SETTINGS", String.valueOf(s.getId()), "SUCCESS",
                "Updated attendance and privacy policy settings");
        return ApiResponse.ok("Settings updated", toDto(s));
    }

    private static SettingsDto toDto(InstitutionSettings s) {
        return new SettingsDto(
                s.getRequiredAttendancePercentage(),
                s.isLateCountsAsPresent(),
                s.getLateWeight(),
                s.isExcusedCountsAsPresent(),
                s.getLateWindowMinutes(),
                s.getEarlyOpeningMinutes(),
                s.isAutoCloseSessions(),
                s.isFinalizeUnmarkedAsAbsent(),
                s.isTeacherStudentOnboardingEnabled(),
                s.isAutomaticBiometricCheckInEnabled(),
                s.getQrRotationSeconds(),
                s.getMaxBiometricAttemptsPerSession(),
                s.getBiometricRetentionDays(),
                s.getDocumentRetentionDays(),
                s.isRequireAdminMfa(),
                s.isAllowParentExcuseView(),
                s.getSmtpFromEmail()
        );
    }
}
