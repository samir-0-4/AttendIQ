package com.attendiq;

import com.attendiq.attendance.AttendanceMethod;
import com.attendiq.attendance.AttendanceRecord;
import com.attendiq.attendance.AttendanceRecordRepository;
import com.attendiq.attendance.AttendanceStatus;
import com.attendiq.course.*;
import com.attendiq.department.*;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.parent.Parent;
import com.attendiq.parent.ParentRepository;
import com.attendiq.parent.ParentStudentLink;
import com.attendiq.parent.ParentStudentLinkRepository;
import com.attendiq.security.JwtService;
import com.attendiq.security.Role;
import com.attendiq.security.UserPrincipal;
import com.attendiq.student.*;
import com.attendiq.teacher.*;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionRepository;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MultiTenantSecurityIntegrationTest {

    @Autowired private ApplicationContext applicationContext;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JwtService jwt;
    @Autowired private InstitutionRepository institutions;
    @Autowired private InstitutionSettingsRepository settings;
    @Autowired private DepartmentRepository departments;
    @Autowired private AcademicYearRepository years;
    @Autowired private CourseRepository courses;
    @Autowired private SemesterRepository semesters;
    @Autowired private SubjectRepository subjects;
    @Autowired private ClassSectionRepository sections;
    @Autowired private UserRepository users;
    @Autowired private TeacherRepository teachers;
    @Autowired private TeacherAssignmentRepository assignments;
    @Autowired private StudentRepository students;
    @Autowired private StudentEnrollmentRepository enrollments;
    @Autowired private ParentRepository parents;
    @Autowired private ParentStudentLinkRepository parentLinks;
    @Autowired private LectureSessionRepository sessions;
    @Autowired private AttendanceRecordRepository attendance;

    @Test
    void exposesUncachedReadinessOnlyWhenAcceptingTraffic() throws Exception {
        AvailabilityChangeEvent.publish(applicationContext, ReadinessState.REFUSING_TRAFFIC);
        try {
            mvc.perform(get("/api/v1/readiness"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(content().json("{\"status\":\"OUT_OF_SERVICE\"}"));
        } finally {
            AvailabilityChangeEvent.publish(applicationContext, ReadinessState.ACCEPTING_TRAFFIC);
        }

        mvc.perform(get("/api/v1/readiness"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().json("{\"status\":\"UP\"}"));
    }

    @Test
    void enforcesCrossTenantTeacherExcusePrivacyAndPresentProtection() throws Exception {
        CampusFixtures a = createCampus("ISO-A");
        CampusFixtures b = createCampus("ISO-B");

        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile doc1 = new MockMultipartFile("document", "medical-1.png", "image/png", pngBytes);

        // 1. Student in A submits an excuse for session A -> succeeds
        String submitRes = mvc.perform(multipart("/api/v1/excuses")
                        .file(doc1)
                        .param("lectureSessionId", String.valueOf(a.closedSessionId))
                        .param("startDate", a.sessionDate.toString())
                        .param("endDate", a.sessionDate.toString())
                        .param("category", "MEDICAL")
                        .param("explanation", "Fever documented")
                        .header("Authorization", a.studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();

        long excuseId = json.readTree(submitRes).path("data").path("id").asLong();
        long attachmentId = json.readTree(submitRes).path("data").path("attachmentId").asLong();

        // 2. Duplicate submission for the same session -> rejected 409 Conflict
        MockMultipartFile docDup = new MockMultipartFile("document", "medical-dup.png", "image/png", pngBytes);
        mvc.perform(multipart("/api/v1/excuses")
                        .file(docDup)
                        .param("lectureSessionId", String.valueOf(a.closedSessionId))
                        .param("startDate", a.sessionDate.toString())
                        .param("endDate", a.sessionDate.toString())
                        .param("category", "MEDICAL")
                        .param("explanation", "Duplicate attempt")
                        .header("Authorization", a.studentToken))
                .andExpect(status().isConflict());

        // 3. Cross-tenant admin B cannot read student A's summary, excuse, or attachment
        mvc.perform(get("/api/v1/attendance/student/" + a.studentId + "/summary").header("Authorization", b.adminToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/attachments/" + attachmentId + "/download").header("Authorization", b.adminToken))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/excuses/" + excuseId + "/review")
                        .header("Authorization", b.adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\",\"comment\":\"Cross tenant\"}"))
                .andExpect(status().isNotFound());

        // 4. Unrelated teacher in A cannot review excuse or download private attachment (403)
        mvc.perform(post("/api/v1/excuses/" + excuseId + "/review")
                        .header("Authorization", a.unrelatedTeacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\",\"comment\":\"Unrelated\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/attachments/" + attachmentId + "/download")
                        .header("Authorization", a.unrelatedTeacherToken))
                .andExpect(status().isForbidden());

        // 5. Parent in A cannot download medical attachments (403), and must have student consent to view summary
        mvc.perform(get("/api/v1/attachments/" + attachmentId + "/download").header("Authorization", a.parentToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/attendance/student/" + a.studentId + "/summary").header("Authorization", a.parentToken))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/parents/my-consent/" + a.parentLinkId)
                        .param("consent", "true")
                        .header("Authorization", a.studentToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/attendance/student/" + a.studentId + "/summary").header("Authorization", a.parentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallPercentage").value(100.0));

        // 6. Assigned teacher CAN download attachment and approve excuse; existing PRESENT remains protected!
        mvc.perform(get("/api/v1/attachments/" + attachmentId + "/download").header("Authorization", a.assignedTeacherToken))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/excuses/" + excuseId + "/review")
                        .header("Authorization", a.assignedTeacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\",\"comment\":\"Reviewed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
        assertEquals(AttendanceStatus.PRESENT,
                attendance.findByLectureSessionIdAndStudentId(a.closedSessionId, a.studentId).orElseThrow().getStatus());

        // 7. Student submits and withdraws a new excuse request -> WITHDRAWN
        String withdrawRes = mvc.perform(multipart("/api/v1/excuses")
                        .param("startDate", a.sessionDate.toString())
                        .param("endDate", a.sessionDate.toString())
                        .param("category", "PERSONAL")
                        .param("explanation", "No longer needed")
                        .header("Authorization", a.studentToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long pendingId = json.readTree(withdrawRes).path("data").path("id").asLong();
        mvc.perform(post("/api/v1/excuses/" + pendingId + "/withdraw").header("Authorization", a.studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("WITHDRAWN"));

        // 8. Assistant returns deterministic student metrics
        mvc.perform(post("/api/v1/assistant/ask")
                        .header("Authorization", a.studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is my attendance percentage?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer", containsString("100.00%")));
    }

    private CampusFixtures createCampus(String prefix) {
        String uid = UUID.randomUUID().toString().substring(0, 6);
        Institution inst = new Institution();
        inst.setCode(prefix + "-" + uid);
        inst.setName("Campus " + prefix);
        inst.setCampusSetupCompletedAt(Instant.now());
        inst = institutions.save(inst);

        InstitutionSettings st = new InstitutionSettings();
        st.setInstitution(inst);
        settings.save(st);

        Department dept = new Department();
        dept.setInstitution(inst);
        dept.setCode("D" + uid);
        dept.setName("Department");
        dept = departments.save(dept);

        LocalDate today = LocalDate.now();
        AcademicYear ay = new AcademicYear();
        ay.setInstitution(inst);
        ay.setName("AY " + uid);
        ay.setStartDate(today.minusDays(30));
        ay.setEndDate(today.plusDays(180));
        ay.setCurrent(true);
        ay = years.save(ay);

        Course course = new Course();
        course.setInstitution(inst);
        course.setDepartment(dept);
        course.setCode("C" + uid);
        course.setName("Course");
        course = courses.save(course);

        Semester sem = new Semester();
        sem.setInstitution(inst);
        sem.setAcademicYear(ay);
        sem.setCourse(course);
        sem.setName("Sem 1");
        sem.setStartDate(today.minusDays(30));
        sem.setEndDate(today.plusDays(120));
        sem.setCurrent(true);
        sem = semesters.save(sem);

        Subject subject = new Subject();
        subject.setInstitution(inst);
        subject.setDepartment(dept);
        subject.setCourse(course);
        subject.setSemester(sem);
        subject.setCode("SUB" + uid);
        subject.setName("Subject");
        subject = subjects.save(subject);

        ClassSection secA = new ClassSection();
        secA.setInstitution(inst);
        secA.setDepartment(dept);
        secA.setCourse(course);
        secA.setSemester(sem);
        secA.setName("SecA-" + uid);
        secA = sections.save(secA);

        User adminUser = saveUser(inst, "Admin " + prefix, "admin-" + uid + "@test.edu", Role.ADMIN);
        User assignedTeacherUser = saveUser(inst, "Teacher A " + prefix, "ta-" + uid + "@test.edu", Role.TEACHER);
        User unrelatedTeacherUser = saveUser(inst, "Teacher B " + prefix, "tb-" + uid + "@test.edu", Role.TEACHER);
        User studentUser = saveUser(inst, "Student " + prefix, "st-" + uid + "@test.edu", Role.STUDENT);
        User parentUser = saveUser(inst, "Parent " + prefix, "pa-" + uid + "@test.edu", Role.PARENT);

        Teacher assignedTeacher = new Teacher();
        assignedTeacher.setInstitution(inst);
        assignedTeacher.setUser(assignedTeacherUser);
        assignedTeacher.setDepartment(dept);
        assignedTeacher.setEmployeeCode("TA-" + uid);
        assignedTeacher = teachers.save(assignedTeacher);

        Teacher unrelatedTeacher = new Teacher();
        unrelatedTeacher.setInstitution(inst);
        unrelatedTeacher.setUser(unrelatedTeacherUser);
        unrelatedTeacher.setDepartment(dept);
        unrelatedTeacher.setEmployeeCode("TB-" + uid);
        teachers.save(unrelatedTeacher);

        TeacherAssignment ta = new TeacherAssignment();
        ta.setInstitution(inst);
        ta.setTeacher(assignedTeacher);
        ta.setSubject(subject);
        ta.setClassSection(secA);
        ta.setSemester(sem);
        assignments.save(ta);

        Student student = new Student();
        student.setInstitution(inst);
        student.setUser(studentUser);
        student.setDepartment(dept);
        student.setRollNumber("R-" + uid);
        student = students.save(student);

        StudentEnrollment enrollment = new StudentEnrollment();
        enrollment.setInstitution(inst);
        enrollment.setStudent(student);
        enrollment.setClassSection(secA);
        enrollment.setEffectiveFrom(today.minusDays(15));
        enrollments.save(enrollment);

        Parent parent = new Parent();
        parent.setInstitution(inst);
        parent.setUser(parentUser);
        parent = parents.save(parent);

        ParentStudentLink link = new ParentStudentLink();
        link.setInstitution(inst);
        link.setParent(parent);
        link.setStudent(student);
        link.setRelationship("GUARDIAN");
        link.setAuthorized(true);
        link.setConsentGrantedByStudent(false);
        link = parentLinks.save(link);

        LectureSession closedSession = new LectureSession();
        closedSession.setInstitution(inst);
        closedSession.setClassSection(secA);
        closedSession.setSubject(subject);
        closedSession.setTeacher(assignedTeacher);
        LocalDate sessionDate = today.minusDays(1);
        closedSession.setSessionDate(sessionDate);
        closedSession.setStartTime(LocalTime.of(9, 0));
        closedSession.setEndTime(LocalTime.of(10, 0));
        closedSession.setStatus(LectureSession.SessionStatus.CLOSED);
        closedSession.setOpenedAt(Instant.now().minusSeconds(7200));
        closedSession.setClosedAt(Instant.now().minusSeconds(3600));
        closedSession = sessions.save(closedSession);

        AttendanceRecord rec = new AttendanceRecord();
        rec.setInstitution(inst);
        rec.setLectureSession(closedSession);
        rec.setStudent(student);
        rec.setStatus(AttendanceStatus.PRESENT);
        rec.setMethod(AttendanceMethod.MANUAL);
        rec.setMarkedAt(Instant.now().minusSeconds(4000));
        attendance.save(rec);

        return new CampusFixtures(
                student.getId(), closedSession.getId(), link.getId(), sessionDate,
                "Bearer " + jwt.generateAccessToken(UserPrincipal.from(adminUser)),
                "Bearer " + jwt.generateAccessToken(UserPrincipal.from(assignedTeacherUser)),
                "Bearer " + jwt.generateAccessToken(UserPrincipal.from(unrelatedTeacherUser)),
                "Bearer " + jwt.generateAccessToken(UserPrincipal.from(studentUser)),
                "Bearer " + jwt.generateAccessToken(UserPrincipal.from(parentUser))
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

    private record CampusFixtures(
            Long studentId, Long closedSessionId, Long parentLinkId, LocalDate sessionDate,
            String adminToken, String assignedTeacherToken, String unrelatedTeacherToken,
            String studentToken, String parentToken
    ) {}
}
