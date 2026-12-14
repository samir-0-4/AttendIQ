package com.attendiq.storage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AttachmentRepository extends JpaRepository<Attachment, Long> {
    Optional<Attachment> findByIdAndInstitutionId(Long id, Long institutionId);
    boolean existsByInstitutionIdAndSha256Hash(Long institutionId, String sha256Hash);
    List<Attachment> findByRetentionUntilBefore(Instant cutoff);

    @Modifying
    @Query(value = "DELETE FROM ocr_results WHERE excuse_request_id IN "
            + "(SELECT id FROM excuse_requests WHERE attachment_id = :attachmentId)", nativeQuery = true)
    void deleteOcrResultsByAttachmentId(Long attachmentId);

    @Transactional
    default void deleteWithOcrResults(Attachment attachment) {
        deleteOcrResultsByAttachmentId(attachment.getId());
        delete(attachment);
    }
}
