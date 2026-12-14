package com.attendiq.course;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CourseRepository extends JpaRepository<Course, Long> {
    List<Course> findByInstitutionIdOrderByCodeAsc(Long institutionId);
    Optional<Course> findByIdAndInstitutionId(Long id, Long institutionId);
    boolean existsByInstitutionIdAndArchivedFalse(Long institutionId);
}
