package com.attendiq.attendance;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.course.Subject;
import com.attendiq.department.Semester;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.notification.Holiday;
import com.attendiq.notification.HolidayRepository;
import com.attendiq.notification.NotificationService;
import com.attendiq.parent.ParentStudentLinkRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollment;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionAccess;
import com.attendiq.timetable.LectureSessionRepository;
import com.attendiq.teacher.TeacherAssignmentRepository;
import com.attendiq.teacher.TeacherRepository;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AttendanceService {

    private final AttendanceRecordRepository attendanceRepository;
    private final LectureSessionRepository sessionRepository;
    private final StudentRepository studentRepository;
    private final StudentEnrollmentRepository enrollmentRepository;
    private final InstitutionSettingsRepository settingsRepository;
    private final HolidayRepository holidayRepository;
    private final ParentStudentLinkRepository parentLinkRepository;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final LectureSessionAccess access;
    private final TeacherRepository teacherRepository;
    private final TeacherAssignmentRepository assignments;
    private final InstitutionRepository institutions;

    public AttendanceService(AttendanceRecordRepository attendanceRepository,
                             LectureSessionRepository sessionRepository,
                             StudentRepository studentRepository,
                             StudentEnrollmentRepository enrollmentRepository,
                             InstitutionSettingsRepository settingsRepository,
                             HolidayRepository holidayRepository,
                             ParentStudentLinkRepository parentLinkRepository,
                             NotificationService notificationService,
                             AuditService auditService, LectureSessionAccess access,
                             TeacherRepository teacherRepository, TeacherAssignmentRepository assignments,
                             InstitutionRepository institutions) {
        this.attendanceRepository = attendanceRepository;
        this.sessionRepository = sessionRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.settingsRepository = settingsRepository;
        this.holidayRepository = holidayRepository;
        this.parentLinkRepository = parentLinkRepository;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.access = access;
        this.teacherRepository = teacherRepository;
        this.assignments = assignments;
        this.institutions = institutions;
    }

    public record AttendanceRecordDto(
            Long id, Long lectureSessionId, Long studentId, String studentName, String rollNumber,
            Long subjectId, String subjectCode, String subjectName, LocalDate sessionDate,
            AttendanceStatus status, AttendanceMethod method, BigDecimal confidenceScore,
            String remarks, Instant markedAt
    ) {}

    public record BulkMarkItem(@NotNull Long studentId, @NotNull AttendanceStatus status, @Size(max = 500) String remarks) {}

    public record SubjectSummaryDto(
            Long subjectId, String subjectCode, String subjectName,
            int totalLectures, int presentCount, int lateCount, int excusedCount, int absentCount,
            double percentage, double requiredPercentage, boolean belowThreshold,
            double weightedAttended, int remainingLectures
    ) {}

    public record StudentAttendanceSummaryDto(
            Long studentId, String studentName, String rollNumber,
            int totalLectures, int presentCount, int lateCount, int excusedCount, int absentCount,
            double overallPercentage, double requiredPercentage, boolean belowThreshold,
            List<SubjectSummaryDto> subjects, double weightedAttended, int remainingLectures,
            AcademicPlacementDto academicPlacement, List<SemesterOptionDto> semesterOptions
    ) {}

    public record AcademicPlacementDto(String department, String program, String semester, String section,
                                       String academicYear) {}

    public record SemesterOptionDto(Long id, String name, String academicYear) {}

    @Transactional
    public AttendanceRecordDto markSingle(Long sessionId, Long studentId, AttendanceStatus status,
                                          AttendanceMethod method, BigDecimal confidenceScore,
                                          String remarks, String idempotencyKey, boolean allowOverridePresent) {
        var principal = SecurityUtils.currentUser();
        Long instId = principal.getInstitutionId();
        if (status == null || status == AttendanceStatus.NOT_MARKED) {
            throw new BusinessException("Choose a valid attendance status.");
        }
        if (idempotencyKey != null && idempotencyKey.length() > 128) {
            throw new BusinessException("The idempotency key must contain at most 128 characters.");
        }
        LectureSession session = access.lockSession(sessionId, instId);
        Student student = studentRepository.findByIdAndInstitutionId(studentId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));

        if (method == AttendanceMethod.QR || method == AttendanceMethod.FACE_LIVE) {
            access.requireStudentCheckIn(session, student);
            if (status != AttendanceStatus.PRESENT && status != AttendanceStatus.LATE) {
                throw new BusinessException("Invalid check-in status.");
            }
        } else {
            access.requireStaff(session);
            if (method == AttendanceMethod.CORRECTION || method == AttendanceMethod.EXCUSE_APPROVED) {
                if (!access.isFinalized(session)) {
                    throw new BusinessException("Only finalized lectures can be amended through a correction or excuse.");
                }
            } else if (session.getStatus() != LectureSession.SessionStatus.OPEN || access.isHoliday(session)) {
                throw new BusinessException("Open the lecture before marking attendance.");
            }
        }
        if (!enrollmentRepository.isEnrolledOn(instId, studentId,
                session.getClassSection().getId(), session.getSessionDate())) {
            throw new BusinessException("Student was not enrolled in this lecture.");
        }

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existingByKey = attendanceRepository.findByInstitutionIdAndIdempotencyKey(instId, idempotencyKey);
            if (existingByKey.isPresent()) {
                var prior = existingByKey.get();
                if (!prior.getLectureSession().getId().equals(sessionId) || !prior.getStudent().getId().equals(studentId)
                        || !Objects.equals(prior.getMarkedByUserId(), principal.getId())
                        || prior.getMethod() != method || prior.getStatus() != status) {
                    throw new ConflictException("This idempotency key has already been used for another attendance change.");
                }
                return toDto(prior);
            }
        }

        AttendanceRecord record = attendanceRepository.findByLectureSessionIdAndStudentId(sessionId, studentId)
                .orElse(null);

        if (record != null) {
            AttendanceStatus existingStatus = record.getStatus();
            if (existingStatus == status) return toDto(record);
            if (existingStatus == AttendanceStatus.PRESENT
                    && (method == AttendanceMethod.EXCUSE_APPROVED || !allowOverridePresent)) {
                return toDto(record);
            }
            boolean selfCheckIn = method == AttendanceMethod.QR || method == AttendanceMethod.FACE_LIVE;
            if (existingStatus != AttendanceStatus.NOT_MARKED && (selfCheckIn || method == AttendanceMethod.EXCEL)) {
                return toDto(record);
            }
            if (existingStatus != AttendanceStatus.NOT_MARKED
                    && (!allowOverridePresent || remarks == null || remarks.isBlank())) {
                throw new BusinessException("Confirm the change and provide a reason to revise existing attendance.");
            }
            record.setStatus(status);
            record.setMethod(method);
            record.setConfidenceScore(confidenceScore);
            record.setMarkedByUserId(principal.getId());
            record.setRemarks(remarks);
            record.setMarkedAt(Instant.now());
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                record.setIdempotencyKey(idempotencyKey);
            }
        } else {
            record = new AttendanceRecord();
            record.setInstitution(session.getInstitution());
            record.setLectureSession(session);
            record.setStudent(student);
            record.setStatus(status);
            record.setMethod(method);
            record.setConfidenceScore(confidenceScore);
            record.setMarkedByUserId(principal.getId());
            record.setRemarks(remarks);
            record.setIdempotencyKey(idempotencyKey != null && !idempotencyKey.isBlank() ? idempotencyKey : null);
            record.setMarkedAt(Instant.now());
        }

        record = attendanceRepository.save(record);
        auditService.log("ATTENDANCE_MARKED", "ATTENDANCE", String.valueOf(record.getId()), "SUCCESS",
                "Session=" + sessionId + " Student=" + student.getRollNumber() + " Status=" + status + " Method=" + method);

        if (status == AttendanceStatus.ABSENT) {
            notifyAbsence(student, session);
        }
        return toDto(record);
    }

    @Transactional
    public List<AttendanceRecordDto> markBulk(Long sessionId, List<BulkMarkItem> items, AttendanceMethod method, boolean allowOverride) {
        Set<Long> submitted = new HashSet<>();
        List<AttendanceRecordDto> results = new ArrayList<>();
        for (BulkMarkItem item : items) {
            if (!submitted.add(item.studentId())) throw new BusinessException("A student appears more than once in this submission.");
            results.add(markSingle(sessionId, item.studentId(), item.status(), method, null, item.remarks(), null, allowOverride));
        }
        return results;
    }

    @Transactional(readOnly = true)
    public List<AttendanceRecordDto> getSessionRosterAttendance(Long sessionId) {
        var principal = SecurityUtils.currentUser();
        LectureSession session = sessionRepository.findWithDetailsByIdAndInstitutionId(sessionId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));
        access.requireStaff(session);

        Map<Long, AttendanceRecord> existingMap = attendanceRepository.findByLectureSessionId(sessionId).stream()
                .collect(Collectors.toMap(r -> r.getStudent().getId(), r -> r));

        return enrollmentRepository.findEffectiveRoster(principal.getInstitutionId(),
                        session.getClassSection().getId(), session.getSessionDate())
                .stream()
                .map(enr -> {
                    Student st = enr.getStudent();
                    AttendanceRecord rec = existingMap.get(st.getId());
                    if (rec != null) {
                        return toDto(rec);
                    }
                    return new AttendanceRecordDto(
                            null, session.getId(), st.getId(), st.getUser().getFullName(), st.getRollNumber(),
                            session.getSubject().getId(), session.getSubject().getCode(), session.getSubject().getName(),
                            session.getSessionDate(), AttendanceStatus.NOT_MARKED, null, null, null, null
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AttendanceRecordDto> getStudentHistory(Long studentId) {
        return getStudentHistory(studentId, null);
    }

    @Transactional(readOnly = true)
    public List<AttendanceRecordDto> getStudentHistory(Long studentId, Long semesterId) {
        Student student = requireVisibleStudent(studentId);
        boolean parentView = SecurityUtils.currentUser().getRole() == Role.PARENT;
        Set<LocalDate> holidays = holidayDates(student.getInstitution().getId());
        LocalDate today = LocalDate.now(ZoneId.of(student.getInstitution().getTimezone()));
        return visibleRecords(student).stream()
                .filter(record -> !parentView || AttendanceCalculation.isConductedRecord(record, today, holidays))
                .filter(record -> matchesSemester(record.getLectureSession(), semesterId))
                .map(record -> toDto(record, parentView)).toList();
    }

    @Transactional(readOnly = true)
    public List<AttendanceRecordDto> getStudentConductedHistory(Long studentId) {
        Student student = requireVisibleStudent(studentId);
        Set<LocalDate> holidays = holidayDates(student.getInstitution().getId());
        LocalDate today = LocalDate.now(ZoneId.of(student.getInstitution().getTimezone()));
        boolean parentView = SecurityUtils.currentUser().getRole() == Role.PARENT;
        return visibleRecords(student).stream()
                .filter(record -> AttendanceCalculation.isConductedRecord(record, today, holidays))
                .map(record -> toDto(record, parentView)).toList();
    }

    public LocalDate institutionToday(Long institutionId) {
        return LocalDate.now(ZoneId.of(institutions.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found")).getTimezone()));
    }

    @Transactional(readOnly = true)
    public List<AttendanceRecord> conductedRecords(LocalDate start, LocalDate end) {
        Long institutionId = SecurityUtils.currentInstitutionId();
        LocalDate today = institutionToday(institutionId);
        LocalDate firstDate = start == null ? today.minusDays(29) : start;
        LocalDate lastDate = end == null ? today : end;
        if (firstDate.isAfter(lastDate)) throw new BusinessException("Start date must be on or before the end date.");
        Set<LocalDate> holidays = holidayDates(institutionId);
        return attendanceRepository.findByInstitutionIdAndLectureSessionSessionDateBetween(institutionId, firstDate, lastDate)
                .stream().filter(record -> AttendanceCalculation.isConductedRecord(record, today, holidays))
                .filter(record -> canViewStudentSession(record.getLectureSession()))
                .toList();
    }

    @Transactional(readOnly = true)
    public StudentAttendanceSummaryDto getStudentSummary(Long studentId) {
        return getStudentSummary(studentId, null);
    }

    @Transactional(readOnly = true)
    public StudentAttendanceSummaryDto getStudentSummary(Long studentId, Long semesterId) {
        Student student = requireVisibleStudent(studentId);
        Long institutionId = student.getInstitution().getId();
        LocalDate today = LocalDate.now(ZoneId.of(student.getInstitution().getTimezone()));
        var settings = settingsRepository.findByInstitutionId(institutionId).orElseGet(InstitutionSettings::new);
        Set<LocalDate> holidays = holidayDates(institutionId);
        var enrollments = enrollmentRepository.findByStudentIdAndInstitutionId(studentId, institutionId);
        var records = visibleRecords(student, enrollments).stream()
                .filter(record -> AttendanceCalculation.isConductedRecord(record, today, holidays))
                .filter(record -> matchesSemester(record.getLectureSession(), semesterId))
                .toList();

        List<Long> sectionIds = enrollments.stream().filter(e -> e.getStatus().equals("ACTIVE"))
                .map(e -> e.getClassSection().getId()).distinct().toList();
        var upcoming = sectionIds.isEmpty() ? List.<LectureSession>of()
                : sessionRepository.findByInstitutionIdAndClassSectionIdInAndSessionDateGreaterThanEqualAndStatusIn(
                        institutionId, sectionIds, today, List.of(LectureSession.SessionStatus.SCHEDULED,
                                LectureSession.SessionStatus.RESCHEDULED, LectureSession.SessionStatus.OPEN))
                .stream()
                .filter(session -> access.endsAt(session).isAfter(Instant.now()))
                .filter(session -> matchesSemester(session, semesterId))
                .filter(session -> !holidays.contains(session.getSessionDate()))
                .filter(session -> isInEnrollment(session, enrollments))
                .filter(this::canViewStudentSession)
                .toList();

        Map<Long, Subject> subjects = new LinkedHashMap<>();
        for (AttendanceRecord record : records) {
            Subject subject = record.getLectureSession().getSubject();
            subjects.put(subject.getId(), subject);
        }
        for (LectureSession session : upcoming) {
            Subject subject = session.getSubject();
            subjects.put(subject.getId(), subject);
        }
        var bySubject = records.stream()
                .collect(Collectors.groupingBy(r -> r.getLectureSession().getSubject().getId()));
        var remainingBySubject = upcoming.stream()
                .collect(Collectors.groupingBy(s -> s.getSubject().getId(), Collectors.counting()));
        double threshold = settings.getRequiredAttendancePercentage().doubleValue();
        List<SubjectSummaryDto> subjectSummaries = subjects.values().stream()
                .sorted(Comparator.comparing(Subject::getCode))
                .map(subject -> {
                    var counts = AttendanceCalculation.count(bySubject.getOrDefault(subject.getId(), List.of()), settings);
                    return new SubjectSummaryDto(subject.getId(), subject.getCode(), subject.getName(),
                            counts.total(), counts.present(), counts.late(), counts.excused(), counts.absent(),
                            counts.percentage(), threshold, belowThreshold(counts, threshold), counts.weightedAttended(),
                            remainingBySubject.getOrDefault(subject.getId(), 0L).intValue());
                }).toList();
        var overall = AttendanceCalculation.count(records, settings);
        var academicEnrollments = SecurityUtils.currentUser().getRole() == Role.TEACHER
                ? List.<StudentEnrollment>of() : enrollments;
        return new StudentAttendanceSummaryDto(
                studentId, student.getUser().getFullName(), student.getRollNumber(),
                overall.total(), overall.present(), overall.late(), overall.excused(), overall.absent(),
                overall.percentage(), threshold, belowThreshold(overall, threshold),
                subjectSummaries, overall.weightedAttended(), upcoming.size(),
                currentPlacement(academicEnrollments, today), semesterOptions(academicEnrollments)
        );
    }

    private static AcademicPlacementDto currentPlacement(List<StudentEnrollment> enrollments, LocalDate today) {
        return enrollments.stream().filter(enrollment -> "ACTIVE".equals(enrollment.getStatus()))
                .filter(enrollment -> enrollment.isEffectiveOn(today))
                .max(Comparator.comparing(StudentEnrollment::getEnrolledAt))
                .map(enrollment -> {
                    var section = enrollment.getClassSection();
                    var semester = section.getSemester();
                    return new AcademicPlacementDto(section.getDepartment().getName(),
                            section.getCourse() == null ? null : section.getCourse().getName(),
                            semester == null ? null : semester.getName(), section.getName(),
                            semester == null ? null : semester.getAcademicYear().getName());
                })
                .orElse(null);
    }

    private static List<SemesterOptionDto> semesterOptions(List<StudentEnrollment> enrollments) {
        return enrollments.stream().map(enrollment -> enrollment.getClassSection().getSemester())
                .filter(Objects::nonNull).distinct()
                .sorted(Comparator.comparing(Semester::getStartDate).reversed())
                .map(semester -> new SemesterOptionDto(semester.getId(), semester.getName(),
                        semester.getAcademicYear().getName()))
                .toList();
    }

    private static boolean belowThreshold(AttendanceCalculation.Counts counts, double threshold) {
        return counts.total() > 0 && counts.weightedAttended() * 100 < threshold * counts.total();
    }

    private Set<LocalDate> holidayDates(Long institutionId) {
        return holidayRepository.findByInstitutionIdOrderByHolidayDateDesc(institutionId)
                .stream().map(Holiday::getHolidayDate).collect(Collectors.toSet());
    }

    private List<AttendanceRecord> visibleRecords(Student student) {
        return visibleRecords(student, enrollmentRepository.findByStudentIdAndInstitutionId(
                student.getId(), student.getInstitution().getId()));
    }

    private List<AttendanceRecord> visibleRecords(Student student, List<StudentEnrollment> enrollments) {
        Long institutionId = student.getInstitution().getId();
        return attendanceRepository
                .findByStudentIdOrderByLectureSessionSessionDateDescLectureSessionStartTimeDesc(student.getId())
                .stream()
                .filter(record -> record.getInstitution().getId().equals(institutionId))
                .filter(record -> record.getLectureSession().getInstitution().getId().equals(institutionId))
                .filter(record -> record.getLectureSession().getStatus() != LectureSession.SessionStatus.CANCELLED)
                .filter(record -> isInEnrollment(record.getLectureSession(), enrollments))
                .filter(record -> canViewStudentSession(record.getLectureSession()))
                .toList();
    }

    private static boolean isInEnrollment(LectureSession session, List<StudentEnrollment> enrollments) {
        return enrollments.stream().anyMatch(enrollment ->
                enrollment.getClassSection().getId().equals(session.getClassSection().getId())
                        && enrollment.isEffectiveOn(session.getSessionDate()));
    }

    private boolean canViewStudentSession(LectureSession session) {
        return SecurityUtils.currentUser().getRole() != Role.TEACHER || access.canManageAsTeacher(session);
    }

    private static boolean matchesSemester(LectureSession session, Long semesterId) {
        if (semesterId == null) return true;
        var semester = session.getClassSection().getSemester();
        return semester != null && semester.getId().equals(semesterId);
    }

    private Student requireVisibleStudent(Long studentId) {
        var caller = SecurityUtils.currentUser();
        Student student = studentRepository.findByIdAndInstitutionId(studentId, caller.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
        switch (caller.getRole()) {
            case ADMIN -> { }
            case STUDENT -> {
                if (!student.getUser().getId().equals(caller.getId())) {
                    throw new ForbiddenException("Students may only view their own attendance.");
                }
            }
            case TEACHER -> {
                var teacher = teacherRepository.findByUserId(caller.getId())
                        .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
                LocalDate today = LocalDate.now(ZoneId.of(student.getInstitution().getTimezone()));
                boolean assigned = enrollmentRepository.findByStudentIdAndStatus(studentId, "ACTIVE").stream()
                        .anyMatch(enrollment -> enrollment.isEffectiveOn(today)
                                && assignments.hasSectionAssignment(caller.getInstitutionId(), teacher.getId(),
                                        enrollment.getClassSection().getId(), today));
                if (!assigned) {
                    throw new ForbiddenException("This student is outside your assigned class sections.");
                }
            }
            case PARENT -> {
                boolean linked = parentLinkRepository.findByStudentId(studentId).stream()
                        .anyMatch(link -> link.isAuthorized() && link.isConsentGrantedByStudent()
                                && link.getParent().getUser().getId().equals(caller.getId()));
                if (!linked) throw new ForbiddenException("Parent is not authorized to access this student's attendance.");
            }
        }
        return student;
    }

    private void notifyAbsence(Student student, LectureSession session) {
        String title = "Absence Recorded: " + session.getSubject().getName();
        String msg = "You were marked ABSENT for " + session.getSubject().getCode() + " on " + session.getSessionDate();
        notificationService.notifyUser(student.getUser(), "ABSENCE_ALERT", title, msg,
                "/student/attendance", "ABSENT:" + session.getId() + ":" + student.getId());

        parentLinkRepository.findByStudentId(student.getId()).stream()
                .filter(l -> l.isAuthorized() && l.isConsentGrantedByStudent())
                .forEach(l -> notificationService.notifyUser(
                        l.getParent().getUser(), "ABSENCE_ALERT",
                        "Absence Notice for " + student.getUser().getFullName(),
                        student.getUser().getFullName() + " was marked ABSENT for " + session.getSubject().getCode() + " on " + session.getSessionDate(),
                        "/parent/dashboard",
                        "PARENT_ABSENT:" + session.getId() + ":" + student.getId() + ":" + l.getParent().getId()));
    }

    public static AttendanceRecordDto toDto(AttendanceRecord r) {
        return toDto(r, false);
    }

    private static AttendanceRecordDto toDto(AttendanceRecord r, boolean parentView) {
        return new AttendanceRecordDto(
                r.getId(),
                r.getLectureSession().getId(),
                r.getStudent().getId(),
                r.getStudent().getUser().getFullName(),
                r.getStudent().getRollNumber(),
                r.getLectureSession().getSubject().getId(),
                r.getLectureSession().getSubject().getCode(),
                r.getLectureSession().getSubject().getName(),
                r.getLectureSession().getSessionDate(),
                r.getStatus(),
                r.getMethod(),
                parentView ? null : r.getConfidenceScore(),
                parentView ? null : r.getRemarks(),
                r.getMarkedAt()
        );
    }
}
