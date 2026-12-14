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
import com.attendiq.timetable.LectureSessionAccess;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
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
    private final LectureSessionAccess sessionAccess;
    private final InstitutionSettingsRepository settingsRepository;
    private final AttendanceRecordRepository attendanceRepository;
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
                              LectureSessionAccess sessionAccess,
                              InstitutionSettingsRepository settingsRepository,
                              AttendanceRecordRepository attendanceRepository,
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
        this.sessionAccess = sessionAccess;
        this.settingsRepository = settingsRepository;
        this.attendanceRepository = attendanceRepository;
        this.attendanceService = attendanceService;
        this.aiClientService = aiClientService;
        this.rateLimitService = rateLimitService;
        this.properties = properties;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    public record ConsentStatusDto(Long studentId, boolean consented, String consentVersion, Instant consentedAt, Instant revokedAt, boolean faceEnrolled, String modelVersion, boolean automaticCheckInAllowed) {}
    public record EnrollmentResultDto(Long enrollmentId, Long studentId, int sampleCount, BigDecimal qualityScore, String modelVersion, boolean duplicateWarning) {}
    public record LivenessChallengeDto(String nonce, LivenessChallenge.ChallengeType challengeType, Instant expiresAt, String instruction) {}
    public record LiveVerifyResultDto(boolean verified, boolean matched, boolean livenessPassed, double confidence, String antiSpoofStatus, String message, AttendanceService.AttendanceRecordDto attendance) {}
    public record DetectedFaceDto(Long studentId, String studentName, String rollNumber, double confidence, List<Integer> boundingBox, boolean matched) {}
    private record PreviewClaims(Long institutionId, Long userId, Long sessionId, Instant openedAt,
                                 Instant expiresAt, Set<Long> matchedStudents) {}
    public record ClassroomRecognitionPreviewDto(Long lectureSessionId, String previewToken, int totalFacesDetected, int matchedCount, int unknownFacesCount, List<DetectedFaceDto> detections, String modelVersion, String aiMode) {}

    @Transactional(readOnly = true)
    public ConsentStatusDto getMyConsentStatus(Long targetStudentId) {
        var principal = SecurityUtils.currentUser();
        Student student = resolveStudent(targetStudentId, principal.getRole(), principal.getId(), principal.getInstitutionId());
        BiometricConsent consent = consentRepository.findByStudentId(student.getId()).orElse(null);
        FaceEnrollment enrollment = enrollmentRepository.findTopByStudentIdAndActiveTrueOrderByCreatedAtDesc(student.getId()).orElse(null);
        boolean autoAllowed = settingsRepository.findByInstitutionId(student.getInstitution().getId())
                .map(InstitutionSettings::isAutomaticBiometricCheckInEnabled)
                .orElse(false);
        return new ConsentStatusDto(
                student.getId(),
                consent != null && consent.isConsented(),
                consent != null ? consent.getConsentVersion() : "v1",
                consent != null ? consent.getConsentedAt() : null,
                consent != null ? consent.getRevokedAt() : null,
                enrollment != null,
                enrollment != null ? enrollment.getModelVersion() : null,
                autoAllowed
        );
    }

    @Transactional
    public ConsentStatusDto setConsent(Long targetStudentId, boolean consented, String ip) {
        var principal = SecurityUtils.currentUser();
        if (consented && principal.getRole() != Role.STUDENT) {
            throw new ForbiddenException("Only a student can grant their biometric consent.");
        }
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
            embeddingRepository.flush();
            enrollmentRepository.flush();
        }
        consentRepository.save(consent);
        consentRepository.flush();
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
        embeddingRepository.flush();
        enrollmentRepository.flush();
        auditService.log("BIOMETRIC_DATA_DELETED", "STUDENT", String.valueOf(student.getId()), "SUCCESS",
                "Deleted all stored face enrollments and embeddings");
    }

    @Transactional
    public EnrollmentResultDto enrollStudentFace(Long studentId, List<MultipartFile> images) throws Exception {
        var principal = SecurityUtils.currentUser();
        if (principal.getRole() != Role.STUDENT) {
            throw new ForbiddenException("Only a student can enroll their own biometric samples.");
        }
        Student student = resolveStudent(studentId, principal.getRole(), principal.getId(), principal.getInstitutionId());

        BiometricConsent consent = consentRepository.findByStudentId(student.getId()).orElse(null);
        if (consent == null || !consent.isConsented()) {
            throw new BusinessException("Explicit biometric consent must be granted before face enrollment.");
        }
        if (images == null || images.size() < 3 || images.size() > 5) {
            throw new BusinessException("Upload three to five distinct face samples.");
        }

        List<byte[]> bytesList = new ArrayList<>();
        List<String> namesList = new ArrayList<>();
        for (MultipartFile img : images) {
            if (!img.isEmpty()) {
                bytesList.add(img.getBytes());
                namesList.add(img.getOriginalFilename() != null ? img.getOriginalFilename() : "sample.jpg");
            }
        }
        if (bytesList.size() < 3 || bytesList.stream().map(CryptoUtil::sha256Hex).distinct().count() != bytesList.size()) {
            throw new BusinessException("Upload at least three distinct face samples.");
        }

        long t0 = System.currentTimeMillis();
        JsonNode aiResp = aiClientService.enrollFaces(bytesList, namesList);
        long latency = System.currentTimeMillis() - t0;

        String modelVersion = aiResp.path("model_version").asText("unknown");
        String aiMode = aiResp.path("ai_mode").asText("REAL");
        logInference(student.getInstitution(), "FACE_ENROLL", modelVersion, aiMode, latency, aiResp.path("success").asBoolean(false));

        if (!aiResp.path("success").asBoolean(false) || aiResp.path("samples").size() < 3) {
            throw new BusinessException("At least three samples must pass face detection and quality checks.");
        }
        for (JsonNode sample : aiResp.path("samples")) {
            if (!sample.path("embedding").isArray() || sample.path("embedding").size() != 128) {
                throw new BusinessException("The face service returned an invalid sample.");
            }
        }
        embeddingRepository.deleteByStudentId(student.getId());
        enrollmentRepository.deleteByStudentId(student.getId());
        embeddingRepository.flush();
        enrollmentRepository.flush();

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

        sessionAccess.requireStudentCheckIn(session, student);
        InstitutionSettings settings = settingsRepository.findByInstitutionId(principal.getInstitutionId())
                .orElseGet(InstitutionSettings::new);
        if (!settings.isAutomaticBiometricCheckInEnabled()) {
            throw new BusinessException("Automatic 2D webcam attendance is disabled by institution policy due to video-replay limitations. Use Dynamic QR or manual attendance.");
        }
        requireConsent(student.getId());
        var existingRecord = attendanceRepository.findByLectureSessionIdAndStudentId(session.getId(), student.getId())
                .orElse(null);
        if (existingRecord != null && existingRecord.getStatus() != AttendanceStatus.NOT_MARKED) {
            throw new ConflictException("Your attendance is already recorded (" + existingRecord.getStatus().name() + ") for this lecture session.");
        }
        List<FaceEmbedding> activeEmbeddings = embeddingRepository.findByStudentIdAndEnrollmentActiveTrue(student.getId());
        if (activeEmbeddings.isEmpty()) {
            throw new BusinessException("Enroll your face in Biometrics & Privacy before live verification, or use QR attendance.");
        }
        String activeModel = activeFaceModel();
        if (activeEmbeddings.stream().noneMatch(e -> activeModel.equals(e.getModelVersion()))) {
            throw new BusinessException("Re-enroll your face samples for the active face model (" + activeModel + "), or use QR attendance.");
        }

        LivenessChallenge.ChallengeType[] types = {
                LivenessChallenge.ChallengeType.BLINK,
                LivenessChallenge.ChallengeType.HEAD_LEFT,
                LivenessChallenge.ChallengeType.HEAD_RIGHT,
                LivenessChallenge.ChallengeType.BLINK_AND_TURN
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
            case BLINK -> "Look straight into the guide, then blink naturally 1–2 times during automatic capture.";
            case HEAD_LEFT -> "Look straight ahead first, then turn your head slightly to your left during automatic capture.";
            case HEAD_RIGHT -> "Look straight ahead first, then turn your head slightly to your right during automatic capture.";
            case BLINK_AND_TURN -> "Look straight ahead first, then blink once and turn your head slightly left or right.";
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
        if (!settings.isAutomaticBiometricCheckInEnabled()) {
            throw new BusinessException("Automatic 2D webcam attendance is disabled by institution policy due to video-replay limitations. Use Dynamic QR or manual attendance.");
        }
        rateLimitService.checkLimit("live-verify:" + student.getId(),
                Math.max(3, settings.getMaxBiometricAttemptsPerSession() * 3), 300);

        LivenessChallenge ch = challengeRepository.findByNonceAndStudentId(nonce, student.getId())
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
        sessionAccess.requireStudentCheckIn(session, student);
        requireConsent(student.getId());
        var existingRecord = attendanceRepository.findByLectureSessionIdAndStudentId(session.getId(), student.getId())
                .orElse(null);
        if (existingRecord != null && existingRecord.getStatus() != AttendanceStatus.NOT_MARKED) {
            throw new ConflictException("Your attendance is already recorded (" + existingRecord.getStatus().name() + ") for this lecture session.");
        }
        if (session.getOpenedAt() != null && ch.getCreatedAt().isBefore(session.getOpenedAt())) {
            throw new BusinessException("The lecture was reopened. Request a new liveness challenge.");
        }
        String model = activeFaceModel();
        List<FaceEmbedding> stored = embeddingRepository.findByStudentIdAndEnrollmentActiveTrue(student.getId())
                .stream().filter(embedding -> model.equals(embedding.getModelVersion())).toList();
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
        if (frameBytes.size() < 3 || frameBytes.size() > 6
                || frameBytes.stream().map(CryptoUtil::sha256Hex).distinct().count() != frameBytes.size()) {
            throw new BusinessException("Capture three to six distinct frames to complete the challenge.");
        }

        ch.setUsedAt(Instant.now());

        long t0 = System.currentTimeMillis();
        JsonNode aiResp = aiClientService.verifyLive(frameBytes, ch.getChallengeType().name(), refVectors);
        long latency = System.currentTimeMillis() - t0;

        boolean matched = aiResp.path("matched").asBoolean(false);
        boolean livenessPassed = aiResp.path("liveness_passed").asBoolean(false);
        boolean verified = aiResp.path("verified").asBoolean(false) && matched && livenessPassed
                && model.equals(aiResp.path("model_version").asText());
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

        AttendanceStatus status = sessionAccess.checkInStatus(session, Instant.now());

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
        sessionAccess.requireStaff(session);
        sessionAccess.requireOpenCheckIn(session);
        if (!Double.isFinite(threshold) || threshold < 0.36 || threshold > 1 || image.isEmpty()) {
            throw new BusinessException("Upload a classroom photo and use a valid similarity threshold.");
        }
        rateLimitService.checkLimit("classroom-recognition:" + principal.getId(), 12, 60);
        String currentModel = activeFaceModel();
        List<Student> roster = studentEnrollmentRepository.findEffectiveRoster(
                        principal.getInstitutionId(), session.getClassSection().getId(), session.getSessionDate())
                .stream().map(enrollment -> enrollment.getStudent()).toList();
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
        Set<Long> consented = consentRepository.findByStudentIdInAndConsentedTrue(rosterIds).stream()
                .map(consent -> consent.getStudent().getId()).collect(java.util.stream.Collectors.toSet());
        for (FaceEmbedding fe : embeddingRepository.findByStudentIdInAndEnrollmentActiveTrue(rosterIds)) {
            if (!currentModel.equals(fe.getModelVersion()) || !consented.contains(fe.getStudent().getId())) continue;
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

        if (!aiResp.path("success").asBoolean(false) || !currentModel.equals(modelVersion)) {
            throw new BusinessException("The photo could not be analyzed. Use manual or QR attendance.");
        }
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
                if (st != null && consented.contains(sId)) {
                    boolean first = matchedIds.add(sId);
                    String name = first ? st.getUser().getFullName() : "Duplicate: " + st.getUser().getFullName();
                    detections.add(new DetectedFaceDto(st.getId(), name, st.getRollNumber(), conf, bbox, first));
                }
            } else {
                unknownCount++;
                detections.add(new DetectedFaceDto(null, "Unknown Face", null, conf, bbox, false));
            }
        }

        PreviewClaims claims = new PreviewClaims(principal.getInstitutionId(), principal.getId(), sessionId,
                session.getOpenedAt(), Instant.now().plusSeconds(600), matchedIds);
        String previewToken = CryptoUtil.encryptAesGcm(objectMapper.writeValueAsString(claims), previewKey());
        return new ClassroomRecognitionPreviewDto(
                sessionId,
                previewToken,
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
            Long sessionId, List<Long> presentStudentIds, String previewToken) {
        var principal = SecurityUtils.currentUser();
        var session = sessionAccess.lockSession(sessionId, principal.getInstitutionId());
        sessionAccess.requireStaff(session);
        sessionAccess.requireOpenCheckIn(session);
        PreviewClaims claims;
        try {
            claims = objectMapper.readValue(CryptoUtil.decryptAesGcm(previewToken, previewKey()), PreviewClaims.class);
        } catch (Exception exception) {
            throw new BusinessException("The photo preview is invalid. Analyze a photo again.");
        }
        if (!claims.institutionId().equals(principal.getInstitutionId()) || !claims.userId().equals(principal.getId())
                || !claims.sessionId().equals(sessionId) || !Objects.equals(claims.openedAt(), session.getOpenedAt())
                || !Instant.now().isBefore(claims.expiresAt()) || !claims.matchedStudents().containsAll(presentStudentIds)) {
            throw new ForbiddenException("The photo preview cannot confirm these students in this session.");
        }
        List<AttendanceService.AttendanceRecordDto> saved = new ArrayList<>();
        for (Long studentId : new LinkedHashSet<>(presentStudentIds)) {
            requireConsent(studentId);
            saved.add(attendanceService.markSingle(sessionId, studentId, AttendanceStatus.PRESENT,
                    AttendanceMethod.FACE_CLASSROOM_PHOTO, null, "Teacher confirmed a classroom photo match",
                    "classroom-photo:" + sessionId + ":" + studentId, false));
        }
        return saved;
    }

    private void requireConsent(Long studentId) {
        if (!consentRepository.findByStudentId(studentId).map(BiometricConsent::isConsented).orElse(false)) {
            throw new BusinessException("Biometric consent is required. Use manual or QR attendance.");
        }
    }

    private String activeFaceModel() {
        JsonNode status = aiClientService.getStatus();
        if (status == null || !status.path("ai_available").asBoolean(false)) {
            throw new BusinessException("Face recognition is unavailable. Use manual or QR attendance.");
        }
        return status.path("model_version").asText();
    }

    private String previewKey() {
        return CryptoUtil.hmacSha256Hex(properties.getJwt().getSecret(), "attendiq:classroom-photo-preview");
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
