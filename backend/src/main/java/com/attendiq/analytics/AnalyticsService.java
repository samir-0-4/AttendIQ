package com.attendiq.analytics;

import com.attendiq.attendance.*;
import com.attendiq.common.ForbiddenException;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.parent.ParentStudentLinkRepository;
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
    private final AttendanceRecordRepository attendanceRepository;
    private final InstitutionSettingsRepository settingsRepository;
    private final ParentStudentLinkRepository parentLinkRepository;
    private final AttendancePredictionRepository predictionRepository;
    private final AttendanceService attendanceService;
    private final AiClientService aiClientService;
    private final ObjectMapper objectMapper;

    public AnalyticsService(StudentRepository studentRepository,
                            TeacherRepository teacherRepository,
                            StudentEnrollmentRepository enrollmentRepository,
                            TeacherAssignmentRepository teacherAssignmentRepository,
                            LectureSessionRepository sessionRepository,
                            AttendanceRecordRepository attendanceRepository,
                            InstitutionSettingsRepository settingsRepository,
                            ParentStudentLinkRepository parentLinkRepository,
                            AttendancePredictionRepository predictionRepository,
                            AttendanceService attendanceService,
                            AiClientService aiClientService,
                            ObjectMapper objectMapper) {
        this.studentRepository = studentRepository;
        this.teacherRepository = teacherRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.teacherAssignmentRepository = teacherAssignmentRepository;
        this.sessionRepository = sessionRepository;
        this.attendanceRepository = attendanceRepository;
        this.settingsRepository = settingsRepository;
        this.parentLinkRepository = parentLinkRepository;
        this.predictionRepository = predictionRepository;
        this.attendanceService = attendanceService;
        this.aiClientService = aiClientService;
        this.objectMapper = objectMapper;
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
        Long instId = SecurityUtils.currentInstitutionId();
        LocalDate start = from != null ? from : LocalDate.now().minusDays(29);
        LocalDate end = to != null ? to : LocalDate.now();

        long totalStudents = studentRepository.countByInstitutionId(instId);
        long totalTeachers = teacherRepository.countByInstitutionId(instId);
        long activeSessions = sessionRepository.countByInstitutionIdAndStatus(instId, LectureSession.SessionStatus.OPEN);

        List<AttendanceRecord> records = attendanceRepository
                .findByInstitutionIdAndLectureSessionSessionDateBetween(instId, start, end)
                .stream()
                .filter(r -> r.getLectureSession().getStatus() != LectureSession.SessionStatus.CANCELLED)
                .filter(r -> r.getStatus() != AttendanceStatus.NOT_MARKED)
                .toList();

        LocalDate today = LocalDate.now();
        long todayMarked = records.stream().filter(r -> r.getLectureSession().getSessionDate().equals(today)).count();
        long todayPresent = records.stream().filter(r -> r.getLectureSession().getSessionDate().equals(today)
                && (r.getStatus() == AttendanceStatus.PRESENT || r.getStatus() == AttendanceStatus.LATE)).count();

        long attendedAll = records.stream().filter(r -> r.getStatus() != AttendanceStatus.ABSENT).count();
        double overallPct = records.isEmpty() ? 0.0 : round2((attendedAll * 100.0) / records.size());

        Map<LocalDate, List<AttendanceRecord>> byDate = new TreeMap<>();
        for (AttendanceRecord r : records) {
            byDate.computeIfAbsent(r.getLectureSession().getSessionDate(), k -> new ArrayList<>()).add(r);
        }
        List<DailyTrendPoint> trend = new ArrayList<>();
        for (var e : byDate.entrySet()) {
            int p = 0, a = 0, l = 0, ex = 0;
            for (AttendanceRecord r : e.getValue()) {
                switch (r.getStatus()) {
                    case PRESENT -> p++;
                    case ABSENT -> a++;
                    case LATE -> l++;
                    case EXCUSED -> ex++;
                    case NOT_MARKED -> {}
                }
            }
            int tot = p + a + l + ex;
            double pct = tot == 0 ? 0.0 : round2(((p + l + ex) * 100.0) / tot);
            trend.add(new DailyTrendPoint(e.getKey(), p, a, l, ex, pct));
        }

        Map<String, List<AttendanceRecord>> byDept = new HashMap<>();
        Map<String, Long> byMethod = new HashMap<>();
        for (AttendanceRecord r : records) {
            String dept = r.getLectureSession().getClassSection().getDepartment().getName();
            byDept.computeIfAbsent(dept, k -> new ArrayList<>()).add(r);
            byMethod.merge(r.getMethod().name(), 1L, Long::sum);
        }

        List<DepartmentMetric> deptMetrics = byDept.entrySet().stream().map(e -> {
            long ok = e.getValue().stream().filter(r -> r.getStatus() != AttendanceStatus.ABSENT).count();
            double pct = round2((ok * 100.0) / e.getValue().size());
            return new DepartmentMetric(e.getKey(), e.getValue().size(), pct);
        }).toList();

        List<MethodBreakdown> methods = byMethod.entrySet().stream()
                .map(e -> new MethodBreakdown(e.getKey(), e.getValue())).toList();

        return new DashboardAnalyticsDto(totalStudents, totalTeachers, activeSessions,
                todayMarked, todayPresent, overallPct, trend, deptMetrics, methods);
    }

    @Transactional
    public PredictionResultDto predictForStudent(Long studentId) {
        var principal = SecurityUtils.currentUser();
        Student student = studentRepository.findByIdAndInstitutionId(studentId, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));

        if (principal.getRole() == Role.STUDENT && !student.getUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("Students may only view their own attendance predictions.");
        }
        if (principal.getRole() == Role.PARENT) {
            boolean linked = parentLinkRepository.findByStudentId(student.getId()).stream()
                    .anyMatch(l -> l.isAuthorized() && l.isConsentGrantedByStudent()
                            && l.getParent().getUser().getId().equals(principal.getId()));
            if (!linked) {
                throw new ForbiddenException("Parent is not authorized for this student.");
            }
        }

        InstitutionSettings settings = settingsRepository.findByInstitutionId(student.getInstitution().getId())
                .orElseGet(InstitutionSettings::new);
        double threshold = settings.getRequiredAttendancePercentage().doubleValue();

        var summary = attendanceService.computeSummaryForStudent(student);
        List<AttendanceRecord> history = attendanceRepository
                .findByStudentIdOrderByLectureSessionSessionDateDescLectureSessionStartTimeDesc(student.getId())
                .stream()
                .filter(r -> r.getLectureSession().getStatus() != LectureSession.SessionStatus.CANCELLED)
                .filter(r -> r.getStatus() != AttendanceStatus.NOT_MARKED)
                .toList();

        LocalDate fourteenDaysAgo = LocalDate.now().minusDays(14);
        long recentAbsences = history.stream()
                .filter(r -> !r.getLectureSession().getSessionDate().isBefore(fourteenDaysAgo))
                .filter(r -> r.getStatus() == AttendanceStatus.ABSENT)
                .count();

        int consecutiveAbsences = 0;
        for (AttendanceRecord r : history) {
            if (r.getStatus() == AttendanceStatus.ABSENT) consecutiveAbsences++;
            else break;
        }

        List<Long> sectionIds = enrollmentRepository.findByStudentIdAndStatus(student.getId(), "ACTIVE")
                .stream().map(e -> e.getClassSection().getId()).toList();
        int remainingLectures = sectionIds.isEmpty() ? 0 : sessionRepository
                .findByClassSectionIdInAndSessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                        sectionIds, LocalDate.now().plusDays(1), LocalDate.now().plusDays(60))
                .stream()
                .filter(s -> s.getStatus() == LectureSession.SessionStatus.SCHEDULED)
                .toList().size();

        Map<String, Object> features = Map.of(
                "current_percentage", summary.overallPercentage(),
                "total_conducted", summary.totalLectures(),
                "total_attended", summary.presentCount() + summary.lateCount() + summary.excusedCount(),
                "recent_absences_14d", recentAbsences,
                "consecutive_absences", consecutiveAbsences,
                "remaining_lectures", remainingLectures,
                "required_percentage", threshold
        );

        JsonNode aiPred = aiClientService.predictAttendance(features);
        double projectedPct;
        int riskScore;
        AttendancePrediction.RiskLevel riskLevel;
        String methodology;
        List<String> factors = new ArrayList<>();
        List<String> recommendations = new ArrayList<>();

        if (aiPred != null && aiPred.has("risk_score")) {
            projectedPct = aiPred.path("projected_percentage").asDouble(summary.overallPercentage());
            riskScore = aiPred.path("risk_score").asInt(0);
            riskLevel = AttendancePrediction.RiskLevel.valueOf(aiPred.path("risk_level").asText("LOW"));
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
            buildExplainableFactors(summary.overallPercentage(), threshold, recentAbsences, consecutiveAbsences, remainingLectures, factors, recommendations);
        }

        final long recentAbsCount = recentAbsences;
        final int consecAbsCount = consecutiveAbsences;
        List<SubjectRiskDto> subjectRisks = summary.subjects().stream().map(sub -> {
            double subProj = Math.max(0.0, round2(sub.percentage() - (recentAbsCount > 0 ? 2.0 : 0.0)));
            int subScore = computeDeterministicRiskScore(sub.percentage(), threshold, recentAbsCount, consecAbsCount);
            return new SubjectRiskDto(sub.subjectId(), sub.subjectCode(), sub.subjectName(),
                    sub.percentage(), subProj, classifyRisk(subScore));
        }).toList();

        try {
            AttendancePrediction saved = new AttendancePrediction();
            saved.setInstitution(student.getInstitution());
            saved.setStudent(student);
            saved.setCurrentPercentage(BigDecimal.valueOf(summary.overallPercentage()));
            saved.setProjectedPercentage(BigDecimal.valueOf(projectedPct));
            saved.setRiskLevel(riskLevel);
            saved.setRiskScore(riskScore);
            saved.setMethodology(methodology);
            saved.setFactorsJson(objectMapper.writeValueAsString(factors));
            saved.setRecommendationsJson(objectMapper.writeValueAsString(recommendations));
            predictionRepository.save(saved);
        } catch (Exception ignored) {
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

    @Transactional
    public List<PredictionResultDto> getAuthorizedAtRiskStudents() {
        var principal = SecurityUtils.currentUser();
        List<Student> candidates;
        if (principal.getRole() == Role.TEACHER) {
            Teacher teacher = teacherRepository.findByUserId(principal.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
            Set<Long> sectionIds = teacherAssignmentRepository.findByTeacherId(teacher.getId())
                    .stream().map(a -> a.getClassSection().getId()).collect(java.util.stream.Collectors.toSet());
            Set<Student> unique = new LinkedHashSet<>();
            for (Long secId : sectionIds) {
                enrollmentRepository.findByClassSectionIdAndStatus(secId, "ACTIVE")
                        .forEach(e -> unique.add(e.getStudent()));
            }
            candidates = new ArrayList<>(unique);
        } else {
            candidates = studentRepository.findByInstitutionId(principal.getInstitutionId());
        }

        return candidates.stream()
                .map(s -> predictForStudent(s.getId()))
                .sorted(Comparator.comparingInt(PredictionResultDto::riskScore).reversed())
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
                                                int consecutiveAbsences, int remainingLectures,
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
        if (remainingLectures > 0 && currentPct < threshold) {
            double target = threshold / 100.0;
            int needed = target >= 1.0 ? remainingLectures : Math.max(0, (int) Math.ceil((target * 10 - (currentPct / 10.0)) / (1.0 - target)));
            recommendations.add("Prioritize attending upcoming scheduled lectures (" + remainingLectures + " upcoming); use the Attendance Calculator for an exact recovery plan.");
            if (needed > remainingLectures) {
                recommendations.add("Consult your academic advisor to review recovery options or approved excuse eligibility.");
            }
        } else {
            recommendations.add("Maintain consistent attendance across all enrolled subjects.");
        }
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
