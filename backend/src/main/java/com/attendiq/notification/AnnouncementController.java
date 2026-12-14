package com.attendiq.notification;

import com.attendiq.audit.AuditService;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/announcements")
public class AnnouncementController {

    private final AnnouncementRepository announcementRepository;
    private final InstitutionRepository institutionRepository;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public AnnouncementController(AnnouncementRepository announcementRepository,
                                  InstitutionRepository institutionRepository,
                                  NotificationService notificationService,
                                  AuditService auditService) {
        this.announcementRepository = announcementRepository;
        this.institutionRepository = institutionRepository;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    public record AnnouncementDto(Long id, String title, String body, Announcement.Severity severity, String targetRole, Instant createdAt) {}
    public record CreateAnnouncementRequest(@NotBlank String title, @NotBlank String body, Announcement.Severity severity, String targetRole) {}

    @GetMapping
    public ApiResponse<List<AnnouncementDto>> list() {
        var principal = SecurityUtils.currentUser();
        List<Announcement> all = announcementRepository.findByInstitutionIdOrderByCreatedAtDesc(principal.getInstitutionId());
        return ApiResponse.ok(all.stream()
                .filter(a -> principal.getRole() == Role.ADMIN
                        || "ALL".equalsIgnoreCase(a.getTargetRole())
                        || a.getTargetRole().equalsIgnoreCase(principal.getRole().name()))
                .map(a -> new AnnouncementDto(a.getId(), a.getTitle(), a.getBody(), a.getSeverity(), a.getTargetRole(), a.getCreatedAt()))
                .toList());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<AnnouncementDto> create(@Valid @RequestBody CreateAnnouncementRequest req) {
        var user = SecurityUtils.currentUser();
        Institution inst = institutionRepository.findById(user.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));

        Announcement a = new Announcement();
        a.setInstitution(inst);
        a.setTitle(req.title().trim());
        a.setBody(req.body().trim());
        a.setSeverity(req.severity() != null ? req.severity() : Announcement.Severity.INFO);
        a.setTargetRole(req.targetRole() != null && !req.targetRole().isBlank() ? req.targetRole().trim().toUpperCase() : "ALL");
        a.setCreatedByUserId(user.getId());
        a = announcementRepository.save(a);

        String cat = a.getSeverity() == Announcement.Severity.EMERGENCY ? "EMERGENCY" : "ANNOUNCEMENT";
        notificationService.notifyInstitutionUsers(inst.getId(), a.getTargetRole(), cat, a.getTitle(), a.getBody(), "/announcements");
        auditService.log("ANNOUNCEMENT_CREATED", "ANNOUNCEMENT", String.valueOf(a.getId()), "SUCCESS", a.getTitle());

        return ApiResponse.ok("Announcement published", new AnnouncementDto(a.getId(), a.getTitle(), a.getBody(), a.getSeverity(), a.getTargetRole(), a.getCreatedAt()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<Void> delete(@PathVariable Long id) {
        Announcement a = announcementRepository.findByIdAndInstitutionId(id, SecurityUtils.currentInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found"));
        announcementRepository.delete(a);
        auditService.log("ANNOUNCEMENT_DELETED", "ANNOUNCEMENT", String.valueOf(id), "SUCCESS", a.getTitle());
        return ApiResponse.ok("Announcement deleted", null);
    }
}
