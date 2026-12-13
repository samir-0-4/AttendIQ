package com.attendiq.course;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface ClassSectionRepository extends JpaRepository<ClassSection, Long> {
    List<ClassSection> findByInstitutionIdOrderByNameAsc(Long institutionId);
    Optional<ClassSection> findByIdAndInstitutionId(Long id, Long institutionId);
    Optional<ClassSection> findByInstitutionIdAndNameIgnoreCase(Long institutionId, String name);
    boolean existsByInstitutionIdAndArchivedFalse(Long institutionId);
    @Query("select count(s) > 0 from ClassSection s join s.semester sem join sem.academicYear y where s.institution.id = :id and s.archived = false and y.current = true and y.archived = false and sem.archived = false")
    boolean existsAvailableInActiveYear(Long id);
}
