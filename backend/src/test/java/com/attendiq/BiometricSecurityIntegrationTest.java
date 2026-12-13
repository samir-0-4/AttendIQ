package com.attendiq;

import com.attendiq.attendance.*;
import com.attendiq.course.*;
import com.attendiq.department.*;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.recognition.*;
import com.attendiq.security.JwtService;
import com.attendiq.security.Role;
import com.attendiq.security.UserPrincipal;
import com.attendiq.student.*;
import com.attendiq.teacher.*;
import com.attendiq.timetable.*;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BiometricSecurityIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JwtService jwt;
    @Autowired private InstitutionRepository institutions;
    @Autowired private InstitutionSettingsRepository settingsRepository;
    @Autowired private DepartmentRepository departments;
    @Autowired private AcademicYearRepository years;
    @Autowired private CourseRepository courses;
    @Autowired private SemesterRepository semesters;
    @Autowired private ClassroomRepository classrooms;
    @Autowired private ClassSectionRepository sections;
    @Autowired private SubjectRepository subjects;
    @Autowired private UserRepository users;
    @Autowired private TeacherRepository teachers;
    @Autowired private TeacherAssignmentRepository assignments;
    @Autowired private StudentRepository students;
    @Autowired private StudentEnrollmentRepository enrollments;
    @Autowired private LectureSessionRepository sessions;
    @Autowired private AttendanceRecordRepository attendance;
    @Autowired private FaceEnrollmentRepository faceEnrollments;
    @Autowired private FaceEmbeddingRepository faceEmbeddings;
    @Autowired private LivenessChallengeRepository livenessChallenges;
    @Autowired private TransactionTemplate transactionTemplate;

    @MockitoBean private AiClientService aiClientService;

    @BeforeEach
    void stubAiStatus() {
        ObjectNode status = json.createObjectNode()
                .put("status", "online")
                .put("ai_available", true)
                .put("model_version", "yunet_sface_onnx_v1")
                .put("ai_mode", "REAL");
        when(aiClientService.getStatus()).thenReturn(status);
        when(aiClientService.enrollFaces(any(), any())).thenAnswer(inv -> buildEnrollResponse());
    }

    @Test
    void enforcesBiometricConsentPolicySecurityChallengeReplayAndDeletionLifecycle() throws Exception {
        Campus fx = createCampus("BIO-SEC");
        Campus other = createCampus("BIO-OTHER");

        // 1. Default policy disables unsupervised automatic 2D face check-in while keeping consent/QR intact
        mvc.perform(get("/api/v1/recognition/consent").header("Authorization", fx.studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consented").value(false))
                .andExpect(jsonPath("$.data.faceEnrolled").value(false))
                .andExpect(jsonPath("$.data.automaticCheckInAllowed").value(false));

        // Teacher/Admin cannot grant biometric consent on behalf of student
        mvc.perform(post("/api/v1/recognition/consent")
                        .header("Authorization", fx.adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":" + fx.studentId + ",\"consented\":true}"))
                .andExpect(status().isForbidden());

        // Grant student consent while default policy restriction still blocks live check-in challenge
        mvc.perform(post("/api/v1/recognition/consent")
                        .header("Authorization", fx.studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consented\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consented").value(true));

        mvc.perform(post("/api/v1/recognition/liveness/challenge")
                        .header("Authorization", fx.studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lectureSessionId\":" + fx.openSessionId + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("disabled by institution policy")));

        // Admin enables supervised 2D live check-in in policy for testing
        InstitutionSettings st = settingsRepository.findByInstitutionId(fx.institutionId).orElseThrow();
        st.setAutomaticBiometricCheckInEnabled(true);
        settingsRepository.saveAndFlush(st);

        // 2. Consented but un-enrolled student cannot start challenge (avoids pointless camera launch)
        mvc.perform(post("/api/v1/recognition/liveness/challenge")
                        .header("Authorization", fx.studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lectureSessionId\":" + fx.openSessionId + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Enroll your face")));

        // Revoke consent -> cannot enroll
        mvc.perform(post("/api/v1/recognition/consent")
                        .header("Authorization", fx.studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consented\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consented").value(false));

        MockMultipartFile s1 = new MockMultipartFile("images", "s1.jpg", "image/jpeg", new byte[]{1, 2, 3, 4});
        MockMultipartFile s2 = new MockMultipartFile("images", "s2.jpg", "image/jpeg", new byte[]{5, 6, 7, 8});
        MockMultipartFile s3 = new MockMultipartFile("images", "s3.jpg", "image/jpeg", new byte[]{9, 10, 11, 12});

        mvc.perform(multipart("/api/v1/recognition/enroll")
                        .file(s1).file(s2).file(s3)
                        .header("Authorization", fx.studentToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("consent")));

        // 3. Re-grant consent, duplicate sample rejected, 3 distinct samples enroll & persist
        mvc.perform(post("/api/v1/recognition/consent")
                        .header("Authorization", fx.studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consented\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.automaticCheckInAllowed").value(true));

        mvc.perform(multipart("/api/v1/recognition/enroll")
                        .file(s1).file(s1).file(s2)
                        .header("Authorization", fx.studentToken))
                .andExpect(status().isBadRequest());

        mvc.perform(multipart("/api/v1/recognition/enroll")
                        .file(s1).file(s2).file(s3)
                        .header("Authorization", fx.studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sampleCount").value(3))
                .andExpect(jsonPath("$.data.modelVersion").value("yunet_sface_onnx_v1"));

        assertFalse(faceEmbeddings.findByStudentIdAndEnrollmentActiveTrue(fx.studentId).isEmpty());

        // Cross-tenant admin/student cannot read or delete this student's biometric state
        mvc.perform(get("/api/v1/recognition/consent").param("studentId", String.valueOf(fx.studentId))
                        .header("Authorization", other.adminToken))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/recognition/biometrics").param("studentId", String.valueOf(fx.studentId))
                        .header("Authorization", other.adminToken))
                .andExpect(status().isNotFound());

        // 4. Match without liveness does NOT record attendance
        String nonce1 = requestChallengeNonce(fx.studentToken, fx.openSessionId);
        when(aiClientService.verifyLive(any(), anyString(), any())).thenReturn(json.createObjectNode()
                .put("verified", false)
                .put("matched", true)
                .put("liveness_passed", false)
                .put("confidence", 0.88)
                .put("anti_spoof_status", "CHALLENGE_NOT_MET")
                .put("message", "Face matched, but HEAD_RIGHT liveness challenge was not completed.")
                .put("model_version", "yunet_sface_onnx_v1")
                .put("ai_mode", "REAL"));

        mvc.perform(multipart("/api/v1/recognition/live-verify")
                        .file(frame("f1", 1)).file(frame("f2", 2)).file(frame("f3", 3))
                        .param("nonce", nonce1)
                        .header("Authorization", fx.studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verified").value(false))
                .andExpect(jsonPath("$.data.matched").value(true))
                .andExpect(jsonPath("$.data.livenessPassed").value(false));

        assertTrue(attendance.findByLectureSessionIdAndStudentId(fx.openSessionId, fx.studentId).isEmpty());

        // Reusing nonce1 must fail cleanly
        mvc.perform(multipart("/api/v1/recognition/live-verify")
                        .file(frame("f1", 10)).file(frame("f2", 20)).file(frame("f3", 30))
                        .param("nonce", nonce1)
                        .header("Authorization", fx.studentToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("already been used")));

        // Cross-student challenge binding
        String nonce2 = requestChallengeNonce(fx.studentToken, fx.openSessionId);
        mvc.perform(multipart("/api/v1/recognition/live-verify")
                        .file(frame("f1", 11)).file(frame("f2", 21)).file(frame("f3", 31))
                        .param("nonce", nonce2)
                        .header("Authorization", other.studentToken))
                .andExpect(status().isBadRequest());

        // Expired challenge rejection
        transactionTemplate.executeWithoutResult(status -> {
            LivenessChallenge exp = livenessChallenges.findByNonceAndStudentId(nonce2, fx.studentId).orElseThrow();
            exp.setExpiresAt(Instant.now().minusSeconds(5));
            livenessChallenges.saveAndFlush(exp);
        });
        mvc.perform(multipart("/api/v1/recognition/live-verify")
                        .file(frame("f1", 12)).file(frame("f2", 22)).file(frame("f3", 32))
                        .param("nonce", nonce2)
                        .header("Authorization", fx.studentToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("expired")));

        // 5. Genuine verified match + liveness records attendance & duplicate attempt is blocked (409 Conflict)
        String nonce3 = requestChallengeNonce(fx.studentToken, fx.openSessionId);
        when(aiClientService.verifyLive(any(), anyString(), any())).thenReturn(json.createObjectNode()
                .put("verified", true)
                .put("matched", true)
                .put("liveness_passed", true)
                .put("confidence", 0.84)
                .put("anti_spoof_status", "PASS_HEURISTIC")
                .put("message", "Identity and liveness verified.")
                .put("model_version", "yunet_sface_onnx_v1")
                .put("ai_mode", "REAL"));

        mvc.perform(multipart("/api/v1/recognition/live-verify")
                        .file(frame("f1", 31)).file(frame("f2", 32)).file(frame("f3", 33))
                        .param("nonce", nonce3)
                        .header("Authorization", fx.studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verified").value(true))
                .andExpect(jsonPath("$.data.attendance.method").value("FACE_LIVE"));

        var savedRecord = attendance.findByLectureSessionIdAndStudentId(fx.openSessionId, fx.studentId).orElseThrow();
        assertTrue(savedRecord.getStatus() == AttendanceStatus.PRESENT || savedRecord.getStatus() == AttendanceStatus.LATE);

        // Duplicate live check-in challenge blocked cleanly (409)
        mvc.perform(post("/api/v1/recognition/liveness/challenge")
                        .header("Authorization", fx.studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lectureSessionId\":" + fx.openSessionId + "}"))
                .andExpect(status().isConflict());

        // 6. Biometric template deletion + consent revocation clears all stored embeddings
        mvc.perform(delete("/api/v1/recognition/biometrics").header("Authorization", fx.studentToken))
                .andExpect(status().isOk());
        assertTrue(faceEmbeddings.findByStudentIdAndEnrollmentActiveTrue(fx.studentId).isEmpty());
        assertTrue(faceEnrollments.findByStudentIdAndActiveTrue(fx.studentId).isEmpty());

        mvc.perform(get("/api/v1/recognition/consent").header("Authorization", fx.studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consented").value(true))
                .andExpect(jsonPath("$.data.faceEnrolled").value(false));

        mvc.perform(post("/api/v1/recognition/consent")
                        .header("Authorization", fx.studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"consented\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consented").value(false))
                .andExpect(jsonPath("$.data.faceEnrolled").value(false));
    }

    private String requestChallengeNonce(String token, Long sessionId) throws Exception {
        String body = mvc.perform(post("/api/v1/recognition/liveness/challenge")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lectureSessionId\":" + sessionId + "}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode root = json.readTree(body);
        return root.path("data").path("nonce").asText();
    }

    private static MockMultipartFile frame(String name, int seed) {
        return new MockMultipartFile("frames", name + ".jpg", "image/jpeg", new byte[]{(byte) seed, (byte) (seed + 1), 99});
    }

    private ObjectNode buildEnrollResponse() {
        ArrayNode vec = json.createArrayNode();
        for (int i = 0; i < 128; i++) vec.add(0.08);
        ArrayNode samples = json.createArrayNode();
        for (int s = 0; s < 3; s++) {
            ObjectNode sample = json.createObjectNode();
            sample.set("embedding", vec);
            sample.put("quality_score", 91.0);
            sample.put("blur_score", 180.0);
            sample.put("brightness_score", 145.0);
            samples.add(sample);
        }
        ObjectNode root = json.createObjectNode();
        root.put("success", true);
        root.put("model_version", "yunet_sface_onnx_v1");
        root.put("ai_mode", "REAL");
        root.put("sample_count", 3);
        root.put("average_quality", 91.0);
        root.set("samples", samples);
        return root;
    }

    private Campus createCampus(String code) {
        String tag = code + "-" + UUID.randomUUID().toString().substring(0, 6);
        Institution inst = new Institution();
        inst.setCode(tag);
        inst.setName("Campus " + tag);
        inst.setTimezone(ZoneOffset.UTC.getId());
        inst = institutions.save(inst);

        InstitutionSettings s = new InstitutionSettings();
        s.setInstitution(inst);
        settingsRepository.save(s);

        Department dept = new Department();
        dept.setInstitution(inst);
        dept.setCode("CS");
        dept.setName("CS");
        dept = departments.save(dept);

        AcademicYear ay = new AcademicYear();
        ay.setInstitution(inst);
        ay.setName("2026");
        ay.setStartDate(LocalDate.now().minusDays(30));
        ay.setEndDate(LocalDate.now().plusDays(180));
        ay.setCurrent(true);
        ay = years.save(ay);

        Course course = new Course();
        course.setInstitution(inst);
        course.setDepartment(dept);
        course.setCode("BSCS");
        course.setName("BSCS");
        course = courses.save(course);

        Semester sem = new Semester();
        sem.setInstitution(inst);
        sem.setAcademicYear(ay);
        sem.setCourse(course);
        sem.setName("Sem1");
        sem.setStartDate(ay.getStartDate());
        sem.setEndDate(ay.getEndDate());
        sem.setCurrent(true);
        sem = semesters.save(sem);

        Classroom room = new Classroom();
        room.setInstitution(inst);
        room.setRoomCode("R101");
        room.setCapacity(40);
        room = classrooms.save(room);

        ClassSection sec = new ClassSection();
        sec.setInstitution(inst);
        sec.setDepartment(dept);
        sec.setCourse(course);
        sec.setSemester(sem);
        sec.setName("A");
        sec = sections.save(sec);

        Subject sub = new Subject();
        sub.setInstitution(inst);
        sub.setDepartment(dept);
        sub.setCourse(course);
        sub.setSemester(sem);
        sub.setCode("CS101");
        sub.setName("Intro");
        sub = subjects.save(sub);

        User adminUser = saveUser(inst, "Admin " + tag, "admin@" + tag + ".edu", Role.ADMIN);
        User teacherUser = saveUser(inst, "Teacher " + tag, "teacher@" + tag + ".edu", Role.TEACHER);
        User studentUser = saveUser(inst, "Student " + tag, "student@" + tag + ".edu", Role.STUDENT);

        Teacher teacher = new Teacher();
        teacher.setInstitution(inst);
        teacher.setUser(teacherUser);
        teacher.setDepartment(dept);
        teacher.setEmployeeCode("E-" + tag);
        teacher = teachers.save(teacher);

        TeacherAssignment ta = new TeacherAssignment();
        ta.setInstitution(inst);
        ta.setTeacher(teacher);
        ta.setSubject(sub);
        ta.setClassSection(sec);
        ta.setSemester(sem);
        assignments.save(ta);

        Student student = new Student();
        student.setInstitution(inst);
        student.setUser(studentUser);
        student.setDepartment(dept);
        student.setRollNumber("R-" + tag);
        student = students.save(student);

        StudentEnrollment enr = new StudentEnrollment();
        enr.setInstitution(inst);
        enr.setStudent(student);
        enr.setClassSection(sec);
        enr.setEffectiveFrom(ay.getStartDate());
        enrollments.save(enr);

        LectureSession openSess = new LectureSession();
        openSess.setInstitution(inst);
        openSess.setClassSection(sec);
        openSess.setSubject(sub);
        openSess.setTeacher(teacher);
        openSess.setClassroom(room);
        openSess.setSessionDate(LocalDate.now(ZoneOffset.UTC));
        openSess.setStartTime(LocalTime.of(0, 1));
        openSess.setEndTime(LocalTime.of(23, 59));
        openSess.setStatus(LectureSession.SessionStatus.OPEN);
        openSess.setOpenedAt(Instant.now().minusSeconds(60));
        openSess = sessions.save(openSess);

        return new Campus(
                inst.getId(), student.getId(), openSess.getId(),
                "Bearer " + jwt.generateAccessToken(UserPrincipal.from(adminUser)),
                "Bearer " + jwt.generateAccessToken(UserPrincipal.from(studentUser))
        );
    }

    private User saveUser(Institution inst, String name, String email, Role role) {
        User u = new User();
        u.setInstitution(inst);
        u.setFullName(name);
        u.setEmail(email);
        u.setPasswordHash("hashed");
        u.setRole(role);
        u.setEmailVerified(true);
        u.setEnabled(true);
        return users.save(u);
    }

    private record Campus(Long institutionId, Long studentId, Long openSessionId, String adminToken, String studentToken) {}
}
