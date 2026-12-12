package com.attendiq.excuse;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OcrResultRepository extends JpaRepository<OcrResult, Long> {
    Optional<OcrResult> findByExcuseRequestId(Long excuseRequestId);
}
