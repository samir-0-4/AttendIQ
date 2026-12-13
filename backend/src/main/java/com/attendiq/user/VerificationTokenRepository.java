package com.attendiq.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;

public interface VerificationTokenRepository extends JpaRepository<VerificationToken, Long> {
    Optional<VerificationToken> findByTokenHashAndTokenType(String tokenHash, VerificationToken.TokenType type);

    @Modifying
    @Query("update VerificationToken v set v.usedAt = :usedAt where v.user.id = :userId and v.tokenType = :type and v.usedAt is null")
    void invalidateUnused(Long userId, VerificationToken.TokenType type, Instant usedAt);
}
