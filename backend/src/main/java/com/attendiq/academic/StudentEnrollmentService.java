package com.attendiq.academic;

import com.attendiq.audit.AuditService;
import com.attendiq.common.BusinessException;
import com.attendiq.common.ConflictException;
import com.attendiq.common.ForbiddenException;
import com.attendiq.common.ResourceNotFoundException;
import com.attendiq.course.ClassSection;
import com.attendiq.course.ClassSectionRepository;
import com.attendiq.institution.Institution;
import com.attendiq.institution.InstitutionRepository;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentEnrollment;
import com.attendiq.student.StudentEnrollmentRepository;
import com.attendiq.student.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

@Service
public class StudentEnrollmentService {

    public enum Operation { ENROLL, TRANSFER, PROMOTE }

    private final InstitutionRepository institutions;
    private final ClassSectionRepository sections;
    private final StudentRepository students;
    private final StudentEnrollmentRepository enrollments;
    private final AuditService audit;

    public StudentEnrollmentService(InstitutionRepository institutions, ClassSectionRepository sections,
                                    StudentRepository students, StudentEnrollmentRepository enrollments, AuditService audit) {
        this.institutions = institutions;
        this.sections = sections;
        this.students = students;
        this.enrollments = enrollments;
        this.audit = audit;
    }

    @Transactional
    public List<StudentEnrollment> enrollAll(Collection<Long> studentIds, Long sectionId, Operation operation) {
        Institution institution = lockInstitution(SecurityUtils.currentInstitutionId());
        ClassSection section = sections.findByIdAndInstitutionId(sectionId, institution.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Class section not found"));
        return studentIds.stream().distinct().map(id -> {
            Student student = students.findByIdAndInstitutionId(id, institution.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
            return changeEnrollment(institution, student, section, operation);
        }).toList();
    }

    @Transactional
    public StudentEnrollment enroll(Long studentId, Long sectionId, boolean transfer) {
        return enrollAll(List.of(studentId), sectionId, transfer ? Operation.TRANSFER : Operation.ENROLL).getFirst();
    }

    @Transactional
    public StudentEnrollment enrollProvisionedStudent(Student student, ClassSection section) {
        Long institutionId = SecurityUtils.currentInstitutionId();
        if (!Objects.equals(institutionId, student.getInstitution().getId())
                || !Objects.equals(institutionId, section.getInstitution().getId())) {
            throw new ForbiddenException("Student and section must belong to the current institution.");
        }
        return changeEnrollment(lockInstitution(institutionId), student, section, Operation.ENROLL);
    }

    @Transactional
    public void endProvisionedStudentEnrollment(Student student) {
        Long institutionId = SecurityUtils.currentInstitutionId();
        if (!Objects.equals(institutionId, student.getInstitution().getId())) {
            throw new ForbiddenException("Student must belong to the current institution.");
        }
        if (student.getEnrollmentStatus() == Student.EnrollmentStatus.ACTIVE) {
            throw new BusinessException("Change the student's enrollment status first.");
        }
        Institution institution = lockInstitution(institutionId);
        LocalDate today = LocalDate.now(ZoneId.of(institution.getTimezone()));
        for (StudentEnrollment enrollment : enrollments.findByStudentIdAndInstitutionId(student.getId(), institutionId)) {
            if ("ACTIVE".equals(enrollment.getStatus())) {
                enrollment.setStatus(student.getEnrollmentStatus().name());
                enrollment.setEndedAt(Instant.now());
                enrollment.setEffectiveTo(today);
            }
        }
    }

    private Institution lockInstitution(Long id) {
        return institutions.lockById(id).orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
    }

    private StudentEnrollment changeEnrollment(Institution institution, Student student, ClassSection section,
                                               Operation operation) {
        if (section.isArchived() || section.getDepartment().isArchived()
                || (section.getSemester() != null && section.getSemester().isArchived())
                || (section.getCourse() != null && section.getCourse().isArchived())) {
            throw new BusinessException("Choose an active class section.");
        }
        if (student.getEnrollmentStatus() != Student.EnrollmentStatus.ACTIVE) {
            throw new BusinessException("Only active students can enroll.");
        }
        List<StudentEnrollment> active = enrollments.findByStudentIdAndInstitutionId(student.getId(), institution.getId())
                .stream().filter(e -> "ACTIVE".equals(e.getStatus())).toList();
        StudentEnrollment existing = active.stream()
                .filter(e -> section.getId().equals(e.getClassSection().getId())).findFirst().orElse(null);
        List<StudentEnrollment> otherSections = active.stream()
                .filter(e -> !section.getId().equals(e.getClassSection().getId())).toList();
        if (otherSections.isEmpty() && existing != null) {
            return existing;
        }
        if (!otherSections.isEmpty() && operation == Operation.ENROLL) {
            throw new ConflictException("This student already has an active section. Choose transfer or promotion.");
        }
        if (otherSections.isEmpty() && operation != Operation.ENROLL) {
            throw new BusinessException("Transfer and promotion require an existing active section.");
        }
        if (operation == Operation.PROMOTE) {
            validatePromotion(otherSections, section);
        }
        LocalDate today = LocalDate.now(ZoneId.of(institution.getTimezone()));
        Instant now = Instant.now();
        for (StudentEnrollment previous : otherSections) {
            previous.setStatus(operation == Operation.PROMOTE ? "PROMOTED" : "TRANSFERRED");
            previous.setEndedAt(now);
            previous.setEffectiveTo(today);
        }
        student.setDepartment(section.getDepartment());
        StudentEnrollment enrollment = existing;
        if (enrollment == null) {
            enrollment = new StudentEnrollment();
            enrollment.setInstitution(institution);
            enrollment.setStudent(student);
            enrollment.setClassSection(section);
            enrollment.setEffectiveFrom(today);
            enrollment = enrollments.save(enrollment);
        }
        audit.log("STUDENT_" + switch (operation) {
            case ENROLL -> "ENROLLED";
            case TRANSFER -> "TRANSFERRED";
            case PROMOTE -> "PROMOTED";
        }, "STUDENT_ENROLLMENT", String.valueOf(enrollment.getId()), "SUCCESS",
                "Student " + student.getId() + " moved to section " + section.getId());
        return enrollment;
    }

    private static void validatePromotion(List<StudentEnrollment> current, ClassSection destination) {
        if (destination.getSemester() == null || current.stream().anyMatch(e ->
                e.getClassSection().getSemester() == null
                        || !e.getClassSection().getSemester().getEndDate().isBefore(destination.getSemester().getStartDate())
                        || (e.getClassSection().getCourse() != null && (destination.getCourse() == null
                            || !e.getClassSection().getCourse().getId().equals(destination.getCourse().getId()))))) {
            throw new BusinessException("Choose a later semester in the student's program.");
        }
    }
}
