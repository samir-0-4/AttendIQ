package com.attendiq.attendance;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AttendanceCorrectionRepository extends JpaRepository<AttendanceCorrection, Long> {

    @EntityGraph(attributePaths = {"student", "student.user", "lectureSession", "lectureSession.subject", "lectureSession.classSection"})
    List<AttendanceCorrection> findByInstitutionIdOrderByCreatedAtDesc(Long institutionId);

    @EntityGraph(attributePaths = {"student", "student.user", "lectureSession", "lectureSession.subject", "lectureSession.classSection"})
    List<AttendanceCorrection> findByStudentIdOrderByCreatedAtDesc(Long studentId);

    @EntityGraph(attributePaths = {"student", "student.user", "lectureSession", "lectureSession.subject", "lectureSession.classSection"})
    List<AttendanceCorrection> findByLectureSessionTeacherIdOrderByCreatedAtDesc(Long teacherId);

    Optional<AttendanceCorrection> findByIdAndInstitutionId(Long id, Long institutionId);

    @Query("select c.lectureSession.id from AttendanceCorrection c where c.id = :id and c.institution.id = :institutionId")
    Optional<Long> findSessionId(Long id, Long institutionId);

    boolean existsByLectureSessionIdAndStudentIdAndStatus(
            Long lectureSessionId, Long studentId, AttendanceCorrection.CorrectionStatus status);
}
