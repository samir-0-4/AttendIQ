package com.attendiq.recognition;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface BiometricConsentRepository extends JpaRepository<BiometricConsent, Long> {
    Optional<BiometricConsent> findByStudentId(Long studentId);
}
