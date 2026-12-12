package com.attendiq.parent;

import com.attendiq.audit.AuditService;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.ForbiddenException;
import com.attendiq.common.PageResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/parents")
public class ParentController {

    private final ParentRepository parentRepository;
    private final ParentStudentLinkRepository linkRepository;
    private final StudentRepository studentRepository;
    private final InstitutionRepository institutionRepository;
    private final AuditService auditService;

    public ParentController(ParentRepository parentRepository,
                            ParentStudentLinkRepository linkRepository,
                            StudentRepository studentRepository,
                            InstitutionRepository institutionRepository,
                            AuditService auditService) {
        this.parentRepository = parentRepository;
        this.linkRepository = linkRepository;
        this.studentRepository = studentRepository;
        this.institutionRepository = institutionRepository;
        this.auditService = auditService;
    }

    public record ParentDto(Long id, Long userId, String fullName, String email, String occupation) {}
    public record ParentLinkDto(Long id, Long parentId, String parentName, String parentEmail, Long studentId, String studentName, String rollNumber, String relationship, boolean authorized, boolean studentConsent) {}
    public record LinkParentStudentRequest(@NotNull Long parentId, @NotNull Long studentId, @NotBlank String relationship, boolean authorized) {}

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<PageResponse<ParentDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<Parent> parents = parentRepository.findByInstitutionId(
                SecurityUtils.currentInstitutionId(),
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size))));
        return ApiResponse.ok(PageResponse.from(parents.map(p -> new ParentDto(
                p.getId(), p.getUser().getId(), p.getUser().getFullName(), p.getUser().getEmail(), p.getOccupation()))));
    }

    @GetMapping("/links")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<ParentLinkDto>> listAllLinks() {
        return ApiResponse.ok(linkRepository.findByInstitutionId(SecurityUtils.currentInstitutionId())
                .stream().map(ParentController::toDto).toList());
    }

    @PostMapping("/links")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<ParentLinkDto> linkParentStudent(@Valid @RequestBody LinkParentStudentRequest req) {
        Long instId = SecurityUtils.currentInstitutionId();
        Institution inst = institutionRepository.findById(instId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
        Parent parent = parentRepository.findByIdAndInstitutionId(req.parentId(), instId)
                .orElseThrow(() -> new ResourceNotFoundException("Parent not found"));
        Student student = studentRepository.findByIdAndInstitutionId(req.studentId(), instId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));

        ParentStudentLink link = linkRepository.findByParentIdAndStudentId(parent.getId(), student.getId())
                .orElseGet(ParentStudentLink::new);
        link.setInstitution(inst);
        link.setParent(parent);
        link.setStudent(student);
        link.setRelationship(req.relationship().trim().toUpperCase());
        link.setAuthorized(req.authorized());
        link = linkRepository.save(link);

        auditService.log("PARENT_STUDENT_LINKED", "PARENT_STUDENT_LINK", String.valueOf(link.getId()), "SUCCESS",
                "Linked parent " + parent.getUser().getEmail() + " -> student " + student.getRollNumber());
        return ApiResponse.ok("Parent-student link updated", toDto(link));
    }

    @GetMapping("/my-students")
    @PreAuthorize("hasRole('PARENT')")
    public ApiResponse<List<ParentLinkDto>> myStudents() {
        var principal = SecurityUtils.currentUser();
        Parent parent = parentRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Parent profile not found"));
        return ApiResponse.ok(linkRepository.findByParentIdAndAuthorizedTrueAndConsentGrantedByStudentTrue(parent.getId())
                .stream().map(ParentController::toDto).toList());
    }

    @PutMapping("/my-consent/{linkId}")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public ApiResponse<ParentLinkDto> updateStudentConsent(@PathVariable Long linkId, @RequestParam boolean consent) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        ParentStudentLink link = linkRepository.findById(linkId)
                .orElseThrow(() -> new ResourceNotFoundException("Link not found"));
        if (!link.getStudent().getId().equals(student.getId())) {
            throw new ForbiddenException("Cannot modify consent for another student.");
        }
        link.setConsentGrantedByStudent(consent);
        linkRepository.save(link);
        auditService.log("PARENT_CONSENT_UPDATED", "PARENT_STUDENT_LINK", String.valueOf(link.getId()), "SUCCESS",
                "Student consent=" + consent);
        return ApiResponse.ok("Consent preference updated", toDto(link));
    }

    private static ParentLinkDto toDto(ParentStudentLink l) {
        return new ParentLinkDto(
                l.getId(),
                l.getParent().getId(),
                l.getParent().getUser().getFullName(),
                l.getParent().getUser().getEmail(),
                l.getStudent().getId(),
                l.getStudent().getUser().getFullName(),
                l.getStudent().getRollNumber(),
                l.getRelationship(),
                l.isAuthorized(),
                l.isConsentGrantedByStudent()
        );
    }
}
