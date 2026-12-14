package com.attendiq.notification;

import com.attendiq.common.ApiResponse;
import com.attendiq.common.PageResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.security.SecurityUtils;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;

    public NotificationController(NotificationRepository notificationRepository,
                                  NotificationPreferenceRepository preferenceRepository,
                                  NotificationService notificationService,
                                  UserRepository userRepository) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.notificationService = notificationService;
        this.userRepository = userRepository;
    }

    public record NotificationDto(Long id, String category, String title, String message, String linkUrl, boolean read, Instant createdAt) {}
    public record PreferenceDto(boolean inAppEnabled, boolean emailEnabled, boolean lowAttendanceAlerts, boolean excuseUpdates, boolean timetableChanges, boolean emergencyAlerts, boolean weeklySummary) {}

    @GetMapping
    public ApiResponse<PageResponse<NotificationDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Long userId = SecurityUtils.currentUser().getId();
        var p = notificationRepository.findByUserIdOrderByCreatedAtDesc(
                userId, PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size))));
        return ApiResponse.ok(PageResponse.from(p.map(n -> new NotificationDto(
                n.getId(), n.getCategory(), n.getTitle(), n.getMessage(), n.getLinkUrl(), n.isRead(), n.getCreatedAt()))));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Long>> unreadCount() {
        long count = notificationRepository.countByUserIdAndReadFalse(SecurityUtils.currentUser().getId());
        return ApiResponse.ok(Map.of("unreadCount", count));
    }

    @PostMapping("/{id}/read")
    public ApiResponse<Void> markRead(@PathVariable Long id) {
        notificationService.markRead(id, SecurityUtils.currentUser().getId());
        return ApiResponse.ok("Marked as read", null);
    }

    @PostMapping("/read-all")
    @Transactional
    public ApiResponse<Void> markAllRead() {
        notificationRepository.markAllAsRead(SecurityUtils.currentUser().getId(), Instant.now());
        return ApiResponse.ok("All notifications marked as read", null);
    }

    @GetMapping("/preferences")
    public ApiResponse<PreferenceDto> getPreferences() {
        Long userId = SecurityUtils.currentUser().getId();
        NotificationPreference pref = preferenceRepository.findByUserId(userId).orElseGet(() -> new NotificationPreference());
        return ApiResponse.ok(new PreferenceDto(pref.isInAppEnabled(), pref.isEmailEnabled(),
                pref.isLowAttendanceAlerts(), pref.isExcuseUpdates(), pref.isTimetableChanges(),
                pref.isEmergencyAlerts(), pref.isWeeklySummary()));
    }

    @PutMapping("/preferences")
    @Transactional
    public ApiResponse<PreferenceDto> updatePreferences(@RequestBody PreferenceDto req) {
        Long userId = SecurityUtils.currentUser().getId();
        User user = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        NotificationPreference pref = preferenceRepository.findByUserId(userId).orElseGet(() -> {
            NotificationPreference np = new NotificationPreference();
            np.setUser(user);
            return np;
        });
        pref.setInAppEnabled(req.inAppEnabled());
        pref.setEmailEnabled(req.emailEnabled());
        pref.setLowAttendanceAlerts(req.lowAttendanceAlerts());
        pref.setExcuseUpdates(req.excuseUpdates());
        pref.setTimetableChanges(req.timetableChanges());
        pref.setEmergencyAlerts(req.emergencyAlerts());
        pref.setWeeklySummary(req.weeklySummary());
        preferenceRepository.save(pref);
        return ApiResponse.ok("Notification preferences saved", req);
    }
}
