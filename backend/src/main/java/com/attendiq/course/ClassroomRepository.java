package com.attendiq.course;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ClassroomRepository extends JpaRepository<Classroom, Long> {
    List<Classroom> findByInstitutionIdOrderByRoomCodeAsc(Long institutionId);
    Optional<Classroom> findByIdAndInstitutionId(Long id, Long institutionId);
    boolean existsByInstitutionIdAndArchivedFalse(Long institutionId);
}
