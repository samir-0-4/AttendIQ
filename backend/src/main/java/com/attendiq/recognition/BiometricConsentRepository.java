package com.attendiq.recognition;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.List;

public interface BiometricConsentRepository extends JpaRepository<BiometricConsent, Long> {
    List<BiometricConsent> findByStudentIdInAndConsentedTrue(List<Long> studentIds);

    Optional<BiometricConsent> findByStudentId(Long studentId);
}
