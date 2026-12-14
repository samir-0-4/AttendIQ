package com.attendiq.student;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface StudentRepository extends JpaRepository<Student, Long> {

    @EntityGraph(attributePaths = {"user", "department"})
    Optional<Student> findByIdAndInstitutionId(Long id, Long institutionId);

    @EntityGraph(attributePaths = {"user", "department"})
    Optional<Student> findByUserId(Long userId);

    @EntityGraph(attributePaths = {"user", "department"})
    Optional<Student> findByInstitutionIdAndRollNumberIgnoreCase(Long institutionId, String rollNumber);

    @EntityGraph(attributePaths = {"user", "department"})
    Page<Student> findByInstitutionId(Long institutionId, Pageable pageable);

    @EntityGraph(attributePaths = {"user", "department"})
    List<Student> findByInstitutionId(Long institutionId);

    long countByInstitutionId(Long institutionId);

    boolean existsByInstitutionIdAndAdmissionNumberIgnoreCaseAndIdNot(Long institutionId, String admissionNumber, Long id);

    @EntityGraph(attributePaths = {"user", "department"})
    @Query("""
            select s from Student s where s.institution.id = :institutionId and exists (
                select e.id from StudentEnrollment e where e.student.id = s.id
                and e.institution.id = :institutionId and e.classSection.id in :sectionIds and e.status = 'ACTIVE')
            """)
    Page<Student> findActiveStudentsInSections(Long institutionId, List<Long> sectionIds, Pageable pageable);
}
