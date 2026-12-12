package com.attendiq.excuse;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExcuseRequestRepository extends JpaRepository<ExcuseRequest, Long> {

    @EntityGraph(attributePaths = {"student", "student.user", "attachment", "lectureSession", "lectureSession.subject"})
    List<ExcuseRequest> findByStudentIdOrderByCreatedAtDesc(Long studentId);

    @EntityGraph(attributePaths = {"student", "student.user", "attachment", "lectureSession", "lectureSession.subject"})
    Page<ExcuseRequest> findByInstitutionIdOrderByCreatedAtDesc(Long institutionId, Pageable pageable);

    @EntityGraph(attributePaths = {"student", "student.user", "attachment", "lectureSession", "lectureSession.subject"})
    Page<ExcuseRequest> findByInstitutionIdAndStatusOrderByCreatedAtDesc(Long institutionId, ExcuseRequest.ExcuseStatus status, Pageable pageable);

    Optional<ExcuseRequest> findByIdAndInstitutionId(Long id, Long institutionId);
}
