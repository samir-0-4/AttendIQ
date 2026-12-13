package com.attendiq.onboarding;

import com.attendiq.onboarding.AccountAccessService.ActivationMethod;
import com.attendiq.onboarding.AccountAccessService.CredentialSummary;
import com.attendiq.security.Role;
import com.attendiq.student.Student.EnrollmentStatus;
import com.attendiq.teacher.Teacher.EmploymentStatus;
import com.attendiq.user.User.MembershipReviewStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class PeopleDtos {
    private PeopleDtos() {}

    public enum AccountStatus { ALL, ACTIVE, PENDING, TEMPORARY, DISABLED, ARCHIVED, REVIEW_REQUIRED }
    public enum Action { RESEND_INVITATION, RESET_ACCESS, REVOKE_SESSIONS, UNLOCK, ENABLE, DISABLE, ARCHIVE, VERIFY_MEMBERSHIP }

    public record PersonRequest(
            @NotBlank @Size(min = 2, max = 150) String fullName,
            @NotBlank @Email @Size(max = 200) String email,
            @Size(max = 32) String phone,
            @Size(max = 64) String identifier,
            Long departmentId,
            @Size(max = 100) String designation,
            EmploymentStatus employmentStatus,
            Boolean studentManagementAllowed,
            Long sectionId,
            @Size(max = 64) String admissionNumber,
            LocalDate admissionDate,
            EnrollmentStatus enrollmentStatus,
            @Size(max = 100) String occupation,
            ActivationMethod activationMethod
    ) {}

    public record ActionRequest(@NotNull Action action, ActivationMethod activationMethod) {}

    public record SectionSummary(Long id, String name, String course, String semester, String academicYear) {}

    public record Person(
            Long id, Long profileId, Role role, String fullName, String email, String phone,
            AccountStatus status, MembershipReviewStatus membershipReviewStatus, boolean locked, boolean emailVerified,
            Instant createdAt, String identifier, Long departmentId, String departmentName,
            String designation, EmploymentStatus employmentStatus, boolean studentManagementAllowed,
            String admissionNumber, LocalDate admissionDate, EnrollmentStatus enrollmentStatus,
            List<SectionSummary> sections, String occupation
    ) {}

    public record Result(Person account, CredentialSummary credentials) {}
    public record Capabilities(boolean mailConfigured, boolean canManageStudents) {}
}
