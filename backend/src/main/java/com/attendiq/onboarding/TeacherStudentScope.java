package com.attendiq.onboarding;

import com.attendiq.common.ForbiddenException;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.institution.InstitutionSettingsRepository;
import com.attendiq.security.UserPrincipal;
import com.attendiq.teacher.Teacher;
import com.attendiq.teacher.TeacherAssignment;
import com.attendiq.teacher.TeacherAssignmentRepository;
import com.attendiq.teacher.TeacherRepository;
import com.attendiq.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
public class TeacherStudentScope {
    private final TeacherRepository teachers;
    private final TeacherAssignmentRepository assignments;
    private final InstitutionSettingsRepository settings;

    public TeacherStudentScope(TeacherRepository teachers, TeacherAssignmentRepository assignments,
                               InstitutionSettingsRepository settings) {
        this.teachers = teachers;
        this.assignments = assignments;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public boolean canManage(UserPrincipal actor) {
        return teachers.findByUserId(actor.getId()).filter(teacher -> canManage(actor.getInstitutionId(), teacher)).isPresent();
    }

    @Transactional(readOnly = true)
    public List<Long> assignedSectionIds(UserPrincipal actor, boolean requireManagementPermission) {
        Teacher teacher = teachers.findByUserId(actor.getId())
                .filter(profile -> actor.getInstitutionId().equals(profile.getInstitution().getId()))
                .orElseThrow(() -> new ForbiddenException("No verified teacher profile is assigned to this account."));
        if (requireManagementPermission && !canManage(actor.getInstitutionId(), teacher)) {
            throw new ForbiddenException("Student onboarding requires permission from your institution administrator.");
        }
        LocalDate date = LocalDate.now(ZoneId.of(teacher.getInstitution().getTimezone()));
        return assignments.findByTeacherId(teacher.getId()).stream()
                .filter(a -> a.getInstitution().getId().equals(actor.getInstitutionId()))
                .filter(TeacherAssignment::isActive)
                .filter(a -> !a.getClassSection().isArchived() && !a.getSubject().isArchived())
                .filter(a -> a.getEffectiveFrom() == null || !a.getEffectiveFrom().isAfter(date))
                .filter(a -> a.getEffectiveTo() == null || !a.getEffectiveTo().isBefore(date))
                .map(a -> a.getClassSection().getId()).distinct().toList();
    }

    private boolean canManage(Long institutionId, Teacher teacher) {
        return institutionId.equals(teacher.getInstitution().getId())
                && teacher.getUser().getMembershipReviewStatus() == User.MembershipReviewStatus.VERIFIED
                && teacher.getEmploymentStatus() == Teacher.EmploymentStatus.ACTIVE
                && teacher.isStudentManagementAllowed()
                && settings.findByInstitutionId(institutionId)
                        .map(InstitutionSettings::isTeacherStudentOnboardingEnabled).orElse(false);
    }
}
