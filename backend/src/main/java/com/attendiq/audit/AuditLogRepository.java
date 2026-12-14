package com.attendiq.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    Page<AuditLog> findByInstitutionIdOrderByCreatedAtDesc(Long institutionId, Pageable pageable);
    Page<AuditLog> findByInstitutionIdAndActionContainingIgnoreCaseOrderByCreatedAtDesc(
            Long institutionId, String action, Pageable pageable);
}
