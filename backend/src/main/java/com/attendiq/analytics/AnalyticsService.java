package com.attendiq.analytics;

import com.attendiq.attendance.*;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.recognition.AiClientService;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherAssignmentRepository;
import com.attendiq.teacher.TeacherRepository;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionRepository;
import com.attendiq.timetable.LectureSessionAccess;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class AnalyticsService {

    private final StudentRepository studentRepository;
    private final TeacherRepository teacherRepository;
    private final StudentEnrollmentRepository enrollmentRepository;
    private final TeacherAssignmentRepository teacherAssignmentRepository;
    private final LectureSessionRepository sessionRepository;
    private final LectureSessionAccess sessionAccess;
    private final InstitutionSettingsRepository settingsRepository;
    private final AttendancePredictionRepository predictionRepository;
    private final AttendanceService attendanceService;
    private final AiClientService aiClientService;
    private final ObjectMapper objectMapper;
    private final CalculatorService calculator;
    private final AttendIQProperties properties;

    public AnalyticsService(StudentRepository studentRepository,
                            TeacherRepository teacherRepository,
                            StudentEnrollmentRepository enrollmentRepository,
                            TeacherAssignmentRepository teacherAssignmentRepository,
                            LectureSessionRepository sessionRepository,
                            LectureSessionAccess sessionAccess,
                            InstitutionSettingsRepository settingsRepository,
                            AttendancePredictionRepository predictionRepository,
                            AttendanceService attendanceService,
                            AiClientService aiClientService,
                            ObjectMapper objectMapper, CalculatorService calculator,
                            AttendIQProperties properties) {
        this.studentRepository = studentRepository;
        this.teacherRepository = teacherRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.teacherAssignmentRepository = teacherAssignmentRepository;
        this.sessionRepository = sessionRepository;
        this.sessionAccess = sessionAccess;
        this.settingsRepository = settingsRepository;
        this.predictionRepository = predictionRepository;
        this.attendanceService = attendanceService;
        this.aiClientService = aiClientService;
        this.objectMapper = objectMapper;
        this.calculator = calculator;
        this.properties = properties;
    }

    public record DailyTrendPoint(LocalDate date, int present, int absent, int late, int excused, double percentage) {}
    public record DepartmentMetric(String departmentName, long totalRecords, double averagePercentage) {}
    public record MethodBreakdown(String method, long count) {}

    public record DashboardAnalyticsDto(
            long totalStudents,
            long totalTeachers,
            long activeSessions,
            long todayTotalMarked,
            long todayPresentCount,
            double overallAttendancePercentage,
            List<DailyTrendPoint> trend,
            List<DepartmentMetric> departmentPerformance,
            List<MethodBreakdown> methodUsage
    ) {}

    public record PredictionResultDto(
            Long studentId,
            String studentName,
            String rollNumber,
            double currentPercentage,
            double projectedPercentage,
            AttendancePrediction.RiskLevel riskLevel,
            int riskScore,
            String methodology,
            List<String> riskFactors,
            List<String> recommendations,
            List<SubjectRiskDto> subjectRisks
    ) {}

    public record SubjectRiskDto(
            Long subjectId,
            String subjectCode,
            String subjectName,
            double currentPercentage,
            double projectedPercentage,
            AttendancePrediction.RiskLevel riskLevel
    ) {}

    @Transactional(readOnly = true)
    public DashboardAnalyticsDto getOverview(LocalDate from, LocalDate to) {
        var principal = SecurityUtils.currentUser();
        Long instId = principal.getInstitutionId();
        LocalDate today = attendanceService.institutionToday(instId);
        InstitutionSettings settings = settingsRepository.findByInstitutionId(instId).orElseGet(InstitutionSettings::new);
        List<AttendanceRecord> records = attendanceService.conductedRecords(from, to);
        long totalStudents;
        long totalTeachers;
        long activeSessions;
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            totalStudents = assignedStudents(teacher, today, instId).size();
            totalTeachers = 1;
            activeSessions = sessionRepository.findByTeacherIdAndSessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                    teacher.getId(), today, today).stream()
                    .filter(session -> session.getStatus() == LectureSession.SessionStatus.OPEN)
                    .filter(sessionAccess::canManageAsTeacher).count();
        } else {
            totalStudents = studentRepository.countByInstitutionId(instId);
            totalTeachers = teacherRepository.countByInstitutionId(instId);
            activeSessions = sessionRepository.countByInstitutionIdAndStatus(instId, LectureSession.SessionStatus.OPEN);
        }

        var todayRecords = records.stream().filter(record -> record.getLectureSession().getSessionDate().equals(today)).toList();
        long todayMarked = todayRecords.size();
        long todayPresent = AttendanceCalculation.count(todayRecords, settings).present();
        double overallPct = AttendanceCalculation.count(records, settings).percentage();

        Map<LocalDate, List<AttendanceRecord>> byDate = new TreeMap<>();
        for (AttendanceRecord r : records) {
            byDate.computeIfAbsent(r.getLectureSession().getSessionDate(), k -> new ArrayList<>()).add(r);
        }
        List<DailyTrendPoint> trend = new ArrayList<>();
        for (var e : byDate.entrySet()) {
            var counts = AttendanceCalculation.count(e.getValue(), settings);
            trend.add(new DailyTrendPoint(e.getKey(), counts.present(), counts.absent(),
                    counts.late(), counts.excused(), counts.percentage()));
        }

        Map<String, List<AttendanceRecord>> byDept = new HashMap<>();
        Map<String, Long> byMethod = new HashMap<>();
        for (AttendanceRecord r : records) {
            String dept = r.getLectureSession().getClassSection().getDepartment().getName();
            byDept.computeIfAbsent(dept, k -> new ArrayList<>()).add(r);
            byMethod.merge(r.getMethod().name(), 1L, Long::sum);
        }

        List<DepartmentMetric> deptMetrics = byDept.entrySet().stream().map(e -> {
            double pct = AttendanceCalculation.count(e.getValue(), settings).percentage();
            return new DepartmentMetric(e.getKey(), e.getValue().size(), pct);
        }).toList();

        List<MethodBreakdown> methods = byMethod.entrySet().stream()
                .map(e -> new MethodBreakdown(e.getKey(), e.getValue())).toList();

        return new DashboardAnalyticsDto(totalStudents, totalTeachers, activeSessions,
                todayMarked, todayPresent, overallPct, trend, deptMetrics, methods);
    }

    @Transactional
    public PredictionResultDto predictForStudent(Long studentId) {
        return predictForStudent(studentId, true);
    }

    private PredictionResultDto predictForStudent(Long studentId, boolean individualForecast) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByIdAndInstitutionId(studentId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));

        var summary = attendanceService.getStudentSummary(studentId);
        var history = attendanceService.getStudentConductedHistory(studentId);
        LocalDate fourteenDaysAgo = attendanceService.institutionToday(principal.getInstitutionId()).minusDays(14);
        long recentAbsences = history.stream()
                .filter(record -> !record.sessionDate().isBefore(fourteenDaysAgo))
                .filter(record -> record.status() == AttendanceStatus.ABSENT)
                .count();
        int consecutiveAbsences = 0;
        for (var record : history) {
            if (record.status() != AttendanceStatus.ABSENT) break;
            consecutiveAbsences++;
        }
        int remainingLectures = summary.remainingLectures();
        double threshold = summary.requiredPercentage();

        Map<String, Object> features = Map.of(
                "current_percentage", summary.overallPercentage(),
                "total_conducted", summary.totalLectures(),
                "total_attended", summary.weightedAttended(),
                "recent_absences_14d", recentAbsences,
                "consecutive_absences", consecutiveAbsences,
                "remaining_lectures", remainingLectures,
                "required_percentage", threshold
        );

        boolean runAndStoreForecast = individualForecast && !properties.isDemoMode() && summary.totalLectures() > 0;
        JsonNode aiPred = runAndStoreForecast ? aiClientService.predictAttendance(features) : null;
        double projectedPct;
        int riskScore;
        AttendancePrediction.RiskLevel riskLevel;
        String methodology;
        List<String> factors = new ArrayList<>();
        List<String> recommendations = new ArrayList<>();

        if (summary.totalLectures() == 0) {
            projectedPct = 0;
            riskScore = 0;
            riskLevel = AttendancePrediction.RiskLevel.LOW;
            methodology = "no_finalized_attendance";
            factors.add("There are no finalized attendance records for this view.");
        } else if (aiPred != null && aiPred.path("risk_score").isNumber()) {
            projectedPct = aiPred.path("projected_percentage").asDouble(summary.overallPercentage());
            projectedPct = Double.isFinite(projectedPct) ? Math.clamp(projectedPct, 0, 100) : summary.overallPercentage();
            riskScore = Math.clamp(aiPred.path("risk_score").asInt(0), 0, 100);
            riskLevel = classifyRisk(riskScore);
            methodology = aiPred.path("methodology").asText("deterministic_forecast_v1");
            aiPred.path("factors").forEach(f -> factors.add(f.asText()));
            aiPred.path("recommendations").forEach(r -> recommendations.add(r.asText()));
        } else {
            // Deterministic fallback when AI service is offline
            double recentPenalty = Math.min(12.0, recentAbsences * 2.5 + consecutiveAbsences * 2.0);
            projectedPct = Math.max(0.0, Math.min(100.0, round2(summary.overallPercentage() - recentPenalty * 0.5)));
            riskScore = computeDeterministicRiskScore(summary.overallPercentage(), threshold, recentAbsences, consecutiveAbsences);
            riskLevel = classifyRisk(riskScore);
            methodology = "deterministic_rule_forecast_v1";
            var recovery = calculator.calculate(summary.totalLectures(), summary.weightedAttended(), threshold, remainingLectures);
            buildExplainableFactors(summary.overallPercentage(), threshold, recentAbsences, consecutiveAbsences,
                    recovery, factors, recommendations);
        }

        List<SubjectRiskDto> subjectRisks = summary.subjects().stream().map(sub -> {
            long subjectAbsences = history.stream()
                    .filter(record -> record.subjectId().equals(sub.subjectId()))
                    .filter(record -> !record.sessionDate().isBefore(fourteenDaysAgo) && record.status() == AttendanceStatus.ABSENT)
                    .count();
            double subProj = Math.max(0.0, round2(sub.percentage() - (subjectAbsences > 0 ? 2.0 : 0.0)));
            int subScore = sub.totalLectures() == 0 ? 0
                    : computeDeterministicRiskScore(sub.percentage(), threshold, subjectAbsences, 0);
            return new SubjectRiskDto(sub.subjectId(), sub.subjectCode(), sub.subjectName(),
                    sub.percentage(), subProj, classifyRisk(subScore));
        }).toList();

        if (runAndStoreForecast && principal.getRole() != Role.TEACHER) {
            savePrediction(student, summary.overallPercentage(), projectedPct, riskLevel, riskScore,
                    methodology, factors, recommendations);
        }

        return new PredictionResultDto(
                student.getId(),
                student.getUser().getFullName(),
                student.getRollNumber(),
                summary.overallPercentage(),
                projectedPct,
                riskLevel,
                riskScore,
                methodology,
                factors,
                recommendations,
                subjectRisks
        );
    }

    @Transactional(readOnly = true)
    public List<PredictionResultDto> getAuthorizedAtRiskStudents() {
        var principal = SecurityUtils.currentUser();
        List<Student> candidates;
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            candidates = assignedStudents(teacher, attendanceService.institutionToday(principal.getInstitutionId()),
                    principal.getInstitutionId());
        } else {
            candidates = studentRepository.findByInstitutionId(principal.getInstitutionId());
        }

        return candidates.stream()
                .map(s -> predictForStudent(s.getId(), false))
                .sorted(Comparator.comparingInt(PredictionResultDto::riskScore).reversed())
                .toList();
    }

    private void savePrediction(Student student, double currentPct, double projectedPct,
                                AttendancePrediction.RiskLevel riskLevel, int riskScore, String methodology,
                                List<String> factors, List<String> recommendations) {
        try {
            AttendancePrediction saved = new AttendancePrediction();
            saved.setInstitution(student.getInstitution());
            saved.setStudent(student);
            saved.setCurrentPercentage(BigDecimal.valueOf(currentPct));
            saved.setProjectedPercentage(BigDecimal.valueOf(projectedPct));
            saved.setRiskLevel(riskLevel);
            saved.setRiskScore(riskScore);
            saved.setMethodology(methodology.substring(0, Math.min(methodology.length(), 128)));
            saved.setFactorsJson(objectMapper.writeValueAsString(factors));
            saved.setRecommendationsJson(objectMapper.writeValueAsString(recommendations));
            predictionRepository.save(saved);
        } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
            throw new IllegalStateException("Attendance forecast could not be serialized.", error);
        }
    }

    private List<Student> assignedStudents(Teacher teacher, LocalDate date, Long institutionId) {
        return teacherAssignmentRepository.findByTeacherId(teacher.getId()).stream()
                .filter(assignment -> assignment.getInstitution().getId().equals(institutionId))
                .filter(assignment -> assignment.isEffectiveOn(date))
                .map(assignment -> assignment.getClassSection().getId())
                .distinct()
                .flatMap(sectionId -> enrollmentRepository.findByClassSectionIdAndStatus(sectionId, "ACTIVE").stream())
                .filter(enrollment -> enrollment.getInstitution().getId().equals(institutionId) && enrollment.isEffectiveOn(date))
                .map(enrollment -> enrollment.getStudent())
                .distinct()
                .toList();
    }

    private static int computeDeterministicRiskScore(double currentPct, double threshold, long recentAbsences, int consecutiveAbsences) {
        int score = 0;
        if (currentPct < threshold - 15) score += 50;
        else if (currentPct < threshold) score += 35;
        else if (currentPct < threshold + 5) score += 15;
        score += (int) Math.min(25, recentAbsences * 8);
        score += Math.min(25, consecutiveAbsences * 8);
        return Math.min(100, score);
    }

    private static AttendancePrediction.RiskLevel classifyRisk(int score) {
        if (score >= 70) return AttendancePrediction.RiskLevel.CRITICAL;
        if (score >= 45) return AttendancePrediction.RiskLevel.HIGH;
        if (score >= 25) return AttendancePrediction.RiskLevel.MODERATE;
        return AttendancePrediction.RiskLevel.LOW;
    }

    private static void buildExplainableFactors(double currentPct, double threshold, long recentAbsences,
                                                int consecutiveAbsences, CalculatorService.CalculatorResult recovery,
                                                List<String> factors, List<String> recommendations) {
        if (currentPct < threshold) {
            factors.add("Current attendance (" + currentPct + "%) is below the institution minimum (" + threshold + "%).");
        } else if (currentPct < threshold + 5) {
            factors.add("Current attendance (" + currentPct + "%) is within 5% of the minimum threshold.");
        } else {
            factors.add("Current attendance (" + currentPct + "%) meets the minimum threshold.");
        }
        if (recentAbsences > 0) {
            factors.add(recentAbsences + " absence(s) recorded in the last 14 days.");
        }
        if (consecutiveAbsences >= 2) {
            factors.add(consecutiveAbsences + " consecutive recent absence(s) detected.");
        }
        if (currentPct < threshold) {
            recommendations.add(recovery.summaryMessage());
            if (!recovery.achievable()) {
                recommendations.add("Consult your academic advisor to review recovery options.");
            }
        } else {
            recommendations.add("Maintain consistent attendance across all enrolled subjects.");
        }
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
