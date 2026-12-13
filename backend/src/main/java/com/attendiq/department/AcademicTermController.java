package com.attendiq.department;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.course.ClassSectionRepository;
import com.attendiq.course.Course;
import com.attendiq.course.CourseRepository;
import com.attendiq.course.SubjectRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly = true)
public class AcademicTermController {

    private final InstitutionRepository institutions;
    private final AcademicYearRepository years;
    private final SemesterRepository semesters;
    private final CourseRepository programs;
    private final SubjectRepository subjects;
    private final ClassSectionRepository sections;
    private final AuditService audit;

    public AcademicTermController(InstitutionRepository institutions, AcademicYearRepository years,
                                  SemesterRepository semesters, CourseRepository programs,
                                  SubjectRepository subjects, ClassSectionRepository sections, AuditService audit) {
        this.institutions = institutions;
        this.years = years;
        this.semesters = semesters;
        this.programs = programs;
        this.subjects = subjects;
        this.sections = sections;
        this.audit = audit;
    }

    public record AcademicYearDto(Long id, String name, LocalDate startDate, LocalDate endDate, boolean current, boolean archived) {}
    public record AcademicYearRequest(@NotBlank @Size(max = 64) String name, @NotNull LocalDate startDate,
                                      @NotNull LocalDate endDate, boolean current) {}

    public record SemesterDto(Long id, Long academicYearId, String academicYearName, String name, LocalDate startDate,
                              LocalDate endDate, boolean current, Long courseId, String courseName, boolean archived) {}
    public record SemesterRequest(@NotNull Long academicYearId, @NotBlank @Size(max = 64) String name,
                                  @NotNull LocalDate startDate, @NotNull LocalDate endDate, boolean current, Long courseId) {}

    @GetMapping("/academic-years")
    public ApiResponse<List<AcademicYearDto>> listYears() {
        return ApiResponse.ok(years.findByInstitutionIdOrderByStartDateDesc(institutionId()).stream()
                .map(AcademicTermController::yearDto).toList());
    }

    @PostMapping("/academic-years")
    @Transactional
    public ApiResponse<AcademicYearDto> createYear(@Valid @RequestBody AcademicYearRequest request) {
        AcademicYear year = new AcademicYear();
        year.setInstitution(lockInstitution());
        return saveYear(year, request);
    }

    @PutMapping("/academic-years/{id}")
    @Transactional
    public ApiResponse<AcademicYearDto> updateYear(@PathVariable Long id, @Valid @RequestBody AcademicYearRequest request) {
        lockInstitution();
        return saveYear(year(id), request);
    }

    @DeleteMapping("/academic-years/{id}")
    @Transactional
    public ApiResponse<AcademicYearDto> archiveYear(@PathVariable Long id) {
        lockInstitution();
        AcademicYear year = year(id);
        requireUnused(semesters.findByInstitutionIdOrderByStartDateDesc(institutionId()).stream()
                .anyMatch(s -> !s.isArchived() && same(s.getAcademicYear().getId(), id)), "Close the year's semesters first.");
        year.setCurrent(false);
        year.setArchived(true);
        recordChange("ACADEMIC_YEAR", id, "ARCHIVED");
        return ApiResponse.ok("Academic year archived", yearDto(year));
    }

    @GetMapping("/semesters")
    public ApiResponse<List<SemesterDto>> listSemesters() {
        return ApiResponse.ok(semesters.findByInstitutionIdOrderByStartDateDesc(institutionId()).stream()
                .map(AcademicTermController::semesterDto).toList());
    }

    @PostMapping("/semesters")
    @Transactional
    public ApiResponse<SemesterDto> createSemester(@Valid @RequestBody SemesterRequest request) {
        Semester semester = new Semester();
        semester.setInstitution(lockInstitution());
        return saveSemester(semester, request);
    }

    @PutMapping("/semesters/{id}")
    @Transactional
    public ApiResponse<SemesterDto> updateSemester(@PathVariable Long id, @Valid @RequestBody SemesterRequest request) {
        lockInstitution();
        return saveSemester(semester(id), request);
    }

    @DeleteMapping("/semesters/{id}")
    @Transactional
    public ApiResponse<SemesterDto> closeSemester(@PathVariable Long id) {
        lockInstitution();
        Semester semester = semester(id);
        requireUnused(sections.findByInstitutionIdOrderByNameAsc(institutionId()).stream()
                .anyMatch(s -> !s.isArchived() && same(idOf(s.getSemester()), id)), "Transfer enrolled students and archive the semester's class sections first.");
        semester.setCurrent(false);
        semester.setArchived(true);
        recordChange("SEMESTER", id, "CLOSED");
        return ApiResponse.ok("Semester closed", semesterDto(semester));
    }

    private ApiResponse<AcademicYearDto> saveYear(AcademicYear year, AcademicYearRequest request) {
        requireActive(year.isArchived(), "Academic year");
        validateDates(request.startDate(), request.endDate());
        List<AcademicYear> existing = years.findByInstitutionIdOrderByStartDateDesc(institutionId());
        requireUnused(existing.stream().anyMatch(y -> !y.isArchived() && !same(y.getId(), year.getId())
                        && !request.startDate().isAfter(y.getEndDate()) && !request.endDate().isBefore(y.getStartDate())),
                "Academic year dates overlap another active or upcoming year.");
        requireUnused(semesters.findByInstitutionIdOrderByStartDateDesc(institutionId()).stream()
                        .anyMatch(s -> same(s.getAcademicYear().getId(), year.getId())
                                && (s.getStartDate().isBefore(request.startDate()) || s.getEndDate().isAfter(request.endDate()))),
                "The year must contain the dates of its semesters.");
        if (request.current()) {
            existing.stream().filter(y -> !same(y.getId(), year.getId()) && y.isCurrent()).forEach(y -> y.setCurrent(false));
        }
        year.setName(request.name().trim());
        year.setStartDate(request.startDate());
        year.setEndDate(request.endDate());
        year.setCurrent(request.current());
        boolean create = year.getId() == null;
        AcademicYear saved = years.save(year);
        recordChange("ACADEMIC_YEAR", saved.getId(), create ? "CREATED" : "UPDATED");
        return ApiResponse.ok("Academic year saved", yearDto(saved));
    }

    private ApiResponse<SemesterDto> saveSemester(Semester semester, SemesterRequest request) {
        requireActive(semester.isArchived(), "Semester");
        AcademicYear year = year(request.academicYearId());
        Course program = request.courseId() == null ? null : program(request.courseId());
        requireActive(year.isArchived(), "Academic year");
        requireActive(program != null && program.isArchived(), "Program");
        validateDates(request.startDate(), request.endDate());
        if (request.startDate().isBefore(year.getStartDate()) || request.endDate().isAfter(year.getEndDate())) {
            throw new BusinessException("Semester dates must lie within its academic year.");
        }
        if (request.current() && !year.isCurrent()) {
            throw new BusinessException("Activate the semester's academic year first.");
        }
        List<Semester> existing = semesters.findByInstitutionIdOrderByStartDateDesc(institutionId());
        requireUnused(existing.stream().anyMatch(s -> !same(s.getId(), semester.getId())
                        && same(s.getAcademicYear().getId(), year.getId()) && same(idOf(s.getCourse()), request.courseId())
                        && request.name().trim().equalsIgnoreCase(s.getName())),
                "That academic year and program already have a semester with this name.");
        if (semester.getId() != null && (!same(semester.getAcademicYear().getId(), year.getId())
                || !same(idOf(semester.getCourse()), request.courseId()))) {
            requireUnused(sections.findByInstitutionIdOrderByNameAsc(institutionId()).stream()
                    .anyMatch(s -> same(idOf(s.getSemester()), semester.getId()))
                    || subjects.findByInstitutionIdOrderByCodeAsc(institutionId()).stream()
                    .anyMatch(s -> same(idOf(s.getSemester()), semester.getId())),
                    "A linked semester cannot move to a different academic year or program.");
        }
        if (request.current()) {
            existing.stream()
                    .filter(s -> !same(s.getId(), semester.getId()) && s.isCurrent()
                            && same(s.getAcademicYear().getId(), year.getId()) && same(idOf(s.getCourse()), request.courseId()))
                    .forEach(s -> s.setCurrent(false));
        }
        semester.setAcademicYear(year);
        semester.setCourse(program);
        semester.setName(request.name().trim());
        semester.setStartDate(request.startDate());
        semester.setEndDate(request.endDate());
        semester.setCurrent(request.current());
        boolean create = semester.getId() == null;
        Semester saved = semesters.save(semester);
        recordChange("SEMESTER", saved.getId(), create ? "CREATED" : "UPDATED");
        return ApiResponse.ok("Semester saved", semesterDto(saved));
    }

    private AcademicYear year(Long id) {
        return years.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Academic year"));
    }

    private Semester semester(Long id) {
        return semesters.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Semester"));
    }

    private Course program(Long id) {
        return programs.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Program"));
    }

    private static Long institutionId() {
        return SecurityUtils.currentInstitutionId();
    }

    private Institution lockInstitution() {
        return institutions.lockById(institutionId()).orElseThrow(() -> missing("Institution"));
    }

    private void recordChange(String entity, Long id, String action) {
        audit.log(entity + "_" + action, entity, String.valueOf(id), "SUCCESS", null);
    }

    private static ResourceNotFoundException missing(String entity) {
        return new ResourceNotFoundException(entity + " not found");
    }

    private static void requireUnused(boolean inUse, String message) {
        if (inUse) {
            throw new ConflictException(message);
        }
    }

    private static void requireActive(boolean archived, String entity) {
        if (archived) {
            throw new BusinessException(entity + " is archived.");
        }
    }

    private static boolean same(Long left, Long right) {
        return Objects.equals(left, right);
    }

    private static Long idOf(Course course) {
        return course == null ? null : course.getId();
    }

    private static Long idOf(Semester semester) {
        return semester == null ? null : semester.getId();
    }

    private static void validateDates(LocalDate starts, LocalDate ends) {
        if (!starts.isBefore(ends)) {
            throw new BusinessException("The start date must be before the end date.");
        }
    }

    private static AcademicYearDto yearDto(AcademicYear y) {
        return new AcademicYearDto(y.getId(), y.getName(), y.getStartDate(), y.getEndDate(), y.isCurrent(), y.isArchived());
    }

    private static SemesterDto semesterDto(Semester s) {
        return new SemesterDto(s.getId(), s.getAcademicYear().getId(), s.getAcademicYear().getName(), s.getName(), s.getStartDate(),
                s.getEndDate(), s.isCurrent() && s.getAcademicYear().isCurrent(), idOf(s.getCourse()),
                s.getCourse() == null ? null : s.getCourse().getName(), s.isArchived());
    }
}
