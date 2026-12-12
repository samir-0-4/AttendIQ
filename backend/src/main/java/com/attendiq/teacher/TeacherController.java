package com.attendiq.teacher;

import com.attendiq.audit.AuditService;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.PageResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.course.ClassSection;
import com.attendiq.course.ClassSectionRepository;
import com.attendiq.course.Subject;
import com.attendiq.course.SubjectRepository;
import com.attendiq.department.SemesterRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/teachers")
public class TeacherController {

    private final TeacherRepository teacherRepository;
    private final TeacherAssignmentRepository assignmentRepository;
    private final SubjectRepository subjectRepository;
    private final ClassSectionRepository classSectionRepository;
    private final SemesterRepository semesterRepository;
    private final InstitutionRepository institutionRepository;
    private final AuditService auditService;

    public TeacherController(TeacherRepository teacherRepository,
                             TeacherAssignmentRepository assignmentRepository,
                             SubjectRepository subjectRepository,
                             ClassSectionRepository classSectionRepository,
                             SemesterRepository semesterRepository,
                             InstitutionRepository institutionRepository,
                             AuditService auditService) {
        this.teacherRepository = teacherRepository;
        this.assignmentRepository = assignmentRepository;
        this.subjectRepository = subjectRepository;
        this.classSectionRepository = classSectionRepository;
        this.semesterRepository = semesterRepository;
        this.institutionRepository = institutionRepository;
        this.auditService = auditService;
    }

    public record TeacherDto(Long id, Long userId, String fullName, String email, String employeeCode, String departmentName, String designation) {}
    public record AssignmentDto(Long id, Long teacherId, String teacherName, Long subjectId, String subjectCode, String subjectName, Long classSectionId, String classSectionName) {}
    public record AssignTeacherRequest(@NotNull Long teacherId, @NotNull Long subjectId, @NotNull Long classSectionId, Long semesterId) {}

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<PageResponse<TeacherDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<Teacher> teachers = teacherRepository.findByInstitutionId(
                SecurityUtils.currentInstitutionId(),
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size))));
        return ApiResponse.ok(PageResponse.from(teachers.map(t -> new TeacherDto(
                t.getId(), t.getUser().getId(), t.getUser().getFullName(), t.getUser().getEmail(),
                t.getEmployeeCode(), t.getDepartment() != null ? t.getDepartment().getName() : null, t.getDesignation()))));
    }

    @GetMapping("/assignments")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<AssignmentDto>> listAssignments() {
        var principal = SecurityUtils.currentUser();
        List<TeacherAssignment> list;
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            list = assignmentRepository.findByTeacherId(teacher.getId());
        } else {
            list = assignmentRepository.findByInstitutionId(principal.getInstitutionId());
        }
        return ApiResponse.ok(list.stream().map(a -> new AssignmentDto(
                a.getId(), a.getTeacher().getId(), a.getTeacher().getUser().getFullName(),
                a.getSubject().getId(), a.getSubject().getCode(), a.getSubject().getName(),
                a.getClassSection().getId(), a.getClassSection().getName())).toList());
    }

    @PostMapping("/assignments")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<AssignmentDto> assign(@Valid @RequestBody AssignTeacherRequest req) {
        Long instId = SecurityUtils.currentInstitutionId();
        Institution inst = institutionRepository.findById(instId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
        Teacher teacher = teacherRepository.findByIdAndInstitutionId(req.teacherId(), instId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found"));
        Subject subject = subjectRepository.findByIdAndInstitutionId(req.subjectId(), instId)
                .orElseThrow(() -> new ResourceNotFoundException("Subject not found"));
        ClassSection section = classSectionRepository.findByIdAndInstitutionId(req.classSectionId(), instId)
                .orElseThrow(() -> new ResourceNotFoundException("Class section not found"));

        if (!assignmentRepository.existsByTeacherIdAndSubjectIdAndClassSectionId(teacher.getId(), subject.getId(), section.getId())) {
            TeacherAssignment ta = new TeacherAssignment();
            ta.setInstitution(inst);
            ta.setTeacher(teacher);
            ta.setSubject(subject);
            ta.setClassSection(section);
            if (req.semesterId() != null) {
                ta.setSemester(semesterRepository.findByIdAndInstitutionId(req.semesterId(), instId).orElse(null));
            }
            ta = assignmentRepository.save(ta);
            auditService.log("TEACHER_ASSIGNED", "TEACHER_ASSIGNMENT", String.valueOf(ta.getId()), "SUCCESS",
                    teacher.getEmployeeCode() + " -> " + subject.getCode() + " (" + section.getName() + ")");
            return ApiResponse.ok("Teacher assigned", new AssignmentDto(
                    ta.getId(), teacher.getId(), teacher.getUser().getFullName(),
                    subject.getId(), subject.getCode(), subject.getName(),
                    section.getId(), section.getName()));
        }
        return ApiResponse.ok("Assignment already exists", null);
    }
}
