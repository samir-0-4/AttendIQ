package com.attendiq.recognition;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface LivenessChallengeRepository extends JpaRepository<LivenessChallenge, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LivenessChallenge> findByNonceAndStudentId(String nonce, Long studentId);
}
