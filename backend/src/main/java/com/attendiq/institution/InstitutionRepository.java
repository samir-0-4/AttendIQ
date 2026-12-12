package com.attendiq.institution;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface InstitutionRepository extends JpaRepository<Institution, Long> {
    Optional<Institution> findByCodeIgnoreCase(String code);
    boolean existsByCodeIgnoreCase(String code);
}
