package com.attendiq.timetable;

import com.attendiq.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class TimetableController {

    private final TimetableService timetableService;
    public TimetableController(TimetableService timetableService) {
        this.timetableService = timetableService;
    }

    public record CreateSlotRequest(
            Long semesterId,
            @NotNull Long classSectionId,
            @NotNull Long subjectId,
            @NotNull Long teacherId,
            Long classroomId,
            int dayOfWeek,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            @NotNull LocalDate effectiveFrom,
            @NotNull LocalDate effectiveTo
    ) {}

    public record GenerateSessionsRequest(@NotNull LocalDate fromDate, @NotNull LocalDate toDate) {}

    public record CreateSpecialSessionRequest(
            @NotNull Long classSectionId,
            @NotNull Long subjectId,
            @NotNull Long teacherId,
            Long classroomId,
            @NotNull LocalDate sessionDate,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            @Size(max = 255) String topic
    ) {}

    public record UpdateSessionStatusRequest(
            @NotNull LectureSession.SessionStatus status,
            LocalDate newDate,
            LocalTime newStartTime,
            LocalTime newEndTime,
            @Size(max = 255) String topic,
            boolean confirmUnmarked,
            @Size(max = 300) String reason
    ) {}

    @GetMapping("/timetable")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STUDENT')")
    public ApiResponse<List<TimetableService.TimetableSlotDto>> getTimetable() {
        return ApiResponse.ok(timetableService.getMyOrAllTimetable());
    }

    @PostMapping("/timetable")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<TimetableService.TimetableSlotDto> createSlot(@Valid @RequestBody CreateSlotRequest req) {
        return ApiResponse.ok("Timetable slot created", timetableService.createSlot(
                req.semesterId(), req.classSectionId(), req.subjectId(), req.teacherId(),
                req.classroomId(), req.dayOfWeek(), req.startTime(), req.endTime(),
                req.effectiveFrom(), req.effectiveTo()));
    }

    @DeleteMapping("/timetable/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> deactivateSlot(@PathVariable Long id) {
        timetableService.deactivateSlot(id);
        return ApiResponse.ok("Timetable slot deactivated", null);
    }

    @GetMapping("/lecture-sessions")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STUDENT')")
    public ApiResponse<List<TimetableService.LectureSessionDto>> listSessions(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "false") boolean upcoming
    ) {
        return ApiResponse.ok(timetableService.listSessions(from, to, upcoming));
    }

    @PostMapping("/lecture-sessions/generate")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Map<String, Integer>> generateSessions(@Valid @RequestBody GenerateSessionsRequest req) {
        int count = timetableService.generateSessions(req.fromDate(), req.toDate());
        return ApiResponse.ok("Generated lecture sessions", Map.of("createdCount", count));
    }

    @PostMapping("/lecture-sessions/special")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<TimetableService.LectureSessionDto> createSpecial(@Valid @RequestBody CreateSpecialSessionRequest req) {
        return ApiResponse.ok("Special lecture session created", timetableService.createSpecialSession(
                req.classSectionId(), req.subjectId(), req.teacherId(), req.classroomId(),
                req.sessionDate(), req.startTime(), req.endTime(), req.topic()));
    }

    @PatchMapping("/lecture-sessions/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<TimetableService.LectureSessionDto> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateSessionStatusRequest req
    ) {
        return ApiResponse.ok("Session updated", timetableService.updateSessionStatus(
                id, req.status(), req.newDate(), req.newStartTime(), req.newEndTime(), req.topic(),
                req.confirmUnmarked(), req.reason()));
    }
}
