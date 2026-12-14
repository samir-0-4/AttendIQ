package com.attendiq.attendance;

import com.attendiq.attendance.AttendanceService.BulkMarkItem;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/attendance")
public class AttendanceController {

    private final AttendanceService attendanceService;
    private final QrAttendanceService qrService;
    private final AttendanceCorrectionService correctionService;
    private final StudentRepository studentRepository;
    private final AttendanceWorkbookService workbookService;

    public AttendanceController(AttendanceService attendanceService,
                                QrAttendanceService qrService,
                                AttendanceCorrectionService correctionService,
                                StudentRepository studentRepository, AttendanceWorkbookService workbookService) {
        this.attendanceService = attendanceService;
        this.qrService = qrService;
        this.correctionService = correctionService;
        this.studentRepository = studentRepository;
        this.workbookService = workbookService;
    }

    public record MarkSingleRequest(
            @NotNull Long lectureSessionId,
            @NotNull Long studentId,
            @NotNull AttendanceStatus status,
            @Size(max = 500) String remarks,
            boolean allowOverridePresent
    ) {}

    public record BulkMarkRequest(
            @NotNull Long lectureSessionId,
            @NotEmpty @Size(max = 2000) List<@NotNull @Valid BulkMarkItem> items,
            boolean allowOverridePresent
    ) {}

    public record RedeemQrRequest(@NotBlank @Size(max = 256) String token) {}
    public record SubmitCorrectionRequest(@NotNull Long lectureSessionId, @NotNull AttendanceStatus requestedStatus,
                                          @NotBlank @Size(max = 1000) String reason) {}
    public record ReviewCorrectionRequest(boolean approve, @NotBlank @Size(max = 450) String reviewComment) {}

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
    public ApiResponse<AttendanceWorkbookService.ImportResult> importExcel(
            @PathVariable Long sessionId,
            @RequestParam("file") MultipartFile file
    ) {
        return ApiResponse.ok("Excel attendance processed", workbookService.importWorkbook(sessionId, file));
    }

    @PostMapping("/session/{sessionId}/preview-excel")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<AttendanceWorkbookService.Preview> previewExcel(
            @PathVariable Long sessionId, @RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(workbookService.preview(sessionId, file));
    }

    @GetMapping("/session/{sessionId}/excel-template")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ResponseEntity<byte[]> excelTemplate(@PathVariable Long sessionId) throws java.io.IOException {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"attendance-" + sessionId + ".xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(workbookService.template(sessionId));
    }

    @GetMapping("/my/summary")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<AttendanceService.StudentAttendanceSummaryDto> mySummary(@RequestParam(required = false) Long semesterId) {
        Student s = studentRepository.findByUserId(SecurityUtils.currentUser().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        return ApiResponse.ok(attendanceService.getStudentSummary(s.getId(), semesterId));
    }

    @GetMapping("/my/history")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<List<AttendanceService.AttendanceRecordDto>> myHistory(@RequestParam(required = false) Long semesterId) {
        Student s = studentRepository.findByUserId(SecurityUtils.currentUser().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        return ApiResponse.ok(attendanceService.getStudentHistory(s.getId(), semesterId));
    }

    @GetMapping("/student/{studentId}/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STUDENT', 'PARENT')")
    public ApiResponse<AttendanceService.StudentAttendanceSummaryDto> studentSummary(
            @PathVariable Long studentId, @RequestParam(required = false) Long semesterId) {
        return ApiResponse.ok(attendanceService.getStudentSummary(studentId, semesterId));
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
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STUDENT')")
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
