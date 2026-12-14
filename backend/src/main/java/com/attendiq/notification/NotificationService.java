package com.attendiq.notification;

import com.attendiq.auth.AccountMailService;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final ApplicationEventPublisher events;
    private final AccountMailService mail;

    public NotificationService(NotificationRepository notificationRepository,
                               NotificationPreferenceRepository preferenceRepository,
                               UserRepository userRepository,
                               SimpMessagingTemplate messagingTemplate,
                               ApplicationEventPublisher events,
                               AccountMailService mail) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.userRepository = userRepository;
        this.messagingTemplate = messagingTemplate;
        this.events = events;
        this.mail = mail;
    }

    @Transactional
    public void notifyUser(User user, String category, String title, String message, String linkUrl, String dedupKey) {
        if (dedupKey != null && notificationRepository.existsByUserIdAndDedupKey(user.getId(), dedupKey)) {
            return;
        }
        NotificationPreference prefs = preferenceRepository.findByUserId(user.getId()).orElse(null);
        boolean allowInApp = prefs == null || prefs.isInAppEnabled();
        boolean allowEmail = prefs == null || prefs.isEmailEnabled();

        if (!categoryAllowed(prefs, category)) {
            return;
        }

        if (allowInApp) {
            Notification n = new Notification();
            n.setInstitution(user.getInstitution());
            n.setUser(user);
            n.setCategory(category);
            n.setTitle(title);
            n.setMessage(message);
            n.setLinkUrl(linkUrl);
            n.setDedupKey(dedupKey);
            n = notificationRepository.save(n);

            try {
                messagingTemplate.convertAndSendToUser(
                        user.getEmail(),
                        "/queue/notifications",
                        Map.of(
                                "id", n.getId(),
                                "category", category,
                                "title", title,
                                "message", message,
                                "linkUrl", linkUrl != null ? linkUrl : "",
                                "createdAt", n.getCreatedAt().toString()
                        )
                );
            } catch (Exception ex) {
                log.debug("WebSocket push skipped for {}: {}", user.getEmail(), ex.getMessage());
            }
        }

        if (allowEmail && user.isEmailVerified() && user.isEnabled() && !user.isArchived() && mail.available()) {
            events.publishEvent(new NotificationEmailDelivery.Request(user.getEmail(), title, message));
        }
    }

    @Transactional
    public void notifyInstitutionUsers(Long institutionId, String targetRole, String category,
                                       String title, String message, String linkUrl) {
        List<User> users = userRepository.findByInstitutionId(institutionId, PageRequest.of(0, 500)).getContent();
        for (User u : users) {
            if ("ALL".equalsIgnoreCase(targetRole) || u.getRole().name().equalsIgnoreCase(targetRole)) {
                notifyUser(u, category, title, message, linkUrl, null);
            }
        }
    }

    private static boolean categoryAllowed(NotificationPreference prefs, String category) {
        if (prefs == null) return true;
        return switch (category) {
            case "LOW_ATTENDANCE", "ABSENCE_ALERT" -> prefs.isLowAttendanceAlerts();
            case "EXCUSE_UPDATE", "CORRECTION_UPDATE" -> prefs.isExcuseUpdates();
            case "TIMETABLE_CHANGE", "LECTURE_CANCELLED" -> prefs.isTimetableChanges();
            case "EMERGENCY", "HOLIDAY" -> prefs.isEmergencyAlerts();
            case "WEEKLY_SUMMARY" -> prefs.isWeeklySummary();
            default -> true;
        };
    }

    @Transactional
    public void markRead(Long notificationId, Long userId) {
        notificationRepository.findByIdAndUserId(notificationId, userId).ifPresent(n -> {
            n.setRead(true);
            n.setReadAt(Instant.now());
            notificationRepository.save(n);
        });
    }
}
