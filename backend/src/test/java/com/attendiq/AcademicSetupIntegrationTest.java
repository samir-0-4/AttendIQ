package com.attendiq;

import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.security.JwtService;
import com.attendiq.security.Role;
import com.attendiq.security.UserPrincipal;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AcademicSetupIntegrationTest {

    private static final String API = "/api/v1";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private InstitutionRepository institutions;
    @Autowired private InstitutionSettingsRepository settings;
    @Autowired private UserRepository users;
    @Autowired private JwtService jwt;

    @Test
    void newCampusCanSetUpAcademicStructureAndPromoteStudentsWithoutLosingEnrollmentHistory() throws Exception {
        String admin = newCampus();
        String otherAdmin = newCampus();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        mvc.perform(get(API + "/campus-setup").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.step").value(1))
                .andExpect(jsonPath("$.data.completed").value(false));
        postAs(admin, "/campus-setup/complete", Map.of()).andExpect(status().isBadRequest());
        postAs(admin, "/lecture-sessions/generate", Map.of("fromDate", today, "toDate", today))
                .andExpect(status().isBadRequest());
        mvc.perform(put(API + "/campus-setup/step").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"step\":4}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.step").value(4));

        putAs(admin, "/campus-setup/profile", Map.of("name", "Campus Setup Test", "timezone", "UTC",
                "institutionType", "COLLEGE", "contactEmail", "office@example.test", "address", "1 Campus Road"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.address").value("1 Campus Road"));

        long year = create(admin, "/academic-years", Map.of(
                "name", "Current year", "startDate", today.minusDays(30), "endDate", today.plusDays(180), "current", true));
        postAs(admin, "/academic-years", Map.of(
                "name", "Overlap", "startDate", today, "endDate", today.plusDays(40), "current", false))
                .andExpect(status().isConflict());
        long department = create(admin, "/departments", Map.of("code", "COMP", "name", "Computing"));
        putAs(otherAdmin, "/departments/" + department, Map.of("code", "COMP", "name", "Other tenant"))
                .andExpect(status().isNotFound());
        postAs(otherAdmin, "/courses", Map.of("departmentId", department, "code", "CS", "name", "Computing"))
                .andExpect(status().isNotFound());
        long course = create(admin, "/courses", Map.of("departmentId", department, "code", "CS", "name", "Computer Science",
                "durationMonths", 24, "semesterCount", 4));
        long currentTerm = create(admin, "/semesters", Map.of("academicYearId", year, "courseId", course, "name", "Term 1",
                "startDate", today.minusDays(20), "endDate", today.plusDays(10), "current", true));
        long nextTerm = create(admin, "/semesters", Map.of("academicYearId", year, "courseId", course, "name", "Term 2",
                "startDate", today.plusDays(11), "endDate", today.plusDays(90)));
        long subject = create(admin, "/subjects", Map.of("departmentId", department, "courseId", course, "semesterId", currentTerm,
                "code", "CS101", "name", "Foundations"));
        long room = create(admin, "/classrooms", Map.of("roomCode", "R1", "capacity", 35, "building", "West", "floor", "1"));
        long section = createSection(admin, department, course, currentTerm, "Term 1 A");
        long promotedSection = createSection(admin, department, course, nextTerm, "Term 2 A");

        JsonNode teacher = account(admin, "TEACHER", Map.of("fullName", "Ada Lecturer", "email", uniqueEmail(),
                "departmentId", department, "identifier", "EMP-1", "designation", "Lecturer", "activationMethod", "TEMPORARY_PASSWORD"));
        long teacherId = teacher.path("profileId").asLong();
        long assignment = create(admin, "/teachers/assignments", Map.of("teacherId", teacherId,
                "subjectId", subject, "classSectionId", section, "effectiveFrom", today.minusDays(1),
                "effectiveTo", today.plusDays(10)));
        postAs(admin, "/teachers/assignments", Map.of("teacherId", teacherId, "subjectId", subject, "classSectionId", promotedSection))
                .andExpect(status().isBadRequest());
        mvc.perform(get(API + "/teachers/assignments").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(assignment));

        JsonNode student = account(admin, "STUDENT", Map.of("fullName", "Emil Student", "email", uniqueEmail(),
                "identifier", "ST-1", "sectionId", section, "admissionNumber", "ADM-1", "admissionDate", today,
                "activationMethod", "TEMPORARY_PASSWORD"));
        long studentId = student.path("profileId").asLong();
        postAs(admin, "/student-enrollments", Map.of("studentIds", List.of(studentId), "classSectionId", promotedSection, "operation", "ENROLL"))
                .andExpect(status().isConflict());
        postAs(admin, "/student-enrollments", Map.of("studentIds", List.of(studentId), "classSectionId", promotedSection, "operation", "PROMOTE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].status").value("ACTIVE"));
        mvc.perform(get(API + "/student-enrollments").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].classSectionId").value(promotedSection))
                .andExpect(jsonPath("$.data[1].status").value("PROMOTED"))
                .andExpect(jsonPath("$.data[1].classSectionId").value(section));

        postAs(admin, "/campus-setup/complete", Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completed").value(true));
        putAs(admin, "/campus-setup/step", Map.of("step", 1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.step").value(9));
        Map<String, Object> weeklySlot = Map.of(
                "classSectionId", section, "subjectId", subject, "teacherId", teacherId, "classroomId", room,
                "dayOfWeek", today.getDayOfWeek().getValue(), "startTime", "09:00", "endTime", "10:00",
                "effectiveFrom", today, "effectiveTo", today.plusDays(10));
        create(admin, "/timetable", weeklySlot);
        postAs(admin, "/timetable", weeklySlot).andExpect(status().isConflict());
        postAs(admin, "/lecture-sessions/generate", Map.of("fromDate", today, "toDate", today))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.createdCount").value(1));
        postAs(admin, "/lecture-sessions/generate", Map.of("fromDate", today, "toDate", today))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.createdCount").value(0));
        mvc.perform(delete(API + "/classrooms/{id}", room).header("Authorization", admin)).andExpect(status().isConflict());
        mvc.perform(get(API + "/class-sections").header("Authorization", otherAdmin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
    }

    private long createSection(String admin, long department, long course, long semester, String name) throws Exception {
        return create(admin, "/class-sections", Map.of("departmentId", department, "courseId", course, "semesterId", semester,
                "name", name, "yearOfStudy", 1));
    }

    private String newCampus() {
        Institution institution = new Institution();
        institution.setCode("SETUP-" + UUID.randomUUID());
        institution.setName("Academic Setup Campus");
        institution = institutions.save(institution);
        InstitutionSettings defaults = new InstitutionSettings();
        defaults.setInstitution(institution);
        settings.save(defaults);

        User admin = new User();
        admin.setInstitution(institution);
        admin.setFullName("Setup Administrator");
        admin.setEmail(uniqueEmail());
        admin.setPasswordHash("unused-in-test-signed-session");
        admin.setEmailVerified(true);
        admin.setRole(Role.ADMIN);
        User saved = users.save(admin);
        return "Bearer " + jwt.generateAccessToken(UserPrincipal.from(saved));
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }

    private JsonNode account(String admin, String role, Map<String, Object> data) throws Exception {
        return result(postAs(admin, "/people/" + role, data)).path("account");
    }

    private long create(String token, String path, Map<String, Object> payload) throws Exception {
        long id = result(postAs(token, path, payload)).path("id").asLong();
        assertTrue(id > 0, "Missing identifier in response for " + path);
        return id;
    }

    private JsonNode result(ResultActions request) throws Exception {
        return json.readTree(request.andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
    }

    private ResultActions postAs(String token, String path, Map<String, Object> payload) throws Exception {
        return mvc.perform(post(API + path).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(payload)));
    }

    private ResultActions putAs(String token, String path, Map<String, Object> payload) throws Exception {
        return mvc.perform(put(API + path).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(payload)));
    }
}
