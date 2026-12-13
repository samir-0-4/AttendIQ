package com.attendiq.teacher;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.course.ClassSection;
import com.attendiq.course.ClassSectionRepository;
import com.attendiq.course.Subject;
import com.attendiq.course.SubjectRepository;
import com.attendiq.department.Semester;
import com.attendiq.department.SemesterRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1/teachers")
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly = true)
public class TeacherController {

    private final TeacherRepository teachers;
    private final TeacherAssignmentRepository assignments;
    private final SubjectRepository subjects;
    private final ClassSectionRepository sections;
    private final SemesterRepository semesters;
    private final InstitutionRepository institutions;
    private final AuditService audit;

    public TeacherController(TeacherRepository teachers, TeacherAssignmentRepository assignments,
                             SubjectRepository subjects, ClassSectionRepository sections, SemesterRepository semesters,
                             InstitutionRepository institutions, AuditService audit) {
        this.teachers = teachers;
        this.assignments = assignments;
        this.subjects = subjects;
        this.sections = sections;
        this.semesters = semesters;
        this.institutions = institutions;
        this.audit = audit;
    }

    public record TeacherDto(Long id, Long userId, String fullName, String email, String employeeCode, String departmentName,
                             String designation, Long departmentId, Teacher.EmploymentStatus employmentStatus) {}
    public record AssignmentDto(Long id, Long teacherId, String teacherName, Long subjectId, String subjectCode, String subjectName,
                                Long classSectionId, String classSectionName, Long semesterId, String semesterName,
                                LocalDate effectiveFrom, LocalDate effectiveTo, boolean active, AssignmentStatus status) {}
    public record AssignTeacherRequest(@NotNull Long teacherId, @NotNull Long subjectId, @NotNull Long classSectionId, Long semesterId,
                                       LocalDate effectiveFrom, LocalDate effectiveTo) {}
    public enum AssignmentStatus { ACTIVE, UPCOMING, EXPIRED, ARCHIVED }

    @GetMapping
    public ApiResponse<PageResponse<TeacherDto>> list(@RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        var results = teachers.findByInstitutionId(SecurityUtils.currentInstitutionId(),
                PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100), Sort.by("user.fullName").ascending().and(Sort.by("id"))));
        return ApiResponse.ok(PageResponse.from(results.map(t -> new TeacherDto(t.getId(), t.getUser().getId(),
                t.getUser().getFullName(), t.getUser().getEmail(), t.getEmployeeCode(),
                t.getDepartment() == null ? null : t.getDepartment().getName(), t.getDesignation(),
                t.getDepartment() == null ? null : t.getDepartment().getId(), t.getEmploymentStatus()))));
    }

    @GetMapping("/assignments")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<AssignmentDto>> listAssignments() {
        var principal = SecurityUtils.currentUser();
        Long institutionId = principal.getInstitutionId();
        List<TeacherAssignment> list;
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teachers.findByUserId(principal.getId()).orElseThrow(() -> missing("Teacher"));
            list = assignments.findByTeacherId(teacher.getId()).stream()
                    .filter(a -> institutionId.equals(a.getInstitution().getId())).toList();
        } else {
            list = assignments.findByInstitutionId(institutionId);
        }
        return ApiResponse.ok(list.stream().map(TeacherController::toDto).toList());
    }

    @PostMapping("/assignments")
    @Transactional
    public ApiResponse<AssignmentDto> assign(@Valid @RequestBody AssignTeacherRequest request) {
        return saveAssignment(lockInstitution(), request);
    }

    @PutMapping("/assignments/{id}")
    @Transactional
    public ApiResponse<AssignmentDto> replace(@PathVariable Long id, @Valid @RequestBody AssignTeacherRequest request) {
        Institution institution = lockInstitution();
        TeacherAssignment previous = assignment(id, institution.getId());
        if (!previous.isActive()) {
            throw new ConflictException("Choose an active assignment to replace.");
        }
        retire(previous);
        assignments.flush();
        return saveAssignment(institution, request);
    }

    @DeleteMapping("/assignments/{id}")
    @Transactional
    public ApiResponse<AssignmentDto> archive(@PathVariable Long id) {
        Institution institution = lockInstitution();
        TeacherAssignment assignment = assignment(id, institution.getId());
        if (assignment.isActive()) {
            retire(assignment);
        }
        return ApiResponse.ok("Assignment removed", toDto(assignment));
    }

    private ApiResponse<AssignmentDto> saveAssignment(Institution institution, AssignTeacherRequest request) {
        Long id = institution.getId();
        Teacher teacher = teachers.findByIdAndInstitutionId(request.teacherId(), id).orElseThrow(() -> missing("Teacher"));
        Subject subject = subjects.findByIdAndInstitutionId(request.subjectId(), id).orElseThrow(() -> missing("Subject"));
        ClassSection section = sections.findByIdAndInstitutionId(request.classSectionId(), id).orElseThrow(() -> missing("Class section"));
        if (teacher.getEmploymentStatus() == Teacher.EmploymentStatus.FORMER || teacher.getUser().isArchived()
                || subject.isArchived() || section.isArchived()
                || subject.getDepartment().isArchived() || section.getDepartment().isArchived()) {
            throw new BusinessException("Choose a current teacher, subject and class section.");
        }
        Semester semester = request.semesterId() == null ? section.getSemester()
                : semesters.findByIdAndInstitutionId(request.semesterId(), id).orElseThrow(() -> missing("Semester"));
        if (semester != null && (semester.isArchived() || semester.getAcademicYear().isArchived())) {
            throw new BusinessException("Choose an active semester.");
        }
        if (!Objects.equals(subject.getDepartment().getId(), section.getDepartment().getId())
                || section.getSemester() != null && !sameSemester(section.getSemester(), semester)
                || subject.getSemester() != null && !sameSemester(subject.getSemester(), semester)
                || section.getCourse() != null && subject.getCourse() != null
                       && !Objects.equals(section.getCourse().getId(), subject.getCourse().getId())) {
            throw new BusinessException("The subject and section must share the assignment's program and semester.");
        }

        LocalDate from = request.effectiveFrom();
        LocalDate to = request.effectiveTo();
        if ((from != null && to != null && to.isBefore(from))
                || (semester != null && ((from != null && from.isBefore(semester.getStartDate()))
                    || (to != null && to.isAfter(semester.getEndDate()))
                    || (from != null && from.isAfter(semester.getEndDate()))
                    || (to != null && to.isBefore(semester.getStartDate()))))) {
            throw new BusinessException("Choose effective dates in order and within the semester.");
        }
        if (assignments.existsByTeacherIdAndSubjectIdAndClassSectionId(teacher.getId(), subject.getId(), section.getId())) {
            throw new ConflictException("This teacher is already assigned to the subject and section.");
        }
        TeacherAssignment assignment = new TeacherAssignment();
        assignment.setInstitution(institution);
        assignment.setTeacher(teacher);
        assignment.setSubject(subject);
        assignment.setClassSection(section);
        assignment.setSemester(semester);
        assignment.setEffectiveFrom(from);
        assignment.setEffectiveTo(to);
        TeacherAssignment saved = assignments.save(assignment);
        audit.log("TEACHER_ASSIGNED", "TEACHER_ASSIGNMENT", String.valueOf(saved.getId()), "SUCCESS", null);
        return ApiResponse.ok("Teacher assigned", toDto(saved));
    }

    private void retire(TeacherAssignment assignment) {
        assignment.setActive(false);
        audit.log("TEACHER_ASSIGNMENT_REMOVED", "TEACHER_ASSIGNMENT", String.valueOf(assignment.getId()), "SUCCESS", null);
    }

    private static boolean sameSemester(Semester a, Semester b) {
        return a == b || b != null && Objects.equals(a.getId(), b.getId());
    }

    private Institution lockInstitution() {
        return institutions.lockById(SecurityUtils.currentInstitutionId()).orElseThrow(() -> missing("Institution"));
    }

    private TeacherAssignment assignment(Long id, Long institutionId) {
        return assignments.findByIdAndInstitutionId(id, institutionId).orElseThrow(() -> missing("Teacher assignment"));
    }

    private static ResourceNotFoundException missing(String entity) {
        return new ResourceNotFoundException(entity + " not found");
    }

    private static AssignmentDto toDto(TeacherAssignment assignment) {
        Semester semester = assignment.getSemester();
        LocalDate today = LocalDate.now(ZoneId.of(assignment.getInstitution().getTimezone()));
        return new AssignmentDto(assignment.getId(), assignment.getTeacher().getId(), assignment.getTeacher().getUser().getFullName(),
                assignment.getSubject().getId(), assignment.getSubject().getCode(), assignment.getSubject().getName(),
                assignment.getClassSection().getId(), assignment.getClassSection().getName(),
                semester == null ? null : semester.getId(), semester == null ? null : semester.getName(),
                assignment.getEffectiveFrom(), assignment.getEffectiveTo(), assignment.isActive(), status(assignment, today));
    }

    private static AssignmentStatus status(TeacherAssignment assignment, LocalDate today) {
        if (!assignment.isActive()) return AssignmentStatus.ARCHIVED;
        if (assignment.getEffectiveFrom() != null && assignment.getEffectiveFrom().isAfter(today)) return AssignmentStatus.UPCOMING;
        if (assignment.getEffectiveTo() != null && assignment.getEffectiveTo().isBefore(today)) return AssignmentStatus.EXPIRED;
        return AssignmentStatus.ACTIVE;
    }
}
