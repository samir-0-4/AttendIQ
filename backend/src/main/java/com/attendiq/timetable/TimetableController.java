package com.attendiq.timetable;

import com.attendiq.common.ApiResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class TimetableController {

    private final TimetableService timetableService;
    private final TimetableRepository timetableRepository;

    public TimetableController(TimetableService timetableService, TimetableRepository timetableRepository) {
        this.timetableService = timetableService;
        this.timetableRepository = timetableRepository;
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
            Long teacherId,
            Long classroomId,
            @NotNull LocalDate sessionDate,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            String topic
    ) {}

    public record UpdateSessionStatusRequest(
            @NotNull LectureSession.SessionStatus status,
            LocalDate newDate,
            LocalTime newStartTime,
            LocalTime newEndTime,
            String topic
    ) {}

    @GetMapping("/timetable")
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
    @Transactional
    public ApiResponse<Void> deactivateSlot(@PathVariable Long id) {
        Timetable t = timetableRepository.findByIdAndInstitutionId(id, SecurityUtils.currentInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Timetable slot not found"));
        t.setActive(false);
        timetableRepository.save(t);
        return ApiResponse.ok("Timetable slot deactivated", null);
    }

    @GetMapping("/lecture-sessions")
    public ApiResponse<List<TimetableService.LectureSessionDto>> listSessions(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to
    ) {
        return ApiResponse.ok(timetableService.listSessions(from, to));
    }

    @PostMapping("/lecture-sessions/generate")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<Map<String, Integer>> generateSessions(@Valid @RequestBody GenerateSessionsRequest req) {
        int count = timetableService.generateSessions(req.fromDate(), req.toDate());
        return ApiResponse.ok("Generated lecture sessions", Map.of("createdCount", count));
    }

    @PostMapping("/lecture-sessions/special")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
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
                id, req.status(), req.newDate(), req.newStartTime(), req.newEndTime(), req.topic()));
    }
}
