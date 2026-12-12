package com.attendiq.notification;

import com.attendiq.config.AttendIQProperties;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final Optional<JavaMailSender> mailSender;
    private final AttendIQProperties properties;

    public NotificationService(NotificationRepository notificationRepository,
                               NotificationPreferenceRepository preferenceRepository,
                               UserRepository userRepository,
                               SimpMessagingTemplate messagingTemplate,
                               Optional<JavaMailSender> mailSender,
                               AttendIQProperties properties) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.userRepository = userRepository;
        this.messagingTemplate = messagingTemplate;
        this.mailSender = mailSender;
        this.properties = properties;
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

        if (allowEmail) {
            sendEmailAsync(user.getEmail(), title, message);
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

    @Async
    public void sendEmailAsync(String to, String subject, String body) {
        if (!properties.getMail().isEnabled() || mailSender.isEmpty() || to == null || to.isBlank()) {
            return;
        }
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(properties.getMail().getFrom());
                msg.setTo(to);
                msg.setSubject("[AttendIQ] " + subject);
                msg.setText(body);
                mailSender.get().send(msg);
                return;
            } catch (Exception ex) {
                log.warn("Email send attempt {} failed for {}: {}", attempt, to, ex.getMessage());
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
