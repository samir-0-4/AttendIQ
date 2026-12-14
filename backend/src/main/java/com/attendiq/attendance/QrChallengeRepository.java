package com.attendiq.attendance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface QrChallengeRepository extends JpaRepository<QrChallenge, Long> {
    Optional<QrChallenge> findByNonce(String nonce);

    @Modifying
    @Query("UPDATE QrChallenge q SET q.revoked = true WHERE q.lectureSession.id = :sessionId AND q.revoked = false")
    void revokeActiveBySessionId(Long sessionId);
}
