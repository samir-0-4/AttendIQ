package com.attendiq.department;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface SemesterRepository extends JpaRepository<Semester, Long> {
    List<Semester> findByInstitutionIdOrderByStartDateDesc(Long institutionId);
    Optional<Semester> findByIdAndInstitutionId(Long id, Long institutionId);
    Optional<Semester> findByInstitutionIdAndCurrentTrue(Long institutionId);
}
