package com.attendiq.student;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StudentEnrollmentRepository extends JpaRepository<StudentEnrollment, Long> {

    @EntityGraph(attributePaths = {"student", "student.user", "classSection"})
    List<StudentEnrollment> findByClassSectionIdAndStatus(Long classSectionId, String status);

    @EntityGraph(attributePaths = {"classSection", "classSection.department"})
    List<StudentEnrollment> findByStudentIdAndStatus(Long studentId, String status);

    Optional<StudentEnrollment> findByStudentIdAndClassSectionId(Long studentId, Long classSectionId);

    boolean existsByStudentIdAndClassSectionIdAndStatus(Long studentId, Long classSectionId, String status);
}
