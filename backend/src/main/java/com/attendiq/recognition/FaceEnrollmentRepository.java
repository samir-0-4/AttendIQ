package com.attendiq.recognition;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface FaceEnrollmentRepository extends JpaRepository<FaceEnrollment, Long> {
    List<FaceEnrollment> findByStudentIdAndActiveTrue(Long studentId);
    Optional<FaceEnrollment> findTopByStudentIdAndActiveTrueOrderByCreatedAtDesc(Long studentId);
    List<FaceEnrollment> findByInstitutionIdAndActiveTrue(Long institutionId);
    void deleteByStudentId(Long studentId);
}
