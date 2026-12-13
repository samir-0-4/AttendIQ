package com.attendiq;

import com.attendiq.attendance.*;
import com.attendiq.course.*;
import com.attendiq.department.*;
import com.attendiq.excuse.OcrResultRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.security.Role;
import com.attendiq.storage.AttachmentRepository;
import com.attendiq.storage.StorageService;
import com.attendiq.student.*;
import com.attendiq.teacher.*;
import com.attendiq.timetable.*;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.io.ByteArrayOutputStream;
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
    @Autowired private AcademicYearRepository academicYearRepository;
    @Autowired private CourseRepository courseRepository;
    @Autowired private SemesterRepository semesterRepository;
    @Autowired private ClassroomRepository classroomRepository;
    @Autowired private ClassSectionRepository classSectionRepository;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private TeacherRepository teacherRepository;
    @Autowired private TeacherAssignmentRepository teacherAssignmentRepository;
    @Autowired private StudentEnrollmentRepository enrollmentRepository;
    @Autowired private LectureSessionRepository sessionRepository;
    @Autowired private AttendanceRecordRepository attendanceRepository;
    @Autowired private AttachmentRepository attachments;
    @Autowired private OcrResultRepository ocrResults;
    @Autowired private StorageService storage;

    private String adminToken;
    private String teacherToken;
    private String student1Token;
    private String student2Token;
    private String otherTenantToken;

    private Long student1Id;
    private Long student2Id;
    private Long openSessionId;

    @BeforeEach
    void setupFixtures() throws Exception {
        if (institutionRepository.findByCodeIgnoreCase("TEST-INST").isPresent()) {
            loginTokens();
            return;
        }

        Institution inst1 = new Institution();
        inst1.setCode("TEST-INST");
        inst1.setName("Test University");
        inst1.setTimezone(ZoneOffset.ofHours(12 - Instant.now().atOffset(ZoneOffset.UTC).getHour()).getId());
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

        var academicYear = new AcademicYear();
        academicYear.setInstitution(inst1);
        academicYear.setName("Integration test year");
        academicYear.setStartDate(LocalDate.now().minusMonths(1));
        academicYear.setEndDate(LocalDate.now().plusMonths(10));
        academicYear.setCurrent(true);
        academicYear = academicYearRepository.save(academicYear);

        var program = new Course();
        program.setInstitution(inst1);
        program.setDepartment(dept);
        program.setCode("BSC-CS");
        program.setName("Computer Science");
        program = courseRepository.save(program);

        var semester = new Semester();
        semester.setInstitution(inst1);
        semester.setAcademicYear(academicYear);
        semester.setCourse(program);
        semester.setName("Term One");
        semester.setStartDate(academicYear.getStartDate());
        semester.setEndDate(LocalDate.now().plusMonths(4));
        semester.setCurrent(true);
        semester = semesterRepository.save(semester);

        var room = new Classroom();
        room.setInstitution(inst1);
        room.setRoomCode("TEST-101");
        room.setCapacity(30);
        room = classroomRepository.save(room);

        ClassSection section = new ClassSection();
        section.setInstitution(inst1);
        section.setDepartment(dept);
        section.setCourse(program);
        section.setSemester(semester);
        section.setName("CS-A");
        section = classSectionRepository.save(section);

        Subject subject = new Subject();
        subject.setInstitution(inst1);
        subject.setDepartment(dept);
        subject.setCourse(program);
        subject.setSemester(semester);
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
        TeacherAssignment assignment = new TeacherAssignment();
        assignment.setInstitution(inst1);
        assignment.setTeacher(teacher);
        assignment.setSubject(subject);
        assignment.setClassSection(section);
        assignment.setSemester(semester);
        teacherAssignmentRepository.save(assignment);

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
        ls.setClassroom(room);
        ZoneId timezone = ZoneId.of(inst1.getTimezone());
        ls.setSessionDate(LocalDate.now(timezone));
        ls.setStartTime(LocalTime.now(timezone).withSecond(0).withNano(0));
        ls.setEndTime(ls.getStartTime().plusMinutes(45));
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
            openSessionId = sessionRepository.findAll().stream().mapToLong(LectureSession::getId).min().orElseThrow();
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
        LectureSession lecture = separateSession(LectureSession.SessionStatus.CLOSED);
        // Invalid magic bytes (.pdf extension with non-PDF bytes) must be rejected
        MockMultipartFile spoofedPdf = new MockMultipartFile(
                "document", "fake.pdf", "application/pdf", "not-a-real-pdf".getBytes());
        mockMvc.perform(multipart("/api/v1/excuses")
                        .file(spoofedPdf)
                        .param("lectureSessionId", lecture.getId().toString())
                        .param("startDate", lecture.getSessionDate().toString())
                        .param("endDate", lecture.getSessionDate().toString())
                        .param("category", "MEDICAL")
                        .param("explanation", "Medical visit")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isBadRequest());

        // Valid PNG magic bytes accepted
        byte[] validPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile realPng = new MockMultipartFile("document", "note.png", "image/png", validPng);
        var submitRes = mockMvc.perform(multipart("/api/v1/excuses")
                        .file(realPng)
                        .param("lectureSessionId", lecture.getId().toString())
                        .param("startDate", lecture.getSessionDate().toString())
                        .param("endDate", lecture.getSessionDate().toString())
                        .param("category", "MEDICAL")
                        .param("explanation", "Fever and clinic visit")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();

        JsonNode submitted = objectMapper.readTree(submitRes.getResponse().getContentAsString()).path("data");
        Long excuseId = submitted.path("id").asLong();
        Long attachmentId = submitted.path("attachmentId").asLong();
        assertTrue(ocrResults.findByExcuseRequestId(excuseId).isPresent());
        mockMvc.perform(get("/api/v1/attachments/" + attachmentId + "/download")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().bytes(validPng));

        // Teacher approves excuse -> updates attendance to EXCUSED
        mockMvc.perform(post("/api/v1/excuses/" + excuseId + "/review")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "APPROVED", "comment", "Verified"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
        assertEquals(AttendanceStatus.EXCUSED, attendanceRepository
                .findByLectureSessionIdAndStudentId(lecture.getId(), student1Id).orElseThrow().getStatus());

        var expired = attachments.findById(attachmentId).orElseThrow();
        expired.setRetentionUntil(Instant.now().minusSeconds(1));
        attachments.saveAndFlush(expired);
        mockMvc.perform(get("/api/v1/attachments/" + attachmentId + "/download")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isNotFound());
        assertEquals(1, storage.purgeExpiredAttachments());
        assertTrue(attachments.findById(attachmentId).isEmpty());
        assertTrue(ocrResults.findByExcuseRequestId(excuseId).isEmpty());
    }

    @Test
    void closingRequiresRosterConfirmationAndInvalidatesQr() throws Exception {
        LectureSession lecture = separateSession(LectureSession.SessionStatus.OPEN);
        String issued = mockMvc.perform(post("/api/v1/attendance/qr/generate/" + lecture.getId())
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(issued).path("data").path("token").asText();

        mockMvc.perform(patch("/api/v1/lecture-sessions/" + lecture.getId() + "/status")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CLOSED\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(patch("/api/v1/lecture-sessions/" + lecture.getId() + "/status")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CLOSED\",\"confirmUnmarked\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CLOSED"));
        assertTrue(attendanceRepository.findByLectureSessionId(lecture.getId()).isEmpty());

        mockMvc.perform(post("/api/v1/attendance/qr/redeem")
                        .header("Authorization", "Bearer " + student1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", token))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/lecture-sessions/generate")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("fromDate", lecture.getSessionDate().toString(),
                                "toDate", lecture.getSessionDate().toString()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void workbookPreviewReportsInvalidRowsAndImportAppliesOnlyValidRows() throws Exception {
        LectureSession lecture = separateSession(LectureSession.SessionStatus.OPEN);
        String path = "/api/v1/attendance/session/" + lecture.getId();
        mockMvc.perform(get(path + "/excel-template").header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString(".xlsx")));
        MockMultipartFile rows;
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet();
            String[][] data = {
                    {"Roll Number", "Student Name", "Status"},
                    {"R-001", "Student One", "PRESENT"},
                    {"R-002", "Student Two", "LATE"},
                    {"R-002", "Student Two", "ABSENT"},
                    {"UNKNOWN", "Outside the roster", "PRESENT"}
            };
            for (int rowNumber = 0; rowNumber < data.length; rowNumber++) {
                var row = sheet.createRow(rowNumber);
                for (int column = 0; column < data[rowNumber].length; column++) {
                    row.createCell(column).setCellValue(data[rowNumber][column]);
                }
            }
            workbook.write(output);
            rows = new MockMultipartFile("file", "attendance.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
        mockMvc.perform(multipart(path + "/preview-excel").file(rows)
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.validCount").value(1))
                .andExpect(jsonPath("$.data.invalidCount").value(3));
        assertTrue(attendanceRepository.findByLectureSessionId(lecture.getId()).isEmpty());

        mockMvc.perform(multipart(path + "/import-excel").file(rows)
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.processed").value(1))
                .andExpect(jsonPath("$.data.skipped").value(3));
        assertEquals(1, attendanceRepository.findByLectureSessionId(lecture.getId()).size());
        assertEquals(AttendanceStatus.PRESENT, attendanceRepository.findByLectureSessionIdAndStudentId(
                lecture.getId(), student1Id).orElseThrow().getStatus());
    }

    @Test
    void closedLectureCorrectionRequiresReviewAndChangesAttendance() throws Exception {
        LectureSession lecture = separateSession(LectureSession.SessionStatus.CLOSED);
        String request = objectMapper.writeValueAsString(Map.of(
                "lectureSessionId", lecture.getId(), "requestedStatus", "PRESENT", "reason", "I attended in person."));
        String response = mockMvc.perform(post("/api/v1/attendance/corrections")
                        .contentType(MediaType.APPLICATION_JSON).content(request)
                        .header("Authorization", "Bearer " + student2Token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long correctionId = objectMapper.readTree(response).path("data").path("id").asLong();
        mockMvc.perform(post("/api/v1/attendance/corrections")
                        .contentType(MediaType.APPLICATION_JSON).content(request)
                        .header("Authorization", "Bearer " + student2Token))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/attendance/corrections/" + correctionId + "/review")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true,\"reviewComment\":\"Verified against the paper roster\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
        var attendance = attendanceRepository.findByLectureSessionIdAndStudentId(lecture.getId(), student2Id).orElseThrow();
        assertEquals(AttendanceStatus.PRESENT, attendance.getStatus());
        assertEquals(AttendanceMethod.CORRECTION, attendance.getMethod());
    }

    @Test
    void administratorGeneratesWeeklyLectureOnceEvenAfterRescheduling() throws Exception {
        Long institutionId = institutionRepository.findByCodeIgnoreCase("TEST-INST").orElseThrow().getId();
        LectureSession fixture = sessionRepository.findWithDetailsByIdAndInstitutionId(openSessionId, institutionId)
                .orElseThrow();
        LocalDate date = fixture.getSessionDate().plusDays(7);
        String slot = objectMapper.writeValueAsString(Map.of(
                "classSectionId", fixture.getClassSection().getId(), "subjectId", fixture.getSubject().getId(),
                "teacherId", fixture.getTeacher().getId(), "classroomId", fixture.getClassroom().getId(),
                "dayOfWeek", date.getDayOfWeek().getValue(),
                "startTime", "08:00", "endTime", "09:00",
                "effectiveFrom", date.toString(), "effectiveTo", date.plusDays(7).toString()));
        mockMvc.perform(post("/api/v1/timetable").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(slot))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/timetable").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(slot))
                .andExpect(status().isConflict());

        String range = objectMapper.writeValueAsString(Map.of("fromDate", date.toString(), "toDate", date.toString()));
        mockMvc.perform(post("/api/v1/lecture-sessions/generate").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(range))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(1));
        LectureSession generated = sessionRepository.findByInstitutionIdAndSessionDateAndStatusNot(
                institutionId, date, LectureSession.SessionStatus.CANCELLED).getFirst();
        mockMvc.perform(patch("/api/v1/lecture-sessions/" + generated.getId() + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "RESCHEDULED",
                                "newDate", date.plusDays(1).toString(), "newStartTime", "08:00",
                                "newEndTime", "09:00", "reason", "Class schedule adjustment"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SCHEDULED"));
        mockMvc.perform(post("/api/v1/lecture-sessions/generate").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(range))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(0));
    }

    private LectureSession separateSession(LectureSession.SessionStatus status) {
        Long institutionId = institutionRepository.findByCodeIgnoreCase("TEST-INST").orElseThrow().getId();
        LectureSession original = sessionRepository.findWithDetailsByIdAndInstitutionId(openSessionId, institutionId)
                .orElseThrow();
        LectureSession copy = new LectureSession();
        copy.setInstitution(original.getInstitution());
        copy.setClassSection(original.getClassSection());
        copy.setSubject(original.getSubject());
        copy.setTeacher(original.getTeacher());
        copy.setStartTime(original.getStartTime());
        copy.setEndTime(original.getEndTime());
        copy.setStatus(status);
        copy.setOpenedAt(Instant.now());
        if (status == LectureSession.SessionStatus.CLOSED) {
            copy.setSessionDate(original.getSessionDate().minusDays(2));
            copy.setClosedAt(Instant.now());
        } else {
            copy.setSessionDate(original.getSessionDate());
        }
        return sessionRepository.save(copy);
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
