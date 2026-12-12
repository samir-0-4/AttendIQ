package com.attendiq.teacher;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TeacherAssignmentRepository extends JpaRepository<TeacherAssignment, Long> {

    @EntityGraph(attributePaths = {"subject", "classSection", "teacher", "teacher.user"})
    List<TeacherAssignment> findByTeacherId(Long teacherId);

    @EntityGraph(attributePaths = {"subject", "classSection", "teacher", "teacher.user"})
    List<TeacherAssignment> findByInstitutionId(Long institutionId);

    boolean existsByTeacherIdAndClassSectionId(Long teacherId, Long classSectionId);
    boolean existsByTeacherIdAndSubjectIdAndClassSectionId(Long teacherId, Long subjectId, Long classSectionId);
}
