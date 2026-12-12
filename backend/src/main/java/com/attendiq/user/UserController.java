package com.attendiq.user;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.department.DepartmentRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.parent.Parent;
import com.attendiq.parent.ParentRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private final UserRepository userRepository;
    private final InstitutionRepository institutionRepository;
    private final DepartmentRepository departmentRepository;
    private final StudentRepository studentRepository;
    private final TeacherRepository teacherRepository;
    private final ParentRepository parentRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public UserController(UserRepository userRepository,
                          InstitutionRepository institutionRepository,
                          DepartmentRepository departmentRepository,
                          StudentRepository studentRepository,
                          TeacherRepository teacherRepository,
                          ParentRepository parentRepository,
                          PasswordEncoder passwordEncoder,
                          AuditService auditService) {
        this.userRepository = userRepository;
        this.institutionRepository = institutionRepository;
        this.departmentRepository = departmentRepository;
        this.studentRepository = studentRepository;
        this.teacherRepository = teacherRepository;
        this.parentRepository = parentRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    public record UserDto(
            Long id,
            String fullName,
            String email,
            Role role,
            String phone,
            boolean enabled,
            boolean emailVerified,
            boolean mfaEnabled,
            boolean locked,
            Instant createdAt
    ) {}

    public record CreateUserRequest(
            @NotBlank String fullName,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotNull Role role,
            String phone,
            Long departmentId,
            String identifierCode
    ) {}

    public record UpdateUserRequest(
            @NotBlank String fullName,
            String phone,
            boolean enabled
    ) {}

    @GetMapping
    public ApiResponse<PageResponse<UserDto>> list(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Long instId = SecurityUtils.currentInstitutionId();
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)), Sort.by("createdAt").descending());
        Page<User> result;
        if (query != null && !query.isBlank()) {
            String q = query.trim();
            result = userRepository.findByInstitutionIdAndFullNameContainingIgnoreCaseOrInstitutionIdAndEmailContainingIgnoreCase(
                    instId, q, instId, q, pageable);
        } else if (role != null) {
            result = userRepository.findByInstitutionIdAndRole(instId, role, pageable);
        } else {
            result = userRepository.findByInstitutionId(instId, pageable);
        }

        return ApiResponse.ok(PageResponse.from(result.map(UserController::toDto)));
    }

    @PostMapping
    @Transactional
    public ApiResponse<UserDto> create(@Valid @RequestBody CreateUserRequest req) {
        Long instId = SecurityUtils.currentInstitutionId();
        String email = req.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Email is already registered.");
        }
        Institution inst = institutionRepository.findById(instId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));

        User u = new User();
        u.setInstitution(inst);
        u.setFullName(req.fullName().trim());
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(req.password()));
        u.setRole(req.role());
        u.setPhone(req.phone());
        u.setEmailVerified(true);
        u.setEnabled(true);
        u = userRepository.save(u);

        var dept = req.departmentId() != null
                ? departmentRepository.findByIdAndInstitutionId(req.departmentId(), instId).orElse(null)
                : null;

        if (req.role() == Role.STUDENT) {
            Student s = new Student();
            s.setInstitution(inst);
            s.setUser(u);
            s.setDepartment(dept);
            s.setRollNumber(req.identifierCode() != null && !req.identifierCode().isBlank()
                    ? req.identifierCode().trim() : "STU-" + u.getId());
            studentRepository.save(s);
        } else if (req.role() == Role.TEACHER) {
            Teacher t = new Teacher();
            t.setInstitution(inst);
            t.setUser(u);
            t.setDepartment(dept);
            t.setEmployeeCode(req.identifierCode() != null && !req.identifierCode().isBlank()
                    ? req.identifierCode().trim() : "FAC-" + u.getId());
            teacherRepository.save(t);
        } else if (req.role() == Role.PARENT) {
            Parent p = new Parent();
            p.setInstitution(inst);
            p.setUser(u);
            parentRepository.save(p);
        }

        auditService.log("USER_CREATED", "USER", String.valueOf(u.getId()), "SUCCESS",
                "Created " + req.role() + " user " + u.getEmail());
        return ApiResponse.ok("User created", toDto(u));
    }

    @PutMapping("/{id}")
    @Transactional
    public ApiResponse<UserDto> update(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest req) {
        User u = userRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        SecurityUtils.assertSameInstitution(u.getInstitution().getId());
        u.setFullName(req.fullName().trim());
        u.setPhone(req.phone());
        u.setEnabled(req.enabled());
        userRepository.save(u);
        auditService.log("USER_UPDATED", "USER", String.valueOf(u.getId()), "SUCCESS", "Updated user profile/status");
        return ApiResponse.ok("User updated", toDto(u));
    }

    @PostMapping("/{id}/unlock")
    @Transactional
    public ApiResponse<Void> unlock(@PathVariable Long id) {
        User u = userRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        SecurityUtils.assertSameInstitution(u.getInstitution().getId());
        u.setFailedLoginAttempts(0);
        u.setLockedUntil(null);
        userRepository.save(u);
        auditService.log("USER_UNLOCKED", "USER", String.valueOf(u.getId()), "SUCCESS", "Unlocked user account");
        return ApiResponse.ok("User unlocked", null);
    }

    private static UserDto toDto(User u) {
        boolean locked = u.getLockedUntil() != null && u.getLockedUntil().isAfter(Instant.now());
        return new UserDto(u.getId(), u.getFullName(), u.getEmail(), u.getRole(), u.getPhone(),
                u.isEnabled(), u.isEmailVerified(), u.isMfaEnabled(), locked, u.getCreatedAt());
    }
}
