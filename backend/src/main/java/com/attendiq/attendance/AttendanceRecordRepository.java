package com.attendiq.attendance;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long> {

    @EntityGraph(attributePaths = {"student", "student.user", "lectureSession", "lectureSession.subject", "lectureSession.classSection"})
    List<AttendanceRecord> findByLectureSessionId(Long lectureSessionId);

    Optional<AttendanceRecord> findByLectureSessionIdAndStudentId(Long lectureSessionId, Long studentId);

    Optional<AttendanceRecord> findByInstitutionIdAndIdempotencyKey(Long institutionId, String idempotencyKey);

    @EntityGraph(attributePaths = {"lectureSession", "lectureSession.subject", "lectureSession.classSection", "lectureSession.teacher", "lectureSession.teacher.user"})
    List<AttendanceRecord> findByStudentIdOrderByLectureSessionSessionDateDescLectureSessionStartTimeDesc(Long studentId);

    @EntityGraph(attributePaths = {"lectureSession", "lectureSession.subject", "lectureSession.classSection", "student", "student.user"})
    Page<AttendanceRecord> findByInstitutionIdAndLectureSessionSessionDateBetweenOrderByLectureSessionSessionDateDesc(
            Long institutionId, LocalDate start, LocalDate end, Pageable pageable);

    @EntityGraph(attributePaths = {"lectureSession", "lectureSession.subject", "lectureSession.classSection", "student", "student.user"})
    List<AttendanceRecord> findByInstitutionIdAndLectureSessionSessionDateBetween(
            Long institutionId, LocalDate start, LocalDate end);
}
