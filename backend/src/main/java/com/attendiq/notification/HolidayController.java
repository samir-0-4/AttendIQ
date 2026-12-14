package com.attendiq.notification;

import com.attendiq.audit.AuditService;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.ConflictException;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/holidays")
public class HolidayController {

    private final HolidayRepository holidayRepository;
    private final InstitutionRepository institutionRepository;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public HolidayController(HolidayRepository holidayRepository,
                             InstitutionRepository institutionRepository,
                             NotificationService notificationService,
                             AuditService auditService) {
        this.holidayRepository = holidayRepository;
        this.institutionRepository = institutionRepository;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    public record HolidayDto(Long id, LocalDate holidayDate, String title, String description, Holiday.HolidayType holidayType) {}
    public record CreateHolidayRequest(@NotNull LocalDate holidayDate, @NotBlank String title, String description, Holiday.HolidayType holidayType) {}

    @GetMapping
    public ApiResponse<List<HolidayDto>> list() {
        return ApiResponse.ok(holidayRepository.findByInstitutionIdOrderByHolidayDateDesc(SecurityUtils.currentInstitutionId())
                .stream().map(h -> new HolidayDto(h.getId(), h.getHolidayDate(), h.getTitle(), h.getDescription(), h.getHolidayType())).toList());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<HolidayDto> create(@Valid @RequestBody CreateHolidayRequest req) {
        var user = SecurityUtils.currentUser();
        if (holidayRepository.existsByInstitutionIdAndHolidayDate(user.getInstitutionId(), req.holidayDate())) {
            throw new ConflictException("A holiday is already declared on " + req.holidayDate());
        }
        Institution inst = institutionRepository.findById(user.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));

        Holiday h = new Holiday();
        h.setInstitution(inst);
        h.setHolidayDate(req.holidayDate());
        h.setTitle(req.title().trim());
        h.setDescription(req.description());
        h.setHolidayType(req.holidayType() != null ? req.holidayType() : Holiday.HolidayType.PUBLIC);
        h.setCreatedByUserId(user.getId());
        h = holidayRepository.save(h);

        notificationService.notifyInstitutionUsers(inst.getId(), "ALL", "HOLIDAY",
                "Holiday Declared: " + h.getTitle(),
                "Date: " + h.getHolidayDate() + (h.getDescription() != null ? " — " + h.getDescription() : ""),
                "/calendar");
        auditService.log("HOLIDAY_CREATED", "HOLIDAY", String.valueOf(h.getId()), "SUCCESS",
                h.getHolidayDate() + " - " + h.getTitle());
        return ApiResponse.ok("Holiday declared", new HolidayDto(h.getId(), h.getHolidayDate(), h.getTitle(), h.getDescription(), h.getHolidayType()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<Void> delete(@PathVariable Long id) {
        Holiday h = holidayRepository.findByIdAndInstitutionId(id, SecurityUtils.currentInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Holiday not found"));
        holidayRepository.delete(h);
        auditService.log("HOLIDAY_DELETED", "HOLIDAY", String.valueOf(id), "SUCCESS", h.getTitle());
        return ApiResponse.ok("Holiday deleted", null);
    }
}
