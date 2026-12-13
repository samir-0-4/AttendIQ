package com.attendiq.department;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface SemesterRepository extends JpaRepository<Semester, Long> {
    List<Semester> findByInstitutionIdOrderByStartDateDesc(Long institutionId);
    Optional<Semester> findByIdAndInstitutionId(Long id, Long institutionId);
    Optional<Semester> findByInstitutionIdAndCurrentTrue(Long institutionId);
    boolean existsByInstitutionIdAndArchivedFalse(Long institutionId);
    @Query("select count(s) > 0 from Semester s join s.academicYear y where s.institution.id = :id and s.archived = false and y.current = true and y.archived = false")
    boolean existsAvailableInActiveYear(Long id);
}
