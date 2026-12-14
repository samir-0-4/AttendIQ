package com.attendiq.audit;

import com.attendiq.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    public void log(String action, String resourceType, String resourceId, String outcome, String details) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        Long institutionId = null;
        Long actorId = null;
        String actorEmail = "anonymous";
        String actorRole = "SYSTEM";

        if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal) {
            institutionId = principal.getInstitutionId();
            actorId = principal.getId();
            actorEmail = principal.getEmail();
            actorRole = principal.getRole().name();
        }
        logExplicit(institutionId, actorId, actorEmail, actorRole, action, resourceType, resourceId, outcome, details);
    }

    public void logExplicit(Long institutionId, Long actorId, String actorEmail, String actorRole,
                            String action, String resourceType, String resourceId, String outcome, String details) {
        AuditLog entry = new AuditLog();
        entry.setInstitutionId(institutionId);
        entry.setActorUserId(actorId);
        entry.setActorEmail(actorEmail);
        entry.setActorRole(actorRole);
        entry.setAction(action);
        entry.setResourceType(resourceType);
        entry.setResourceId(resourceId);
        entry.setOutcome(outcome);
        entry.setDetails(details);
        entry.setIpAddress(resolveClientIp());
        auditLogRepository.save(entry);
    }

    private static String resolveClientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            String forwarded = req.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return req.getRemoteAddr();
        }
        return null;
    }
}
