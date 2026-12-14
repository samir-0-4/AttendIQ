package com.attendiq.assistant;

import com.attendiq.analytics.AnalyticsService;
import com.attendiq.attendance.AttendanceService;
import com.attendiq.attendance.CalculatorService;
import com.attendiq.common.RateLimitService;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.excuse.ExcuseService;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import com.attendiq.timetable.TimetableService;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;
import java.util.*;

@Service
public class AssistantService {

    private final AttendanceService attendanceService;
    private final TimetableService timetableService;
    private final CalculatorService calculatorService;
    private final ExcuseService excuseService;
    private final AnalyticsService analyticsService;
    private final StudentRepository studentRepository;
    private final RateLimitService rateLimitService;
    private final AttendIQProperties properties;
    private final RestClient llmRestClient;

    public AssistantService(AttendanceService attendanceService,
                            TimetableService timetableService,
                            CalculatorService calculatorService,
                            ExcuseService excuseService,
                            AnalyticsService analyticsService,
                            StudentRepository studentRepository,
                            RateLimitService rateLimitService,
                            AttendIQProperties properties,
                            RestClient llmRestClient) {
        this.attendanceService = attendanceService;
        this.timetableService = timetableService;
        this.calculatorService = calculatorService;
        this.excuseService = excuseService;
        this.analyticsService = analyticsService;
        this.studentRepository = studentRepository;
        this.rateLimitService = rateLimitService;
        this.properties = properties;
        this.llmRestClient = llmRestClient;
    }

    public record AssistantReply(String answer, List<String> toolsUsed, boolean llmEnhanced, List<String> suggestedQuestions) {}

    public AssistantReply ask(String rawQuestion) {
        var principal = SecurityUtils.currentUser();
        int limit = properties.isDemoMode() ? 8 : 20;
        rateLimitService.checkLimit("assistant:" + principal.getId(), limit, 60);

        String question = sanitizePrompt(rawQuestion);
        String qLower = question.toLowerCase(Locale.ROOT);

        List<String> toolsUsed = new ArrayList<>();
        StringBuilder verifiedFacts = new StringBuilder();
        Map<String, Object> providerFacts = Map.of();

        if (principal.getRole() == Role.STUDENT) {
            Student st = studentRepository.findByUserId(principal.getId()).orElse(null);
            if (st != null) {
                if (qLower.contains("attendance") || qLower.contains("lowest") || qLower.contains("miss")
                        || qLower.contains("reach") || qLower.contains("75") || qLower.contains("trend")
                        || qLower.contains("need") || qLower.contains("subject")) {
                    var summary = attendanceService.getStudentSummary(st.getId());
                    toolsUsed.add("get_attendance_summary");
                    toolsUsed.add("get_subject_attendance");
                    verifiedFacts.append(String.format(
                            "Overall attendance: %.2f%% (%.2f weighted attended out of %d conducted lectures; required: %.0f%%; %d remaining scheduled lectures).\n",
                            summary.overallPercentage(),
                            summary.weightedAttended(),
                            summary.totalLectures(),
                            summary.requiredPercentage(),
                            Math.max(0, summary.remainingLectures())));

                    if (!summary.subjects().isEmpty()) {
                        var lowest = summary.subjects().stream()
                                .min(Comparator.comparingDouble(AttendanceService.SubjectSummaryDto::percentage))
                                .orElse(null);
                        verifiedFacts.append("Subject-wise attendance:\n");
                        for (var sub : summary.subjects()) {
                            verifiedFacts.append(String.format("- %s (%s): %.2f%% (%.2f/%d, %d remaining)%n",
                                    sub.subjectName(), sub.subjectCode(), sub.percentage(),
                                    sub.weightedAttended(), sub.totalLectures(), Math.max(0, sub.remainingLectures())));
                        }
                        if (lowest != null) {
                            verifiedFacts.append(String.format("Lowest subject: %s (%s) at %.2f%%.\n",
                                    lowest.subjectName(), lowest.subjectCode(), lowest.percentage()));
                        }
                    }

                    int remaining = Math.max(0, summary.remainingLectures());
                    var calc = calculatorService.calculate(summary.totalLectures(), summary.weightedAttended(), summary.requiredPercentage(), remaining);
                    toolsUsed.add("calculate_required_classes");
                    verifiedFacts.append("Recovery/margin calculation (based on ").append(remaining).append(" remaining scheduled lectures): ")
                            .append(calc.summaryMessage()).append('\n');
                    providerFacts = Map.of(
                            "conductedLectures", summary.totalLectures(),
                            "attendancePercentage", calc.currentPercentage(),
                            "requiredPercentage", calc.requiredPercentage(),
                            "remainingLectures", remaining,
                            "lecturesNeededConsecutively", calc.consecutiveRequiredToReachTarget(),
                            "lecturesThatCanBeMissed", calc.maxCanMissWhileStayingAboveTarget(),
                            "targetAlreadyMet", calc.targetMet(),
                            "targetReachable", calc.achievable());
                }

                if (qLower.contains("class") || qLower.contains("tomorrow") || qLower.contains("timetable") || qLower.contains("schedule")) {
                    LocalDate today = attendanceService.institutionToday(principal.getInstitutionId());
                    var sessions = timetableService.listSessions(today, today.plusDays(2));
                    toolsUsed.add("get_timetable");
                    if (sessions.isEmpty()) {
                        verifiedFacts.append("No scheduled lecture sessions found for today through the next 2 days.\n");
                    } else {
                        verifiedFacts.append("Upcoming classes:\n");
                        for (var s : sessions.stream().limit(8).toList()) {
                            verifiedFacts.append(String.format("- %s %s-%s: %s (%s) [%s]\n",
                                    s.sessionDate(), s.startTime(), s.endTime(), s.subjectName(), s.subjectCode(), s.status()));
                        }
                    }
                }

                if (qLower.contains("excuse") || qLower.contains("rejected") || qLower.contains("leave")) {
                    var excuses = excuseService.myExcuses();
                    toolsUsed.add("get_excuse_status");
                    if (excuses.isEmpty()) {
                        verifiedFacts.append("You have no submitted excuse requests.\n");
                    } else {
                        verifiedFacts.append("Recent excuse requests:\n");
                        for (var ex : excuses.stream().limit(5).toList()) {
                            verifiedFacts.append(String.format("- #%d (%s to %s, %s): Status=%s%s\n",
                                    ex.id(), ex.startDate(), ex.endDate(), ex.category(), ex.status(),
                                    ex.reviewedAt() != null ? ", Reviewed" : ""));
                        }
                    }
                }
            }
        } else if (principal.getRole() == Role.TEACHER || principal.getRole() == Role.ADMIN) {
            if (qLower.contains("risk") || qLower.contains("student") || qLower.contains("below") || qLower.contains("summary")) {
                var radar = analyticsService.getAuthorizedAtRiskStudents();
                toolsUsed.add("get_authorized_class_risk_summary");
                long atRiskCount = radar.stream().filter(r -> r.riskScore() >= 45).count();
                providerFacts = Map.of("studentsAnalyzed", radar.size(), "highOrCriticalRiskCount", atRiskCount);
                verifiedFacts.append("Authorized students analyzed: ").append(radar.size())
                        .append(" (High/Critical risk: ").append(atRiskCount).append(").\n");
                for (var r : radar.stream().limit(8).toList()) {
                    verifiedFacts.append(String.format("- %s (%s): %.1f%%, Risk=%s (%d/100)\n",
                            r.studentName(), r.rollNumber(), r.currentPercentage(), r.riskLevel(), r.riskScore()));
                }
            }
            if (qLower.contains("class") || qLower.contains("tomorrow") || qLower.contains("timetable") || qLower.contains("schedule")) {
                LocalDate today = attendanceService.institutionToday(principal.getInstitutionId());
                var sessions = timetableService.listSessions(today, today.plusDays(2));
                toolsUsed.add("get_timetable");
                verifiedFacts.append("Upcoming sessions count: ").append(sessions.size()).append('\n');
                for (var s : sessions.stream().limit(8).toList()) {
                    verifiedFacts.append(String.format("- %s %s: %s (%s) Section %s\n",
                            s.sessionDate(), s.startTime(), s.subjectName(), s.subjectCode(), s.classSectionName()));
                }
            }
        }

        if (verifiedFacts.isEmpty()) {
            verifiedFacts.append("I can answer questions about your verified attendance percentage, subject breakdown, upcoming timetable, excuse request statuses, and at-risk summaries based on your role permissions.");
        }

        String finalAnswer = verifiedFacts.toString().trim();
        boolean llmEnhanced = false;

        String groqKey = properties.isDemoMode() ? null : properties.getLlm().getGroqApiKey();
        if (groqKey != null && !groqKey.isBlank() && !providerFacts.isEmpty()) {
            String synthesized = callGroq(groqKey, providerFacts);
            if (synthesized != null && !synthesized.isBlank()) {
                finalAnswer = synthesized.strip() + "\n\n" + finalAnswer;
                llmEnhanced = true;
            }
        }

        List<String> suggestions = principal.getRole() == Role.STUDENT
                ? List.of("What is my current attendance?", "Which subject has my lowest attendance?",
                "How many classes do I need to attend to reach 75%?", "What classes do I have tomorrow?", "Why was my excuse letter rejected?")
                : List.of("Which students are at risk in my assigned class?", "What classes do I have tomorrow?");

        return new AssistantReply(finalAnswer, toolsUsed, llmEnhanced, suggestions);
    }

    private String callGroq(String apiKey, Map<String, Object> providerFacts) {
        try {
            String model = properties.getLlm().getModel();
            Map<String, Object> body = new LinkedHashMap<>(Map.of(
                    "model", model,
                    "temperature", 0.2,
                    "max_completion_tokens", 400,
                    "messages", List.of(
                            Map.of("role", "system", "content",
                                    "Explain the supplied attendance figures in one or two short sentences. Use only the supplied figures. A negative lecturesNeededConsecutively means the target cannot be reached."),
                            Map.of("role", "user", "content",
                                    providerFacts.toString())
                    )
            ));
            if (model.startsWith("openai/gpt-oss-")) {
                body.put("reasoning_effort", "low");
            }
            JsonNode resp = llmRestClient.post()
                    .uri(properties.getLlm().getBaseUrl() + "/chat/completions")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            if (resp != null) {
                return resp.path("choices").path(0).path("message").path("content").asText(null);
            }
        } catch (RestClientException | IllegalArgumentException ignored) {
            // Scoped facts above provide an answer when the optional provider is unavailable.
        }
        return null;
    }

    private static String sanitizePrompt(String input) {
        if (input == null) return "";
        String cleaned = input.replaceAll("[\\p{Cntrl}&&[^\n\t]]", "").trim();
        return cleaned.length() > 500 ? cleaned.substring(0, 500) : cleaned;
    }
}
