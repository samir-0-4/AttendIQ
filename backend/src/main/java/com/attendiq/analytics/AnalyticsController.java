package com.attendiq.analytics;

import com.attendiq.common.ApiResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final StudentRepository studentRepository;

    public AnalyticsController(AnalyticsService analyticsService, StudentRepository studentRepository) {
        this.analyticsService = analyticsService;
        this.studentRepository = studentRepository;
    }

    @GetMapping("/analytics/overview")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<AnalyticsService.DashboardAnalyticsDto> overview(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to
    ) {
        return ApiResponse.ok(analyticsService.getOverview(from, to));
    }

    @GetMapping("/predictions/my")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<AnalyticsService.PredictionResultDto> myPrediction() {
        Student s = studentRepository.findByUserId(SecurityUtils.currentUser().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        return ApiResponse.ok(analyticsService.predictForStudent(s.getId()));
    }

    @GetMapping("/predictions/student/{studentId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STUDENT', 'PARENT')")
    public ApiResponse<AnalyticsService.PredictionResultDto> studentPrediction(@PathVariable Long studentId) {
        return ApiResponse.ok(analyticsService.predictForStudent(studentId));
    }

    @GetMapping("/predictions/risk-radar")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<AnalyticsService.PredictionResultDto>> riskRadar() {
        return ApiResponse.ok(analyticsService.getAuthorizedAtRiskStudents());
    }
}
