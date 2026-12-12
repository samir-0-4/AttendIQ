package com.attendiq.audit;

import com.attendiq.common.ApiResponse;
import com.attendiq.common.PageResponse;
import com.attendiq.security.SecurityUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/audit")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {

    private final AuditLogRepository auditLogRepository;

    public AuditController(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    public record AuditLogDto(
            Long id,
            String actorEmail,
            String actorRole,
            String action,
            String resourceType,
            String resourceId,
            String outcome,
            String details,
            String ipAddress,
            Instant createdAt
    ) {}

    @GetMapping
    public ApiResponse<PageResponse<AuditLogDto>> list(
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        Long instId = SecurityUtils.currentInstitutionId();
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<AuditLog> result = (action != null && !action.isBlank())
                ? auditLogRepository.findByInstitutionIdAndActionContainingIgnoreCaseOrderByCreatedAtDesc(instId, action.trim(), pageable)
                : auditLogRepository.findByInstitutionIdOrderByCreatedAtDesc(instId, pageable);

        return ApiResponse.ok(PageResponse.from(result.map(a -> new AuditLogDto(
                a.getId(), a.getActorEmail(), a.getActorRole(), a.getAction(),
                a.getResourceType(), a.getResourceId(), a.getOutcome(),
                a.getDetails(), a.getIpAddress(), a.getCreatedAt()))));
    }
}
