package com.attendiq.attendance;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;

@Service
public class QrAttendanceService {

    private final QrChallengeRepository challengeRepository;
    private final QrRedemptionRepository redemptionRepository;
    private final StudentRepository studentRepository;
    private final LectureSessionAccess access;
    private final AttendanceService attendanceService;
    private final AttendIQProperties properties;
    private final AuditService auditService;

    public QrAttendanceService(QrChallengeRepository challengeRepository,
                               QrRedemptionRepository redemptionRepository,
                               StudentRepository studentRepository,
                               LectureSessionAccess access,
                               AttendanceService attendanceService,
                               AttendIQProperties properties,
                               AuditService auditService) {
        this.challengeRepository = challengeRepository;
        this.redemptionRepository = redemptionRepository;
        this.studentRepository = studentRepository;
        this.access = access;
        this.attendanceService = attendanceService;
        this.properties = properties;
        this.auditService = auditService;
    }

    public record QrTokenResponse(Long lectureSessionId, String token, Instant issuedAt, Instant expiresAt, int rotationSeconds) {}

    @Transactional
    public QrTokenResponse generateChallenge(Long sessionId) {
        var principal = SecurityUtils.currentUser();
        LectureSession session = access.lockSession(sessionId, principal.getInstitutionId());
        access.requireStaff(session);
        access.requireOpenCheckIn(session);

        var settings = access.policy(principal.getInstitutionId());
        int ttlSeconds = Math.max(10, settings.getQrRotationSeconds());

        challengeRepository.revokeActiveBySessionId(sessionId);

        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(ttlSeconds);
        Instant endsAt = access.endsAt(session);
        if (endsAt.isBefore(expiresAt)) expiresAt = endsAt;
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
        if (principal.getRole() != Role.STUDENT) throw new ForbiddenException("QR check-in requires a student account.");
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

        LectureSession session = access.lockSession(sessionId, principal.getInstitutionId());
        access.requireStudentCheckIn(session, student);
        QrChallenge challenge = challengeRepository.findByNonce(nonce)
                .orElseThrow(() -> new BusinessException("Unknown QR attendance challenge."));
        if (!challenge.getLectureSession().getId().equals(sessionId)
                || !challenge.getInstitution().getId().equals(principal.getInstitutionId())) {
            throw new BusinessException("QR token does not belong to this session or institution.");
        }
        if (challenge.isRevoked()) {
            throw new BusinessException("This QR code has been rotated or closed.");
        }
        if (challenge.getExpiresAt().getEpochSecond() != expEpoch
                || !Instant.now().isBefore(challenge.getExpiresAt())) {
            throw new BusinessException("QR code has expired. Please scan the latest code.");
        }

        if (redemptionRepository.existsByLectureSessionIdAndStudentId(sessionId, student.getId())) {
            throw new ConflictException("Attendance has already been redeemed via QR for this lecture session.");
        }

        AttendanceStatus status = access.checkInStatus(session, Instant.now());

        QrRedemption redemption = new QrRedemption();
        redemption.setQrChallenge(challenge);
        redemption.setLectureSession(session);
        redemption.setStudent(student);
        redemptionRepository.save(redemption);

        var record = attendanceService.markSingle(
                sessionId,
                student.getId(),
                status,
                AttendanceMethod.QR,
                null,
                "Dynamic QR check-in",
                "qr:" + sessionId + ":" + student.getId(),
                false
        );
        if (record.status() == AttendanceStatus.ABSENT || record.status() == AttendanceStatus.EXCUSED) {
            throw new ConflictException("Your attendance was already marked. Ask your teacher to review it.");
        }
        return record;
    }

    private String signPayload(Long instId, Long sessionId, String nonce, long expEpoch) {
        String raw = instId + ":" + sessionId + ":" + nonce + ":" + expEpoch;
        return CryptoUtil.hmacSha256Hex(properties.getJwt().getSecret(), raw);
    }
}
