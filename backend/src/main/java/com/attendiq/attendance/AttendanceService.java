package com.attendiq.attendance;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.notification.Holiday;
import com.attendiq.notification.HolidayRepository;
import com.attendiq.notification.NotificationService;
import com.attendiq.parent.ParentStudentLinkRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionRepository;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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

    public AttendanceService(AttendanceRecordRepository attendanceRepository,
                             LectureSessionRepository sessionRepository,
                             StudentRepository studentRepository,
                             StudentEnrollmentRepository enrollmentRepository,
                             InstitutionSettingsRepository settingsRepository,
                             HolidayRepository holidayRepository,
                             ParentStudentLinkRepository parentLinkRepository,
                             NotificationService notificationService,
                             AuditService auditService) {
        this.attendanceRepository = attendanceRepository;
        this.sessionRepository = sessionRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.settingsRepository = settingsRepository;
        this.holidayRepository = holidayRepository;
        this.parentLinkRepository = parentLinkRepository;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    public record AttendanceRecordDto(
            Long id, Long lectureSessionId, Long studentId, String studentName, String rollNumber,
            Long subjectId, String subjectCode, String subjectName, LocalDate sessionDate,
            AttendanceStatus status, AttendanceMethod method, BigDecimal confidenceScore,
            String remarks, Instant markedAt
    ) {}

    public record BulkMarkItem(Long studentId, AttendanceStatus status, String remarks) {}

    public record SubjectSummaryDto(
            Long subjectId, String subjectCode, String subjectName,
            int totalLectures, int presentCount, int lateCount, int excusedCount, int absentCount,
            double percentage, double requiredPercentage, boolean belowThreshold
    ) {}

    public record StudentAttendanceSummaryDto(
            Long studentId, String studentName, String rollNumber,
            int totalLectures, int presentCount, int lateCount, int excusedCount, int absentCount,
            double overallPercentage, double requiredPercentage, boolean belowThreshold,
            List<SubjectSummaryDto> subjects
    ) {}

    @Transactional
    public AttendanceRecordDto markSingle(Long sessionId, Long studentId, AttendanceStatus status,
                                          AttendanceMethod method, BigDecimal confidenceScore,
                                          String remarks, String idempotencyKey, boolean allowOverridePresent) {
        var principal = SecurityUtils.currentUser();
        Long instId = principal.getInstitutionId();

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existingByKey = attendanceRepository.findByInstitutionIdAndIdempotencyKey(instId, idempotencyKey);
            if (existingByKey.isPresent()) {
                return toDto(existingByKey.get());
            }
        }

        LectureSession session = sessionRepository.findWithDetailsByIdAndInstitutionId(sessionId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));
        if (session.getStatus() == LectureSession.SessionStatus.CANCELLED) {
            throw new BusinessException("Cannot mark attendance for a cancelled lecture session.");
        }

        if (principal.getRole() == Role.TEACHER
                && !session.getTeacher().getUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("Teachers may only mark attendance for their own lecture sessions.");
        }

        Student student = studentRepository.findByIdAndInstitutionId(studentId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));

        if (!enrollmentRepository.existsByStudentIdAndClassSectionIdAndStatus(
                student.getId(), session.getClassSection().getId(), "ACTIVE")) {
            throw new BusinessException("Student is not enrolled in class section " + session.getClassSection().getName());
        }

        AttendanceRecord record = attendanceRepository.findByLectureSessionIdAndStudentId(sessionId, studentId)
                .orElse(null);

        if (record != null) {
            // PRESENT protection rule
            if (record.getStatus() == AttendanceStatus.PRESENT && status == AttendanceStatus.ABSENT) {
                boolean isAutomated = method == AttendanceMethod.FACE_CLASSROOM_PHOTO
                        || method == AttendanceMethod.FACE_REALTIME
                        || method == AttendanceMethod.EXCEL;
                if (isAutomated || !allowOverridePresent) {
                    auditService.log("ATTENDANCE_PRESENT_PROTECTED", "ATTENDANCE", String.valueOf(record.getId()),
                            "SKIPPED", "Preserved existing PRESENT record against " + method);
                    return toDto(record);
                }
                if (remarks == null || remarks.isBlank()) {
                    throw new BusinessException("A reason is required to override an existing PRESENT attendance record.");
                }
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
        List<AttendanceRecordDto> results = new ArrayList<>();
        for (BulkMarkItem item : items) {
            results.add(markSingle(sessionId, item.studentId(), item.status(), method, null, item.remarks(), null, allowOverride));
        }
        return results;
    }

    @Transactional
    public Map<String, Object> importExcel(Long sessionId, MultipartFile file) throws Exception {
        var principal = SecurityUtils.currentUser();
        Long instId = principal.getInstitutionId();
        LectureSession session = sessionRepository.findWithDetailsByIdAndInstitutionId(sessionId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));

        if (principal.getRole() == Role.TEACHER && !session.getTeacher().getUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("Teachers may only upload attendance for their own lecture sessions.");
        }

        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase() : "";
        if (!filename.endsWith(".xlsx")) {
            throw new BusinessException("Please upload a valid .xlsx Excel workbook.");
        }

        Map<String, Student> byRoll = new HashMap<>();
        Map<String, Student> byEmail = new HashMap<>();
        for (var enr : enrollmentRepository.findByClassSectionIdAndStatus(session.getClassSection().getId(), "ACTIVE")) {
            Student st = enr.getStudent();
            byRoll.put(st.getRollNumber().toLowerCase(), st);
            byEmail.put(st.getUser().getEmail().toLowerCase(), st);
        }

        int processed = 0;
        int skipped = 0;
        try (Workbook wb = new XSSFWorkbook(file.getInputStream())) {
            DataFormatter fmt = new DataFormatter();
            Sheet sheet = wb.getSheetAt(0);
            boolean header = true;
            for (Row row : sheet) {
                if (header) { header = false; continue; }
                String identifier = fmt.formatCellValue(row.getCell(0)).trim().toLowerCase();
                String statusRaw = fmt.formatCellValue(row.getCell(1)).trim().toUpperCase();
                String remarks = fmt.formatCellValue(row.getCell(2)).trim();
                if (identifier.isEmpty() || statusRaw.isEmpty()) {
                    skipped++;
                    continue;
                }
                Student st = byRoll.getOrDefault(identifier, byEmail.get(identifier));
                if (st == null) {
                    skipped++;
                    continue;
                }
                AttendanceStatus status;
                try {
                    status = AttendanceStatus.valueOf(statusRaw);
                } catch (IllegalArgumentException ex) {
                    skipped++;
                    continue;
                }
                markSingle(sessionId, st.getId(), status, AttendanceMethod.EXCEL, null,
                        remarks.isEmpty() ? "Excel import" : remarks, null, false);
                processed++;
            }
        }
        return Map.of("processed", processed, "skipped", skipped);
    }

    @Transactional(readOnly = true)
    public List<AttendanceRecordDto> getSessionRosterAttendance(Long sessionId) {
        var principal = SecurityUtils.currentUser();
        LectureSession session = sessionRepository.findWithDetailsByIdAndInstitutionId(sessionId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));
        if (principal.getRole() == Role.TEACHER && !session.getTeacher().getUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("Access denied to another teacher's session.");
        }

        Map<Long, AttendanceRecord> existingMap = attendanceRepository.findByLectureSessionId(sessionId).stream()
                .collect(Collectors.toMap(r -> r.getStudent().getId(), r -> r));

        return enrollmentRepository.findByClassSectionIdAndStatus(session.getClassSection().getId(), "ACTIVE")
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
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByIdAndInstitutionId(studentId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
        enforceStudentReadAccess(principal.getRole(), principal.getId(), student);
        return attendanceRepository.findByStudentIdOrderByLectureSessionSessionDateDescLectureSessionStartTimeDesc(studentId)
                .stream().map(AttendanceService::toDto).toList();
    }

    @Transactional(readOnly = true)
    public StudentAttendanceSummaryDto getStudentSummary(Long studentId) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByIdAndInstitutionId(studentId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
        enforceStudentReadAccess(principal.getRole(), principal.getId(), student);
        return computeSummaryForStudent(student);
    }

    public StudentAttendanceSummaryDto computeSummaryForStudent(Student student) {
        Long instId = student.getInstitution().getId();
        InstitutionSettings settings = settingsRepository.findByInstitutionId(instId).orElseGet(InstitutionSettings::new);
        Set<LocalDate> holidayDates = holidayRepository.findByInstitutionIdOrderByHolidayDateDesc(instId)
                .stream().map(Holiday::getHolidayDate).collect(Collectors.toSet());

        List<AttendanceRecord> validRecords = attendanceRepository
                .findByStudentIdOrderByLectureSessionSessionDateDescLectureSessionStartTimeDesc(student.getId())
                .stream()
                .filter(r -> r.getLectureSession().getStatus() != LectureSession.SessionStatus.CANCELLED)
                .filter(r -> !holidayDates.contains(r.getLectureSession().getSessionDate()))
                .filter(r -> r.getStatus() != AttendanceStatus.NOT_MARKED)
                .toList();

        double reqPct = settings.getRequiredAttendancePercentage().doubleValue();
        Map<Long, List<AttendanceRecord>> bySubject = validRecords.stream()
                .collect(Collectors.groupingBy(r -> r.getLectureSession().getSubject().getId()));

        List<SubjectSummaryDto> subjectSummaries = new ArrayList<>();
        for (var entry : bySubject.entrySet()) {
            List<AttendanceRecord> list = entry.getValue();
            var subj = list.get(0).getLectureSession().getSubject();
            var counts = countStatuses(list, settings);
            subjectSummaries.add(new SubjectSummaryDto(
                    subj.getId(), subj.getCode(), subj.getName(),
                    counts.total(), counts.present(), counts.late(), counts.excused(), counts.absent(),
                    counts.percentage(), reqPct, counts.total() > 0 && counts.percentage() < reqPct
            ));
        }

        var overall = countStatuses(validRecords, settings);
        return new StudentAttendanceSummaryDto(
                student.getId(), student.getUser().getFullName(), student.getRollNumber(),
                overall.total(), overall.present(), overall.late(), overall.excused(), overall.absent(),
                overall.percentage(), reqPct, overall.total() > 0 && overall.percentage() < reqPct,
                subjectSummaries
        );
    }

    private record StatusCounts(int total, int present, int late, int excused, int absent, double percentage) {}

    private static StatusCounts countStatuses(List<AttendanceRecord> records, InstitutionSettings settings) {
        int present = 0, late = 0, excused = 0, absent = 0;
        double weighted = 0.0;
        for (AttendanceRecord r : records) {
            switch (r.getStatus()) {
                case PRESENT -> { present++; weighted += 1.0; }
                case LATE -> {
                    late++;
                    if (settings.isLateCountsAsPresent()) weighted += settings.getLateWeight().doubleValue();
                }
                case EXCUSED -> {
                    excused++;
                    if (settings.isExcusedCountsAsPresent()) weighted += 1.0;
                }
                case ABSENT -> absent++;
                case NOT_MARKED -> {}
            }
        }
        int total = present + late + excused + absent;
        double pct = total == 0 ? 0.0 : Math.round((weighted * 100.0 / total) * 100.0) / 100.0;
        return new StatusCounts(total, present, late, excused, absent, pct);
    }

    private void enforceStudentReadAccess(Role role, Long callerUserId, Student targetStudent) {
        if (role == Role.STUDENT && !targetStudent.getUser().getId().equals(callerUserId)) {
            throw new ForbiddenException("Students may only view their own attendance records.");
        }
        if (role == Role.PARENT) {
            boolean linked = parentLinkRepository.findByStudentId(targetStudent.getId()).stream()
                    .anyMatch(l -> l.isAuthorized() && l.isConsentGrantedByStudent()
                            && l.getParent().getUser().getId().equals(callerUserId));
            if (!linked) {
                throw new ForbiddenException("Parent is not authorized to access this student's attendance.");
            }
        }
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
                r.getConfidenceScore(),
                r.getRemarks(),
                r.getMarkedAt()
        );
    }
}
