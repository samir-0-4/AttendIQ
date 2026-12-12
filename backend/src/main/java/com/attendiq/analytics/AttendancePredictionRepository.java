package com.attendiq.analytics;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AttendancePredictionRepository extends JpaRepository<AttendancePrediction, Long> {
    List<AttendancePrediction> findByStudentIdOrderByComputedAtDesc(Long studentId);
}
