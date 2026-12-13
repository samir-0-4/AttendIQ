package com.attendiq.excuse;

import com.attendiq.attendance.AttendanceMethod;
import com.attendiq.attendance.AttendanceService;
import com.attendiq.attendance.AttendanceStatus;
import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.notification.NotificationService;
import com.attendiq.onboarding.TeacherStudentScope;
import com.attendiq.recognition.AiClientService;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.security.UserPrincipal;
import com.attendiq.storage.StorageService;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherRepository;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionAccess;
import com.attendiq.timetable.LectureSessionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Service
public class ExcuseService {

    private static final Set<ExcuseRequest.ExcuseStatus> ACTIVE_EXCUSE_STATUSES = EnumSet.of(
            ExcuseRequest.ExcuseStatus.PENDING,
            ExcuseRequest.ExcuseStatus.UNDER_REVIEW,
            ExcuseRequest.ExcuseStatus.CLARIFICATION_REQUIRED,
            ExcuseRequest.ExcuseStatus.ON_HOLD,
            ExcuseRequest.ExcuseStatus.APPROVED
    );

    private final ExcuseRequestRepository excuseRepository;
    private final OcrResultRepository ocrRepository;
    private final StudentRepository studentRepository;
    private final StudentEnrollmentRepository enrollmentRepository;
    private final LectureSessionRepository sessionRepository;
    private final LectureSessionAccess sessionAccess;
    private final TeacherRepository teacherRepository;
    private final TeacherStudentScope teacherScope;
    private final InstitutionSettingsRepository settingsRepository;
    private final StorageService storageService;
    private final AiClientService aiClientService;
    private final AttendanceService attendanceService;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public ExcuseService(ExcuseRequestRepository excuseRepository,
                         OcrResultRepository ocrRepository,
                         StudentRepository studentRepository,
                         StudentEnrollmentRepository enrollmentRepository,
                         LectureSessionRepository sessionRepository,
                         LectureSessionAccess sessionAccess,
                         TeacherRepository teacherRepository,
                         TeacherStudentScope teacherScope,
                         InstitutionSettingsRepository settingsRepository,
                         StorageService storageService,
                         AiClientService aiClientService,
                         AttendanceService attendanceService,
                         NotificationService notificationService,
                         AuditService auditService) {
        this.excuseRepository = excuseRepository;
        this.ocrRepository = ocrRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.sessionRepository = sessionRepository;
        this.sessionAccess = sessionAccess;
        this.teacherRepository = teacherRepository;
        this.teacherScope = teacherScope;
        this.settingsRepository = settingsRepository;
        this.storageService = storageService;
        this.aiClientService = aiClientService;
        this.attendanceService = attendanceService;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    public record OcrSummaryDto(
            String extractedText, String summary, String suggestedCategory,
            String extractedDates, boolean duplicateHashMatch,
            boolean dateInconsistencyFlag, String missingInfoFlags, String reviewNotes
    ) {}

    public record ExcuseDto(
            Long id, Long studentId, String studentName, String rollNumber,
            Long lectureSessionId, String subjectCode,
            LocalDate startDate, LocalDate endDate,
            ExcuseRequest.ExcuseCategory category, String explanation,
            Long attachmentId, String attachmentName,
            ExcuseRequest.ExcuseStatus status, String teacherComment, String studentClarification,
            OcrSummaryDto ocr, Instant createdAt, Instant reviewedAt
    ) {}

    @Transactional
    public ExcuseDto submit(Long lectureSessionId, LocalDate startDate, LocalDate endDate,
                            ExcuseRequest.ExcuseCategory category, String explanation, MultipartFile document) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));

        if (endDate.isBefore(startDate)) {
            throw new BusinessException("End date cannot be before start date.");
        }

        LectureSession session = null;
        if (lectureSessionId != null) {
            session = sessionRepository.findWithDetailsByIdAndInstitutionId(lectureSessionId, principal.getInstitutionId())
                    .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));
            if (session.getStatus() == LectureSession.SessionStatus.CANCELLED) {
                throw new BusinessException("Cancelled lecture sessions do not require an excuse request.");
            }
            if (!enrollmentRepository.isEnrolledOn(principal.getInstitutionId(), student.getId(),
                    session.getClassSection().getId(), session.getSessionDate())) {
                throw new ForbiddenException("You are not enrolled in this lecture session.");
            }
            if (excuseRepository.existsByStudentIdAndLectureSessionIdAndStatusIn(
                    student.getId(), lectureSessionId, ACTIVE_EXCUSE_STATUSES)) {
                throw new ConflictException("An active or approved excuse request already exists for this lecture session.");
            }
        }

        InstitutionSettings settings = settingsRepository.findByInstitutionId(principal.getInstitutionId())
                .orElseGet(InstitutionSettings::new);

        StorageService.StoredFileResult stored = null;
        if (document != null && !document.isEmpty()) {
            stored = storageService.storeExcuseDocument(
                    document, student.getInstitution(), student.getUser(), settings.getDocumentRetentionDays());
        }

        ExcuseRequest req = new ExcuseRequest();
        req.setInstitution(student.getInstitution());
        req.setStudent(student);
        req.setLectureSession(session);
        req.setStartDate(startDate);
        req.setEndDate(endDate);
        req.setCategory(category);
        req.setExplanation(explanation.trim());
        if (stored != null) req.setAttachment(stored.attachment());
        req.setStatus(ExcuseRequest.ExcuseStatus.PENDING);
        req = excuseRepository.save(req);

        if (stored != null) {
            JsonNode aiAnalysis = aiClientService.analyzeDocument(
                    stored.bytes(), stored.attachment().getOriginalFilename(), stored.attachment().getContentType());

            OcrResult ocr = new OcrResult();
            ocr.setInstitution(student.getInstitution());
            ocr.setExcuseRequest(req);
            ocr.setDuplicateHashMatch(stored.duplicateHashExists());

            if (aiAnalysis != null && aiAnalysis.path("success").asBoolean(false)) {
                String extractedDates = aiAnalysis.path("extracted_dates").toString();
                boolean dateMismatch = detectDateInconsistency(extractedDates, startDate, endDate);
                ocr.setExtractedText(aiAnalysis.path("extracted_text").asText(""));
                ocr.setSummary(aiAnalysis.path("summary").asText(""));
                ocr.setSuggestedCategory(aiAnalysis.path("suggested_category").asText("OTHER"));
                ocr.setExtractedDates(extractedDates);
                ocr.setDateInconsistencyFlag(dateMismatch);
                ocr.setMissingInfoFlags(aiAnalysis.path("missing_info_flags").toString());
                ocr.setReviewNotes("Automated OCR text extraction & heuristic flags only; manual verification required.");
                ocr.setModelVersion(aiAnalysis.path("model_version").asText("tesseract_ocr"));
            } else {
                ocr.setExtractedText("");
                ocr.setSummary("OCR service unavailable at submission time; manual document inspection required.");
                ocr.setReviewNotes("Manual review required.");
                ocr.setModelVersion("unavailable");
            }
            ocrRepository.save(ocr);
        }

        auditService.log("EXCUSE_SUBMITTED", "EXCUSE_REQUEST", String.valueOf(req.getId()), "SUCCESS",
                "Student=" + student.getRollNumber() + " Category=" + category);
        return toDto(req);
    }

    @Transactional(readOnly = true)
    public List<ExcuseDto> myExcuses() {
        Student student = studentRepository.findByUserId(SecurityUtils.currentUser().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        return excuseRepository.findByStudentIdOrderByCreatedAtDesc(student.getId())
                .stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<ExcuseDto> listForReview(ExcuseRequest.ExcuseStatus status, int page, int size) {
        var principal = SecurityUtils.currentUser();
        Long instId = principal.getInstitutionId();
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            List<Long> sectionIds = teacherScope.assignedSectionIds(principal, false);
            List<Long> safeSectionIds = sectionIds.isEmpty() ? List.of(-1L) : sectionIds;
            Page<ExcuseRequest> result = excuseRepository.findTeacherScoped(
                    instId, teacher.getId(), safeSectionIds, status, pageable);
            return PageResponse.from(result.map(this::toDto));
        }
        Page<ExcuseRequest> result = status != null
                ? excuseRepository.findByInstitutionIdAndStatusOrderByCreatedAtDesc(instId, status, pageable)
                : excuseRepository.findByInstitutionIdOrderByCreatedAtDesc(instId, pageable);
        return PageResponse.from(result.map(this::toDto));
    }

    @Transactional
    public ExcuseDto withdraw(Long excuseId) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        ExcuseRequest req = excuseRepository.findByIdAndInstitutionId(excuseId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Excuse request not found"));
        if (!req.getStudent().getId().equals(student.getId())) {
            throw new ForbiddenException("Cannot withdraw another student's excuse request.");
        }
        if (req.getStatus() != ExcuseRequest.ExcuseStatus.PENDING
                && req.getStatus() != ExcuseRequest.ExcuseStatus.CLARIFICATION_REQUIRED
                && req.getStatus() != ExcuseRequest.ExcuseStatus.ON_HOLD) {
            throw new BusinessException("Only pending or open excuse requests can be withdrawn.");
        }
        req.setStatus(ExcuseRequest.ExcuseStatus.WITHDRAWN);
        req = excuseRepository.save(req);
        auditService.log("EXCUSE_WITHDRAWN", "EXCUSE_REQUEST", String.valueOf(req.getId()), "SUCCESS",
                "Student withdrew request");
        return toDto(req);
    }

    @Transactional
    public ExcuseDto respondClarification(Long excuseId, String clarification) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        ExcuseRequest req = excuseRepository.findByIdAndInstitutionId(excuseId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Excuse request not found"));
        if (!req.getStudent().getId().equals(student.getId())) {
            throw new ForbiddenException("Cannot update another student's excuse request.");
        }
        req.setStudentClarification(clarification.trim());
        if (req.getStatus() == ExcuseRequest.ExcuseStatus.CLARIFICATION_REQUIRED) {
            req.setStatus(ExcuseRequest.ExcuseStatus.UNDER_REVIEW);
        }
        req = excuseRepository.save(req);
        auditService.log("EXCUSE_CLARIFICATION_ADDED", "EXCUSE_REQUEST", String.valueOf(req.getId()), "SUCCESS",
                "Student provided clarification");
        return toDto(req);
    }

    @Transactional
    public ExcuseDto review(Long excuseId, ExcuseRequest.ExcuseStatus newStatus, String comment) {
        var principal = SecurityUtils.currentUser();
        if (principal.getRole() == Role.STUDENT || principal.getRole() == Role.PARENT) {
            throw new ForbiddenException("Only teachers or admins may review excuse requests.");
        }
        if (newStatus == ExcuseRequest.ExcuseStatus.WITHDRAWN) {
            throw new BusinessException("Review decisions cannot mark a request as withdrawn.");
        }
        ExcuseRequest req = excuseRepository.findByIdAndInstitutionId(excuseId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Excuse request not found"));
        if (principal.getRole() == Role.TEACHER && !canTeacherAccessExcuse(principal, req)) {
            throw new ForbiddenException("Excuse request is outside your assigned sections or lectures.");
        }
        if (req.getStatus() == ExcuseRequest.ExcuseStatus.WITHDRAWN) {
            throw new BusinessException("This excuse request was already withdrawn by the student.");
        }

        req.setStatus(newStatus);
        req.setTeacherComment(comment);
        req.setReviewedByUserId(principal.getId());
        req.setReviewedAt(Instant.now());
        req = excuseRepository.save(req);

        if (newStatus == ExcuseRequest.ExcuseStatus.APPROVED) {
            applyExcusedAttendance(req);
        }

        notificationService.notifyUser(req.getStudent().getUser(), "EXCUSE_UPDATE",
                "Excuse Request " + newStatus.name(),
                "Your excuse request (#" + req.getId() + ") status is now " + newStatus.name()
                        + (comment != null && !comment.isBlank() ? ": " + comment : ""),
                "/excuses",
                "EXCUSE:" + req.getId() + ":" + newStatus.name());

        auditService.log("EXCUSE_" + newStatus.name(), "EXCUSE_REQUEST", String.valueOf(req.getId()), "SUCCESS",
                comment != null ? comment : "Reviewed");
        return toDto(req);
    }

    @Transactional(readOnly = true)
    public boolean canTeacherAccessExcuse(UserPrincipal principal, ExcuseRequest req) {
        if (req.getLectureSession() != null && sessionAccess.canManageAsTeacher(req.getLectureSession())) {
            return true;
        }
        List<Long> sectionIds = teacherScope.assignedSectionIds(principal, false);
        if (sectionIds.isEmpty()) {
            return false;
        }
        return enrollmentRepository.findByStudentIdAndStatus(req.getStudent().getId(), "ACTIVE")
                .stream()
                .anyMatch(e -> sectionIds.contains(e.getClassSection().getId()));
    }

    @Transactional(readOnly = true)
    public boolean canTeacherAccessAttachment(UserPrincipal principal, Long attachmentId) {
        return excuseRepository.findByAttachmentIdAndInstitutionId(attachmentId, principal.getInstitutionId())
                .map(req -> canTeacherAccessExcuse(principal, req))
                .orElse(false);
    }

    private void applyExcusedAttendance(ExcuseRequest req) {
        if (req.getLectureSession() != null) {
            attendanceService.markSingle(
                    req.getLectureSession().getId(),
                    req.getStudent().getId(),
                    AttendanceStatus.EXCUSED,
                    AttendanceMethod.EXCUSE_APPROVED,
                    null,
                    "Excuse #" + req.getId() + " approved",
                    null,
                    false
            );
            return;
        }
        List<Long> sectionIds = enrollmentRepository.findByStudentIdAndStatus(req.getStudent().getId(), "ACTIVE")
                .stream().map(e -> e.getClassSection().getId()).toList();
        if (sectionIds.isEmpty()) return;

        List<LectureSession> sessions = sessionRepository
                .findByClassSectionIdInAndSessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                        sectionIds, req.getStartDate(), req.getEndDate());
        for (LectureSession s : sessions) {
            if (s.getStatus() == LectureSession.SessionStatus.CANCELLED) continue;
            attendanceService.markSingle(
                    s.getId(),
                    req.getStudent().getId(),
                    AttendanceStatus.EXCUSED,
                    AttendanceMethod.EXCUSE_APPROVED,
                    null,
                    "Excuse #" + req.getId() + " approved",
                    null,
                    false
            );
        }
    }

    private static boolean detectDateInconsistency(String extractedDatesJson, LocalDate start, LocalDate end) {
        if (extractedDatesJson == null || extractedDatesJson.isBlank() || extractedDatesJson.equals("[]")) {
            return false;
        }
        String sYear = String.valueOf(start.getYear());
        String eYear = String.valueOf(end.getYear());
        // Flag if extracted dates do not contain even the year of the requested absence
        return !extractedDatesJson.contains(sYear) && !extractedDatesJson.contains(eYear);
    }

    private ExcuseDto toDto(ExcuseRequest r) {
        var attachment = r.getAttachment();
        if (attachment != null && attachment.isExpired(Instant.now())) {
            attachment = null;
        }
        OcrSummaryDto ocrDto = attachment == null ? null : ocrRepository.findByExcuseRequestId(r.getId())
                .map(o -> new OcrSummaryDto(
                        o.getExtractedText(), o.getSummary(), o.getSuggestedCategory(),
                        o.getExtractedDates(), o.isDuplicateHashMatch(),
                        o.isDateInconsistencyFlag(), o.getMissingInfoFlags(), o.getReviewNotes()))
                .orElse(null);

        return new ExcuseDto(
                r.getId(),
                r.getStudent().getId(),
                r.getStudent().getUser().getFullName(),
                r.getStudent().getRollNumber(),
                r.getLectureSession() != null ? r.getLectureSession().getId() : null,
                r.getLectureSession() != null ? r.getLectureSession().getSubject().getCode() : null,
                r.getStartDate(),
                r.getEndDate(),
                r.getCategory(),
                r.getExplanation(),
                attachment != null ? attachment.getId() : null,
                attachment != null ? attachment.getOriginalFilename() : null,
                r.getStatus(),
                r.getTeacherComment(),
                r.getStudentClarification(),
                ocrDto,
                r.getCreatedAt(),
                r.getReviewedAt()
        );
    }
}
