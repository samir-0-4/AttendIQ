package com.attendiq.academic;

import com.attendiq.common.BusinessException;
import com.attendiq.course.*;
import com.attendiq.department.*;
import com.attendiq.institution.Institution;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class CampusSetupService {

    private final AcademicYearRepository years;
    private final DepartmentRepository departments;
    private final CourseRepository programs;
    private final SemesterRepository semesters;
    private final SubjectRepository subjects;
    private final ClassroomRepository rooms;
    private final ClassSectionRepository sections;

    public CampusSetupService(AcademicYearRepository years, DepartmentRepository departments, CourseRepository programs,
                              SemesterRepository semesters, SubjectRepository subjects, ClassroomRepository rooms,
                              ClassSectionRepository sections) {
        this.years = years;
        this.departments = departments;
        this.programs = programs;
        this.semesters = semesters;
        this.subjects = subjects;
        this.rooms = rooms;
        this.sections = sections;
    }

    public record Requirement(int step, String label, boolean met) {}
    public record SetupStatus(int step, boolean completed, Instant completedAt, List<Requirement> requirements) {}

    @Transactional(readOnly = true)
    public SetupStatus status(Institution institution) {
        return new SetupStatus(institution.getCampusSetupStep(), institution.getCampusSetupCompletedAt() != null,
                institution.getCampusSetupCompletedAt(), requirements(institution.getId()));
    }

    @Transactional(readOnly = true)
    public void requireAttendanceStructure(Long institutionId) {
        List<String> missing = requirements(institutionId).stream().filter(r -> !r.met()).map(Requirement::label).toList();
        if (!missing.isEmpty()) {
            throw new BusinessException("Complete the campus academic setup first. Missing " + String.join(", ", missing) + ".");
        }
    }

    private List<Requirement> requirements(Long id) {
        return List.of(
                new Requirement(2, "Active academic year", years.existsByInstitutionIdAndCurrentTrueAndArchivedFalse(id)),
                new Requirement(4, "Department", departments.existsByInstitutionIdAndArchivedFalse(id)),
                new Requirement(4, "Program", programs.existsByInstitutionIdAndArchivedFalse(id)),
                new Requirement(5, "Semester in the active academic year", semesters.existsAvailableInActiveYear(id)),
                new Requirement(5, "Subject", subjects.existsByInstitutionIdAndArchivedFalse(id)),
                new Requirement(6, "Classroom", rooms.existsByInstitutionIdAndArchivedFalse(id)),
                new Requirement(6, "Section in the active academic year", sections.existsAvailableInActiveYear(id)));
    }
}
