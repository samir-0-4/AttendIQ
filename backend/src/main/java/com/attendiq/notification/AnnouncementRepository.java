package com.attendiq.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface AnnouncementRepository extends JpaRepository<Announcement, Long> {
    List<Announcement> findByInstitutionIdOrderByCreatedAtDesc(Long institutionId);
    Optional<Announcement> findByIdAndInstitutionId(Long id, Long institutionId);
}
