package com.attendiq.course;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface SubjectRepository extends JpaRepository<Subject, Long> {
    List<Subject> findByInstitutionIdOrderByCodeAsc(Long institutionId);
    Optional<Subject> findByIdAndInstitutionId(Long id, Long institutionId);
    boolean existsByInstitutionIdAndArchivedFalse(Long institutionId);
}
