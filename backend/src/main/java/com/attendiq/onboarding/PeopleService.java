package com.attendiq.onboarding;

import com.attendiq.academic.StudentEnrollmentService;
import com.attendiq.audit.AuditService;
import com.attendiq.auth.AuthService;
import com.attendiq.common.BusinessException;
import com.attendiq.common.ConflictException;
import com.attendiq.common.ForbiddenException;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.config.AttendIQProperties;
import com.attendiq.course.ClassSection;
import com.attendiq.course.ClassSectionRepository;
import com.attendiq.department.Department;
import com.attendiq.department.DepartmentRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.onboarding.AccountAccessService.ActivationMethod;
import com.attendiq.onboarding.AccountAccessService.CredentialSummary;
import com.attendiq.onboarding.PeopleDtos.*;
import com.attendiq.parent.Parent;
import com.attendiq.parent.ParentRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.security.UserPrincipal;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherRepository;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class PeopleService {
    private static final List<Role> PEOPLE_ROLES = List.of(Role.TEACHER, Role.STUDENT, Role.PARENT);
    private final UserRepository users;
    private final InstitutionRepository institutions;
    private final DepartmentRepository departments;
    private final ClassSectionRepository sections;
    private final TeacherRepository teachers;
    private final StudentRepository students;
    private final ParentRepository parents;
    private final StudentEnrollmentRepository enrollments;
    private final StudentEnrollmentService enrollmentService;
    private final TeacherStudentScope teacherScope;
    private final AccountAccessService access;
    private final AuthService auth;
    private final AuditService audit;
    private final AttendIQProperties properties;

    public PeopleService(UserRepository users, InstitutionRepository institutions, DepartmentRepository departments,
                         ClassSectionRepository sections, TeacherRepository teachers, StudentRepository students,
                         ParentRepository parents, StudentEnrollmentRepository enrollments,
                         StudentEnrollmentService enrollmentService, TeacherStudentScope teacherScope,
                         AccountAccessService access, AuthService auth, AuditService audit,
                         AttendIQProperties properties) {
        this.users = users;
        this.institutions = institutions;
        this.departments = departments;
        this.sections = sections;
        this.teachers = teachers;
        this.students = students;
        this.parents = parents;
        this.enrollments = enrollments;
        this.enrollmentService = enrollmentService;
        this.teacherScope = teacherScope;
        this.access = access;
        this.auth = auth;
        this.audit = audit;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public Capabilities capabilities() {
        UserPrincipal actor = SecurityUtils.currentUser();
        return new Capabilities(access.mailConfigured(), actor.getRole() == Role.ADMIN || teacherScope.canManage(actor));
    }

    @Transactional(readOnly = true)
    public Page<Person> list(Role role, String query, Long departmentId, Long sectionId, AccountStatus status, Pageable pageable) {
        UserPrincipal actor = SecurityUtils.currentUser();
        boolean admin = actor.getRole() == Role.ADMIN;
        requireAllowedRole(actor, role, admin);
        List<Long> scope = admin ? List.of() : teacherScope.assignedSectionIds(actor, true);
        if (sectionId != null && (admin || scope.contains(sectionId))) scope = List.of(sectionId);
        boolean allSections = admin && sectionId == null;
        if ((!allSections && scope.isEmpty()) || (!admin && sectionId != null && !scope.contains(sectionId))) {
            return Page.empty(pageable);
        }
        Collection<Role> roles = role == null ? PEOPLE_ROLES : List.of(role);
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Long> queryScope = scope.isEmpty() ? List.of(-1L) : scope;
        List<Long> visibleSections = admin ? null : scope;
        return users.findPeople(actor.getInstitutionId(), roles, normalized, "%" + normalized + "%",
                        departmentId, allSections, queryScope, status.name(), User.MembershipReviewStatus.REVIEW_REQUIRED, pageable)
                .map(user -> toPerson(user, visibleSections));
    }

    @Transactional
    public Result create(Role role, PersonRequest request) {
        UserPrincipal actor = SecurityUtils.currentUser();
        requireAllowedRole(actor, role, actor.getRole() == Role.ADMIN);
        Institution institution = lockInstitution(actor.getInstitutionId());
        ProvisioningDetails details = validateNew(institution, actor, role, request);

        User user = new User();
        user.setInstitution(institution);
        user.setRole(role);
        updateContact(user, request);
        user.setPasswordHash(access.unusablePassword());
        user.setEnabled(false);
        users.save(user);

        switch (role) {
            case TEACHER -> {
                Teacher teacher = new Teacher();
                teacher.setInstitution(institution);
                teacher.setUser(user);
                saveTeacher(teacher, request, details.department());
            }
            case STUDENT -> {
                Student student = new Student();
                student.setInstitution(institution);
                student.setUser(user);
                saveStudent(student, request, details.department());
                enrollmentService.enrollProvisionedStudent(student, details.section());
            }
            case PARENT -> {
                Parent parent = new Parent();
                parent.setInstitution(institution);
                parent.setUser(user);
                parent.setOccupation(clean(request.occupation()));
                parents.save(parent);
            }
            default -> throw new ForbiddenException("This role cannot be created here.");
        }
        CredentialSummary credentials = access.issue(user, request.activationMethod());
        audit.log("ACCOUNT_CREATED", "USER", user.getId().toString(), "SUCCESS", role.name());
        List<Long> visibleSections = actor.getRole() == Role.ADMIN ? null : List.of(details.section().getId());
        return new Result(toPerson(user, visibleSections), credentials);
    }

    @Transactional
    public Person update(Long id, PersonRequest request) {
        Long institutionId = requireAdministrator();
        lockInstitution(institutionId);
        User user = lockAccount(id, institutionId);
        if (user.isArchived()) throw new BusinessException("Archived profiles are read-only.");
        if (!user.getEmail().equals(normalizeEmail(request.email()))) {
            throw new BusinessException("Keep the existing login email. An email change requires identity verification.");
        }
        updateContact(user, request);
        switch (user.getRole()) {
            case TEACHER -> {
                Teacher teacher = teacherProfile(user);
                Department department = activeDepartment(institutionId, request.departmentId());
                saveTeacher(teacher, request, department);
                if (teacher.getEmploymentStatus() == Teacher.EmploymentStatus.FORMER) archive(user);
            }
            case STUDENT -> {
                Student student = studentProfile(user);
                saveStudent(student, request, student.getDepartment());
                if (student.getEnrollmentStatus() != Student.EnrollmentStatus.ACTIVE) {
                    enrollmentService.endProvisionedStudentEnrollment(student);
                    access.disable(user);
                }
            }
            case PARENT -> parentProfile(user).setOccupation(clean(request.occupation()));
            default -> throw new ForbiddenException("This role cannot be edited here.");
        }
        audit.log("ACCOUNT_UPDATED", "USER", user.getId().toString(), "SUCCESS", null);
        return toPerson(user, null);
    }

    @Transactional
    public Result action(Long id, ActionRequest request) {
        Long institutionId = requireAdministrator();
        User user = lockAccount(id, institutionId);
        if (properties.isDemoMode() && user.getEmail().endsWith("@attendiq.dev")
                && (request.action() == Action.DISABLE || request.action() == Action.ARCHIVE || request.action() == Action.RESET_ACCESS)) {
            throw new BusinessException("Shared demonstration accounts cannot be disabled, archived, or reset in demo mode.");
        }
        CredentialSummary credentials = null;
        switch (request.action()) {
            case RESEND_INVITATION -> {
                if (!user.isInvitationPending()) throw new BusinessException("This account does not have a pending invitation.");
                access.issue(user, ActivationMethod.EMAIL_INVITATION);
            }
            case RESET_ACCESS -> {
                if (request.activationMethod() == null) throw new BusinessException("Choose an activation method.");
                assertCanEnable(user);
                credentials = access.issue(user, request.activationMethod());
            }
            case REVOKE_SESSIONS -> auth.revokeSessions(user);
            case UNLOCK -> {
                user.setLockedUntil(null);
                user.setFailedLoginAttempts(0);
            }
            case ENABLE -> {
                assertCanEnable(user);
                if (!user.isPasswordAccessReady()) throw new BusinessException("Issue new access credentials to activate this account.");
                user.setEnabled(true);
            }
            case DISABLE -> access.disable(user);
            case ARCHIVE -> archive(user);
            case VERIFY_MEMBERSHIP -> user.setMembershipReviewStatus(User.MembershipReviewStatus.VERIFIED);
        }
        audit.log("ACCOUNT_" + request.action().name(), "USER", user.getId().toString(), "SUCCESS", null);
        return new Result(toPerson(user, null), credentials);
    }

    @Transactional(readOnly = true)
    public String validateStudentImport(PersonRequest request) {
        UserPrincipal actor = SecurityUtils.currentUser();
        Institution institution = institutions.findById(actor.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
        try {
            validateNew(institution, actor, Role.STUDENT, request);
            return null;
        } catch (BusinessException ex) {
            return ex.getMessage();
        }
    }

    private record ProvisioningDetails(Department department, ClassSection section) {}

    private ProvisioningDetails validateNew(Institution institution, UserPrincipal actor, Role role, PersonRequest request) {
        if (request.activationMethod() == null) throw new BusinessException("Choose an activation method.");
        if (request.activationMethod() == ActivationMethod.EMAIL_INVITATION && !access.mailConfigured()) {
            throw new BusinessException("Email delivery is unavailable. Choose a temporary password.");
        }
        Long institutionId = institution.getId();
        Department department = null;
        ClassSection section = null;
        if (role == Role.STUDENT) {
            if (request.sectionId() == null) throw new BusinessException("Select a class section.");
            boolean admin = actor.getRole() == Role.ADMIN;
            if (!admin && !teacherScope.assignedSectionIds(actor, true).contains(request.sectionId())) {
                throw new ForbiddenException("You can only onboard students in your assigned sections.");
            }
            section = sections.findByIdAndInstitutionId(request.sectionId(), institutionId)
                    .filter(s -> !s.isArchived() && !s.getDepartment().isArchived()
                            && (s.getCourse() == null || !s.getCourse().isArchived())
                            && (s.getSemester() == null || !s.getSemester().isArchived()))
                    .orElseThrow(() -> new ResourceNotFoundException("Active class section not found"));
            department = section.getDepartment();
            if (request.departmentId() != null && !request.departmentId().equals(department.getId())) {
                throw new BusinessException("Department must match the selected class section.");
            }
            if (request.enrollmentStatus() != null && request.enrollmentStatus() != Student.EnrollmentStatus.ACTIVE) {
                throw new BusinessException("New students must start with active enrollment.");
            }
            validateStudentFields(institution, request, -1L);
        } else if (role == Role.TEACHER) {
            department = activeDepartment(institutionId, request.departmentId());
            if (request.employmentStatus() == Teacher.EmploymentStatus.FORMER) {
                throw new BusinessException("Former teachers cannot be issued new access.");
            }
            validateTeacherFields(institutionId, request, -1L);
        }
        if (users.existsByEmailIgnoreCase(normalizeEmail(request.email()))) {
            throw new ConflictException("That login email is already in use.");
        }
        return new ProvisioningDetails(department, section);
    }

    private void saveTeacher(Teacher teacher, PersonRequest request, Department department) {
        validateTeacherFields(teacher.getInstitution().getId(), request, Objects.requireNonNullElse(teacher.getId(), -1L));
        teacher.setEmployeeCode(normalizeIdentifier(request.identifier()));
        teacher.setDepartment(department);
        teacher.setDesignation(clean(request.designation()));
        teacher.setEmploymentStatus(Objects.requireNonNullElse(request.employmentStatus(), Teacher.EmploymentStatus.ACTIVE));
        teacher.setStudentManagementAllowed(Boolean.TRUE.equals(request.studentManagementAllowed()));
        teachers.save(teacher);
    }

    private void validateTeacherFields(Long institutionId, PersonRequest request, Long teacherId) {
        String code = normalizeIdentifier(request.identifier());
        if (code == null) throw new BusinessException("Employee ID is required.");
        if (clean(request.designation()) == null) throw new BusinessException("Designation is required.");
        if (teachers.existsByInstitutionIdAndEmployeeCodeIgnoreCaseAndIdNot(institutionId, code, teacherId)) {
            throw new ConflictException("Employee ID is already in use.");
        }
    }

    private void saveStudent(Student student, PersonRequest request, Department department) {
        validateStudentFields(student.getInstitution(), request, Objects.requireNonNullElse(student.getId(), -1L));
        student.setDepartment(department);
        student.setRollNumber(normalizeIdentifier(request.identifier()));
        student.setAdmissionNumber(normalizeIdentifier(request.admissionNumber()));
        student.setAdmissionDate(request.admissionDate());
        student.setAdmissionYear(request.admissionDate().getYear());
        student.setEnrollmentStatus(Objects.requireNonNullElse(request.enrollmentStatus(), Student.EnrollmentStatus.ACTIVE));
        students.save(student);
    }

    private void validateStudentFields(Institution institution, PersonRequest request, Long studentId) {
        String roll = normalizeIdentifier(request.identifier());
        String admission = normalizeIdentifier(request.admissionNumber());
        if (roll == null || admission == null || request.admissionDate() == null) {
            throw new BusinessException("Roll number, admission number, and admission date are required.");
        }
        if (request.admissionDate().isAfter(LocalDate.now(ZoneId.of(institution.getTimezone())))) {
            throw new BusinessException("Admission date cannot be in the future.");
        }
        if (students.findByInstitutionIdAndRollNumberIgnoreCase(institution.getId(), roll)
                .filter(other -> !other.getId().equals(studentId)).isPresent()) {
            throw new ConflictException("Roll number is already in use.");
        }
        if (students.existsByInstitutionIdAndAdmissionNumberIgnoreCaseAndIdNot(institution.getId(), admission, studentId)) {
            throw new ConflictException("Admission number is already in use.");
        }
    }

    private Institution lockInstitution(Long id) {
        return institutions.lockById(id).orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
    }

    private User lockAccount(Long id, Long institutionId) {
        return users.lockById(id).filter(user -> institutionId.equals(user.getInstitution().getId())
                        && PEOPLE_ROLES.contains(user.getRole()))
                .orElseThrow(() -> new ResourceNotFoundException("Managed account not found"));
    }

    private void assertCanEnable(User user) {
        if (user.isArchived()) throw new BusinessException("Archived accounts cannot be reactivated.");
        if (user.getRole() == Role.STUDENT && studentProfile(user).getEnrollmentStatus() != Student.EnrollmentStatus.ACTIVE) {
            throw new BusinessException("Set the student's enrollment status to active first.");
        }
    }

    private void archive(User user) {
        access.disable(user);
        user.setArchived(true);
        if (user.getRole() == Role.TEACHER) {
            Teacher teacher = teacherProfile(user);
            teacher.setEmploymentStatus(Teacher.EmploymentStatus.FORMER);
            teacher.setStudentManagementAllowed(false);
        }
    }

    private static void requireAllowedRole(UserPrincipal actor, Role requested, boolean admin) {
        if (admin && (requested == null || PEOPLE_ROLES.contains(requested))) return;
        if (actor.getRole() == Role.TEACHER && requested == Role.STUDENT) return;
        throw new ForbiddenException("You cannot manage accounts for this role.");
    }

    private static Long requireAdministrator() {
        UserPrincipal actor = SecurityUtils.currentUser();
        if (actor.getRole() != Role.ADMIN) throw new ForbiddenException("Institution administrator permission is required.");
        return actor.getInstitutionId();
    }

    private Department activeDepartment(Long institutionId, Long id) {
        if (id == null) throw new BusinessException("Select a department.");
        return departments.findByIdAndInstitutionId(id, institutionId).filter(department -> !department.isArchived())
                .orElseThrow(() -> new ResourceNotFoundException("Active department not found"));
    }

    private Teacher teacherProfile(User user) {
        return teachers.findByUserId(user.getId()).orElseThrow(() -> new ResourceNotFoundException("Teacher profile not found"));
    }

    private Student studentProfile(User user) {
        return students.findByUserId(user.getId()).orElseThrow(() -> new ResourceNotFoundException("Student profile not found"));
    }

    private Parent parentProfile(User user) {
        return parents.findByUserId(user.getId()).orElseThrow(() -> new ResourceNotFoundException("Parent profile not found"));
    }

    private Person toPerson(User user, List<Long> visibleSections) {
        Teacher teacher = user.getRole() == Role.TEACHER ? teachers.findByUserId(user.getId()).orElse(null) : null;
        Student student = user.getRole() == Role.STUDENT ? students.findByUserId(user.getId()).orElse(null) : null;
        Parent parent = user.getRole() == Role.PARENT ? parents.findByUserId(user.getId()).orElse(null) : null;
        Department department = teacher != null ? teacher.getDepartment() : student != null ? student.getDepartment() : null;
        List<SectionSummary> activeSections = student == null ? List.of() : enrollments.findByStudentIdAndStatus(student.getId(), "ACTIVE")
                .stream().map(e -> e.getClassSection()).filter(section -> visibleSections == null || visibleSections.contains(section.getId()))
                .map(PeopleService::sectionSummary).toList();
        Long profileId = teacher != null ? teacher.getId() : student != null ? student.getId() : parent != null ? parent.getId() : null;
        String identifier = teacher != null ? teacher.getEmployeeCode() : student != null ? student.getRollNumber() : null;
        boolean locked = user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now());
        return new Person(user.getId(), profileId, user.getRole(), user.getFullName(), user.getEmail(), user.getPhone(),
                accountStatus(user), user.getMembershipReviewStatus(), locked, user.isEmailVerified(), user.getCreatedAt(),
                identifier, department == null ? null : department.getId(), department == null ? null : department.getName(),
                teacher == null ? null : teacher.getDesignation(), teacher == null ? null : teacher.getEmploymentStatus(),
                teacher != null && teacher.isStudentManagementAllowed(), student == null ? null : student.getAdmissionNumber(),
                student == null ? null : student.getAdmissionDate(), student == null ? null : student.getEnrollmentStatus(),
                activeSections, parent == null ? null : parent.getOccupation());
    }

    private static SectionSummary sectionSummary(ClassSection section) {
        return new SectionSummary(section.getId(), section.getName(),
                section.getCourse() == null ? null : section.getCourse().getName(),
                section.getSemester() == null ? null : section.getSemester().getName(),
                section.getSemester() == null ? null : section.getSemester().getAcademicYear().getName());
    }

    private static AccountStatus accountStatus(User user) {
        if (user.isArchived()) return AccountStatus.ARCHIVED;
        if (user.isInvitationPending()) return AccountStatus.PENDING;
        if (!user.isEnabled()) return AccountStatus.DISABLED;
        return user.isMustChangePassword() ? AccountStatus.TEMPORARY : AccountStatus.ACTIVE;
    }

    private static void updateContact(User user, PersonRequest request) {
        user.setFullName(request.fullName().trim());
        user.setEmail(normalizeEmail(request.email()));
        user.setPhone(clean(request.phone()));
    }

    private static String normalizeEmail(String email) { return email.trim().toLowerCase(Locale.ROOT); }

    private static String normalizeIdentifier(String text) {
        String value = clean(text);
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }

    private static String clean(String text) { return text == null || text.isBlank() ? null : text.trim(); }
}
