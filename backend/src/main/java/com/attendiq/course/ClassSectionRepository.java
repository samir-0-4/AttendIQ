package com.attendiq.course;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ClassSectionRepository extends JpaRepository<ClassSection, Long> {
    List<ClassSection> findByInstitutionIdOrderByNameAsc(Long institutionId);
    Optional<ClassSection> findByIdAndInstitutionId(Long id, Long institutionId);
    Optional<ClassSection> findByInstitutionIdAndNameIgnoreCase(Long institutionId, String name);
}
