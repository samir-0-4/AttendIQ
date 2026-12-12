package com.attendiq.institution;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface InstitutionSettingsRepository extends JpaRepository<InstitutionSettings, Long> {
    Optional<InstitutionSettings> findByInstitutionId(Long institutionId);
}
