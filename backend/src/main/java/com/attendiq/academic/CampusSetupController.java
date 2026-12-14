package com.attendiq.academic;

import com.attendiq.audit.AuditService;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.BusinessException;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;

@RestController
@RequestMapping("/api/v1/campus-setup")
@PreAuthorize("hasRole('ADMIN')")
public class CampusSetupController {

    private final InstitutionRepository institutions;
    private final CampusSetupService setup;
    private final AuditService audit;

    public CampusSetupController(InstitutionRepository institutions, CampusSetupService setup, AuditService audit) {
        this.institutions = institutions;
        this.setup = setup;
        this.audit = audit;
    }

    public record StepRequest(@Min(1) @Max(9) int step) {}
    public record ProfileDto(String name, String code, Institution.Type institutionType, String address, String contactEmail,
                             String contactPhone, String timezone, String logoUrl) {}
    public record ProfileRequest(@NotBlank @Size(max = 200) String name, @NotNull Institution.Type institutionType,
                                 @Size(max = 300) String address, @Email @Size(max = 200) String contactEmail,
                                 @Size(max = 32) String contactPhone, @NotBlank @Size(max = 64) String timezone,
                                 @Size(max = 500) String logoUrl) {}

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<CampusSetupService.SetupStatus> get() {
        return ApiResponse.ok(setup.status(currentInstitution(false)));
    }

    @PutMapping("/step")
    @Transactional
    public ApiResponse<CampusSetupService.SetupStatus> saveStep(@Valid @RequestBody StepRequest request) {
        Institution institution = currentInstitution(true);
        if (institution.getCampusSetupCompletedAt() == null) {
            institution.setCampusSetupStep(request.step());
        }
        return ApiResponse.ok(setup.status(institution));
    }

    @PostMapping("/complete")
    @Transactional
    public ApiResponse<CampusSetupService.SetupStatus> complete() {
        Institution institution = currentInstitution(true);
        if (institution.getCampusSetupCompletedAt() == null) {
            setup.requireAttendanceStructure(institution.getId());
            institution.setCampusSetupStep(9);
            institution.setCampusSetupCompletedAt(Instant.now());
            audit.log("CAMPUS_SETUP_COMPLETED", "INSTITUTION", String.valueOf(institution.getId()), "SUCCESS", null);
        }
        return ApiResponse.ok("Campus setup completed", setup.status(institution));
    }

    @GetMapping("/profile")
    @Transactional(readOnly = true)
    public ApiResponse<ProfileDto> profile() {
        return ApiResponse.ok(toDto(currentInstitution(false)));
    }

    @PutMapping("/profile")
    @Transactional
    public ApiResponse<ProfileDto> updateProfile(@Valid @RequestBody ProfileRequest request) {
        Institution institution = currentInstitution(true);
        String timezone = validatedZone(request.timezone());
        String logo = optional(request.logoUrl());
        if (logo != null) {
            validatedLogo(logo);
        }
        institution.setName(request.name().trim());
        institution.setInstitutionType(request.institutionType());
        institution.setAddress(optional(request.address()));
        institution.setContactEmail(optional(request.contactEmail()));
        institution.setContactPhone(optional(request.contactPhone()));
        institution.setTimezone(timezone);
        institution.setLogoUrl(logo);
        audit.log("INSTITUTION_PROFILE_UPDATED", "INSTITUTION", String.valueOf(institution.getId()), "SUCCESS", null);
        return ApiResponse.ok("Institution profile saved", toDto(institution));
    }

    private Institution currentInstitution(boolean lock) {
        Long id = SecurityUtils.currentInstitutionId();
        return (lock ? institutions.lockById(id) : institutions.findById(id))
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
    }

    private static ProfileDto toDto(Institution institution) {
        return new ProfileDto(institution.getName(), institution.getCode(), institution.getInstitutionType(),
                institution.getAddress(), institution.getContactEmail(), institution.getContactPhone(),
                institution.getTimezone(), institution.getLogoUrl());
    }

    private static String optional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String validatedZone(String value) {
        try {
            return ZoneId.of(value.trim()).getId();
        } catch (DateTimeException ex) {
            throw new BusinessException("Choose a valid timezone, such as Asia/Kolkata or UTC.");
        }
    }

    private static void validatedLogo(String value) {
        try {
            URI uri = URI.create(value);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null) {
                return;
            }
        } catch (IllegalArgumentException ignored) {
            // Invalid URI is handled below.
        }
        throw new BusinessException("The institution logo URL must use HTTPS.");
    }
}
