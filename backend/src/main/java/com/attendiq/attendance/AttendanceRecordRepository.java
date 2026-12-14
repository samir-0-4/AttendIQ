package com.attendiq.attendance;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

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
    @Query("""
            select r from AttendanceRecord r
            where r.institution.id = :institutionId and r.lectureSession.institution.id = :institutionId
            and r.student.institution.id = :institutionId and r.lectureSession.sessionDate between :start and :end
            and exists (select 1 from StudentEnrollment e where e.institution.id = :institutionId
                and e.student.id = r.student.id and e.classSection.id = r.lectureSession.classSection.id
                and (e.status = 'ACTIVE' or e.effectiveTo is not null)
                and (e.effectiveFrom is null or e.effectiveFrom <= r.lectureSession.sessionDate)
                and (e.effectiveTo is null or e.effectiveTo >= r.lectureSession.sessionDate))
            """)
    List<AttendanceRecord> findByInstitutionIdAndLectureSessionSessionDateBetween(
            Long institutionId, LocalDate start, LocalDate end);
}
