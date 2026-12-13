package com.attendiq.storage;

import com.attendiq.audit.AuditService;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.ForbiddenException;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.excuse.ExcuseService;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/attachments")
public class AttachmentController {

    private final AttachmentRepository attachmentRepository;
    private final StorageService storageService;
    private final ExcuseService excuseService;
    private final AuditService auditService;

    public AttachmentController(AttachmentRepository attachmentRepository,
                                StorageService storageService,
                                ExcuseService excuseService,
                                AuditService auditService) {
        this.attachmentRepository = attachmentRepository;
        this.storageService = storageService;
        this.excuseService = excuseService;
        this.auditService = auditService;
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        var principal = SecurityUtils.currentUser();
        Attachment att = attachmentRepository.findByIdAndInstitutionId(id, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Attachment not found"));

        // Parents cannot access medical/excuse documents; students only own; teachers only assigned sections/sessions
        if (principal.getRole() == Role.PARENT) {
            throw new ForbiddenException("Parents are not permitted to download private student documents.");
        }
        if (principal.getRole() == Role.STUDENT && !att.getOwnerUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("Access denied to another user's attachment.");
        }
        if (principal.getRole() == Role.TEACHER && !excuseService.canTeacherAccessAttachment(principal, att.getId())) {
            throw new ForbiddenException("Access denied to excuse attachment outside your assigned classes.");
        }

        byte[] data = storageService.loadBytes(att);
        auditService.log("ATTACHMENT_DOWNLOADED", "ATTACHMENT", String.valueOf(att.getId()), "SUCCESS", att.getOriginalFilename());

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(att.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(att.getOriginalFilename()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(data);
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        var principal = SecurityUtils.currentUser();
        Attachment att = attachmentRepository.findByIdAndInstitutionId(id, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Attachment not found"));

        boolean isAdmin = principal.getRole() == Role.ADMIN;
        boolean isOwnerStudent = principal.getRole() == Role.STUDENT && att.getOwnerUser().getId().equals(principal.getId());
        if (!isAdmin && !isOwnerStudent) {
            throw new ForbiddenException("Only the owning student or institution administrator may delete attachments.");
        }
        String name = att.getOriginalFilename();
        storageService.deleteAttachment(att);
        auditService.log("ATTACHMENT_DELETED", "ATTACHMENT", String.valueOf(id), "SUCCESS", name);
        return ApiResponse.ok("Attachment deleted", null);
    }
}
