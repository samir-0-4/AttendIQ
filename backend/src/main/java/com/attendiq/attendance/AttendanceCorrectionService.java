package com.attendiq.attendance;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.notification.NotificationService;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherRepository;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Service
public class AttendanceCorrectionService {

    private final AttendanceCorrectionRepository correctionRepository;
    private final AttendanceRecordRepository attendanceRepository;
    private final LectureSessionAccess sessionAccess;
    private final StudentEnrollmentRepository enrollments;
    private final StudentRepository studentRepository;
    private final TeacherRepository teacherRepository;
    private final AttendanceService attendanceService;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public AttendanceCorrectionService(AttendanceCorrectionRepository correctionRepository,
                                       AttendanceRecordRepository attendanceRepository,
                                       LectureSessionAccess sessionAccess, StudentEnrollmentRepository enrollments,
                                       StudentRepository studentRepository,
                                       TeacherRepository teacherRepository,
                                       AttendanceService attendanceService,
                                       NotificationService notificationService,
                                       AuditService auditService) {
        this.correctionRepository = correctionRepository;
        this.attendanceRepository = attendanceRepository;
        this.sessionAccess = sessionAccess;
        this.enrollments = enrollments;
        this.studentRepository = studentRepository;
        this.teacherRepository = teacherRepository;
        this.attendanceService = attendanceService;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    public record CorrectionDto(
            Long id, Long lectureSessionId, Long studentId, String studentName, String rollNumber,
            String subjectCode, String subjectName, LocalDate sessionDate,
            AttendanceStatus requestedStatus, String reason, AttendanceCorrection.CorrectionStatus status,
            String reviewComment, Instant createdAt, Instant reviewedAt
    ) {}

    @Transactional
    public CorrectionDto submit(Long lectureSessionId, AttendanceStatus requestedStatus, String reason) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        if (principal.getRole() != Role.STUDENT) throw new ForbiddenException("Only students can request corrections.");
        if (requestedStatus == AttendanceStatus.NOT_MARKED) throw new BusinessException("Select an attendance status.");
        LectureSession session = sessionAccess.lockSession(lectureSessionId, principal.getInstitutionId());
        if (!sessionAccess.isFinalized(session)) throw new BusinessException("Corrections require a finalized lecture.");
        if (!enrollments.isEnrolledOn(principal.getInstitutionId(), student.getId(),
                session.getClassSection().getId(), session.getSessionDate())) {
            throw new ForbiddenException("You were not enrolled in this lecture.");
        }
        if (correctionRepository.existsByLectureSessionIdAndStudentIdAndStatus(
                lectureSessionId, student.getId(), AttendanceCorrection.CorrectionStatus.PENDING)) {
            throw new ConflictException("You already have a pending correction for this lecture.");
        }

        AttendanceRecord existing = attendanceRepository.findByLectureSessionIdAndStudentId(lectureSessionId, student.getId())
                .orElse(null);
        if (existing != null && existing.getStatus() == requestedStatus) {
            throw new BusinessException("Your attendance already has the requested status.");
        }

        AttendanceCorrection c = new AttendanceCorrection();
        c.setInstitution(session.getInstitution());
        c.setAttendanceRecord(existing);
        c.setLectureSession(session);
        c.setStudent(student);
        c.setRequestedStatus(requestedStatus);
        c.setReason(reason.trim());
        c.setStatus(AttendanceCorrection.CorrectionStatus.PENDING);
        c = correctionRepository.save(c);

        notificationService.notifyUser(session.getTeacher().getUser(), "CORRECTION_UPDATE",
                "Attendance Correction Request",
                student.getUser().getFullName() + " requested " + requestedStatus + " for " + session.getSubject().getCode(),
                "/teacher/corrections",
                null);
        auditService.log("CORRECTION_SUBMITTED", "ATTENDANCE_CORRECTION", String.valueOf(c.getId()), "SUCCESS",
                "Session=" + lectureSessionId + " Requested=" + requestedStatus);
        return toDto(c);
    }

    @Transactional(readOnly = true)
    public List<CorrectionDto> list() {
        var principal = SecurityUtils.currentUser();
        List<AttendanceCorrection> list;
        if (principal.getRole() == Role.STUDENT) {
            Student student = studentRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
            list = correctionRepository.findByStudentIdOrderByCreatedAtDesc(student.getId());
        } else if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            list = correctionRepository.findByLectureSessionTeacherIdOrderByCreatedAtDesc(teacher.getId()).stream()
                    .filter(correction -> sessionAccess.canManageAsTeacher(correction.getLectureSession()))
                    .toList();
        } else if (principal.getRole() == Role.ADMIN) {
            list = correctionRepository.findByInstitutionIdOrderByCreatedAtDesc(principal.getInstitutionId());
        } else {
            throw new ForbiddenException("Attendance corrections are not available to this account.");
        }
        return list.stream().map(AttendanceCorrectionService::toDto).toList();
    }

    @Transactional
    public CorrectionDto review(Long correctionId, boolean approve, String reviewComment) {
        var principal = SecurityUtils.currentUser();
        Long sessionId = correctionRepository.findSessionId(correctionId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Correction request not found"));
        LectureSession session = sessionAccess.lockSession(sessionId, principal.getInstitutionId());
        sessionAccess.requireStaff(session);
        AttendanceCorrection c = correctionRepository.findByIdAndInstitutionId(correctionId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Correction request not found"));
        if (!sessionAccess.isFinalized(session)) throw new BusinessException("Close this lecture before reviewing its corrections.");
        if (reviewComment == null || reviewComment.isBlank()) throw new BusinessException("Enter a decision reason.");
        if (c.getStatus() != AttendanceCorrection.CorrectionStatus.PENDING) {
            throw new BusinessException("Correction request has already been reviewed.");
        }

        c.setStatus(approve ? AttendanceCorrection.CorrectionStatus.APPROVED : AttendanceCorrection.CorrectionStatus.REJECTED);
        c.setReviewedByUserId(principal.getId());
        c.setReviewComment(reviewComment);
        c.setReviewedAt(Instant.now());
        correctionRepository.save(c);

        if (approve) {
            attendanceService.markSingle(
                    c.getLectureSession().getId(),
                    c.getStudent().getId(),
                    c.getRequestedStatus(),
                    AttendanceMethod.CORRECTION,
                    null,
                    "Correction approved: " + (reviewComment != null ? reviewComment : c.getReason()),
                    null,
                    true
            );
        }

        notificationService.notifyUser(c.getStudent().getUser(), "CORRECTION_UPDATE",
                "Correction Request " + c.getStatus().name(),
                "Your correction request for " + c.getLectureSession().getSubject().getCode() + " was " + c.getStatus().name(),
                "/student/attendance",
                "CORR_REV:" + c.getId());
        auditService.log("CORRECTION_" + c.getStatus().name(), "ATTENDANCE_CORRECTION", String.valueOf(c.getId()),
                "SUCCESS", reviewComment != null ? reviewComment : "Reviewed");
        return toDto(c);
    }

    private static CorrectionDto toDto(AttendanceCorrection c) {
        return new CorrectionDto(
                c.getId(), c.getLectureSession().getId(), c.getStudent().getId(),
                c.getStudent().getUser().getFullName(), c.getStudent().getRollNumber(),
                c.getLectureSession().getSubject().getCode(), c.getLectureSession().getSubject().getName(),
                c.getLectureSession().getSessionDate(), c.getRequestedStatus(), c.getReason(),
                c.getStatus(), c.getReviewComment(), c.getCreatedAt(), c.getReviewedAt()
        );
    }
}
