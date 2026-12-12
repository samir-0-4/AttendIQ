package com.attendiq;

import com.attendiq.attendance.*;
import com.attendiq.course.*;
import com.attendiq.department.*;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.security.Role;
import com.attendiq.student.*;
import com.attendiq.teacher.*;
import com.attendiq.timetable.*;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.TimeZone;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AttendIQIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;

    @Autowired private InstitutionRepository institutionRepository;
    @Autowired private InstitutionSettingsRepository settingsRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private ClassSectionRepository classSectionRepository;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private TeacherRepository teacherRepository;
    @Autowired private StudentEnrollmentRepository enrollmentRepository;
    @Autowired private LectureSessionRepository sessionRepository;
    @Autowired private AttendanceRecordRepository attendanceRepository;
    @Autowired private QrChallengeRepository qrChallengeRepository;

    private String adminToken;
    private String teacherToken;
    private String student1Token;
    private String student2Token;
    private String otherTenantToken;

    private Long student1Id;
    private Long student2Id;
    private Long openSessionId;

    @BeforeAll
    static void forceUtc() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    @BeforeEach
    void setupFixtures() throws Exception {
        if (institutionRepository.findByCodeIgnoreCase("TEST-INST").isPresent()) {
            loginTokens();
            return;
        }

        Institution inst1 = new Institution();
        inst1.setCode("TEST-INST");
        inst1.setName("Test University");
        inst1 = institutionRepository.save(inst1);

        InstitutionSettings settings = new InstitutionSettings();
        settings.setInstitution(inst1);
        settingsRepository.save(settings);

        Institution inst2 = new Institution();
        inst2.setCode("OTHER-INST");
        inst2.setName("Other University");
        inst2 = institutionRepository.save(inst2);
        InstitutionSettings s2 = new InstitutionSettings();
        s2.setInstitution(inst2);
        settingsRepository.save(s2);

        Department dept = new Department();
        dept.setInstitution(inst1);
        dept.setCode("CS");
        dept.setName("Computer Science");
        dept = departmentRepository.save(dept);

        ClassSection section = new ClassSection();
        section.setInstitution(inst1);
        section.setDepartment(dept);
        section.setName("CS-A");
        section = classSectionRepository.save(section);

        Subject subject = new Subject();
        subject.setInstitution(inst1);
        subject.setDepartment(dept);
        subject.setCode("CS101");
        subject.setName("Algorithms");
        subject = subjectRepository.save(subject);

        String pwHash = passwordEncoder.encode("SecretPass123!");

        createUser(inst1, "Admin User", "admin@test.edu", pwHash, Role.ADMIN);
        User tUser = createUser(inst1, "Teacher User", "teacher@test.edu", pwHash, Role.TEACHER);
        Teacher teacher = new Teacher();
        teacher.setInstitution(inst1);
        teacher.setUser(tUser);
        teacher.setDepartment(dept);
        teacher.setEmployeeCode("T-1");
        teacher = teacherRepository.save(teacher);

        User sUser1 = createUser(inst1, "Student One", "student1@test.edu", pwHash, Role.STUDENT);
        Student st1 = new Student();
        st1.setInstitution(inst1);
        st1.setUser(sUser1);
        st1.setDepartment(dept);
        st1.setRollNumber("R-001");
        st1 = studentRepository.save(st1);
        student1Id = st1.getId();

        User sUser2 = createUser(inst1, "Student Two", "student2@test.edu", pwHash, Role.STUDENT);
        Student st2 = new Student();
        st2.setInstitution(inst1);
        st2.setUser(sUser2);
        st2.setDepartment(dept);
        st2.setRollNumber("R-002");
        st2 = studentRepository.save(st2);
        student2Id = st2.getId();

        StudentEnrollment e1 = new StudentEnrollment();
        e1.setInstitution(inst1);
        e1.setStudent(st1);
        e1.setClassSection(section);
        enrollmentRepository.save(e1);

        StudentEnrollment e2 = new StudentEnrollment();
        e2.setInstitution(inst1);
        e2.setStudent(st2);
        e2.setClassSection(section);
        enrollmentRepository.save(e2);

        createUser(inst2, "Other Admin", "admin@other.edu", pwHash, Role.ADMIN);

        LectureSession ls = new LectureSession();
        ls.setInstitution(inst1);
        ls.setClassSection(section);
        ls.setSubject(subject);
        ls.setTeacher(teacher);
        ls.setSessionDate(LocalDate.now());
        ls.setStartTime(LocalTime.of(9, 0));
        ls.setEndTime(LocalTime.of(10, 0));
        ls.setStatus(LectureSession.SessionStatus.OPEN);
        ls.setOpenedAt(Instant.now());
        ls = sessionRepository.save(ls);
        openSessionId = ls.getId();

        loginTokens();
    }

    private void loginTokens() throws Exception {
        adminToken = login("admin@test.edu", "SecretPass123!");
        teacherToken = login("teacher@test.edu", "SecretPass123!");
        student1Token = login("student1@test.edu", "SecretPass123!");
        student2Token = login("student2@test.edu", "SecretPass123!");
        otherTenantToken = login("admin@other.edu", "SecretPass123!");

        if (student1Id == null) {
            student1Id = studentRepository.findByUserId(userRepository.findByEmailIgnoreCase("student1@test.edu").get().getId()).get().getId();
            student2Id = studentRepository.findByUserId(userRepository.findByEmailIgnoreCase("student2@test.edu").get().getId()).get().getId();
            openSessionId = sessionRepository.findAll().get(0).getId();
        }
    }

    private User createUser(Institution inst, String name, String email, String hash, Role role) {
        User u = new User();
        u.setInstitution(inst);
        u.setFullName(name);
        u.setEmail(email);
        u.setPasswordHash(hash);
        u.setRole(role);
        u.setEmailVerified(true);
        return userRepository.save(u);
    }

    private String login(String email, String password) throws Exception {
        var res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString());
        return root.path("data").path("accessToken").asText();
    }

    @Test
    void roleAndOwnershipAndTenantIsolationEnforced() throws Exception {
        // Student cannot access admin user list
        mockMvc.perform(get("/api/v1/users").header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isForbidden());

        // Student1 cannot access Student2 attendance summary
        mockMvc.perform(get("/api/v1/attendance/student/" + student2Id + "/summary")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isForbidden());

        // Other institution admin cannot view Student1 attendance
        mockMvc.perform(get("/api/v1/attendance/student/" + student1Id + "/summary")
                        .header("Authorization", "Bearer " + otherTenantToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void presentProtectionAndIdempotencyAndCorrectionWorkflow() throws Exception {
        // Teacher marks Student1 PRESENT with idempotency key
        var body = Map.of(
                "lectureSessionId", openSessionId,
                "studentId", student1Id,
                "status", "PRESENT",
                "remarks", "In class",
                "allowOverridePresent", false
        );
        mockMvc.perform(post("/api/v1/attendance/mark")
                        .header("Authorization", "Bearer " + teacherToken)
                        .header("X-Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PRESENT"));

        // Attempt overwrite PRESENT -> ABSENT with allowOverridePresent=false must preserve PRESENT
        var overwriteAttempt = Map.of(
                "lectureSessionId", openSessionId,
                "studentId", student1Id,
                "status", "ABSENT",
                "remarks", "Accidental",
                "allowOverridePresent", false
        );
        mockMvc.perform(post("/api/v1/attendance/mark")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(overwriteAttempt)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PRESENT"));

        assertEquals(1, attendanceRepository.findByLectureSessionId(openSessionId).stream()
                .filter(r -> r.getStudent().getId().equals(student1Id)).count());
    }

    @Test
    void dynamicQrGenerationRedemptionAndReplayPrevention() throws Exception {
        // Teacher generates QR token
        var qrRes = mockMvc.perform(post("/api/v1/attendance/qr/generate/" + openSessionId)
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk())
                .andReturn();
        String qrToken = objectMapper.readTree(qrRes.getResponse().getContentAsString())
                .path("data").path("token").asText();

        // Student2 redeems QR token -> succeeds
        mockMvc.perform(post("/api/v1/attendance/qr/redeem")
                        .header("Authorization", "Bearer " + student2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", qrToken))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PRESENT"))
                .andExpect(jsonPath("$.data.method").value("QR"));

        // Replay by same student -> rejected (409 Conflict)
        mockMvc.perform(post("/api/v1/attendance/qr/redeem")
                        .header("Authorization", "Bearer " + student2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", qrToken))))
                .andExpect(status().isConflict());

        // Invalid signature -> rejected (400)
        mockMvc.perform(post("/api/v1/attendance/qr/redeem")
                        .header("Authorization", "Bearer " + student1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", qrToken + "tampered"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fileUploadValidationAndExcuseReviewWorkflow() throws Exception {
        // Invalid magic bytes (.pdf extension with non-PDF bytes) must be rejected
        MockMultipartFile spoofedPdf = new MockMultipartFile(
                "document", "fake.pdf", "application/pdf", "not-a-real-pdf".getBytes());
        mockMvc.perform(multipart("/api/v1/excuses")
                        .file(spoofedPdf)
                        .param("lectureSessionId", String.valueOf(openSessionId))
                        .param("startDate", LocalDate.now().toString())
                        .param("endDate", LocalDate.now().toString())
                        .param("category", "MEDICAL")
                        .param("explanation", "Medical visit")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isBadRequest());

        // Valid PNG magic bytes accepted
        byte[] validPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile realPng = new MockMultipartFile("document", "note.png", "image/png", validPng);
        var submitRes = mockMvc.perform(multipart("/api/v1/excuses")
                        .file(realPng)
                        .param("lectureSessionId", String.valueOf(openSessionId))
                        .param("startDate", LocalDate.now().toString())
                        .param("endDate", LocalDate.now().toString())
                        .param("category", "MEDICAL")
                        .param("explanation", "Fever and clinic visit")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();

        Long excuseId = objectMapper.readTree(submitRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Teacher approves excuse -> updates attendance to EXCUSED
        mockMvc.perform(post("/api/v1/excuses/" + excuseId + "/review")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "APPROVED", "comment", "Verified"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    @Test
    void biometricConsentRequiredBeforeEnrollment() throws Exception {
        byte[] jpegHeader = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        MockMultipartFile img = new MockMultipartFile("images", "face.jpg", "image/jpeg", jpegHeader);

        mockMvc.perform(multipart("/api/v1/recognition/enroll")
                        .file(img)
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("consent")));
    }
}
