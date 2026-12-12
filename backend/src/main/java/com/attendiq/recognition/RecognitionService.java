package com.attendiq.recognition;

import com.attendiq.attendance.*;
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
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class RecognitionService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final BiometricConsentRepository consentRepository;
    private final FaceEnrollmentRepository enrollmentRepository;
    private final FaceEmbeddingRepository embeddingRepository;
    private final LivenessChallengeRepository challengeRepository;
    private final AiInferenceLogRepository inferenceLogRepository;
    private final StudentRepository studentRepository;
    private final StudentEnrollmentRepository studentEnrollmentRepository;
    private final LectureSessionRepository sessionRepository;
    private final InstitutionSettingsRepository settingsRepository;
    private final AttendanceService attendanceService;
    private final AiClientService aiClientService;
    private final RateLimitService rateLimitService;
    private final AttendIQProperties properties;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public RecognitionService(BiometricConsentRepository consentRepository,
                              FaceEnrollmentRepository enrollmentRepository,
                              FaceEmbeddingRepository embeddingRepository,
                              LivenessChallengeRepository challengeRepository,
                              AiInferenceLogRepository inferenceLogRepository,
                              StudentRepository studentRepository,
                              StudentEnrollmentRepository studentEnrollmentRepository,
                              LectureSessionRepository sessionRepository,
                              InstitutionSettingsRepository settingsRepository,
                              AttendanceService attendanceService,
                              AiClientService aiClientService,
                              RateLimitService rateLimitService,
                              AttendIQProperties properties,
                              AuditService auditService,
                              ObjectMapper objectMapper) {
        this.consentRepository = consentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.embeddingRepository = embeddingRepository;
        this.challengeRepository = challengeRepository;
        this.inferenceLogRepository = inferenceLogRepository;
        this.studentRepository = studentRepository;
        this.studentEnrollmentRepository = studentEnrollmentRepository;
        this.sessionRepository = sessionRepository;
        this.settingsRepository = settingsRepository;
        this.attendanceService = attendanceService;
        this.aiClientService = aiClientService;
        this.rateLimitService = rateLimitService;
        this.properties = properties;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public record ConsentStatusDto(Long studentId, boolean consented, String consentVersion, Instant consentedAt, Instant revokedAt, boolean faceEnrolled, String modelVersion) {}
    public record EnrollmentResultDto(Long enrollmentId, Long studentId, int sampleCount, BigDecimal qualityScore, String modelVersion, boolean duplicateWarning) {}
    public record LivenessChallengeDto(String nonce, LivenessChallenge.ChallengeType challengeType, Instant expiresAt, String instruction) {}
    public record LiveVerifyResultDto(boolean verified, boolean matched, boolean livenessPassed, double confidence, String antiSpoofStatus, String message, AttendanceService.AttendanceRecordDto attendance) {}
    public record DetectedFaceDto(Long studentId, String studentName, String rollNumber, double confidence, List<Integer> boundingBox, boolean matched) {}
    public record ClassroomRecognitionPreviewDto(Long lectureSessionId, int totalFacesDetected, int matchedCount, int unknownFacesCount, List<DetectedFaceDto> detections, String modelVersion, String aiMode) {}

    @Transactional(readOnly = true)
    public ConsentStatusDto getMyConsentStatus(Long targetStudentId) {
        var principal = SecurityUtils.currentUser();
        Student student = resolveStudent(targetStudentId, principal.getRole(), principal.getId(), principal.getInstitutionId());
        BiometricConsent consent = consentRepository.findByStudentId(student.getId()).orElse(null);
        FaceEnrollment enrollment = enrollmentRepository.findTopByStudentIdAndActiveTrueOrderByCreatedAtDesc(student.getId()).orElse(null);
        return new ConsentStatusDto(
                student.getId(),
                consent != null && consent.isConsented(),
                consent != null ? consent.getConsentVersion() : "v1",
                consent != null ? consent.getConsentedAt() : null,
                consent != null ? consent.getRevokedAt() : null,
                enrollment != null,
                enrollment != null ? enrollment.getModelVersion() : null
        );
    }

    @Transactional
    public ConsentStatusDto setConsent(Long targetStudentId, boolean consented, String ip) {
        var principal = SecurityUtils.currentUser();
        Student student = resolveStudent(targetStudentId, principal.getRole(), principal.getId(), principal.getInstitutionId());

        BiometricConsent consent = consentRepository.findByStudentId(student.getId()).orElseGet(() -> {
            BiometricConsent c = new BiometricConsent();
            c.setInstitution(student.getInstitution());
            c.setStudent(student);
            return c;
        });

        consent.setConsented(consented);
        consent.setIpAddress(ip);
        if (consented) {
            consent.setConsentedAt(Instant.now());
            consent.setRevokedAt(null);
        } else {
            consent.setRevokedAt(Instant.now());
            embeddingRepository.deleteByStudentId(student.getId());
            enrollmentRepository.deleteByStudentId(student.getId());
        }
        consentRepository.save(consent);
        auditService.log(consented ? "BIOMETRIC_CONSENT_GRANTED" : "BIOMETRIC_CONSENT_REVOKED",
                "STUDENT", String.valueOf(student.getId()), "SUCCESS", "Biometric consent updated");

        return getMyConsentStatus(student.getId());
    }

    @Transactional
    public void deleteMyBiometrics(Long targetStudentId) {
        var principal = SecurityUtils.currentUser();
        Student student = resolveStudent(targetStudentId, principal.getRole(), principal.getId(), principal.getInstitutionId());
        embeddingRepository.deleteByStudentId(student.getId());
        enrollmentRepository.deleteByStudentId(student.getId());
        auditService.log("BIOMETRIC_DATA_DELETED", "STUDENT", String.valueOf(student.getId()), "SUCCESS",
                "Deleted all stored face enrollments and embeddings");
    }

    @Transactional
    public EnrollmentResultDto enrollStudentFace(Long studentId, List<MultipartFile> images) throws Exception {
        var principal = SecurityUtils.currentUser();
        if (principal.getRole() == Role.PARENT) {
            throw new ForbiddenException("Parents cannot enroll student biometrics.");
        }
        Student student = resolveStudent(studentId, principal.getRole(), principal.getId(), principal.getInstitutionId());

        BiometricConsent consent = consentRepository.findByStudentId(student.getId()).orElse(null);
        if (consent == null || !consent.isConsented()) {
            throw new BusinessException("Explicit biometric consent must be granted before face enrollment.");
        }
        if (images == null || images.isEmpty()) {
            throw new BusinessException("At least one face sample image is required.");
        }

        List<byte[]> bytesList = new ArrayList<>();
        List<String> namesList = new ArrayList<>();
        for (MultipartFile img : images) {
            if (!img.isEmpty()) {
                bytesList.add(img.getBytes());
                namesList.add(img.getOriginalFilename() != null ? img.getOriginalFilename() : "sample.jpg");
            }
        }
        if (bytesList.isEmpty()) {
            throw new BusinessException("Uploaded face images are empty.");
        }

        long t0 = System.currentTimeMillis();
        JsonNode aiResp = aiClientService.enrollFaces(bytesList, namesList);
        long latency = System.currentTimeMillis() - t0;

        String modelVersion = aiResp.path("model_version").asText("unknown");
        String aiMode = aiResp.path("ai_mode").asText("REAL");
        logInference(student.getInstitution(), "FACE_ENROLL", modelVersion, aiMode, latency, aiResp.path("success").asBoolean(false));

        if (!aiResp.path("success").asBoolean(false)) {
            throw new BusinessException(aiResp.path("message").asText("Face enrollment rejected by quality or detection check."));
        }

        // Deactivate previous enrollment for clean re-enrollment
        enrollmentRepository.findByStudentIdAndActiveTrue(student.getId()).forEach(prev -> {
            prev.setActive(false);
            enrollmentRepository.save(prev);
        });

        FaceEnrollment enrollment = new FaceEnrollment();
        enrollment.setInstitution(student.getInstitution());
        enrollment.setStudent(student);
        enrollment.setModelVersion(modelVersion);
        enrollment.setSampleCount(aiResp.path("sample_count").asInt(bytesList.size()));
        enrollment.setQualityScore(BigDecimal.valueOf(aiResp.path("average_quality").asDouble(0.0)));
        enrollment.setActive(true);
        enrollment.setEnrolledByUserId(principal.getId());
        enrollment = enrollmentRepository.save(enrollment);

        JsonNode samples = aiResp.path("samples");
        for (JsonNode sample : samples) {
            String embeddingJson = objectMapper.writeValueAsString(sample.path("embedding"));
            FaceEmbedding fe = new FaceEmbedding();
            fe.setInstitution(student.getInstitution());
            fe.setStudent(student);
            fe.setEnrollment(enrollment);
            fe.setEmbeddingEncrypted(CryptoUtil.encryptAesGcm(embeddingJson, properties.getBiometric().getEncryptionKey()));
            fe.setEmbeddingHash(CryptoUtil.sha256Hex(embeddingJson));
            fe.setQualityScore(BigDecimal.valueOf(sample.path("quality_score").asDouble(0.0)));
            fe.setBlurScore(BigDecimal.valueOf(sample.path("blur_score").asDouble(0.0)));
            fe.setBrightnessScore(BigDecimal.valueOf(sample.path("brightness_score").asDouble(0.0)));
            fe.setModelVersion(modelVersion);
            embeddingRepository.save(fe);
        }

        auditService.log("FACE_ENROLLED", "STUDENT", String.valueOf(student.getId()), "SUCCESS",
                "Samples=" + enrollment.getSampleCount() + " Model=" + modelVersion);

        return new EnrollmentResultDto(
                enrollment.getId(),
                student.getId(),
                enrollment.getSampleCount(),
                enrollment.getQualityScore(),
                modelVersion,
                aiResp.path("duplicate_warning").asBoolean(false)
        );
    }

    @Transactional
    public LivenessChallengeDto issueLivenessChallenge(Long lectureSessionId) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        LectureSession session = sessionRepository.findWithDetailsByIdAndInstitutionId(lectureSessionId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));

        if (session.getStatus() != LectureSession.SessionStatus.OPEN) {
            throw new BusinessException("Lecture session is not open for attendance.");
        }
        if (!studentEnrollmentRepository.existsByStudentIdAndClassSectionIdAndStatus(
                student.getId(), session.getClassSection().getId(), "ACTIVE")) {
            throw new ForbiddenException("You are not enrolled in this class section.");
        }

        LivenessChallenge.ChallengeType[] types = {
                LivenessChallenge.ChallengeType.BLINK,
                LivenessChallenge.ChallengeType.HEAD_LEFT,
                LivenessChallenge.ChallengeType.HEAD_RIGHT
        };
        LivenessChallenge.ChallengeType chosen = types[RANDOM.nextInt(types.length)];

        LivenessChallenge ch = new LivenessChallenge();
        ch.setInstitution(session.getInstitution());
        ch.setStudent(student);
        ch.setLectureSession(session);
        ch.setChallengeType(chosen);
        ch.setNonce(CryptoUtil.randomToken(18));
        ch.setExpiresAt(Instant.now().plusSeconds(60));
        challengeRepository.save(ch);

        String instruction = switch (chosen) {
            case BLINK -> "Blink naturally 1–2 times while looking at the camera.";
            case HEAD_LEFT -> "Turn your head slightly to the left, then back to center.";
            case HEAD_RIGHT -> "Turn your head slightly to the right, then back to center.";
            case BLINK_AND_TURN -> "Blink naturally and turn your head slightly.";
        };
        return new LivenessChallengeDto(ch.getNonce(), chosen, ch.getExpiresAt(), instruction);
    }

    @Transactional
    public LiveVerifyResultDto verifyLiveAttendance(String nonce, List<MultipartFile> frames) throws Exception {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByUserId(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));

        InstitutionSettings settings = settingsRepository.findByInstitutionId(principal.getInstitutionId())
                .orElseGet(InstitutionSettings::new);
        rateLimitService.checkLimit("live-verify:" + student.getId(),
                Math.max(3, settings.getMaxBiometricAttemptsPerSession() * 3), 300);

        LivenessChallenge ch = challengeRepository.findByNonce(nonce)
                .orElseThrow(() -> new BusinessException("Invalid liveness challenge."));
        if (!ch.getStudent().getId().equals(student.getId())) {
            throw new ForbiddenException("Challenge does not belong to current student.");
        }
        if (ch.getUsedAt() != null) {
            throw new BusinessException("This liveness challenge has already been used. Please request a new challenge.");
        }
        if (ch.getExpiresAt().isBefore(Instant.now())) {
            throw new BusinessException("Liveness challenge expired. Please try again.");
        }

        LectureSession session = ch.getLectureSession();
        if (session.getStatus() != LectureSession.SessionStatus.OPEN) {
            throw new BusinessException("Lecture session is no longer open.");
        }

        List<FaceEmbedding> stored = embeddingRepository.findByStudentIdAndEnrollmentActiveTrue(student.getId());
        if (stored.isEmpty()) {
            throw new BusinessException("No active face enrollment found. Enroll your face or use QR attendance.");
        }

        List<List<Double>> refVectors = new ArrayList<>();
        for (FaceEmbedding fe : stored) {
            String json = CryptoUtil.decryptAesGcm(fe.getEmbeddingEncrypted(), properties.getBiometric().getEncryptionKey());
            refVectors.add(objectMapper.readValue(json, new TypeReference<>() {}));
        }

        List<byte[]> frameBytes = new ArrayList<>();
        for (MultipartFile f : frames) {
            if (!f.isEmpty()) frameBytes.add(f.getBytes());
        }
        if (frameBytes.isEmpty()) {
            throw new BusinessException("At least one camera frame is required.");
        }

        ch.setUsedAt(Instant.now());

        long t0 = System.currentTimeMillis();
        JsonNode aiResp = aiClientService.verifyLive(frameBytes, ch.getChallengeType().name(), refVectors);
        long latency = System.currentTimeMillis() - t0;

        boolean verified = aiResp.path("verified").asBoolean(false);
        boolean matched = aiResp.path("matched").asBoolean(false);
        boolean livenessPassed = aiResp.path("liveness_passed").asBoolean(false);
        double confidence = aiResp.path("confidence").asDouble(0.0);
        String antiSpoofStatus = aiResp.path("anti_spoof_status").asText("UNKNOWN");
        String message = aiResp.path("message").asText("Verification completed");

        ch.setPassed(verified);
        challengeRepository.save(ch);
        logInference(session.getInstitution(), "LIVE_VERIFY", aiResp.path("model_version").asText("unknown"),
                aiResp.path("ai_mode").asText("REAL"), latency, verified);

        if (!verified) {
            auditService.log("FACE_LIVE_FAILED", "LECTURE_SESSION", String.valueOf(session.getId()), "FAILURE", message);
            return new LiveVerifyResultDto(false, matched, livenessPassed, confidence, antiSpoofStatus, message, null);
        }

        AttendanceStatus status = AttendanceStatus.PRESENT;
        if (session.getOpenedAt() != null
                && Instant.now().isAfter(session.getOpenedAt().plus(settings.getLateWindowMinutes(), ChronoUnit.MINUTES))) {
            status = AttendanceStatus.LATE;
        }

        var attendanceDto = attendanceService.markSingle(
                session.getId(),
                student.getId(),
                status,
                AttendanceMethod.FACE_LIVE,
                BigDecimal.valueOf(confidence),
                "Face + challenge liveness verified (" + ch.getChallengeType() + ")",
                "face-live:" + session.getId() + ":" + student.getId(),
                false
        );

        return new LiveVerifyResultDto(true, matched, livenessPassed, confidence, antiSpoofStatus,
                "Attendance recorded as " + status.name(), attendanceDto);
    }

    @Transactional
    public ClassroomRecognitionPreviewDto recognizeClassroomPhoto(Long sessionId, MultipartFile image, double threshold) throws Exception {
        var principal = SecurityUtils.currentUser();
        LectureSession session = sessionRepository.findWithDetailsByIdAndInstitutionId(sessionId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Lecture session not found"));
        if (principal.getRole() == Role.TEACHER && !session.getTeacher().getUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("Teachers can only run classroom recognition on their own sessions.");
        }

        List<Student> roster = studentEnrollmentRepository.findByClassSectionIdAndStatus(session.getClassSection().getId(), "ACTIVE")
                .stream().map(e -> e.getStudent()).toList();
        if (roster.isEmpty()) {
            throw new BusinessException("No students are enrolled in this class section.");
        }

        Map<Long, Student> studentMap = new HashMap<>();
        List<Long> rosterIds = new ArrayList<>();
        for (Student s : roster) {
            studentMap.put(s.getId(), s);
            rosterIds.add(s.getId());
        }

        Map<String, List<List<Double>>> rosterEmbeddings = new LinkedHashMap<>();
        for (FaceEmbedding fe : embeddingRepository.findByStudentIdInAndEnrollmentActiveTrue(rosterIds)) {
            String json = CryptoUtil.decryptAesGcm(fe.getEmbeddingEncrypted(), properties.getBiometric().getEncryptionKey());
            List<Double> vec = objectMapper.readValue(json, new TypeReference<>() {});
            rosterEmbeddings.computeIfAbsent(String.valueOf(fe.getStudent().getId()), k -> new ArrayList<>()).add(vec);
        }

        if (rosterEmbeddings.isEmpty()) {
            throw new BusinessException("No enrolled face embeddings found for students in this section.");
        }

        long t0 = System.currentTimeMillis();
        JsonNode aiResp = aiClientService.recognizeClass(image.getBytes(), image.getOriginalFilename(), rosterEmbeddings, threshold);
        long latency = System.currentTimeMillis() - t0;

        String modelVersion = aiResp.path("model_version").asText("unknown");
        String aiMode = aiResp.path("ai_mode").asText("REAL");
        logInference(session.getInstitution(), "CLASSROOM_RECOGNIZE", modelVersion, aiMode, latency, aiResp.path("success").asBoolean(false));

        List<DetectedFaceDto> detections = new ArrayList<>();
        Set<Long> matchedIds = new HashSet<>();
        int unknownCount = 0;

        for (JsonNode d : aiResp.path("detections")) {
            boolean matched = d.path("matched").asBoolean(false);
            double conf = d.path("confidence").asDouble(0.0);
            List<Integer> bbox = new ArrayList<>();
            d.path("bbox").forEach(v -> bbox.add(v.asInt()));

            if (matched) {
                long sId = Long.parseLong(d.path("student_id").asText());
                Student st = studentMap.get(sId);
                if (st != null && matchedIds.add(sId)) {
                    detections.add(new DetectedFaceDto(st.getId(), st.getUser().getFullName(), st.getRollNumber(), conf, bbox, true));
                }
            } else {
                unknownCount++;
                detections.add(new DetectedFaceDto(null, "Unknown Face", null, conf, bbox, false));
            }
        }

        return new ClassroomRecognitionPreviewDto(
                sessionId,
                aiResp.path("total_faces_detected").asInt(detections.size()),
                matchedIds.size(),
                unknownCount,
                detections,
                modelVersion,
                aiMode
        );
    }

    @Transactional
    public List<AttendanceService.AttendanceRecordDto> confirmClassroomMatches(
            Long sessionId, List<Long> presentStudentIds, AttendanceMethod method) {
        List<AttendanceService.AttendanceRecordDto> saved = new ArrayList<>();
        AttendanceMethod effectiveMethod = (method == AttendanceMethod.FACE_REALTIME)
                ? AttendanceMethod.FACE_REALTIME
                : AttendanceMethod.FACE_CLASSROOM_PHOTO;

        // Note: Only confirmed matched students are marked PRESENT; undetected students are NOT auto-marked ABSENT.
        for (Long studentId : new LinkedHashSet<>(presentStudentIds)) {
            saved.add(attendanceService.markSingle(
                    sessionId,
                    studentId,
                    AttendanceStatus.PRESENT,
                    effectiveMethod,
                    null,
                    "Confirmed via " + effectiveMethod.name(),
                    null,
                    false
            ));
        }
        return saved;
    }

    private Student resolveStudent(Long targetStudentId, Role role, Long userId, Long instId) {
        if (role == Role.STUDENT || targetStudentId == null) {
            return studentRepository.findByUserId(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
        }
        return studentRepository.findByIdAndInstitutionId(targetStudentId, instId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
    }

    private void logInference(com.attendiq.institution.Institution inst, String op, String model, String mode, long ms, boolean ok) {
        AiInferenceLog log = new AiInferenceLog();
        log.setInstitution(inst);
        log.setOperation(op);
        log.setModelVersion(model);
        log.setAiMode(mode);
        log.setLatencyMs(ms);
        log.setSuccess(ok);
        inferenceLogRepository.save(log);
    }
}
