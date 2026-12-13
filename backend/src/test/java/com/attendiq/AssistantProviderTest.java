package com.attendiq;

import com.attendiq.analytics.AnalyticsService;
import com.attendiq.assistant.AssistantService;
import com.attendiq.attendance.AttendanceService;
import com.attendiq.attendance.CalculatorService;
import com.attendiq.common.ForbiddenException;
import com.attendiq.common.RateLimitService;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.excuse.ExcuseRequest;
import com.attendiq.excuse.ExcuseService;
import com.attendiq.security.Role;
import com.attendiq.security.UserPrincipal;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import com.attendiq.timetable.TimetableService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class AssistantProviderTest {
    private final AttendIQProperties properties = new AttendIQProperties();
    private final StudentRepository students = mock(StudentRepository.class);
    private final AttendanceService attendance = mock(AttendanceService.class);
    private final ExcuseService excuses = mock(ExcuseService.class);
    private final RestClient.Builder providerClient = RestClient.builder();
    private final MockRestServiceServer provider = MockRestServiceServer.bindTo(providerClient).build();
    private final AssistantService assistant = new AssistantService(attendance, mock(TimetableService.class),
            new CalculatorService(), excuses, mock(AnalyticsService.class), students, new RateLimitService(),
            properties, providerClient.build());

    @BeforeEach
    void setUp() {
        properties.getLlm().setGroqApiKey("test-provider-key");
        Student student = mock(Student.class);
        when(students.findByUserId(10L)).thenReturn(Optional.of(student));
        when(student.getId()).thenReturn(11L);
        when(attendance.getStudentSummary(11L)).thenReturn(new AttendanceService.StudentAttendanceSummaryDto(
                11L, "Private Name", "Private Roll", 10, 7, 0, 0, 3, 70, 75, true,
                List.of(new AttendanceService.SubjectSummaryDto(12L, "PRIVATE-CODE", "Private Subject", 10,
                        7, 0, 0, 3, 70, 75, true, 7, 5)), 7, 5, null, List.of()));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void providerReceivesNumericAttendanceFactsOnly() {
        authenticate(Role.STUDENT);
        var date = LocalDate.of(2026, 12, 1);
        when(excuses.myExcuses()).thenReturn(List.of(new ExcuseService.ExcuseDto(100L,
                11L, "Private Name", "Private Roll", null, null, date, date,
                ExcuseRequest.ExcuseCategory.MEDICAL, "Private Diagnosis", 13L, "private-certificate.pdf",
                ExcuseRequest.ExcuseStatus.PENDING, null, null, null, null, null)));
        provider.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andExpect(jsonPath("$.model").value("openai/gpt-oss-20b"))
                .andExpect(jsonPath("$.reasoning_effort").value("low"))
                .andExpect(jsonPath("$.messages[1].content", allOf(containsString("attendancePercentage=70.0"),
                        not(containsString("Private")), not(containsString("MEDICAL")), not(containsString("BIO-123")))))
                .andRespond(withSuccess("""
                        {"choices":[{"message":{"content":"Attend two upcoming lectures to reach your target."}}]}
                        """, MediaType.APPLICATION_JSON));

        var reply = assistant.ask("What is my attendance and medical excuse status? My face record is BIO-123.");

        assertTrue(reply.llmEnhanced());
        assertTrue(reply.answer().contains("Attend two upcoming lectures"));
        assertTrue(reply.answer().contains("MEDICAL"));
        assertTrue(reply.answer().contains("Private Subject"));
        provider.verify();
    }

    @Test
    void providerFailureAndDemoBothUseTheSameDeterministicAnswer() {
        authenticate(Role.STUDENT);
        properties.setDemoMode(true);
        String question = "What is my current attendance?";
        var demo = assistant.ask(question);
        assertFalse(demo.llmEnhanced());
        assertTrue(demo.answer().contains("70.00%"));

        properties.setDemoMode(false);
        provider.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        var limited = assistant.ask(question);

        assertEquals(demo, limited);
        provider.verify();
    }

    @Test
    void unauthorizedRequestsDoNotReadPrivateFactsOrCallTheProvider() {
        assertThrows(ForbiddenException.class, () -> assistant.ask("What is my attendance?"));
        authenticate(Role.PARENT);
        var reply = assistant.ask("Show me students at risk and their medical excuses");
        assertFalse(reply.llmEnhanced());
        assertTrue(reply.toolsUsed().isEmpty());
        verifyNoInteractions(students, attendance, excuses);
        provider.verify();
    }

    private static void authenticate(Role role) {
        var principal = new UserPrincipal(10L, 20L, "User", "test@example.invalid", "", role, true, null);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }
}
