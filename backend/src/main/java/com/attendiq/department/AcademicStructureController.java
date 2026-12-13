package com.attendiq.department;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.course.*;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherAssignment;
import com.attendiq.teacher.TeacherAssignmentRepository;
import com.attendiq.teacher.TeacherRepository;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionRepository;
import com.attendiq.timetable.Timetable;
import com.attendiq.timetable.TimetableRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly = true)
public class AcademicStructureController {

    private static final List<LectureSession.SessionStatus> PENDING_SESSIONS =
            List.of(LectureSession.SessionStatus.SCHEDULED, LectureSession.SessionStatus.OPEN);

    private final InstitutionRepository institutions;
    private final DepartmentRepository departments;
    private final SemesterRepository semesters;
    private final CourseRepository programs;
    private final SubjectRepository subjects;
    private final ClassSectionRepository sections;
    private final ClassroomRepository rooms;
    private final TeacherRepository teachers;
    private final TeacherAssignmentRepository assignments;
    private final StudentEnrollmentRepository enrollments;
    private final TimetableRepository timetables;
    private final LectureSessionRepository sessions;
    private final AuditService audit;

    public AcademicStructureController(InstitutionRepository institutions, DepartmentRepository departments,
                                       SemesterRepository semesters,
                                       CourseRepository programs, SubjectRepository subjects,
                                       ClassSectionRepository sections, ClassroomRepository rooms,
                                       TeacherRepository teachers, TeacherAssignmentRepository assignments,
                                       StudentEnrollmentRepository enrollments, TimetableRepository timetables,
                                       LectureSessionRepository sessions, AuditService audit) {
        this.institutions = institutions;
        this.departments = departments;
        this.semesters = semesters;
        this.programs = programs;
        this.subjects = subjects;
        this.sections = sections;
        this.rooms = rooms;
        this.teachers = teachers;
        this.assignments = assignments;
        this.enrollments = enrollments;
        this.timetables = timetables;
        this.sessions = sessions;
        this.audit = audit;
    }

    public record DepartmentDto(Long id, String code, String name, Long headTeacherId, String headTeacherName, boolean archived) {}
    public record DepartmentRequest(@NotBlank @Size(max = 32) String code, @NotBlank @Size(max = 150) String name,
                                    Long headTeacherId) {}

    public record CourseDto(Long id, Long departmentId, String departmentName, String code, String name, BigDecimal credits,
                            Integer durationMonths, Integer semesterCount, boolean archived) {}
    public record CourseRequest(@NotNull Long departmentId, @NotBlank @Size(max = 32) String code, @NotBlank @Size(max = 150) String name,
                                @DecimalMin("0") @Digits(integer = 3, fraction = 1) BigDecimal credits,
                                @Min(1) @Max(240) Integer durationMonths, @Min(1) @Max(40) Integer semesterCount) {}

    public record SubjectDto(Long id, Long departmentId, String departmentName, Long courseId, String code, String name,
                             BigDecimal credits, Long semesterId, String semesterName, String courseName, boolean archived) {}
    public record SubjectRequest(@NotNull Long departmentId, Long courseId, @NotBlank @Size(max = 32) String code,
                                 @NotBlank @Size(max = 150) String name, @DecimalMin("0") @Digits(integer = 3, fraction = 1) BigDecimal credits,
                                 Long semesterId) {}

    public record ClassSectionDto(Long id, Long departmentId, String departmentName, Long semesterId, String name, int yearOfStudy,
                                  Long courseId, String courseName, String semesterName, Long academicYearId, String academicYearName,
                                  Long classTeacherId, String classTeacherName, boolean archived) {}
    public record ClassSectionRequest(@NotNull Long departmentId, Long semesterId, @NotBlank @Size(max = 64) String name,
                                      @Min(1) @Max(30) int yearOfStudy, Long courseId, Long classTeacherId) {}

    public record ClassroomDto(Long id, String roomCode, String building, int capacity, String floor, boolean archived) {}
    public record ClassroomRequest(@NotBlank @Size(max = 32) String roomCode, @Size(max = 100) String building,
                                   @Min(1) @Max(100000) int capacity, @Size(max = 40) String floor) {}

    @GetMapping("/departments")
    public ApiResponse<List<DepartmentDto>> listDepartments() {
        return ApiResponse.ok(departments.findByInstitutionIdOrderByNameAsc(institutionId()).stream()
                .map(AcademicStructureController::departmentDto).toList());
    }

    @PostMapping("/departments")
    @Transactional
    public ApiResponse<DepartmentDto> createDepartment(@Valid @RequestBody DepartmentRequest request) {
        Department department = new Department();
        department.setInstitution(lockInstitution());
        return saveDepartment(department, request);
    }

    @PutMapping("/departments/{id}")
    @Transactional
    public ApiResponse<DepartmentDto> updateDepartment(@PathVariable Long id, @Valid @RequestBody DepartmentRequest request) {
        lockInstitution();
        return saveDepartment(department(id), request);
    }

    @DeleteMapping("/departments/{id}")
    @Transactional
    public ApiResponse<DepartmentDto> archiveDepartment(@PathVariable Long id) {
        lockInstitution();
        Department department = department(id);
        boolean inUse = programs.findByInstitutionIdOrderByCodeAsc(institutionId()).stream()
                .anyMatch(c -> !c.isArchived() && same(c.getDepartment().getId(), id))
                || subjects.findByInstitutionIdOrderByCodeAsc(institutionId()).stream()
                .anyMatch(s -> !s.isArchived() && same(s.getDepartment().getId(), id))
                || sections.findByInstitutionIdOrderByNameAsc(institutionId()).stream()
                .anyMatch(s -> !s.isArchived() && same(s.getDepartment().getId(), id));
        requireUnused(inUse, "Archive the department's programs, subjects and sections first.");
        department.setArchived(true);
        recordChange("DEPARTMENT", id, "ARCHIVED");
        return ApiResponse.ok("Department archived", departmentDto(department));
    }

    @GetMapping("/courses")
    public ApiResponse<List<CourseDto>> listPrograms() {
        return ApiResponse.ok(programs.findByInstitutionIdOrderByCodeAsc(institutionId()).stream()
                .map(AcademicStructureController::programDto).toList());
    }

    @PostMapping("/courses")
    @Transactional
    public ApiResponse<CourseDto> createProgram(@Valid @RequestBody CourseRequest request) {
        Course program = new Course();
        program.setInstitution(lockInstitution());
        return saveProgram(program, request);
    }

    @PutMapping("/courses/{id}")
    @Transactional
    public ApiResponse<CourseDto> updateProgram(@PathVariable Long id, @Valid @RequestBody CourseRequest request) {
        lockInstitution();
        return saveProgram(program(id), request);
    }

    @DeleteMapping("/courses/{id}")
    @Transactional
    public ApiResponse<CourseDto> archiveProgram(@PathVariable Long id) {
        lockInstitution();
        Course program = program(id);
        requireUnused(programInUse(id), "Archive the program's semesters, subjects and sections first.");
        program.setArchived(true);
        recordChange("PROGRAM", id, "ARCHIVED");
        return ApiResponse.ok("Program archived", programDto(program));
    }

    @GetMapping("/subjects")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<SubjectDto>> listSubjects() {
        var principal = SecurityUtils.currentUser();
        List<Subject> list = principal.getRole() == Role.ADMIN
                ? subjects.findByInstitutionIdOrderByCodeAsc(principal.getInstitutionId())
                : currentAssignments().stream().map(TeacherAssignment::getSubject).filter(s -> !s.isArchived()).distinct().toList();
        return ApiResponse.ok(list.stream().map(AcademicStructureController::subjectDto).toList());
    }

    @PostMapping("/subjects")
    @Transactional
    public ApiResponse<SubjectDto> createSubject(@Valid @RequestBody SubjectRequest request) {
        Subject subject = new Subject();
        subject.setInstitution(lockInstitution());
        return saveSubject(subject, request);
    }

    @PutMapping("/subjects/{id}")
    @Transactional
    public ApiResponse<SubjectDto> updateSubject(@PathVariable Long id, @Valid @RequestBody SubjectRequest request) {
        lockInstitution();
        return saveSubject(subject(id), request);
    }

    @DeleteMapping("/subjects/{id}")
    @Transactional
    public ApiResponse<SubjectDto> archiveSubject(@PathVariable Long id) {
        lockInstitution();
        Subject subject = subject(id);
        requireUnused(subjectScheduled(id), "Finish or cancel scheduled lectures and retire timetable slots for this subject first.");
        subject.setArchived(true);
        recordChange("SUBJECT", id, "ARCHIVED");
        return ApiResponse.ok("Subject archived", subjectDto(subject));
    }

    @GetMapping("/class-sections")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<ClassSectionDto>> listSections() {
        var principal = SecurityUtils.currentUser();
        List<ClassSection> list = principal.getRole() == Role.ADMIN
                ? sections.findByInstitutionIdOrderByNameAsc(principal.getInstitutionId())
                : currentAssignments().stream().map(TeacherAssignment::getClassSection).filter(s -> !s.isArchived()).distinct().toList();
        return ApiResponse.ok(list.stream().map(AcademicStructureController::sectionDto).toList());
    }

    @PostMapping("/class-sections")
    @Transactional
    public ApiResponse<ClassSectionDto> createSection(@Valid @RequestBody ClassSectionRequest request) {
        ClassSection section = new ClassSection();
        section.setInstitution(lockInstitution());
        return saveSection(section, request);
    }

    @PutMapping("/class-sections/{id}")
    @Transactional
    public ApiResponse<ClassSectionDto> updateSection(@PathVariable Long id, @Valid @RequestBody ClassSectionRequest request) {
        lockInstitution();
        return saveSection(section(id), request);
    }

    @DeleteMapping("/class-sections/{id}")
    @Transactional
    public ApiResponse<ClassSectionDto> archiveSection(@PathVariable Long id) {
        lockInstitution();
        ClassSection section = section(id);
        requireUnused(sectionInUse(id), "Transfer enrolled students, cancel pending lectures and retire timetable slots for this section first.");
        section.setArchived(true);
        recordChange("CLASS_SECTION", id, "ARCHIVED");
        return ApiResponse.ok("Class section archived", sectionDto(section));
    }

    @GetMapping("/classrooms")
    public ApiResponse<List<ClassroomDto>> listRooms() {
        return ApiResponse.ok(rooms.findByInstitutionIdOrderByRoomCodeAsc(institutionId()).stream()
                .map(AcademicStructureController::roomDto).toList());
    }

    @PostMapping("/classrooms")
    @Transactional
    public ApiResponse<ClassroomDto> createRoom(@Valid @RequestBody ClassroomRequest request) {
        Classroom room = new Classroom();
        room.setInstitution(lockInstitution());
        return saveRoom(room, request);
    }

    @PutMapping("/classrooms/{id}")
    @Transactional
    public ApiResponse<ClassroomDto> updateRoom(@PathVariable Long id, @Valid @RequestBody ClassroomRequest request) {
        lockInstitution();
        return saveRoom(room(id), request);
    }

    @DeleteMapping("/classrooms/{id}")
    @Transactional
    public ApiResponse<ClassroomDto> archiveRoom(@PathVariable Long id) {
        lockInstitution();
        Classroom room = room(id);
        boolean booked = activeTimetable().stream().anyMatch(slot -> slot.getClassroom() != null && same(slot.getClassroom().getId(), id))
                || sessions.existsByInstitutionIdAndClassroomIdAndStatusIn(institutionId(), id, PENDING_SESSIONS);
        requireUnused(booked, "Finish or cancel pending lectures and retire timetable slots in this classroom first.");
        room.setArchived(true);
        recordChange("CLASSROOM", id, "ARCHIVED");
        return ApiResponse.ok("Classroom archived", roomDto(room));
    }

    private ApiResponse<DepartmentDto> saveDepartment(Department department, DepartmentRequest request) {
        requireActive(department.isArchived(), "Department");
        Teacher head = request.headTeacherId() == null ? null : teacher(request.headTeacherId());
        if (head != null && (head.getDepartment() == null || !same(head.getDepartment().getId(), department.getId()))) {
            throw new BusinessException("The department head must belong to this department. Add the department first.");
        }
        department.setCode(code(request.code()));
        department.setName(request.name().trim());
        department.setHeadTeacher(head);
        boolean create = department.getId() == null;
        department = departments.save(department);
        recordChange("DEPARTMENT", department.getId(), create ? "CREATED" : "UPDATED");
        return ApiResponse.ok("Department saved", departmentDto(department));
    }

    private ApiResponse<CourseDto> saveProgram(Course program, CourseRequest request) {
        requireActive(program.isArchived(), "Program");
        Department department = selectedDepartment(request.departmentId());
        if (program.getId() != null && !same(program.getDepartment().getId(), department.getId())) {
            requireUnused(programInUse(program.getId()), "A program with associated academic records cannot move to another department.");
        }
        program.setDepartment(department);
        program.setCode(code(request.code()));
        program.setName(request.name().trim());
        if (request.credits() != null) {
            program.setCredits(request.credits());
        }
        program.setDurationMonths(request.durationMonths());
        program.setSemesterCount(request.semesterCount());
        boolean create = program.getId() == null;
        program = programs.save(program);
        recordChange("PROGRAM", program.getId(), create ? "CREATED" : "UPDATED");
        return ApiResponse.ok("Program saved", programDto(program));
    }

    private ApiResponse<SubjectDto> saveSubject(Subject subject, SubjectRequest request) {
        requireActive(subject.isArchived(), "Subject");
        Department department = selectedDepartment(request.departmentId());
        Semester semester = selectedSemester(request.semesterId());
        Course program = selectedProgram(request.courseId(), department, semester);
        if (subject.getId() != null && (!same(subject.getDepartment().getId(), department.getId())
                || !same(idOf(subject.getCourse()), idOf(program)) || !same(idOf(subject.getSemester()), request.semesterId()))) {
            requireUnused(subjectScheduled(subject.getId()), "Retire this subject's timetable slots before changing its academic placement.");
        }
        subject.setDepartment(department);
        subject.setCourse(program);
        subject.setSemester(semester);
        subject.setCode(code(request.code()));
        subject.setName(request.name().trim());
        if (request.credits() != null) {
            subject.setCredits(request.credits());
        }
        boolean create = subject.getId() == null;
        subject = subjects.save(subject);
        recordChange("SUBJECT", subject.getId(), create ? "CREATED" : "UPDATED");
        return ApiResponse.ok("Subject saved", subjectDto(subject));
    }

    private ApiResponse<ClassSectionDto> saveSection(ClassSection section, ClassSectionRequest request) {
        requireActive(section.isArchived(), "Class section");
        Department department = selectedDepartment(request.departmentId());
        Semester semester = selectedSemester(request.semesterId());
        Course program = selectedProgram(request.courseId(), department, semester);
        Teacher teacher = request.classTeacherId() == null ? null : teacher(request.classTeacherId());
        if (teacher != null && (teacher.getDepartment() == null || !same(teacher.getDepartment().getId(), department.getId()))) {
            throw new BusinessException("The class teacher must belong to the section's department.");
        }
        if (section.getId() != null && (!same(section.getDepartment().getId(), department.getId())
                || !same(idOf(section.getCourse()), idOf(program)) || !same(idOf(section.getSemester()), request.semesterId()))) {
            requireUnused(sectionInUse(section.getId()), "Create a destination section and transfer students to change their academic placement.");
        }
        section.setDepartment(department);
        section.setCourse(program);
        section.setSemester(semester);
        section.setClassTeacher(teacher);
        section.setName(request.name().trim());
        section.setYearOfStudy(request.yearOfStudy());
        boolean create = section.getId() == null;
        section = sections.save(section);
        recordChange("CLASS_SECTION", section.getId(), create ? "CREATED" : "UPDATED");
        return ApiResponse.ok("Class section saved", sectionDto(section));
    }

    private ApiResponse<ClassroomDto> saveRoom(Classroom room, ClassroomRequest request) {
        requireActive(room.isArchived(), "Classroom");
        room.setRoomCode(code(request.roomCode()));
        room.setBuilding(optional(request.building()));
        room.setFloor(optional(request.floor()));
        room.setCapacity(request.capacity());
        boolean create = room.getId() == null;
        room = rooms.save(room);
        recordChange("CLASSROOM", room.getId(), create ? "CREATED" : "UPDATED");
        return ApiResponse.ok("Classroom saved", roomDto(room));
    }

    private boolean programInUse(Long id) {
        return semesters.findByInstitutionIdOrderByStartDateDesc(institutionId()).stream()
                .anyMatch(s -> !s.isArchived() && same(idOf(s.getCourse()), id))
                || subjects.findByInstitutionIdOrderByCodeAsc(institutionId()).stream()
                .anyMatch(s -> !s.isArchived() && same(idOf(s.getCourse()), id))
                || sections.findByInstitutionIdOrderByNameAsc(institutionId()).stream()
                .anyMatch(s -> !s.isArchived() && same(idOf(s.getCourse()), id));
    }

    private boolean subjectScheduled(Long id) {
        return activeTimetable().stream().anyMatch(slot -> same(slot.getSubject().getId(), id))
                || sessions.existsByInstitutionIdAndSubjectIdAndStatusIn(institutionId(), id, PENDING_SESSIONS);
    }

    private boolean sectionInUse(Long id) {
        return enrollments.existsByInstitutionIdAndClassSectionIdAndStatus(institutionId(), id, "ACTIVE")
                || activeTimetable().stream().anyMatch(slot -> same(slot.getClassSection().getId(), id))
                || sessions.existsByInstitutionIdAndClassSectionIdAndStatusIn(institutionId(), id, PENDING_SESSIONS);
    }

    private List<Timetable> activeTimetable() {
        return timetables.findByInstitutionIdAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(institutionId());
    }

    private List<TeacherAssignment> currentAssignments() {
        Long id = institutionId();
        Institution institution = institutions.findById(id).orElseThrow(() -> missing("Institution"));
        Teacher teacher = teachers.findByUserId(SecurityUtils.currentUser().getId()).orElseThrow(() -> missing("Teacher"));
        LocalDate today = LocalDate.now(ZoneId.of(institution.getTimezone()));
        return assignments.findByTeacherId(teacher.getId()).stream()
                .filter(a -> same(a.getInstitution().getId(), id) && a.isEffectiveOn(today)
                        && !a.getClassSection().isArchived() && !a.getSubject().isArchived()).toList();
    }

    private static Long institutionId() {
        return SecurityUtils.currentInstitutionId();
    }

    private Institution lockInstitution() {
        return institutions.lockById(institutionId()).orElseThrow(() -> missing("Institution"));
    }

    private Department department(Long id) {
        return departments.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Department"));
    }

    private Department selectedDepartment(Long id) {
        Department department = department(id);
        requireActive(department.isArchived(), "Department");
        return department;
    }

    private Semester semester(Long id) {
        return semesters.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Semester"));
    }

    private Semester selectedSemester(Long id) {
        if (id == null) {
            return null;
        }
        Semester semester = semester(id);
        requireActive(semester.isArchived() || semester.getAcademicYear().isArchived(), "Semester");
        return semester;
    }

    private Course program(Long id) {
        return programs.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Program"));
    }

    private Course selectedProgram(Long id, Department department, Semester semester) {
        Course chosen = id == null ? null : program(id);
        Course semesterProgram = semester == null ? null : semester.getCourse();
        if (chosen == null) {
            chosen = semesterProgram;
        }
        if (chosen != null && (chosen.isArchived() || !same(chosen.getDepartment().getId(), department.getId())
                || (semesterProgram != null && !same(semesterProgram.getId(), chosen.getId())))) {
            throw new BusinessException("Choose an active program from the correct department and semester.");
        }
        return chosen;
    }

    private Subject subject(Long id) {
        return subjects.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Subject"));
    }

    private ClassSection section(Long id) {
        return sections.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Class section"));
    }

    private Classroom room(Long id) {
        return rooms.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Classroom"));
    }

    private Teacher teacher(Long id) {
        Teacher teacher = teachers.findByIdAndInstitutionId(id, institutionId()).orElseThrow(() -> missing("Teacher"));
        if (teacher.getEmploymentStatus() == Teacher.EmploymentStatus.FORMER) {
            throw new BusinessException("Choose a current teacher.");
        }
        return teacher;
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

    private static String code(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static String optional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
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

    private static Long idOf(Teacher teacher) {
        return teacher == null ? null : teacher.getId();
    }

    private static String teacherName(Teacher teacher) {
        return teacher == null ? null : teacher.getUser().getFullName();
    }

    private static DepartmentDto departmentDto(Department d) {
        return new DepartmentDto(d.getId(), d.getCode(), d.getName(), idOf(d.getHeadTeacher()), teacherName(d.getHeadTeacher()), d.isArchived());
    }

    private static CourseDto programDto(Course c) {
        return new CourseDto(c.getId(), c.getDepartment().getId(), c.getDepartment().getName(), c.getCode(), c.getName(),
                c.getCredits(), c.getDurationMonths(), c.getSemesterCount(), c.isArchived());
    }

    private static SubjectDto subjectDto(Subject s) {
        return new SubjectDto(s.getId(), s.getDepartment().getId(), s.getDepartment().getName(), idOf(s.getCourse()),
                s.getCode(), s.getName(), s.getCredits(), idOf(s.getSemester()), s.getSemester() == null ? null : s.getSemester().getName(),
                s.getCourse() == null ? null : s.getCourse().getName(), s.isArchived());
    }

    private static ClassSectionDto sectionDto(ClassSection s) {
        Semester semester = s.getSemester();
        AcademicYear year = semester == null ? null : semester.getAcademicYear();
        return new ClassSectionDto(s.getId(), s.getDepartment().getId(), s.getDepartment().getName(), idOf(semester), s.getName(),
                s.getYearOfStudy(), idOf(s.getCourse()), s.getCourse() == null ? null : s.getCourse().getName(),
                semester == null ? null : semester.getName(), year == null ? null : year.getId(), year == null ? null : year.getName(),
                idOf(s.getClassTeacher()), teacherName(s.getClassTeacher()), s.isArchived());
    }

    private static ClassroomDto roomDto(Classroom c) {
        return new ClassroomDto(c.getId(), c.getRoomCode(), c.getBuilding(), c.getCapacity(), c.getFloor(), c.isArchived());
    }
}
