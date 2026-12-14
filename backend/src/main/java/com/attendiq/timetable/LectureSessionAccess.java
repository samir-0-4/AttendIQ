package com.attendiq.timetable;

import com.attendiq.attendance.AttendanceStatus;
import com.attendiq.common.BusinessException;
import com.attendiq.common.ForbiddenException;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.notification.HolidayRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.teacher.TeacherAssignmentRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

@Service
public class LectureSessionAccess {
    private final LectureSessionRepository sessions;
    private final StudentEnrollmentRepository enrollments;
    private final TeacherAssignmentRepository assignments;
    private final InstitutionSettingsRepository settings;
    private final HolidayRepository holidays;

    public LectureSessionAccess(LectureSessionRepository sessions, StudentEnrollmentRepository enrollments,
                                TeacherAssignmentRepository assignments, InstitutionSettingsRepository settings,
                                HolidayRepository holidays) {
        this.sessions = sessions;
        this.enrollments = enrollments;
        this.assignments = assignments;
        this.settings = settings;
        this.holidays = holidays;
    }

    public LectureSession lockSession(Long sessionId, Long institutionId) {
        return sessions.lockByIdAndInstitutionId(sessionId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));
    }

    public void requireStaff(LectureSession session) {
        var caller = SecurityUtils.currentUser();
        if (session.getInstitution().getId().equals(caller.getInstitutionId())
                && (caller.getRole() == Role.ADMIN || canManageAsTeacher(session))) {
            return;
        }
        throw new ForbiddenException("This lecture is outside your assigned teaching responsibility.");
    }

    public boolean canManageAsTeacher(LectureSession session) {
        var caller = SecurityUtils.currentUser();
        return caller.getRole() == Role.TEACHER
                && caller.getInstitutionId().equals(session.getInstitution().getId())
                && caller.getId().equals(session.getTeacher().getUser().getId())
                && isTeacherAssigned(session);
    }

    boolean isTeacherAssigned(LectureSession session) {
        return assignments.hasTeachingAssignment(session.getInstitution().getId(), session.getTeacher().getId(),
                session.getSubject().getId(), session.getClassSection().getId(), session.getSessionDate());
    }

    public void requireStudentCheckIn(LectureSession session, Student student) {
        var caller = SecurityUtils.currentUser();
        if (caller.getRole() != Role.STUDENT || !student.getUser().getId().equals(caller.getId())
                || !student.getInstitution().getId().equals(session.getInstitution().getId())
                || !enrollments.existsByStudentIdAndClassSectionIdAndStatus(
                        student.getId(), session.getClassSection().getId(), "ACTIVE")
                || !enrollments.isEnrolledOn(caller.getInstitutionId(), student.getId(),
                        session.getClassSection().getId(), session.getSessionDate())) {
            throw new ForbiddenException("You are not enrolled in this lecture.");
        }
        requireOpenCheckIn(session);
    }

    public void requireOpenCheckIn(LectureSession session) {
        if (!isAcceptingCheckIns(session)) {
            throw new BusinessException("This lecture is not accepting check-ins.");
        }
    }

    public boolean isAcceptingCheckIns(LectureSession session) {
        return session.getStatus() == LectureSession.SessionStatus.OPEN
                && Instant.now().isBefore(endsAt(session)) && !isHoliday(session);
    }

    public AttendanceStatus checkInStatus(LectureSession session, Instant checkedInAt) {
        int graceMinutes = policy(session.getInstitution().getId()).getLateWindowMinutes();
        return checkedInAt.isAfter(startsAt(session).plus(graceMinutes, ChronoUnit.MINUTES))
                ? AttendanceStatus.LATE : AttendanceStatus.PRESENT;
    }

    void requireOpeningWindow(LectureSession session, Instant now, InstitutionSettings policy) {
        if (now.isBefore(startsAt(session).minus(policy.getEarlyOpeningMinutes(), ChronoUnit.MINUTES))
                || !now.isBefore(endsAt(session)) || isHoliday(session)) {
            throw new BusinessException("This lecture is outside its opening window.");
        }
    }

    public boolean isFinalized(LectureSession session) {
        return session.getStatus() == LectureSession.SessionStatus.CLOSED
                && !session.getSessionDate().isAfter(today(session)) && !isHoliday(session);
    }

    public LocalDate today(LectureSession session) {
        return LocalDate.now(ZoneId.of(session.getInstitution().getTimezone()));
    }

    public Instant startsAt(LectureSession session) {
        return session.getSessionDate().atTime(session.getStartTime())
                .atZone(ZoneId.of(session.getInstitution().getTimezone())).toInstant();
    }

    public Instant endsAt(LectureSession session) {
        return session.getSessionDate().atTime(session.getEndTime())
                .atZone(ZoneId.of(session.getInstitution().getTimezone())).toInstant();
    }

    public boolean isHoliday(LectureSession session) {
        return holidays.existsByInstitutionIdAndHolidayDate(session.getInstitution().getId(), session.getSessionDate());
    }

    public InstitutionSettings policy(Long institutionId) {
        return settings.findByInstitutionId(institutionId).orElseGet(InstitutionSettings::new);
    }
}
