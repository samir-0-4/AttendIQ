package com.attendiq.department;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface AcademicYearRepository extends JpaRepository<AcademicYear, Long> {
    List<AcademicYear> findByInstitutionIdOrderByStartDateDesc(Long institutionId);
    Optional<AcademicYear> findByIdAndInstitutionId(Long id, Long institutionId);
    Optional<AcademicYear> findByInstitutionIdAndCurrentTrue(Long institutionId);
    boolean existsByInstitutionIdAndArchivedFalse(Long institutionId);
    boolean existsByInstitutionIdAndCurrentTrueAndArchivedFalse(Long institutionId);
}
