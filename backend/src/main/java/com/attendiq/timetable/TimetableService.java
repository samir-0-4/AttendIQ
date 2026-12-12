package com.attendiq.timetable;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.course.*;
import com.attendiq.department.SemesterRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.notification.HolidayRepository;
import com.attendiq.notification.NotificationService;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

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
                            AuditService auditService) {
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
            String topic, Instant openedAt, Instant closedAt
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

        Long instId = SecurityUtils.currentInstitutionId();
        Institution inst = institutionRepository.findById(instId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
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

        List<Timetable> sameDaySlots = timetableRepository.findByInstitutionIdAndDayOfWeekAndActiveTrue(instId, dayOfWeek);
        for (Timetable existing : sameDaySlots) {
            boolean datesOverlap = !existing.getEffectiveTo().isBefore(effectiveFrom)
                    && !effectiveTo.isBefore(existing.getEffectiveFrom());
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
        if (semesterId != null) {
            t.setSemester(semesterRepository.findByIdAndInstitutionId(semesterId, instId).orElse(null));
        }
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

    @Transactional(readOnly = true)
    public List<TimetableSlotDto> getMyOrAllTimetable() {
        var principal = SecurityUtils.currentUser();
        List<Timetable> slots;
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            slots = timetableRepository.findByTeacherIdAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(teacher.getId());
        } else if (principal.getRole() == Role.STUDENT) {
            Student student = studentRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
            List<Long> sectionIds = enrollmentRepository.findByStudentIdAndStatus(student.getId(), "ACTIVE")
                    .stream().map(e -> e.getClassSection().getId()).toList();
            slots = sectionIds.isEmpty() ? List.of()
                    : timetableRepository.findByClassSectionIdInAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(sectionIds);
        } else {
            slots = timetableRepository.findByInstitutionIdAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(principal.getInstitutionId());
        }
        return slots.stream().map(TimetableService::toSlotDto).toList();
    }

    @Transactional
    public int generateSessions(LocalDate fromDate, LocalDate toDate) {
        if (fromDate.isAfter(toDate)) {
            throw new BusinessException("Start date must be before end date.");
        }
        Long instId = SecurityUtils.currentInstitutionId();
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
                if (sessionRepository.existsByTimetableIdAndSessionDate(slot.getId(), d)) continue;

                LectureSession s = new LectureSession();
                s.setInstitution(slot.getInstitution());
                s.setTimetable(slot);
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
        var principal = SecurityUtils.currentUser();
        Long instId = principal.getInstitutionId();
        if (holidayRepository.existsByInstitutionIdAndHolidayDate(instId, sessionDate)) {
            throw new BusinessException("Cannot schedule a lecture on a declared holiday (" + sessionDate + ").");
        }
        Institution inst = institutionRepository.findById(instId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
        ClassSection section = sectionRepository.findByIdAndInstitutionId(classSectionId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Class section not found"));
        Subject subject = subjectRepository.findByIdAndInstitutionId(subjectId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Subject not found"));
        Teacher teacher;
        if (principal.getRole() == Role.TEACHER) {
            teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
        } else {
            teacher = teacherRepository.findByIdAndInstitutionId(teacherId, instId)
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher not found"));
        }
        Classroom classroom = classroomId != null
                ? classroomRepository.findByIdAndInstitutionId(classroomId, instId).orElse(null)
                : null;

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
        var principal = SecurityUtils.currentUser();
        LocalDate start = from != null ? from : LocalDate.now().minusDays(7);
        LocalDate end = to != null ? to : LocalDate.now().plusDays(14);

        List<LectureSession> sessions;
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            sessions = sessionRepository.findByTeacherIdAndSessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                    teacher.getId(), start, end);
        } else if (principal.getRole() == Role.STUDENT) {
            Student student = studentRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
            List<Long> sectionIds = enrollmentRepository.findByStudentIdAndStatus(student.getId(), "ACTIVE")
                    .stream().map(e -> e.getClassSection().getId()).toList();
            sessions = sectionIds.isEmpty() ? List.of()
                    : sessionRepository.findByClassSectionIdInAndSessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                    sectionIds, start, end);
        } else {
            sessions = sessionRepository.findByInstitutionIdAndSessionDateBetweenOrderBySessionDateDescStartTimeAsc(
                    principal.getInstitutionId(), start, end, PageRequest.of(0, 200)).getContent();
        }
        return sessions.stream().map(TimetableService::toSessionDto).toList();
    }

    @Transactional
    public LectureSessionDto updateSessionStatus(Long sessionId, LectureSession.SessionStatus newStatus,
                                                 LocalDate newDate, LocalTime newStart, LocalTime newEnd, String topic) {
        var principal = SecurityUtils.currentUser();
        LectureSession session = sessionRepository.findWithDetailsByIdAndInstitutionId(sessionId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));

        if (principal.getRole() == Role.TEACHER && !session.getTeacher().getUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("Teachers may only manage their own lecture sessions.");
        }

        if (newStatus == LectureSession.SessionStatus.OPEN) {
            session.setStatus(LectureSession.SessionStatus.OPEN);
            if (session.getOpenedAt() == null) session.setOpenedAt(Instant.now());
        } else if (newStatus == LectureSession.SessionStatus.CLOSED) {
            session.setStatus(LectureSession.SessionStatus.CLOSED);
            session.setClosedAt(Instant.now());
        } else if (newStatus == LectureSession.SessionStatus.CANCELLED) {
            session.setStatus(LectureSession.SessionStatus.CANCELLED);
            notifySectionStudents(session, "LECTURE_CANCELLED",
                    "Lecture Cancelled: " + session.getSubject().getName(),
                    "Your " + session.getSubject().getCode() + " lecture on " + session.getSessionDate() + " has been cancelled.");
        } else if (newStatus == LectureSession.SessionStatus.RESCHEDULED) {
            if (newDate != null) session.setSessionDate(newDate);
            if (newStart != null) session.setStartTime(newStart);
            if (newEnd != null) session.setEndTime(newEnd);
            session.setStatus(LectureSession.SessionStatus.RESCHEDULED);
            notifySectionStudents(session, "TIMETABLE_CHANGE",
                    "Lecture Rescheduled: " + session.getSubject().getName(),
                    session.getSubject().getCode() + " moved to " + session.getSessionDate() + " at " + session.getStartTime());
        }

        if (topic != null) session.setTopic(topic);
        session = sessionRepository.save(session);
        auditService.log("LECTURE_SESSION_" + session.getStatus().name(), "LECTURE_SESSION",
                String.valueOf(session.getId()), "SUCCESS", session.getSubject().getCode());
        return toSessionDto(session);
    }

    private void notifySectionStudents(LectureSession session, String category, String title, String msg) {
        enrollmentRepository.findByClassSectionIdAndStatus(session.getClassSection().getId(), "ACTIVE")
                .forEach(enr -> notificationService.notifyUser(
                        enr.getStudent().getUser(), category, title, msg, "/timetable",
                        category + ":" + session.getId() + ":" + enr.getStudent().getId()));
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

    public static LectureSessionDto toSessionDto(LectureSession s) {
        return new LectureSessionDto(
                s.getId(), s.getClassSection().getId(), s.getClassSection().getName(),
                s.getSubject().getId(), s.getSubject().getCode(), s.getSubject().getName(),
                s.getTeacher().getId(), s.getTeacher().getUser().getFullName(),
                s.getClassroom() != null ? s.getClassroom().getId() : null,
                s.getClassroom() != null ? s.getClassroom().getRoomCode() : null,
                s.getSessionDate(), s.getStartTime(), s.getEndTime(),
                s.getStatus(), s.getSessionType(), s.getTopic(), s.getOpenedAt(), s.getClosedAt()
        );
    }
}
