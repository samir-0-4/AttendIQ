package com.attendiq.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;

interface InstitutionRegistrationRepository extends JpaRepository<InstitutionRegistration, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<InstitutionRegistration> findByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<InstitutionRegistration> findByTokenHash(String tokenHash);

    @Modifying
    @Query("delete from InstitutionRegistration r where r.expiresAt < :time")
    void deleteByExpiresAtBefore(Instant time);
}
