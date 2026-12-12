package com.attendiq.notification;

import com.attendiq.user.User;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "notification_preferences")
public class NotificationPreference {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "in_app_enabled", nullable = false)
    private boolean inAppEnabled = true;

    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled = true;

    @Column(name = "low_attendance_alerts", nullable = false)
    private boolean lowAttendanceAlerts = true;

    @Column(name = "excuse_updates", nullable = false)
    private boolean excuseUpdates = true;

    @Column(name = "timetable_changes", nullable = false)
    private boolean timetableChanges = true;

    @Column(name = "emergency_alerts", nullable = false)
    private boolean emergencyAlerts = true;

    @Column(name = "weekly_summary", nullable = false)
    private boolean weeklySummary = false;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public boolean isInAppEnabled() { return inAppEnabled; }
    public void setInAppEnabled(boolean inAppEnabled) { this.inAppEnabled = inAppEnabled; }
    public boolean isEmailEnabled() { return emailEnabled; }
    public void setEmailEnabled(boolean emailEnabled) { this.emailEnabled = emailEnabled; }
    public boolean isLowAttendanceAlerts() { return lowAttendanceAlerts; }
    public void setLowAttendanceAlerts(boolean lowAttendanceAlerts) { this.lowAttendanceAlerts = lowAttendanceAlerts; }
    public boolean isExcuseUpdates() { return excuseUpdates; }
    public void setExcuseUpdates(boolean excuseUpdates) { this.excuseUpdates = excuseUpdates; }
    public boolean isTimetableChanges() { return timetableChanges; }
    public void setTimetableChanges(boolean timetableChanges) { this.timetableChanges = timetableChanges; }
    public boolean isEmergencyAlerts() { return emergencyAlerts; }
    public void setEmergencyAlerts(boolean emergencyAlerts) { this.emergencyAlerts = emergencyAlerts; }
    public boolean isWeeklySummary() { return weeklySummary; }
    public void setWeeklySummary(boolean weeklySummary) { this.weeklySummary = weeklySummary; }
}
