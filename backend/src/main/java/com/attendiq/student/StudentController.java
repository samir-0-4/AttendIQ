package com.attendiq.student;

import com.attendiq.academic.StudentEnrollmentService;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.ForbiddenException;
import com.attendiq.common.PageResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.course.ClassSectionRepository;
import com.attendiq.onboarding.TeacherStudentScope;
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
@RequestMapping("/api/v1/students")
public class StudentController {
    private final StudentRepository students;
    private final StudentEnrollmentRepository enrollments;
    private final ClassSectionRepository sections;
    private final StudentEnrollmentService enrollmentService;
    private final TeacherStudentScope teacherScope;

    public StudentController(StudentRepository students, StudentEnrollmentRepository enrollments, ClassSectionRepository sections,
                             StudentEnrollmentService enrollmentService, TeacherStudentScope teacherScope) {
        this.students = students;
        this.enrollments = enrollments;
        this.sections = sections;
        this.enrollmentService = enrollmentService;
        this.teacherScope = teacherScope;
    }

    public record StudentDto(Long id, Long userId, String fullName, String email, String rollNumber,
                             String departmentName, Integer admissionYear, String guardianEmail, List<String> enrolledSections) {}

    public record EnrollStudentRequest(@NotNull Long studentId, @NotNull Long classSectionId) {}

    @GetMapping
    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<PageResponse<StudentDto>> list(@RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        var actor = SecurityUtils.currentUser();
        var pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        if (actor.getRole() == Role.ADMIN) {
            return ApiResponse.ok(PageResponse.from(students.findByInstitutionId(actor.getInstitutionId(), pageable)
                    .map(student -> toDto(student, null))));
        }
        List<Long> scope = teacherScope.assignedSectionIds(actor, false);
        Page<Student> result = scope.isEmpty() ? Page.empty(pageable)
                : students.findActiveStudentsInSections(actor.getInstitutionId(), scope, pageable);
        return ApiResponse.ok(PageResponse.from(result.map(student -> toDto(student, scope))));
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STUDENT')")
    public ApiResponse<StudentDto> get(@PathVariable Long id) {
        var actor = SecurityUtils.currentUser();
        Student student = students.findByIdAndInstitutionId(id, actor.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
        if (actor.getRole() == Role.STUDENT && !student.getUser().getId().equals(actor.getId())) {
            throw new ForbiddenException("Students may only access their own profile.");
        }
        List<Long> scope = actor.getRole() == Role.TEACHER ? teacherScope.assignedSectionIds(actor, false) : null;
        if (scope != null && enrollments.findByStudentIdAndStatus(id, "ACTIVE").stream()
                .noneMatch(enrollment -> scope.contains(enrollment.getClassSection().getId()))) {
            throw new ForbiddenException("This student is outside your assigned sections.");
        }
        return ApiResponse.ok(toDto(student, scope));
    }

    @GetMapping("/section/{sectionId}")
    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<StudentDto>> listBySection(@PathVariable Long sectionId) {
        var actor = SecurityUtils.currentUser();
        sections.findByIdAndInstitutionId(sectionId, actor.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Class section not found"));
        boolean teacher = actor.getRole() == Role.TEACHER;
        if (teacher && !teacherScope.assignedSectionIds(actor, false).contains(sectionId)) {
            throw new ForbiddenException("This class section is outside your teaching assignments.");
        }
        return ApiResponse.ok(enrollments.findByClassSectionIdAndStatus(sectionId, "ACTIVE").stream()
                .filter(e -> e.getInstitution().getId().equals(actor.getInstitutionId()))
                .map(e -> toDto(e.getStudent(), teacher ? List.of(sectionId) : null)).toList());
    }

    @PostMapping("/enroll")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> enroll(@Valid @RequestBody EnrollStudentRequest request) {
        enrollmentService.enroll(request.studentId(), request.classSectionId(), false);
        return ApiResponse.ok("Student enrolled", null);
    }

    private StudentDto toDto(Student student, List<Long> scope) {
        List<String> activeSections = enrollments.findByStudentIdAndStatus(student.getId(), "ACTIVE").stream()
                .map(e -> e.getClassSection()).filter(section -> scope == null || scope.contains(section.getId()))
                .map(section -> section.getName()).toList();
        return new StudentDto(student.getId(), student.getUser().getId(), student.getUser().getFullName(),
                student.getUser().getEmail(), student.getRollNumber(),
                student.getDepartment() == null ? null : student.getDepartment().getName(), student.getAdmissionYear(),
                scope == null ? student.getGuardianEmail() : null, activeSections);
    }
}
