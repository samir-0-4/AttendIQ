package com.attendiq.academic;

import com.attendiq.common.ApiResponse;
import com.attendiq.course.ClassSection;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.StudentEnrollment;
import com.attendiq.student.StudentEnrollmentRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/student-enrollments")
@PreAuthorize("hasRole('ADMIN')")
public class StudentEnrollmentController {

    private final StudentEnrollmentService service;
    private final StudentEnrollmentRepository enrollments;

    public StudentEnrollmentController(StudentEnrollmentService service, StudentEnrollmentRepository enrollments) {
        this.service = service;
        this.enrollments = enrollments;
    }

    public record EnrollmentDto(Long id, Long studentId, String studentName, String rollNumber,
                                Long classSectionId, String classSectionName, String semesterName, String programName,
                                String status, LocalDate effectiveFrom, LocalDate effectiveTo, Instant enrolledAt, Instant endedAt) {}
    public record EnrollmentRequest(@NotNull @Size(min = 1, max = 250) List<@NotNull @Positive Long> studentIds,
                                    @NotNull @Positive Long classSectionId,
                                    @NotNull StudentEnrollmentService.Operation operation) {}

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<List<EnrollmentDto>> list() {
        return ApiResponse.ok(enrollments.findByInstitutionIdOrderByEnrolledAtDesc(SecurityUtils.currentInstitutionId())
                .stream().map(StudentEnrollmentController::toDto).toList());
    }

    @PostMapping
    @Transactional
    public ApiResponse<List<EnrollmentDto>> enroll(@Valid @RequestBody EnrollmentRequest request) {
        return ApiResponse.ok("Enrollment updated",
                service.enrollAll(request.studentIds(), request.classSectionId(), request.operation())
                        .stream().map(StudentEnrollmentController::toDto).toList());
    }

    private static EnrollmentDto toDto(StudentEnrollment enrollment) {
        ClassSection section = enrollment.getClassSection();
        return new EnrollmentDto(enrollment.getId(), enrollment.getStudent().getId(),
                enrollment.getStudent().getUser().getFullName(), enrollment.getStudent().getRollNumber(),
                section.getId(), section.getName(), section.getSemester() == null ? null : section.getSemester().getName(),
                section.getCourse() == null ? null : section.getCourse().getName(), enrollment.getStatus(),
                enrollment.getEffectiveFrom(), enrollment.getEffectiveTo(), enrollment.getEnrolledAt(), enrollment.getEndedAt());
    }
}
