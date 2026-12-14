package com.attendiq;

import com.attendiq.institution.InstitutionRepository;
import com.attendiq.notification.NotificationService;
import com.attendiq.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "attendiq.mail.enabled=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AccountOnboardingIntegrationTest.MailFixture.class)
class AccountOnboardingIntegrationTest {
    private static final String PASSWORD = "AccountFlow!2026";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private InstitutionRepository institutions;
    @Autowired private UserRepository users;
    @Autowired private CapturingMailSender mail;
    @Autowired private NotificationService notifications;
    @Autowired private PlatformTransactionManager transactions;

    @TestConfiguration
    static class MailFixture {
        @Bean
        @Primary
        CapturingMailSender capturingMailSender() { return new CapturingMailSender(); }
    }

    static class CapturingMailSender extends JavaMailSenderImpl {
        final List<SimpleMailMessage> messages = new CopyOnWriteArrayList<>();

        @Override
        public void send(SimpleMailMessage message) {
            messages.add(new SimpleMailMessage(message));
        }
    }

    @Test
    void institutionVerificationCreatesExactlyOneTenantAndAdministratorAndRejectsExistingCampusJoin() throws Exception {
        mvc.perform(get("/api/v1/auth/registration-status"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.available").value(true));
        String email = "founder@controlled-test.example";
        String code = "CONTROLLED-VERIFY";
        Map<String, Object> payload = registration(email, code);
        payload.put("role", "TEACHER");
        json(post("/api/v1/auth/register"), payload, null).andExpect(status().isBadRequest());
        payload.put("role", "STUDENT");
        json(post("/api/v1/auth/register"), payload, null).andExpect(status().isBadRequest());
        payload.put("role", "PARENT");
        json(post("/api/v1/auth/register"), payload, null).andExpect(status().isBadRequest());
        payload.remove("role");
        json(post("/api/v1/auth/register"), payload, null).andExpect(status().isOk());
        assertFalse(institutions.existsByCodeIgnoreCase(code));
        assertFalse(users.existsByEmailIgnoreCase(email));

        String token = tokenFor(email, "verify-email");
        json(post("/api/v1/auth/verify-email"), Map.of("token", token, "password", "WrongPassword!"), null)
                .andExpect(status().isBadRequest());
        json(post("/api/v1/auth/verify-email"), Map.of("token", token, "password", PASSWORD), null)
                .andExpect(status().isOk());
        assertTrue(institutions.existsByCodeIgnoreCase(code));
        assertTrue(users.findByEmailIgnoreCase(email).orElseThrow().isEmailVerified());
        json(post("/api/v1/auth/verify-email"), Map.of("token", token, "password", PASSWORD), null)
                .andExpect(status().isBadRequest());
        json(post("/api/v1/auth/register"), registration("other@controlled-test.example", code.toLowerCase()), null)
                .andExpect(status().isConflict());
        JsonNode login = login(email, PASSWORD);
        assertEquals("ADMIN", login.path("user").path("role").asText());

        json(post("/api/v1/auth/forgot-password"), Map.of("email", email), null).andExpect(status().isOk());
        String resetToken = tokenFor(email, "reset-password");
        String updatedPassword = "UpdatedPassword!2026";
        json(post("/api/v1/auth/reset-password"), Map.of("token", resetToken, "newPassword", updatedPassword), null)
                .andExpect(status().isOk());
        json(post("/api/v1/auth/reset-password"), Map.of("token", resetToken, "newPassword", updatedPassword), null)
                .andExpect(status().isBadRequest());
        assertEquals("ADMIN", login(email, updatedPassword).path("user").path("role").asText());
    }

    @Test
    void accountAccessRequiresActivationAndPasswordChangeAndRevokesExistingTokens() throws Exception {
        String admin = register("owner@account-lifecycle.example", "ACCOUNT-LIFECYCLE");
        String otherAdmin = register("separate@account-lifecycle.example", "ACCOUNT-ISOLATION");
        long department = response(json(post("/api/v1/departments"), Map.of("name", "Science", "code", "SC"), admin)).path("id").asLong();
        String teacherEmail = "teacher@account-lifecycle.example";
        JsonNode teacher = response(json(post("/api/v1/people/TEACHER"), Map.of("fullName", "First Teacher", "email", teacherEmail,
                "identifier", "EMP-01", "designation", "Lecturer", "departmentId", department,
                "studentManagementAllowed", true, "activationMethod", "TEMPORARY_PASSWORD"), admin));
        long teacherUserId = teacher.path("account").path("id").asLong();
        String temporary = teacher.path("credentials").path("temporaryPassword").asText();
        assertTrue(temporary.length() > 20);
        assertNotEquals(temporary, users.findByEmailIgnoreCase(teacherEmail).orElseThrow().getPasswordHash());
        mvc.perform(get("/api/v1/people").param("role", "TEACHER").param("query", "emp-01").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(teacherUserId));
        mvc.perform(get("/api/v1/people").param("role", "TEACHER").header("Authorization", bearer(otherAdmin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(0));
        json(post("/api/v1/people/" + teacherUserId + "/actions"), Map.of("action", "DISABLE"), otherAdmin)
                .andExpect(status().isNotFound());

        JsonNode temporaryLogin = login(teacherEmail, temporary);
        assertTrue(temporaryLogin.path("user").path("mustChangePassword").asBoolean());
        String temporarySession = temporaryLogin.path("accessToken").asText();
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(temporarySession)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(temporarySession)))
                .andExpect(status().isForbidden());
        json(post("/api/v1/auth/change-password"), Map.of("currentPassword", temporary, "newPassword", PASSWORD), temporarySession)
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(temporarySession)))
                .andExpect(status().isUnauthorized());
        String teacherSession = login(teacherEmail, PASSWORD).path("accessToken").asText();
        json(post("/api/v1/people/PARENT"), Map.of("fullName", "Cannot Create", "email", "blocked@account-lifecycle.example",
                "activationMethod", "EMAIL_INVITATION"), teacherSession).andExpect(status().isForbidden());
        json(post("/api/v1/people/STUDENT"), Map.of("fullName", "Cannot Enroll", "email", "blocked-student@account-lifecycle.example",
                "sectionId", 12345, "identifier", "X101", "admissionNumber", "A101", "admissionDate", LocalDate.now().toString(),
                "activationMethod", "TEMPORARY_PASSWORD"), teacherSession).andExpect(status().isForbidden());
        assertFalse(users.existsByEmailIgnoreCase("blocked-student@account-lifecycle.example"));

        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        long year = response(json(post("/api/v1/academic-years"), Map.of("name", "Current year",
                "startDate", today.minusMonths(2).toString(), "endDate", today.plusMonths(10).toString(), "current", true), admin)).path("id").asLong();
        long course = response(json(post("/api/v1/courses"), Map.of("name", "Science program", "code", "SC-1",
                "departmentId", department), admin)).path("id").asLong();
        long semester = response(json(post("/api/v1/semesters"), Map.of("name", "Semester One", "courseId", course,
                "academicYearId", year, "startDate", today.minusWeeks(1).toString(), "endDate", today.plusMonths(3).toString(), "current", true), admin)).path("id").asLong();
        long section = createSection("Section A", department, semester, course, admin);
        long unassignedSection = createSection("Section B", department, semester, course, admin);
        long subject = response(json(post("/api/v1/subjects"), Map.of("name", "Science", "code", "SC-101",
                "courseId", course, "departmentId", department, "semesterId", semester), admin)).path("id").asLong();
        response(json(post("/api/v1/teachers/assignments"), Map.of("teacherId", teacher.path("account").path("profileId").asLong(),
                "subjectId", subject, "classSectionId", section), admin));
        Map<String, Object> policy = mapper.convertValue(response(mvc.perform(get("/api/v1/settings").header("Authorization", bearer(admin)))),
                new com.fasterxml.jackson.core.type.TypeReference<>() {});
        policy.put("teacherStudentOnboardingEnabled", true);
        response(json(put("/api/v1/settings"), policy, admin));

        String studentEmail = "student@account-lifecycle.example";
        Map<String, Object> studentRequest = new LinkedHashMap<>(Map.of("fullName", "Provisioned Student", "email", studentEmail,
                "identifier", "SCI-01", "admissionNumber", "ADM-001", "admissionDate", today.toString(),
                "sectionId", unassignedSection, "activationMethod", "TEMPORARY_PASSWORD"));
        json(post("/api/v1/people/STUDENT"), studentRequest, teacherSession).andExpect(status().isForbidden());
        studentRequest.put("sectionId", section);
        var student = response(json(post("/api/v1/people/STUDENT"), studentRequest, teacherSession));
        long studentId = student.path("account").path("profileId").asLong();
        assertEquals(section, student.path("account").path("sections").get(0).path("id").asLong());
        var temporaryStudentPassword = student.path("credentials").path("temporaryPassword").asText();
        var studentSession = login(studentEmail, temporaryStudentPassword).path("accessToken").asText();
        response(json(post("/api/v1/auth/change-password"), Map.of("currentPassword", temporaryStudentPassword,
                "newPassword", PASSWORD), studentSession));
        studentSession = login(studentEmail, PASSWORD).path("accessToken").asText();

        String invitedTeacher = "invited-teacher@account-lifecycle.example";
        response(json(post("/api/v1/people/TEACHER"), Map.of("fullName", "Invited Teacher", "email", invitedTeacher,
                "identifier", "EMP-02", "designation", "Lecturer", "departmentId", department,
                "activationMethod", "EMAIL_INVITATION"), admin));
        activateInvitation(invitedTeacher, "TEACHER");

        String invitedStudent = "invited-student@account-lifecycle.example";
        response(json(post("/api/v1/people/STUDENT"), Map.of("fullName", "Invited Student", "email", invitedStudent,
                "identifier", "SCI-02", "admissionNumber", "ADM-002", "admissionDate", today.toString(),
                "sectionId", section, "activationMethod", "EMAIL_INVITATION"), admin));
        activateInvitation(invitedStudent, "STUDENT");

        var refresh = json(post("/api/v1/auth/login"), Map.of("email", teacherEmail, "password", PASSWORD), null)
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("attendiq_refresh");
        assertNotNull(refresh);
        response(json(post("/api/v1/people/" + teacherUserId + "/actions"), Map.of("action", "DISABLE"), admin));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(teacherSession)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("attendiq_refresh", refresh.getValue())))
                .andExpect(status().isUnauthorized());

        String parentEmail = "guardian@account-lifecycle.example";
        long parentId = response(json(post("/api/v1/people/PARENT"), Map.of("fullName", "First Guardian", "email", parentEmail,
                "activationMethod", "EMAIL_INVITATION"), admin)).path("account").path("profileId").asLong();
        String activation = tokenFor(parentEmail, "activate-account");
        assertFalse(users.findByEmailIgnoreCase(parentEmail).orElseThrow().isEnabled());
        json(post("/api/v1/auth/activate-account"), Map.of("token", activation, "password", PASSWORD), null)
                .andExpect(status().isOk());
        json(post("/api/v1/auth/activate-account"), Map.of("token", activation, "password", PASSWORD), null)
                .andExpect(status().isBadRequest());
        JsonNode parentLogin = login(parentEmail, PASSWORD);
        assertEquals("PARENT", parentLogin.path("user").path("role").asText());
        String parentSession = parentLogin.path("accessToken").asText();
        long linkId = response(json(post("/api/v1/parents/links"), Map.of("parentId", parentId, "studentId", studentId,
                "relationship", "GUARDIAN", "authorized", true), admin)).path("id").asLong();
        mvc.perform(get("/api/v1/parents/my-students").header("Authorization", bearer(parentSession)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
        mvc.perform(put("/api/v1/parents/my-consent/" + linkId).param("consent", "true").header("Authorization", bearer(studentSession)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/parents/my-students").header("Authorization", bearer(parentSession)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].studentId").value(studentId));
    }

    @Test
    void cookieAuthenticatedChangesRequireCsrfAndLoginSetsTheTokenCookie() throws Exception {
        String email = "csrf@account-cookietest.example";
        register(email, "ACCOUNT-COOKIE");
        var login = json(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD), null)
                .andExpect(status().isOk()).andReturn().getResponse();
        Cookie access = login.getCookie("attendiq_access");
        Cookie csrf = login.getCookie("XSRF-TOKEN");
        assertNotNull(access);
        assertNotNull(csrf);
        Map<String, Object> guardian = Map.of("fullName", "Browser Guardian", "email", "guardian@account-cookietest.example",
                "activationMethod", "TEMPORARY_PASSWORD");
        json(post("/api/v1/people/PARENT").cookie(access, csrf), guardian, null).andExpect(status().isForbidden());
        json(post("/api/v1/people/PARENT").cookie(access, csrf).header("X-XSRF-TOKEN", csrf.getValue()), guardian, null)
                .andExpect(status().isOk());
    }

    @Test
    void attendanceNotificationEmailIsSentOnlyForCommittedEvents() throws Exception {
        String email = "notifications@account-lifecycle.example";
        register(email, "ACCOUNT-NOTIFICATIONS");
        var transaction = new TransactionTemplate(transactions);
        transaction.executeWithoutResult(status -> {
            var user = users.findByEmailIgnoreCase(email).orElseThrow();
            notifications.notifyUser(user, "ABSENCE_ALERT", "Rolled back attendance", "A draft alert", null, "draft");
            status.setRollbackOnly();
        });
        transaction.executeWithoutResult(status -> {
            var user = users.findByEmailIgnoreCase(email).orElseThrow();
            notifications.notifyUser(user, "ABSENCE_ALERT", "Attendance alert", "A committed absence", null, "committed");
        });

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            var notificationsForRecipient = mail.messages.stream()
                    .filter(message -> email.equals(message.getTo()[0]))
                    .filter(message -> message.getSubject().startsWith("[AttendIQ]"))
                    .toList();
            assertEquals(1, notificationsForRecipient.size());
            assertEquals("[AttendIQ] Attendance alert", notificationsForRecipient.get(0).getSubject());
        });
    }

    private void activateInvitation(String email, String role) throws Exception {
        assertFalse(users.findByEmailIgnoreCase(email).orElseThrow().isEnabled());
        String token = tokenFor(email, "activate-account");
        json(post("/api/v1/auth/activate-account"), Map.of("token", token, "password", PASSWORD), null)
                .andExpect(status().isOk());
        assertTrue(users.findByEmailIgnoreCase(email).orElseThrow().isEmailVerified());
        assertEquals(role, login(email, PASSWORD).path("user").path("role").asText());
    }

    private long createSection(String name, long department, long semester, long course, String admin) throws Exception {
        return response(json(post("/api/v1/class-sections"), Map.of("name", name, "departmentId", department,
                "courseId", course, "semesterId", semester, "yearOfStudy", 1), admin)).path("id").asLong();
    }

    private Map<String, Object> registration(String email, String code) {
        return new LinkedHashMap<>(Map.of("fullName", "Institution Founder", "email", email,
                "password", PASSWORD, "confirmPassword", PASSWORD, "institutionName", "Controlled Campus",
                "institutionCode", code, "institutionType", "COLLEGE", "timezone", "Asia/Kolkata", "acceptedTerms", true));
    }

    private String register(String email, String code) throws Exception {
        json(post("/api/v1/auth/register"), registration(email, code), null).andExpect(status().isOk());
        json(post("/api/v1/auth/verify-email"), Map.of("token", tokenFor(email, "verify-email"), "password", PASSWORD), null)
                .andExpect(status().isOk());
        return login(email, PASSWORD).path("accessToken").asText();
    }

    private String tokenFor(String recipient, String page) {
        var message = mail.messages.stream().filter(item -> item.getTo()[0].equals(recipient))
                .reduce((first, second) -> second).orElseThrow();
        var token = Pattern.compile("/" + page + "#token=([A-Za-z0-9_-]+)").matcher(message.getText());
        assertTrue(token.find());
        return token.group(1);
    }

    private JsonNode login(String email, String password) throws Exception {
        return response(json(post("/api/v1/auth/login"), Map.of("email", email, "password", password), null));
    }

    private JsonNode response(ResultActions request) throws Exception {
        return mapper.readTree(request.andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
    }

    private ResultActions json(MockHttpServletRequestBuilder request, Map<String, ?> payload, String authorization) throws Exception {
        if (authorization != null) request.header("Authorization", bearer(authorization));
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(payload)));
    }

    private static String bearer(String token) { return "Bearer " + token; }
}
