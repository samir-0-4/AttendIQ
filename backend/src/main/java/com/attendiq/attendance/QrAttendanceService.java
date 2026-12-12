package com.attendiq.attendance;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class QrAttendanceService {

    private final QrChallengeRepository challengeRepository;
    private final QrRedemptionRepository redemptionRepository;
    private final LectureSessionRepository sessionRepository;
    private final StudentRepository studentRepository;
    private final StudentEnrollmentRepository enrollmentRepository;
    private final InstitutionSettingsRepository settingsRepository;
    private final AttendanceService attendanceService;
    private final AttendIQProperties properties;
    private final AuditService auditService;

    public QrAttendanceService(QrChallengeRepository challengeRepository,
                               QrRedemptionRepository redemptionRepository,
                               LectureSessionRepository sessionRepository,
                               StudentRepository studentRepository,
                               StudentEnrollmentRepository enrollmentRepository,
                               InstitutionSettingsRepository settingsRepository,
                               AttendanceService attendanceService,
                               AttendIQProperties properties,
                               AuditService auditService) {
        this.challengeRepository = challengeRepository;
        this.redemptionRepository = redemptionRepository;
        this.sessionRepository = sessionRepository;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.settingsRepository = settingsRepository;
        this.attendanceService = attendanceService;
        this.properties = properties;
        this.auditService = auditService;
    }

    public record QrTokenResponse(Long lectureSessionId, String token, Instant issuedAt, Instant expiresAt, int rotationSeconds) {}

    @Transactional
    public QrTokenResponse generateChallenge(Long sessionId) {
        var principal = SecurityUtils.currentUser();
        LectureSession session = sessionRepository.findWithDetailsByIdAndInstitutionId(sessionId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));

        if (principal.getRole() == Role.TEACHER && !session.getTeacher().getUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("Teachers can only generate QR challenges for their own lecture sessions.");
        }
        if (session.getStatus() != LectureSession.SessionStatus.OPEN) {
            throw new BusinessException("Lecture session must be OPEN before generating a QR attendance challenge.");
        }

        InstitutionSettings settings = settingsRepository.findByInstitutionId(principal.getInstitutionId())
                .orElseGet(InstitutionSettings::new);
        int ttlSeconds = Math.max(10, settings.getQrRotationSeconds());

        challengeRepository.revokeActiveBySessionId(sessionId);

        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(ttlSeconds);
        String nonce = CryptoUtil.randomToken(18);
        String signature = signPayload(principal.getInstitutionId(), sessionId, nonce, expiresAt.getEpochSecond());

        QrChallenge challenge = new QrChallenge();
        challenge.setInstitution(session.getInstitution());
        challenge.setLectureSession(session);
        challenge.setNonce(nonce);
        challenge.setTokenSignature(signature);
        challenge.setIssuedAt(now);
        challenge.setExpiresAt(expiresAt);
        challenge.setRevoked(false);
        challenge.setCreatedByUserId(principal.getId());
        challengeRepository.save(challenge);

        String qrPayload = sessionId + "." + nonce + "." + expiresAt.getEpochSecond() + "." + signature;
        auditService.log("QR_CHALLENGE_GENERATED", "LECTURE_SESSION", String.valueOf(sessionId), "SUCCESS",
                "Expires in " + ttlSeconds + "s");
        return new QrTokenResponse(sessionId, qrPayload, now, expiresAt, ttlSeconds);
    }

    @Transactional
    public AttendanceService.AttendanceRecordDto redeemChallenge(String qrPayload) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));

        String[] parts = qrPayload != null ? qrPayload.trim().split("\\.") : new String[0];
        if (parts.length != 4) {
            throw new BusinessException("Invalid QR attendance token format.");
        }

        long sessionId;
        long expEpoch;
        try {
            sessionId = Long.parseLong(parts[0]);
            expEpoch = Long.parseLong(parts[2]);
        } catch (NumberFormatException e) {
            throw new BusinessException("Malformed QR attendance token.");
        }
        String nonce = parts[1];
        String providedSig = parts[3];

        String expectedSig = signPayload(principal.getInstitutionId(), sessionId, nonce, expEpoch);
        if (!MessageDigest.isEqual(expectedSig.getBytes(StandardCharsets.UTF_8), providedSig.getBytes(StandardCharsets.UTF_8))) {
            auditService.log("QR_REDEEM_INVALID_SIGNATURE", "LECTURE_SESSION", String.valueOf(sessionId), "FAILURE",
                    "Signature mismatch for student " + student.getRollNumber());
            throw new BusinessException("Invalid QR attendance signature.");
        }

        QrChallenge challenge = challengeRepository.findByNonce(nonce)
                .orElseThrow(() -> new BusinessException("Unknown QR attendance challenge."));
        if (!challenge.getLectureSession().getId().equals(sessionId)
                || !challenge.getInstitution().getId().equals(principal.getInstitutionId())) {
            throw new BusinessException("QR token does not belong to this session or institution.");
        }
        if (challenge.isRevoked()) {
            throw new BusinessException("This QR code has been rotated or closed.");
        }
        if (challenge.getExpiresAt().isBefore(Instant.now())) {
            throw new BusinessException("QR code has expired. Please scan the latest code.");
        }

        LectureSession session = challenge.getLectureSession();
        if (session.getStatus() != LectureSession.SessionStatus.OPEN) {
            throw new BusinessException("This lecture session is no longer accepting QR attendance.");
        }
        if (!enrollmentRepository.existsByStudentIdAndClassSectionIdAndStatus(
                student.getId(), session.getClassSection().getId(), "ACTIVE")) {
            throw new ForbiddenException("You are not enrolled in this class section.");
        }
        if (redemptionRepository.existsByLectureSessionIdAndStudentId(sessionId, student.getId())) {
            throw new ConflictException("Attendance has already been redeemed via QR for this lecture session.");
        }

        InstitutionSettings settings = settingsRepository.findByInstitutionId(principal.getInstitutionId())
                .orElseGet(InstitutionSettings::new);
        AttendanceStatus status = AttendanceStatus.PRESENT;
        if (session.getOpenedAt() != null
                && Instant.now().isAfter(session.getOpenedAt().plus(settings.getLateWindowMinutes(), ChronoUnit.MINUTES))) {
            status = AttendanceStatus.LATE;
        }

        QrRedemption redemption = new QrRedemption();
        redemption.setQrChallenge(challenge);
        redemption.setLectureSession(session);
        redemption.setStudent(student);
        redemptionRepository.save(redemption);

        return attendanceService.markSingle(
                sessionId,
                student.getId(),
                status,
                AttendanceMethod.QR,
                null,
                "Dynamic QR check-in",
                "qr:" + sessionId + ":" + student.getId(),
                false
        );
    }

    private String signPayload(Long instId, Long sessionId, String nonce, long expEpoch) {
        String raw = instId + ":" + sessionId + ":" + nonce + ":" + expEpoch;
        return CryptoUtil.hmacSha256Hex(properties.getJwt().getSecret(), raw);
    }
}
