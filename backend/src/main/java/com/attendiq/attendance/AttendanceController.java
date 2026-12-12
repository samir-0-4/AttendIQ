package com.attendiq.attendance;

import com.attendiq.common.ApiResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/attendance")
public class AttendanceController {

    private final AttendanceService attendanceService;
    private final QrAttendanceService qrService;
    private final AttendanceCorrectionService correctionService;
    private final StudentRepository studentRepository;

    public AttendanceController(AttendanceService attendanceService,
                                QrAttendanceService qrService,
                                AttendanceCorrectionService correctionService,
                                StudentRepository studentRepository) {
        this.attendanceService = attendanceService;
        this.qrService = qrService;
        this.correctionService = correctionService;
        this.studentRepository = studentRepository;
    }

    public record MarkSingleRequest(
            @NotNull Long lectureSessionId,
            @NotNull Long studentId,
            @NotNull AttendanceStatus status,
            String remarks,
            boolean allowOverridePresent
    ) {}

    public record BulkMarkRequest(
            @NotNull Long lectureSessionId,
            @NotEmpty List<AttendanceService.BulkMarkItem> items,
            boolean allowOverridePresent
    ) {}

    public record RedeemQrRequest(@NotBlank String token) {}
    public record SubmitCorrectionRequest(@NotNull Long lectureSessionId, @NotNull AttendanceStatus requestedStatus, @NotBlank String reason) {}
    public record ReviewCorrectionRequest(boolean approve, String reviewComment) {}

    @GetMapping("/session/{sessionId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<AttendanceService.AttendanceRecordDto>> getSessionRoster(@PathVariable Long sessionId) {
        return ApiResponse.ok(attendanceService.getSessionRosterAttendance(sessionId));
    }

    @PostMapping("/mark")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<AttendanceService.AttendanceRecordDto> markSingle(
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody MarkSingleRequest req
    ) {
        return ApiResponse.ok("Attendance saved", attendanceService.markSingle(
                req.lectureSessionId(), req.studentId(), req.status(),
                AttendanceMethod.MANUAL, null, req.remarks(), idempotencyKey, req.allowOverridePresent()));
    }

    @PostMapping("/bulk")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<AttendanceService.AttendanceRecordDto>> markBulk(@Valid @RequestBody BulkMarkRequest req) {
        return ApiResponse.ok("Bulk attendance saved",
                attendanceService.markBulk(req.lectureSessionId(), req.items(), AttendanceMethod.MANUAL, req.allowOverridePresent()));
    }

    @PostMapping("/session/{sessionId}/import-excel")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<Map<String, Object>> importExcel(
            @PathVariable Long sessionId,
            @RequestParam("file") MultipartFile file
    ) throws Exception {
        return ApiResponse.ok("Excel attendance processed", attendanceService.importExcel(sessionId, file));
    }

    @GetMapping("/my/summary")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<AttendanceService.StudentAttendanceSummaryDto> mySummary() {
        Student s = studentRepository.findByUserId(SecurityUtils.currentUser().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        return ApiResponse.ok(attendanceService.getStudentSummary(s.getId()));
    }

    @GetMapping("/my/history")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<List<AttendanceService.AttendanceRecordDto>> myHistory() {
        Student s = studentRepository.findByUserId(SecurityUtils.currentUser().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        return ApiResponse.ok(attendanceService.getStudentHistory(s.getId()));
    }

    @GetMapping("/student/{studentId}/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STUDENT', 'PARENT')")
    public ApiResponse<AttendanceService.StudentAttendanceSummaryDto> studentSummary(@PathVariable Long studentId) {
        return ApiResponse.ok(attendanceService.getStudentSummary(studentId));
    }

    @GetMapping("/student/{studentId}/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STUDENT', 'PARENT')")
    public ApiResponse<List<AttendanceService.AttendanceRecordDto>> studentHistory(@PathVariable Long studentId) {
        return ApiResponse.ok(attendanceService.getStudentHistory(studentId));
    }

    // Dynamic QR endpoints
    @PostMapping("/qr/generate/{sessionId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<QrAttendanceService.QrTokenResponse> generateQr(@PathVariable Long sessionId) {
        return ApiResponse.ok(qrService.generateChallenge(sessionId));
    }

    @PostMapping("/qr/redeem")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<AttendanceService.AttendanceRecordDto> redeemQr(@Valid @RequestBody RedeemQrRequest req) {
        return ApiResponse.ok("QR attendance verified and recorded", qrService.redeemChallenge(req.token()));
    }

    // Correction workflows
    @GetMapping("/corrections")
    public ApiResponse<List<AttendanceCorrectionService.CorrectionDto>> listCorrections() {
        return ApiResponse.ok(correctionService.list());
    }

    @PostMapping("/corrections")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<AttendanceCorrectionService.CorrectionDto> submitCorrection(@Valid @RequestBody SubmitCorrectionRequest req) {
        return ApiResponse.ok("Correction request submitted",
                correctionService.submit(req.lectureSessionId(), req.requestedStatus(), req.reason()));
    }

    @PostMapping("/corrections/{id}/review")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<AttendanceCorrectionService.CorrectionDto> reviewCorrection(
            @PathVariable Long id,
            @Valid @RequestBody ReviewCorrectionRequest req
    ) {
        return ApiResponse.ok("Correction reviewed", correctionService.review(id, req.approve(), req.reviewComment()));
    }
}
