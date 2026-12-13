package com.attendiq.excuse;

import com.attendiq.common.ApiResponse;
import com.attendiq.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/excuses")
public class ExcuseController {

    private final ExcuseService excuseService;

    public ExcuseController(ExcuseService excuseService) {
        this.excuseService = excuseService;
    }

    public record ReviewExcuseRequest(@NotNull ExcuseRequest.ExcuseStatus status, String comment) {}
    public record ClarificationRequest(@NotBlank String clarification) {}

    @PostMapping
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<ExcuseService.ExcuseDto> submit(
            @RequestParam(required = false) Long lectureSessionId,
            @RequestParam LocalDate startDate,
            @RequestParam LocalDate endDate,
            @RequestParam ExcuseRequest.ExcuseCategory category,
            @RequestParam String explanation,
            @RequestParam(value = "document", required = false) MultipartFile document
    ) {
        return ApiResponse.ok("Excuse request submitted",
                excuseService.submit(lectureSessionId, startDate, endDate, category, explanation, document));
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<List<ExcuseService.ExcuseDto>> myExcuses() {
        return ApiResponse.ok(excuseService.myExcuses());
    }

    @PostMapping("/{id}/clarify")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<ExcuseService.ExcuseDto> clarify(@PathVariable Long id, @Valid @RequestBody ClarificationRequest req) {
        return ApiResponse.ok("Clarification submitted", excuseService.respondClarification(id, req.clarification()));
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<ExcuseService.ExcuseDto> withdraw(@PathVariable Long id) {
        return ApiResponse.ok("Excuse request withdrawn", excuseService.withdraw(id));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<PageResponse<ExcuseService.ExcuseDto>> listForReview(
            @RequestParam(required = false) ExcuseRequest.ExcuseStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ApiResponse.ok(excuseService.listForReview(status, page, size));
    }

    @PostMapping("/{id}/review")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<ExcuseService.ExcuseDto> review(@PathVariable Long id, @Valid @RequestBody ReviewExcuseRequest req) {
        return ApiResponse.ok("Excuse request updated", excuseService.review(id, req.status(), req.comment()));
    }
}
