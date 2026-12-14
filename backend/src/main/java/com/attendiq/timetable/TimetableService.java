package com.attendiq.timetable;

import com.attendiq.academic.CampusSetupService;
import com.attendiq.attendance.AttendanceMethod;
import com.attendiq.attendance.AttendanceRecord;
import com.attendiq.attendance.AttendanceRecordRepository;
import com.attendiq.attendance.AttendanceStatus;
import com.attendiq.attendance.QrChallengeRepository;
import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.course.*;
import com.attendiq.department.SemesterRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.notification.HolidayRepository;
import com.attendiq.notification.NotificationService;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollment;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherAssignmentRepository;
import com.attendiq.teacher.TeacherRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Objects;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class TimetableService {

    private final TimetableRepository timetableRepository;
    private final LectureSessionRepository sessionRepository;
    private final InstitutionRepository institutionRepository;
    private final ClassSectionRepository sectionRepository;
    private final SubjectRepository subjectRepository;
    private final TeacherRepository teacherRepository;
    private final ClassroomRepository classroomRepository;
    private final SemesterRepository semesterRepository;
    private final StudentRepository studentRepository;
    private final StudentEnrollmentRepository enrollmentRepository;
    private final HolidayRepository holidayRepository;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final CampusSetupService campusSetup;
    private final TeacherAssignmentRepository assignments;
    private final LectureSessionAccess access;
    private final AttendanceRecordRepository attendance;
    private final QrChallengeRepository qrChallenges;

    public TimetableService(TimetableRepository timetableRepository,
                            LectureSessionRepository sessionRepository,
                            InstitutionRepository institutionRepository,
                            ClassSectionRepository sectionRepository,
                            SubjectRepository subjectRepository,
                            TeacherRepository teacherRepository,
                            ClassroomRepository classroomRepository,
                            SemesterRepository semesterRepository,
                            StudentRepository studentRepository,
                            StudentEnrollmentRepository enrollmentRepository,
                            HolidayRepository holidayRepository,
                            NotificationService notificationService,
                            AuditService auditService, CampusSetupService campusSetup,
                            TeacherAssignmentRepository assignments, LectureSessionAccess access,
                            AttendanceRecordRepository attendance, QrChallengeRepository qrChallenges) {
        this.timetableRepository = timetableRepository;
        this.sessionRepository = sessionRepository;
        this.institutionRepository = institutionRepository;
        this.sectionRepository = sectionRepository;
        this.subjectRepository = subjectRepository;
        this.teacherRepository = teacherRepository;
        this.classroomRepository = classroomRepository;
        this.semesterRepository = semesterRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.holidayRepository = holidayRepository;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.campusSetup = campusSetup;
        this.assignments = assignments;
        this.access = access;
        this.attendance = attendance;
        this.qrChallenges = qrChallenges;
    }

    public record TimetableSlotDto(
            Long id, Long classSectionId, String classSectionName,
            Long subjectId, String subjectCode, String subjectName,
            Long teacherId, String teacherName,
            Long classroomId, String classroomCode,
            int dayOfWeek, LocalTime startTime, LocalTime endTime,
            LocalDate effectiveFrom, LocalDate effectiveTo, boolean active
    ) {}

    public record LectureSessionDto(
            Long id, Long classSectionId, String classSectionName,
            Long subjectId, String subjectCode, String subjectName,
            Long teacherId, String teacherName,
            Long classroomId, String classroomCode,
            LocalDate sessionDate, LocalTime startTime, LocalTime endTime,
            LectureSession.SessionStatus status, LectureSession.SessionType sessionType,
            String topic, Instant openedAt, Instant closedAt, boolean checkInAvailable
    ) {}

    @Transactional
    public TimetableSlotDto createSlot(Long semesterId, Long classSectionId, Long subjectId, Long teacherId,
                                       Long classroomId, int dayOfWeek, LocalTime startTime, LocalTime endTime,
                                       LocalDate effectiveFrom, LocalDate effectiveTo) {
        if (!startTime.isBefore(endTime)) {
            throw new BusinessException("Start time must be before end time.");
        }
        if (effectiveFrom.isAfter(effectiveTo)) {
            throw new BusinessException("Effective start date must be before end date.");
        }
        if (dayOfWeek < 1 || dayOfWeek > 7) {
            throw new BusinessException("Day of week must be between 1 (Monday) and 7 (Sunday).");
        }
        DayOfWeek weekday = DayOfWeek.of(dayOfWeek);
        if (effectiveFrom.with(TemporalAdjusters.nextOrSame(weekday)).isAfter(effectiveTo)) {
            throw new BusinessException("The selected weekday does not occur within the timetable dates.");
        }

        Long instId = requireAdmin();
        Institution inst = lockInstitution(instId);
        campusSetup.requireAttendanceStructure(instId);
        ClassSection section = sectionRepository.findByIdAndInstitutionId(classSectionId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Class section not found"));
        Subject subject = subjectRepository.findByIdAndInstitutionId(subjectId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Subject not found"));
        Teacher teacher = teacherRepository.findByIdAndInstitutionId(teacherId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found"));
        Classroom classroom = classroomId != null
                ? classroomRepository.findByIdAndInstitutionId(classroomId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Classroom not found"))
                : null;
        validateResources(section, subject, classroom);
        var semester = semesterId == null ? section.getSemester() : semesterRepository
                .findByIdAndInstitutionId(semesterId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Semester not found"));
        if (semester == null || section.getSemester() == null
                || !semester.getId().equals(section.getSemester().getId())) {
            throw new BusinessException("Select the semester assigned to this section.");
        }
        if (effectiveFrom.isBefore(semester.getStartDate()) || effectiveTo.isAfter(semester.getEndDate())) {
            throw new BusinessException("The timetable dates must be within the section semester.");
        }
        requireAssignment(instId, teacher, subject, section, effectiveFrom);
        requireAssignment(instId, teacher, subject, section, effectiveTo);

        List<Timetable> sameDaySlots = timetableRepository.findByInstitutionIdAndDayOfWeekAndActiveTrue(instId, dayOfWeek);
        for (Timetable existing : sameDaySlots) {
            LocalDate firstCommonDate = existing.getEffectiveFrom().isAfter(effectiveFrom)
                    ? existing.getEffectiveFrom() : effectiveFrom;
            LocalDate lastCommonDate = existing.getEffectiveTo().isBefore(effectiveTo)
                    ? existing.getEffectiveTo() : effectiveTo;
            boolean datesOverlap = !firstCommonDate.with(TemporalAdjusters.nextOrSame(weekday)).isAfter(lastCommonDate);
            boolean timesOverlap = existing.getStartTime().isBefore(endTime)
                    && startTime.isBefore(existing.getEndTime());
            if (!datesOverlap || !timesOverlap) continue;

            if (existing.getTeacher().getId().equals(teacher.getId())) {
                throw new ConflictException("Schedule conflict: Teacher is already booked during this time slot.");
            }
            if (existing.getClassSection().getId().equals(section.getId())) {
                throw new ConflictException("Schedule conflict: Class section already has a lecture during this time slot.");
            }
            if (classroom != null && existing.getClassroom() != null
                    && existing.getClassroom().getId().equals(classroom.getId())) {
                throw new ConflictException("Schedule conflict: Classroom " + classroom.getRoomCode() + " is occupied during this time slot.");
            }
        }

        Timetable t = new Timetable();
        t.setInstitution(inst);
        t.setSemester(semester);
        t.setClassSection(section);
        t.setSubject(subject);
        t.setTeacher(teacher);
        t.setClassroom(classroom);
        t.setDayOfWeek(dayOfWeek);
        t.setStartTime(startTime);
        t.setEndTime(endTime);
        t.setEffectiveFrom(effectiveFrom);
        t.setEffectiveTo(effectiveTo);
        t.setActive(true);
        t = timetableRepository.save(t);

        auditService.log("TIMETABLE_SLOT_CREATED", "TIMETABLE", String.valueOf(t.getId()), "SUCCESS",
                section.getName() + " " + subject.getCode() + " day=" + dayOfWeek);
        return toSlotDto(t);
    }

    @Transactional
    public void deactivateSlot(Long slotId) {
        Long institutionId = requireAdmin();
        lockInstitution(institutionId);
        Timetable slot = timetableRepository.findByIdAndInstitutionId(slotId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Timetable slot not found"));
        slot.setActive(false);
        auditService.log("TIMETABLE_SLOT_DEACTIVATED", "TIMETABLE", slotId.toString(), "SUCCESS", null);
    }

    @Transactional(readOnly = true)
    public List<TimetableSlotDto> getMyOrAllTimetable() {
        var principal = SecurityUtils.currentUser();
        List<Timetable> slots;
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            LocalDate today = institutionToday(principal.getInstitutionId());
            slots = timetableRepository.findByTeacherIdAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(teacher.getId())
                    .stream().filter(slot -> !slot.getEffectiveTo().isBefore(today))
                    .filter(slot -> assignments.hasTeachingAssignment(principal.getInstitutionId(), teacher.getId(),
                            slot.getSubject().getId(), slot.getClassSection().getId(),
                            today.isBefore(slot.getEffectiveFrom()) ? slot.getEffectiveFrom() : today))
                    .toList();
        } else if (principal.getRole() == Role.STUDENT) {
            Student student = studentRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
            LocalDate today = institutionToday(principal.getInstitutionId());
            List<Long> sectionIds = enrollmentRepository.findByStudentIdAndStatus(student.getId(), "ACTIVE")
                    .stream().filter(enrollment -> enrollment.isEffectiveOn(today))
                    .map(e -> e.getClassSection().getId()).toList();
            slots = sectionIds.isEmpty() ? List.of()
                    : timetableRepository.findByClassSectionIdInAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(sectionIds);
        } else if (principal.getRole() == Role.ADMIN) {
            slots = timetableRepository.findByInstitutionIdAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(principal.getInstitutionId());
        } else {
            throw new ForbiddenException("Timetable access requires an academic role.");
        }
        return slots.stream().map(TimetableService::toSlotDto).toList();
    }

    @Transactional
    public int generateSessions(LocalDate fromDate, LocalDate toDate) {
        validateRange(fromDate, toDate);
        Long instId = requireAdmin();
        lockInstitution(instId);
        campusSetup.requireAttendanceStructure(instId);
        List<Timetable> slots = timetableRepository.findByInstitutionIdAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(instId);
        var holidays = holidayRepository.findByInstitutionIdAndHolidayDateBetween(instId, fromDate, toDate)
                .stream().map(h -> h.getHolidayDate()).collect(java.util.stream.Collectors.toSet());

        int created = 0;
        for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
            if (holidays.contains(d)) continue;
            int dow = d.getDayOfWeek().getValue();
            for (Timetable slot : slots) {
                if (slot.getDayOfWeek() != dow) continue;
                if (d.isBefore(slot.getEffectiveFrom()) || d.isAfter(slot.getEffectiveTo())) continue;
                if (slot.getTeacher().getEmploymentStatus() == Teacher.EmploymentStatus.FORMER) continue;
                if (sessionRepository.existsByTimetableIdAndGeneratedForDate(slot.getId(), d)) continue;
                requireAssignment(instId, slot.getTeacher(), slot.getSubject(), slot.getClassSection(), d);
                requireAvailable(instId, null, slot.getClassSection(), slot.getTeacher(), slot.getClassroom(),
                        d, slot.getStartTime(), slot.getEndTime());

                LectureSession s = new LectureSession();
                s.setInstitution(slot.getInstitution());
                s.setTimetable(slot);
                s.setGeneratedForDate(d);
                s.setClassSection(slot.getClassSection());
                s.setSubject(slot.getSubject());
                s.setTeacher(slot.getTeacher());
                s.setClassroom(slot.getClassroom());
                s.setSessionDate(d);
                s.setStartTime(slot.getStartTime());
                s.setEndTime(slot.getEndTime());
                s.setStatus(LectureSession.SessionStatus.SCHEDULED);
                s.setSessionType(LectureSession.SessionType.REGULAR);
                sessionRepository.save(s);
                created++;
            }
        }
        auditService.log("LECTURE_SESSIONS_GENERATED", "LECTURE_SESSION", null, "SUCCESS",
                "Generated " + created + " sessions from " + fromDate + " to " + toDate);
        return created;
    }

    @Transactional
    public LectureSessionDto createSpecialSession(Long classSectionId, Long subjectId, Long teacherId, Long classroomId,
                                                  LocalDate sessionDate, LocalTime startTime, LocalTime endTime, String topic) {
        Long instId = requireAdmin();
        Institution inst = lockInstitution(instId);
        campusSetup.requireAttendanceStructure(instId);
        validateTimes(startTime, endTime);
        if (holidayRepository.existsByInstitutionIdAndHolidayDate(instId, sessionDate)) {
            throw new BusinessException("Cannot schedule a lecture on a declared holiday (" + sessionDate + ").");
        }
        ClassSection section = sectionRepository.findByIdAndInstitutionId(classSectionId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Class section not found"));
        Subject subject = subjectRepository.findByIdAndInstitutionId(subjectId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Subject not found"));
        Teacher teacher = teacherRepository.findByIdAndInstitutionId(teacherId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher not found"));
        Classroom classroom = classroomId != null
                ? classroomRepository.findByIdAndInstitutionId(classroomId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Classroom not found"))
                : null;
        validateResources(section, subject, classroom);
        validateSemesterDate(section, sessionDate);
        requireAssignment(instId, teacher, subject, section, sessionDate);
        requireAvailable(instId, null, section, teacher, classroom, sessionDate, startTime, endTime);
        requireNoWeeklyReservation(instId, null, section, teacher, classroom, sessionDate, startTime, endTime);

        LectureSession s = new LectureSession();
        s.setInstitution(inst);
        s.setClassSection(section);
        s.setSubject(subject);
        s.setTeacher(teacher);
        s.setClassroom(classroom);
        s.setSessionDate(sessionDate);
        s.setStartTime(startTime);
        s.setEndTime(endTime);
        s.setSessionType(LectureSession.SessionType.SPECIAL);
        s.setStatus(LectureSession.SessionStatus.SCHEDULED);
        s.setTopic(topic);
        s = sessionRepository.save(s);

        auditService.log("SPECIAL_SESSION_CREATED", "LECTURE_SESSION", String.valueOf(s.getId()), "SUCCESS",
                subject.getCode() + " on " + sessionDate);
        return toSessionDto(s);
    }

    @Transactional(readOnly = true)
    public List<LectureSessionDto> listSessions(LocalDate from, LocalDate to) {
        return listSessions(from, to, false);
    }

    @Transactional(readOnly = true)
    public List<LectureSessionDto> listSessions(LocalDate from, LocalDate to, boolean upcomingOnly) {
        var principal = SecurityUtils.currentUser();
        LocalDate today = institutionToday(principal.getInstitutionId());
        LocalDate start = from != null ? from : (upcomingOnly ? today : today.minusDays(7));
        LocalDate end = to != null ? to : today.plusDays(14);
        validateRange(start, end);

        List<LectureSession> sessions;
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            sessions = sessionRepository.findByTeacherIdAndSessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                    teacher.getId(), start, end).stream().filter(access::canManageAsTeacher).toList();
        } else if (principal.getRole() == Role.STUDENT) {
            Student student = studentRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
            var history = enrollmentRepository.findByStudentIdAndInstitutionId(student.getId(), principal.getInstitutionId());
            List<Long> sectionIds = history.stream().map(e -> e.getClassSection().getId()).distinct().toList();
            sessions = sectionIds.isEmpty() ? List.of()
                    : sessionRepository.findByClassSectionIdInAndSessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                    sectionIds, start, end).stream()
                    .filter(session -> history.stream().anyMatch(enrollment ->
                            enrollment.getClassSection().getId().equals(session.getClassSection().getId())
                                    && enrollment.isEffectiveOn(session.getSessionDate())))
                    .toList();
        } else if (principal.getRole() == Role.ADMIN) {
            sessions = sessionRepository.findByInstitutionIdAndSessionDateBetweenOrderBySessionDateDescStartTimeAsc(
                    principal.getInstitutionId(), start, end, PageRequest.of(0, 200)).getContent();
        } else {
            throw new ForbiddenException("Lecture session access requires an academic role.");
        }
        return sessions.stream().map(this::toSessionDto).toList();
    }

    @Transactional
    public LectureSessionDto updateSessionStatus(Long sessionId, LectureSession.SessionStatus newStatus,
                                                 LocalDate newDate, LocalTime newStart, LocalTime newEnd, String topic,
                                                 boolean confirmUnmarked, String reason) {
        var principal = SecurityUtils.currentUser();
        if (newStatus == LectureSession.SessionStatus.RESCHEDULED) lockInstitution(requireAdmin());
        LectureSession session = access.lockSession(sessionId, principal.getInstitutionId());
        access.requireStaff(session);
        Instant now = Instant.now();
        var oldStatus = session.getStatus();
        String auditReason = null;

        if (newStatus == LectureSession.SessionStatus.OPEN) {
            campusSetup.requireAttendanceStructure(principal.getInstitutionId());
            validateResources(session.getClassSection(), session.getSubject(), session.getClassroom());
            requireAssignment(principal.getInstitutionId(), session.getTeacher(), session.getSubject(),
                    session.getClassSection(), session.getSessionDate());
            if (oldStatus == LectureSession.SessionStatus.CLOSED) {
                requireAdmin();
                auditReason = requireReason(reason);
                session.setClosedAt(null);
                qrChallenges.revokeActiveBySessionId(session.getId());
            } else {
                requireStatus(oldStatus, LectureSession.SessionStatus.SCHEDULED, LectureSession.SessionStatus.RESCHEDULED);
                access.requireOpeningWindow(session, now, access.policy(principal.getInstitutionId()));
            }
            session.setStatus(newStatus);
            session.setOpenedAt(now);
        } else if (newStatus == LectureSession.SessionStatus.CLOSED) {
            requireStatus(oldStatus, LectureSession.SessionStatus.OPEN);
            finalizeSession(session, access.policy(principal.getInstitutionId()), confirmUnmarked, now, principal.getId());
        } else if (newStatus == LectureSession.SessionStatus.CANCELLED) {
            requireStatus(oldStatus, LectureSession.SessionStatus.SCHEDULED, LectureSession.SessionStatus.OPEN,
                    LectureSession.SessionStatus.RESCHEDULED);
            auditReason = requireReason(reason);
            session.setStatus(newStatus);
            session.setClosedAt(now);
            qrChallenges.revokeActiveBySessionId(session.getId());
            notifySectionStudents(session, "LECTURE_CANCELLED",
                    "Lecture Cancelled: " + session.getSubject().getName(),
                    "Your " + session.getSubject().getCode() + " lecture on " + session.getSessionDate() + " has been cancelled.");
        } else if (newStatus == LectureSession.SessionStatus.RESCHEDULED) {
            requireStatus(oldStatus, LectureSession.SessionStatus.SCHEDULED, LectureSession.SessionStatus.RESCHEDULED);
            auditReason = requireReason(reason);
            if (newDate == null || newStart == null || newEnd == null) {
                throw new BusinessException("Provide a new date, start time, and end time.");
            }
            validateTimes(newStart, newEnd);
            validateSemesterDate(session.getClassSection(), newDate);
            if (holidayRepository.existsByInstitutionIdAndHolidayDate(principal.getInstitutionId(), newDate)) {
                throw new BusinessException("Cannot reschedule a lecture to a declared holiday.");
            }
            requireAssignment(principal.getInstitutionId(), session.getTeacher(), session.getSubject(),
                    session.getClassSection(), newDate);
            requireAvailable(principal.getInstitutionId(), sessionId, session.getClassSection(), session.getTeacher(),
                    session.getClassroom(), newDate, newStart, newEnd);
            Long timetableId = session.getTimetable() == null ? null : session.getTimetable().getId();
            requireNoWeeklyReservation(principal.getInstitutionId(), timetableId, session.getClassSection(),
                    session.getTeacher(), session.getClassroom(), newDate, newStart, newEnd);
            session.setSessionDate(newDate);
            session.setStartTime(newStart);
            session.setEndTime(newEnd);
            session.setStatus(LectureSession.SessionStatus.SCHEDULED);
            notifySectionStudents(session, "TIMETABLE_CHANGE",
                    "Lecture Rescheduled: " + session.getSubject().getName(),
                    session.getSubject().getCode() + " moved to " + session.getSessionDate() + " at " + session.getStartTime());
        } else {
            throw new BusinessException("Unsupported lecture session transition.");
        }

        if (topic != null) session.setTopic(topic);
        String action = oldStatus == LectureSession.SessionStatus.CLOSED && newStatus == LectureSession.SessionStatus.OPEN
                ? "REOPENED" : newStatus.name();
        auditService.log("LECTURE_SESSION_" + action, "LECTURE_SESSION",
                session.getId().toString(), "SUCCESS", auditReason == null
                        ? session.getSubject().getCode() : auditReason);
        return toSessionDto(session);
    }

    @Transactional
    public void autoClose(Long sessionId, Long institutionId) {
        LectureSession session = access.lockSession(sessionId, institutionId);
        var policy = access.policy(institutionId);
        Instant now = Instant.now();
        Instant endsAt = access.endsAt(session);
        if (!policy.isAutoCloseSessions() || session.getStatus() != LectureSession.SessionStatus.OPEN
                || now.isBefore(endsAt) || (session.getOpenedAt() != null && session.getOpenedAt().isAfter(endsAt))) {
            return;
        }
        finalizeSession(session, policy, true, now, null);
        auditService.logExplicit(institutionId, null, "system", "SYSTEM", "LECTURE_SESSION_AUTO_CLOSED",
                "LECTURE_SESSION", sessionId.toString(), "SUCCESS", "Scheduled end time reached");
    }

    private void finalizeSession(LectureSession session, InstitutionSettings policy, boolean confirmUnmarked,
                                 Instant now, Long markedBy) {
        Set<Long> marked = attendance.findByLectureSessionId(session.getId()).stream()
                .filter(record -> record.getStatus() != AttendanceStatus.NOT_MARKED)
                .map(record -> record.getStudent().getId()).collect(Collectors.toSet());
        var unmarked = enrollmentRepository.findEffectiveRoster(session.getInstitution().getId(),
                        session.getClassSection().getId(), session.getSessionDate()).stream()
                .map(StudentEnrollment::getStudent)
                .filter(student -> !marked.contains(student.getId()))
                .toList();
        if (!unmarked.isEmpty() && !policy.isFinalizeUnmarkedAsAbsent() && !confirmUnmarked) {
            throw new ConflictException(unmarked.size() + " student(s) remain unmarked. Review the roster and confirm closure.");
        }
        if (policy.isFinalizeUnmarkedAsAbsent() && !access.isHoliday(session)) {
            for (Student student : unmarked) {
                AttendanceRecord record = attendance.findByLectureSessionIdAndStudentId(session.getId(), student.getId())
                        .orElseGet(AttendanceRecord::new);
                record.setInstitution(session.getInstitution());
                record.setLectureSession(session);
                record.setStudent(student);
                record.setStatus(AttendanceStatus.ABSENT);
                record.setMethod(AttendanceMethod.SESSION_FINALIZATION);
                record.setMarkedAt(now);
                record.setMarkedByUserId(markedBy);
                record.setRemarks("Institution session finalization policy");
                attendance.save(record);
                notificationService.notifyUser(student.getUser(), "ABSENCE_ALERT",
                        "Absence Recorded: " + session.getSubject().getName(),
                        "You were marked absent for the lecture on " + session.getSessionDate(),
                        "/student/attendance", "ABSENT:" + session.getId() + ":" + student.getId());
            }
        }
        session.setStatus(LectureSession.SessionStatus.CLOSED);
        session.setClosedAt(now);
        qrChallenges.revokeActiveBySessionId(session.getId());
    }

    private static void requireStatus(LectureSession.SessionStatus actual, LectureSession.SessionStatus... allowed) {
        if (!Set.of(allowed).contains(actual)) {
            throw new ConflictException("The requested transition is unavailable from " + actual + ".");
        }
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException("A reason is required for this session change.");
        }
        return reason.strip();
    }

    private Long requireAdmin() {
        var principal = SecurityUtils.currentUser();
        if (principal.getRole() != Role.ADMIN) throw new ForbiddenException("Academic scheduling requires an administrator.");
        return principal.getInstitutionId();
    }

    private Institution lockInstitution(Long institutionId) {
        return institutionRepository.lockById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
    }

    private LocalDate institutionToday(Long institutionId) {
        return LocalDate.now(ZoneId.of(institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found")).getTimezone()));
    }

    private static void validateRange(LocalDate start, LocalDate end) {
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) > 366) {
            throw new BusinessException("Select a valid date range of at most one year.");
        }
    }

    private static void validateTimes(LocalTime start, LocalTime end) {
        if (!start.isBefore(end)) throw new BusinessException("Start time must be before end time.");
    }

    private static void validateSemesterDate(ClassSection section, LocalDate date) {
        var semester = section.getSemester();
        if (semester == null || date.isBefore(semester.getStartDate()) || date.isAfter(semester.getEndDate())) {
            throw new BusinessException("The lecture date must be within the section semester.");
        }
    }

    private static void validateResources(ClassSection section, Subject subject, Classroom classroom) {
        if (section.isArchived() || subject.isArchived() || (classroom != null && classroom.isArchived())) {
            throw new BusinessException("Archived resources cannot be scheduled.");
        }
        if (!section.getDepartment().getId().equals(subject.getDepartment().getId())
                || (subject.getCourse() != null && section.getCourse() != null
                    && !subject.getCourse().getId().equals(section.getCourse().getId()))
                || (subject.getSemester() != null && (section.getSemester() == null
                    || !subject.getSemester().getId().equals(section.getSemester().getId())))) {
            throw new BusinessException("The subject is outside the section's academic program or semester.");
        }
    }

    private void requireAssignment(Long institutionId, Teacher teacher, Subject subject, ClassSection section, LocalDate date) {
        if (teacher.getEmploymentStatus() == Teacher.EmploymentStatus.FORMER) {
            throw new BusinessException("Select an active member of the teaching staff for this lecture.");
        }
        if (!assignments.hasTeachingAssignment(institutionId, teacher.getId(), subject.getId(), section.getId(), date)) {
            throw new BusinessException("Assign the teacher to this subject and class section before scheduling.");
        }
    }

    private void requireAvailable(Long institutionId, Long sessionId, ClassSection section, Teacher teacher,
                                  Classroom classroom, LocalDate date, LocalTime start, LocalTime end) {
        for (var existing : sessionRepository.findByInstitutionIdAndSessionDateAndStatusNot(
                institutionId, date, LectureSession.SessionStatus.CANCELLED)) {
            if (Objects.equals(existing.getId(), sessionId)
                    || !existing.getStartTime().isBefore(end) || !start.isBefore(existing.getEndTime())) continue;
            if (existing.getClassSection().getId().equals(section.getId())
                    || existing.getTeacher().getId().equals(teacher.getId())
                    || (classroom != null && existing.getClassroom() != null
                        && existing.getClassroom().getId().equals(classroom.getId()))) {
                throw new ConflictException("Lecture conflicts with another booking on " + date + ".");
            }
        }
    }

    private void requireNoWeeklyReservation(Long institutionId, Long excludedSlotId, ClassSection section,
                                            Teacher teacher, Classroom classroom, LocalDate date,
                                            LocalTime start, LocalTime end) {
        for (Timetable slot : timetableRepository.findByInstitutionIdAndDayOfWeekAndActiveTrue(
                institutionId, date.getDayOfWeek().getValue())) {
            if (slot.getId().equals(excludedSlotId) || date.isBefore(slot.getEffectiveFrom())
                    || date.isAfter(slot.getEffectiveTo()) || !slot.getStartTime().isBefore(end)
                    || !start.isBefore(slot.getEndTime())) continue;
            if (slot.getClassSection().getId().equals(section.getId())
                    || slot.getTeacher().getId().equals(teacher.getId())
                    || (classroom != null && slot.getClassroom() != null
                        && slot.getClassroom().getId().equals(classroom.getId()))) {
                throw new ConflictException("Lecture conflicts with a weekly timetable booking on " + date + ".");
            }
        }
    }

    private void notifySectionStudents(LectureSession session, String category, String title, String msg) {
        enrollmentRepository.findEffectiveRoster(session.getInstitution().getId(),
                        session.getClassSection().getId(), session.getSessionDate())
                .forEach(enr -> notificationService.notifyUser(
                        enr.getStudent().getUser(), category, title, msg, "/timetable",
                        category + ":" + session.getId() + ":" + enr.getStudent().getId()
                                + ":" + session.getSessionDate() + ":" + session.getStartTime()));
    }

    public static TimetableSlotDto toSlotDto(Timetable t) {
        return new TimetableSlotDto(
                t.getId(), t.getClassSection().getId(), t.getClassSection().getName(),
                t.getSubject().getId(), t.getSubject().getCode(), t.getSubject().getName(),
                t.getTeacher().getId(), t.getTeacher().getUser().getFullName(),
                t.getClassroom() != null ? t.getClassroom().getId() : null,
                t.getClassroom() != null ? t.getClassroom().getRoomCode() : null,
                t.getDayOfWeek(), t.getStartTime(), t.getEndTime(),
                t.getEffectiveFrom(), t.getEffectiveTo(), t.isActive()
        );
    }

    private LectureSessionDto toSessionDto(LectureSession s) {
        return new LectureSessionDto(
                s.getId(), s.getClassSection().getId(), s.getClassSection().getName(),
                s.getSubject().getId(), s.getSubject().getCode(), s.getSubject().getName(),
                s.getTeacher().getId(), s.getTeacher().getUser().getFullName(),
                s.getClassroom() != null ? s.getClassroom().getId() : null,
                s.getClassroom() != null ? s.getClassroom().getRoomCode() : null,
                s.getSessionDate(), s.getStartTime(), s.getEndTime(),
                s.getStatus(), s.getSessionType(), s.getTopic(), s.getOpenedAt(), s.getClosedAt(), canDisplayCheckIn(s)
        );
    }

    private boolean canDisplayCheckIn(LectureSession session) {
        if (!access.isAcceptingCheckIns(session)) return false;
        var principal = SecurityUtils.currentUser();
        if (principal.getRole() != Role.STUDENT) return true;
        return studentRepository.findByUserId(principal.getId())
                .filter(student -> enrollmentRepository.existsByStudentIdAndClassSectionIdAndStatus(
                        student.getId(), session.getClassSection().getId(), "ACTIVE"))
                .isPresent();
    }
}
