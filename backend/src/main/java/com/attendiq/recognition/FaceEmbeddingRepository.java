package com.attendiq.recognition;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface FaceEmbeddingRepository extends JpaRepository<FaceEmbedding, Long> {
    List<FaceEmbedding> findByStudentIdAndEnrollmentActiveTrue(Long studentId);
    List<FaceEmbedding> findByStudentIdInAndEnrollmentActiveTrue(List<Long> studentIds);
    void deleteByStudentId(Long studentId);
}
