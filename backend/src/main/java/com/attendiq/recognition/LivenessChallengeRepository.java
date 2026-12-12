package com.attendiq.recognition;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface LivenessChallengeRepository extends JpaRepository<LivenessChallenge, Long> {
    Optional<LivenessChallenge> findByNonce(String nonce);
}
