package com.attendiq.teacher;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TeacherAssignmentRepository extends JpaRepository<TeacherAssignment, Long> {

    @EntityGraph(attributePaths = {"subject", "classSection", "teacher", "teacher.user"})
    List<TeacherAssignment> findByTeacherId(Long teacherId);

    @EntityGraph(attributePaths = {"subject", "classSection", "teacher", "teacher.user"})
    List<TeacherAssignment> findByInstitutionId(Long institutionId);

    @Query("select count(a) > 0 from TeacherAssignment a where a.teacher.id = :teacherId and a.classSection.id = :classSectionId and a.active = true")
    boolean existsByTeacherIdAndClassSectionId(Long teacherId, Long classSectionId);

    @Query("""
            select count(a) > 0 from TeacherAssignment a where a.teacher.id = :teacherId and a.subject.id = :subjectId
            and a.classSection.id = :classSectionId and a.active = true
            """)
    boolean existsByTeacherIdAndSubjectIdAndClassSectionId(Long teacherId, Long subjectId, Long classSectionId);

    Optional<TeacherAssignment> findByIdAndInstitutionId(Long id, Long institutionId);

    @Query("""
            select count(a) > 0 from TeacherAssignment a where a.institution.id = :institutionId
            and a.teacher.id = :teacherId and a.classSection.id = :sectionId and a.active = true
            and a.classSection.archived = false and a.subject.archived = false
            and (a.effectiveFrom is null or a.effectiveFrom <= :date)
            and (a.effectiveTo is null or a.effectiveTo >= :date)
            """)
    boolean hasSectionAssignment(Long institutionId, Long teacherId, Long sectionId, LocalDate date);

    @Query("""
            select count(a) > 0 from TeacherAssignment a where a.institution.id = :institutionId
            and a.teacher.id = :teacherId and a.subject.id = :subjectId and a.classSection.id = :sectionId and a.active = true
            and a.classSection.archived = false and a.subject.archived = false
            and (a.effectiveFrom is null or a.effectiveFrom <= :date)
            and (a.effectiveTo is null or a.effectiveTo >= :date)
            """)
    boolean hasTeachingAssignment(Long institutionId, Long teacherId, Long subjectId, Long sectionId, LocalDate date);
}
