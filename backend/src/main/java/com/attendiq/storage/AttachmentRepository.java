package com.attendiq.storage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AttachmentRepository extends JpaRepository<Attachment, Long> {
    Optional<Attachment> findByIdAndInstitutionId(Long id, Long institutionId);
    boolean existsByInstitutionIdAndSha256Hash(Long institutionId, String sha256Hash);
    List<Attachment> findByRetentionUntilBefore(Instant cutoff);
}
