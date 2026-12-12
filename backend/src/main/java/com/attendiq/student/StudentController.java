package com.attendiq.student;

import com.attendiq.audit.AuditService;
import com.attendiq.common.*;
import com.attendiq.course.ClassSection;
import com.attendiq.course.ClassSectionRepository;
import com.attendiq.department.DepartmentRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.user.User;
import com.attendiq.user.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/students")
public class StudentController {

    private final StudentRepository studentRepository;
    private final StudentEnrollmentRepository enrollmentRepository;
    private final ClassSectionRepository classSectionRepository;
    private final InstitutionRepository institutionRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public StudentController(StudentRepository studentRepository,
                             StudentEnrollmentRepository enrollmentRepository,
                             ClassSectionRepository classSectionRepository,
                             InstitutionRepository institutionRepository,
                             DepartmentRepository departmentRepository,
                             UserRepository userRepository,
                             PasswordEncoder passwordEncoder,
                             AuditService auditService) {
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.classSectionRepository = classSectionRepository;
        this.institutionRepository = institutionRepository;
        this.departmentRepository = departmentRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    public record StudentDto(
            Long id,
            Long userId,
            String fullName,
            String email,
            String rollNumber,
            String departmentName,
            Integer admissionYear,
            String guardianEmail,
            List<String> enrolledSections
    ) {}

    public record EnrollStudentRequest(@NotNull Long studentId, @NotNull Long classSectionId) {}

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<PageResponse<StudentDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Long instId = SecurityUtils.currentInstitutionId();
        Page<Student> students = studentRepository.findByInstitutionId(
                instId, PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size))));
        return ApiResponse.ok(PageResponse.from(students.map(this::toDto)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER', 'STUDENT')")
    public ApiResponse<StudentDto> get(@PathVariable Long id) {
        var principal = SecurityUtils.currentUser();
        Student s = studentRepository.findByIdAndInstitutionId(id, principal.getInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
        if (principal.getRole() == Role.STUDENT && !s.getUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("Students may only access their own profile.");
        }
        return ApiResponse.ok(toDto(s));
    }

    @GetMapping("/section/{sectionId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
    public ApiResponse<List<StudentDto>> listBySection(@PathVariable Long sectionId) {
        ClassSection section = classSectionRepository.findByIdAndInstitutionId(sectionId, SecurityUtils.currentInstitutionId())
                .orElseThrow(() -> new ResourceNotFoundException("Class section not found"));
        List<StudentDto> list = enrollmentRepository.findByClassSectionIdAndStatus(section.getId(), "ACTIVE")
                .stream().map(e -> toDto(e.getStudent())).toList();
        return ApiResponse.ok(list);
    }

    @PostMapping("/enroll")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<Void> enroll(@Valid @RequestBody EnrollStudentRequest req) {
        Long instId = SecurityUtils.currentInstitutionId();
        Institution inst = institutionRepository.findById(instId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
        Student student = studentRepository.findByIdAndInstitutionId(req.studentId(), instId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
        ClassSection section = classSectionRepository.findByIdAndInstitutionId(req.classSectionId(), instId)
                .orElseThrow(() -> new ResourceNotFoundException("Class section not found"));

        var existing = enrollmentRepository.findByStudentIdAndClassSectionId(student.getId(), section.getId());
        if (existing.isPresent()) {
            StudentEnrollment se = existing.get();
            se.setStatus("ACTIVE");
            enrollmentRepository.save(se);
        } else {
            StudentEnrollment se = new StudentEnrollment();
            se.setInstitution(inst);
            se.setStudent(student);
            se.setClassSection(section);
            se.setStatus("ACTIVE");
            enrollmentRepository.save(se);
        }

        auditService.log("STUDENT_ENROLLED", "CLASS_SECTION", String.valueOf(section.getId()), "SUCCESS",
                "Enrolled student " + student.getRollNumber() + " into " + section.getName());
        return ApiResponse.ok("Student enrolled into " + section.getName(), null);
    }

    @PostMapping("/bulk-import")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ApiResponse<Map<String, Object>> bulkImport(@RequestParam("file") MultipartFile file) throws Exception {
        if (file.isEmpty()) {
            throw new BusinessException("Uploaded file is empty.");
        }
        String name = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase() : "";
        Long instId = SecurityUtils.currentInstitutionId();
        Institution inst = institutionRepository.findById(instId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));

        List<String[]> rows = new ArrayList<>();
        if (name.endsWith(".csv")) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                boolean header = true;
                while ((line = reader.readLine()) != null) {
                    if (header) { header = false; continue; }
                    if (line.isBlank()) continue;
                    rows.add(line.split(",", -1));
                }
            }
        } else if (name.endsWith(".xlsx")) {
            try (Workbook wb = new XSSFWorkbook(file.getInputStream())) {
                DataFormatter fmt = new DataFormatter();
                Sheet sheet = wb.getSheetAt(0);
                boolean header = true;
                for (Row row : sheet) {
                    if (header) { header = false; continue; }
                    String fullName = fmt.formatCellValue(row.getCell(0)).trim();
                    String email = fmt.formatCellValue(row.getCell(1)).trim();
                    String roll = fmt.formatCellValue(row.getCell(2)).trim();
                    String sectionName = fmt.formatCellValue(row.getCell(3)).trim();
                    String guardianEmail = fmt.formatCellValue(row.getCell(4)).trim();
                    rows.add(new String[]{fullName, email, roll, sectionName, guardianEmail});
                }
            }
        } else {
            throw new BusinessException("Only .csv and .xlsx files are supported.");
        }

        int created = 0;
        int skipped = 0;
        for (String[] cols : rows) {
            if (cols.length < 3 || cols[0].isBlank() || cols[1].isBlank() || cols[2].isBlank()) {
                skipped++;
                continue;
            }
            String fullName = cols[0].trim();
            String email = cols[1].trim().toLowerCase();
            String roll = cols[2].trim();
            String sectionName = cols.length > 3 ? cols[3].trim() : "";
            String guardianEmail = cols.length > 4 ? cols[4].trim() : null;

            if (userRepository.existsByEmailIgnoreCase(email)
                    || studentRepository.findByInstitutionIdAndRollNumberIgnoreCase(instId, roll).isPresent()) {
                skipped++;
                continue;
            }

            User u = new User();
            u.setInstitution(inst);
            u.setFullName(fullName);
            u.setEmail(email);
            u.setPasswordHash(passwordEncoder.encode(CryptoUtil.randomToken(12)));
            u.setRole(Role.STUDENT);
            u.setEnabled(true);
            u = userRepository.save(u);

            Student s = new Student();
            s.setInstitution(inst);
            s.setUser(u);
            s.setRollNumber(roll);
            s.setGuardianEmail(guardianEmail);
            s = studentRepository.save(s);

            if (!sectionName.isBlank()) {
                final Student savedStudent = s;
                classSectionRepository.findByInstitutionIdAndNameIgnoreCase(instId, sectionName)
                        .ifPresent(sec -> {
                            StudentEnrollment se = new StudentEnrollment();
                            se.setInstitution(inst);
                            se.setStudent(savedStudent);
                            se.setClassSection(sec);
                            enrollmentRepository.save(se);
                        });
            }
            created++;
        }

        auditService.log("STUDENT_BULK_IMPORT", "STUDENT", null, "SUCCESS",
                "Created=" + created + ", Skipped=" + skipped);
        return ApiResponse.ok("Bulk import completed", Map.of("created", created, "skipped", skipped));
    }

    private StudentDto toDto(Student s) {
        List<String> sections = enrollmentRepository.findByStudentIdAndStatus(s.getId(), "ACTIVE")
                .stream().map(e -> e.getClassSection().getName()).toList();
        return new StudentDto(
                s.getId(),
                s.getUser().getId(),
                s.getUser().getFullName(),
                s.getUser().getEmail(),
                s.getRollNumber(),
                s.getDepartment() != null ? s.getDepartment().getName() : null,
                s.getAdmissionYear(),
                s.getGuardianEmail(),
                sections
        );
    }
}
