package com.attendiq.recognition;

import com.attendiq.attendance.AttendanceService;
import com.attendiq.common.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/recognition")
public class RecognitionController {

    private final RecognitionService recognitionService;
    private final AiClientService aiClientService;

    public RecognitionController(RecognitionService recognitionService, AiClientService aiClientService) {
        this.recognitionService = recognitionService;
        this.aiClientService = aiClientService;
    }

    public record ConsentRequest(Long studentId, boolean consented) {}
    public record ChallengeRequest(@NotNull Long lectureSessionId) {}
    public record ConfirmClassRequest(@NotNull Long lectureSessionId,
                                      @NotEmpty @Size(max = 300) List<@NotNull Long> presentStudentIds,
                                      @NotBlank @Size(max = 8192) String previewToken) {}

    @GetMapping("/ai-status")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<JsonNode> aiStatus() {
        return ApiResponse.ok(aiClientService.getStatus());
    }

    @GetMapping("/consent")
    @PreAuthorize("hasAnyRole('ADMIN', 'STUDENT')")
    public ApiResponse<RecognitionService.ConsentStatusDto> getConsent(@RequestParam(required = false) Long studentId) {
        return ApiResponse.ok(recognitionService.getMyConsentStatus(studentId));
    }

    @PostMapping("/consent")
    @PreAuthorize("hasAnyRole('ADMIN', 'STUDENT')")
    public ApiResponse<RecognitionService.ConsentStatusDto> setConsent(
            @Valid @RequestBody ConsentRequest req,
            HttpServletRequest httpRequest
    ) {
        return ApiResponse.ok("Consent updated",
                recognitionService.setConsent(req.studentId(), req.consented(), httpRequest.getRemoteAddr()));
    }

    @DeleteMapping("/biometrics")
    @PreAuthorize("hasAnyRole('ADMIN', 'STUDENT')")
    public ApiResponse<Void> deleteBiometrics(@RequestParam(required = false) Long studentId) {
        recognitionService.deleteMyBiometrics(studentId);
        return ApiResponse.ok("Biometric data deleted", null);
    }

    @PostMapping("/enroll")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<RecognitionService.EnrollmentResultDto> enroll(
            @RequestParam(required = false) Long studentId,
            @RequestParam("images") List<MultipartFile> images
    ) throws Exception {
        return ApiResponse.ok("Face enrolled successfully", recognitionService.enrollStudentFace(studentId, images));
    }

    @PostMapping("/liveness/challenge")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<RecognitionService.LivenessChallengeDto> issueChallenge(@Valid @RequestBody ChallengeRequest req) {
        return ApiResponse.ok(recognitionService.issueLivenessChallenge(req.lectureSessionId()));
    }

    @PostMapping("/live-verify")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<RecognitionService.LiveVerifyResultDto> liveVerify(
            @RequestParam("nonce") @NotBlank String nonce,
            @RequestParam("frames") List<MultipartFile> frames
    ) throws Exception {
        return ApiResponse.ok(recognitionService.verifyLiveAttendance(nonce, frames));
    }

    @PostMapping("/classroom-photo")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<RecognitionService.ClassroomRecognitionPreviewDto> classroomPhoto(
            @RequestParam("lectureSessionId") Long lectureSessionId,
            @RequestParam("image") MultipartFile image,
            @RequestParam(value = "threshold", defaultValue = "0.42") double threshold
    ) throws Exception {
        return ApiResponse.ok(recognitionService.recognizeClassroomPhoto(lectureSessionId, image, threshold));
    }

    @PostMapping("/classroom-confirm")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<AttendanceService.AttendanceRecordDto>> confirmClassroom(
            @Valid @RequestBody ConfirmClassRequest req
    ) {
        return ApiResponse.ok("Confirmed recognized students as PRESENT",
                recognitionService.confirmClassroomMatches(req.lectureSessionId(), req.presentStudentIds(), req.previewToken()));
    }
}
