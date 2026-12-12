package com.attendiq.department;

import com.attendiq.audit.AuditService;
import com.attendiq.common.ApiResponse;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.course.*;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class AcademicStructureController {

    private final InstitutionRepository institutionRepository;
    private final DepartmentRepository departmentRepository;
    private final AcademicYearRepository academicYearRepository;
    private final SemesterRepository semesterRepository;
    private final CourseRepository courseRepository;
    private final SubjectRepository subjectRepository;
    private final ClassSectionRepository classSectionRepository;
    private final ClassroomRepository classroomRepository;
    private final AuditService auditService;

    public AcademicStructureController(InstitutionRepository institutionRepository,
                                       DepartmentRepository departmentRepository,
                                       AcademicYearRepository academicYearRepository,
                                       SemesterRepository semesterRepository,
                                       CourseRepository courseRepository,
                                       SubjectRepository subjectRepository,
                                       ClassSectionRepository classSectionRepository,
                                       ClassroomRepository classroomRepository,
                                       AuditService auditService) {
        this.institutionRepository = institutionRepository;
        this.departmentRepository = departmentRepository;
        this.academicYearRepository = academicYearRepository;
        this.semesterRepository = semesterRepository;
        this.courseRepository = courseRepository;
        this.subjectRepository = subjectRepository;
        this.classSectionRepository = classSectionRepository;
        this.classroomRepository = classroomRepository;
        this.auditService = auditService;
    }

    public record DepartmentDto(Long id, String code, String name) {}
    public record CreateDepartmentRequest(@NotBlank String code, @NotBlank String name) {}

    public record AcademicYearDto(Long id, String name, LocalDate startDate, LocalDate endDate, boolean current) {}
    public record CreateAcademicYearRequest(@NotBlank String name, @NotNull LocalDate startDate, @NotNull LocalDate endDate, boolean current) {}

    public record SemesterDto(Long id, Long academicYearId, String academicYearName, String name, LocalDate startDate, LocalDate endDate, boolean current) {}
    public record CreateSemesterRequest(@NotNull Long academicYearId, @NotBlank String name, @NotNull LocalDate startDate, @NotNull LocalDate endDate, boolean current) {}

    public record CourseDto(Long id, Long departmentId, String departmentName, String code, String name, BigDecimal credits) {}
    public record CreateCourseRequest(@NotNull Long departmentId, @NotBlank String code, @NotBlank String name, BigDecimal credits) {}

    public record SubjectDto(Long id, Long departmentId, String departmentName, Long courseId, String code, String name, BigDecimal credits) {}
    public record CreateSubjectRequest(@NotNull Long departmentId, Long courseId, @NotBlank String code, @NotBlank String name, BigDecimal credits) {}

    public record ClassSectionDto(Long id, Long departmentId, String departmentName, Long semesterId, String name, int yearOfStudy) {}
    public record CreateClassSectionRequest(@NotNull Long departmentId, Long semesterId, @NotBlank String name, @Min(1) int yearOfStudy) {}

    public record ClassroomDto(Long id, String roomCode, String building, int capacity) {}
    public record CreateClassroomRequest(@NotBlank String roomCode, String building, @Min(1) int capacity) {}

    @GetMapping("/departments")
    public ApiResponse<List<DepartmentDto>> listDepartments() {
        Long instId = SecurityUtils.currentInstitutionId();
        return ApiResponse.ok(departmentRepository.findByInstitutionIdOrderByNameAsc(instId).stream()
                .map(d -> new DepartmentDto(d.getId(), d.getCode(), d.getName())).toList());
    }

    @PostMapping("/departments")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<DepartmentDto> createDepartment(@Valid @RequestBody CreateDepartmentRequest req) {
        Institution inst = currentInst();
        Department d = new Department();
        d.setInstitution(inst);
        d.setCode(req.code().trim().toUpperCase());
        d.setName(req.name().trim());
        d = departmentRepository.save(d);
        auditService.log("DEPARTMENT_CREATED", "DEPARTMENT", String.valueOf(d.getId()), "SUCCESS", d.getName());
        return ApiResponse.ok("Department created", new DepartmentDto(d.getId(), d.getCode(), d.getName()));
    }

    @GetMapping("/academic-years")
    public ApiResponse<List<AcademicYearDto>> listAcademicYears() {
        return ApiResponse.ok(academicYearRepository.findByInstitutionIdOrderByStartDateDesc(SecurityUtils.currentInstitutionId())
                .stream().map(y -> new AcademicYearDto(y.getId(), y.getName(), y.getStartDate(), y.getEndDate(), y.isCurrent())).toList());
    }

    @PostMapping("/academic-years")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<AcademicYearDto> createAcademicYear(@Valid @RequestBody CreateAcademicYearRequest req) {
        Institution inst = currentInst();
        AcademicYear y = new AcademicYear();
        y.setInstitution(inst);
        y.setName(req.name().trim());
        y.setStartDate(req.startDate());
        y.setEndDate(req.endDate());
        y.setCurrent(req.current());
        y = academicYearRepository.save(y);
        return ApiResponse.ok("Academic year created", new AcademicYearDto(y.getId(), y.getName(), y.getStartDate(), y.getEndDate(), y.isCurrent()));
    }

    @GetMapping("/semesters")
    public ApiResponse<List<SemesterDto>> listSemesters() {
        return ApiResponse.ok(semesterRepository.findByInstitutionIdOrderByStartDateDesc(SecurityUtils.currentInstitutionId())
                .stream().map(s -> new SemesterDto(s.getId(), s.getAcademicYear().getId(), s.getAcademicYear().getName(),
                        s.getName(), s.getStartDate(), s.getEndDate(), s.isCurrent())).toList());
    }

    @PostMapping("/semesters")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<SemesterDto> createSemester(@Valid @RequestBody CreateSemesterRequest req) {
        Institution inst = currentInst();
        AcademicYear ay = academicYearRepository.findByIdAndInstitutionId(req.academicYearId(), inst.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Academic year not found"));
        Semester s = new Semester();
        s.setInstitution(inst);
        s.setAcademicYear(ay);
        s.setName(req.name().trim());
        s.setStartDate(req.startDate());
        s.setEndDate(req.endDate());
        s.setCurrent(req.current());
        s = semesterRepository.save(s);
        return ApiResponse.ok("Semester created", new SemesterDto(s.getId(), ay.getId(), ay.getName(),
                s.getName(), s.getStartDate(), s.getEndDate(), s.isCurrent()));
    }

    @GetMapping("/courses")
    public ApiResponse<List<CourseDto>> listCourses() {
        return ApiResponse.ok(courseRepository.findByInstitutionIdOrderByCodeAsc(SecurityUtils.currentInstitutionId())
                .stream().map(c -> new CourseDto(c.getId(), c.getDepartment().getId(), c.getDepartment().getName(),
                        c.getCode(), c.getName(), c.getCredits())).toList());
    }

    @PostMapping("/courses")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<CourseDto> createCourse(@Valid @RequestBody CreateCourseRequest req) {
        Institution inst = currentInst();
        Department dept = departmentRepository.findByIdAndInstitutionId(req.departmentId(), inst.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
        Course c = new Course();
        c.setInstitution(inst);
        c.setDepartment(dept);
        c.setCode(req.code().trim().toUpperCase());
        c.setName(req.name().trim());
        if (req.credits() != null) c.setCredits(req.credits());
        c = courseRepository.save(c);
        return ApiResponse.ok("Course created", new CourseDto(c.getId(), dept.getId(), dept.getName(),
                c.getCode(), c.getName(), c.getCredits()));
    }

    @GetMapping("/subjects")
    public ApiResponse<List<SubjectDto>> listSubjects() {
        return ApiResponse.ok(subjectRepository.findByInstitutionIdOrderByCodeAsc(SecurityUtils.currentInstitutionId())
                .stream().map(s -> new SubjectDto(s.getId(), s.getDepartment().getId(), s.getDepartment().getName(),
                        s.getCourse() != null ? s.getCourse().getId() : null, s.getCode(), s.getName(), s.getCredits())).toList());
    }

    @PostMapping("/subjects")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<SubjectDto> createSubject(@Valid @RequestBody CreateSubjectRequest req) {
        Institution inst = currentInst();
        Department dept = departmentRepository.findByIdAndInstitutionId(req.departmentId(), inst.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
        Course course = req.courseId() != null
                ? courseRepository.findByIdAndInstitutionId(req.courseId(), inst.getId()).orElse(null)
                : null;
        Subject s = new Subject();
        s.setInstitution(inst);
        s.setDepartment(dept);
        s.setCourse(course);
        s.setCode(req.code().trim().toUpperCase());
        s.setName(req.name().trim());
        if (req.credits() != null) s.setCredits(req.credits());
        s = subjectRepository.save(s);
        return ApiResponse.ok("Subject created", new SubjectDto(s.getId(), dept.getId(), dept.getName(),
                course != null ? course.getId() : null, s.getCode(), s.getName(), s.getCredits()));
    }

    @GetMapping("/class-sections")
    public ApiResponse<List<ClassSectionDto>> listClassSections() {
        return ApiResponse.ok(classSectionRepository.findByInstitutionIdOrderByNameAsc(SecurityUtils.currentInstitutionId())
                .stream().map(cs -> new ClassSectionDto(cs.getId(), cs.getDepartment().getId(), cs.getDepartment().getName(),
                        cs.getSemester() != null ? cs.getSemester().getId() : null, cs.getName(), cs.getYearOfStudy())).toList());
    }

    @PostMapping("/class-sections")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<ClassSectionDto> createClassSection(@Valid @RequestBody CreateClassSectionRequest req) {
        Institution inst = currentInst();
        Department dept = departmentRepository.findByIdAndInstitutionId(req.departmentId(), inst.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
        Semester sem = req.semesterId() != null
                ? semesterRepository.findByIdAndInstitutionId(req.semesterId(), inst.getId()).orElse(null)
                : null;
        ClassSection cs = new ClassSection();
        cs.setInstitution(inst);
        cs.setDepartment(dept);
        cs.setSemester(sem);
        cs.setName(req.name().trim());
        cs.setYearOfStudy(req.yearOfStudy());
        cs = classSectionRepository.save(cs);
        return ApiResponse.ok("Class section created", new ClassSectionDto(cs.getId(), dept.getId(), dept.getName(),
                sem != null ? sem.getId() : null, cs.getName(), cs.getYearOfStudy()));
    }

    @GetMapping("/classrooms")
    public ApiResponse<List<ClassroomDto>> listClassrooms() {
        return ApiResponse.ok(classroomRepository.findByInstitutionIdOrderByRoomCodeAsc(SecurityUtils.currentInstitutionId())
                .stream().map(c -> new ClassroomDto(c.getId(), c.getRoomCode(), c.getBuilding(), c.getCapacity())).toList());
    }

    @PostMapping("/classrooms")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<ClassroomDto> createClassroom(@Valid @RequestBody CreateClassroomRequest req) {
        Institution inst = currentInst();
        Classroom c = new Classroom();
        c.setInstitution(inst);
        c.setRoomCode(req.roomCode().trim().toUpperCase());
        c.setBuilding(req.building());
        c.setCapacity(req.capacity());
        c = classroomRepository.save(c);
        return ApiResponse.ok("Classroom created", new ClassroomDto(c.getId(), c.getRoomCode(), c.getBuilding(), c.getCapacity()));
    }

    private Institution currentInst() {
        return institutionRepository.findById(SecurityUtils.currentInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
    }
}
