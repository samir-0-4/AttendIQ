package com.attendiq.attendance;

import org.springframework.data.jpa.repository.JpaRepository;

public interface QrRedemptionRepository extends JpaRepository<QrRedemption, Long> {
    boolean existsByLectureSessionIdAndStudentId(Long lectureSessionId, Long studentId);
}
