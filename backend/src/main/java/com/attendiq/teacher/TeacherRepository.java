package com.attendiq.teacher;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TeacherRepository extends JpaRepository<Teacher, Long> {

    @EntityGraph(attributePaths = {"user", "department"})
    Optional<Teacher> findByIdAndInstitutionId(Long id, Long institutionId);

    @EntityGraph(attributePaths = {"user", "department"})
    Optional<Teacher> findByUserId(Long userId);

    @EntityGraph(attributePaths = {"user", "department"})
    Page<Teacher> findByInstitutionId(Long institutionId, Pageable pageable);

    long countByInstitutionId(Long institutionId);

    boolean existsByInstitutionIdAndEmployeeCodeIgnoreCaseAndIdNot(Long institutionId, String employeeCode, Long id);
}
