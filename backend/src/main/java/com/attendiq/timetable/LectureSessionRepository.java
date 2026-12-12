package com.attendiq.timetable;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LectureSessionRepository extends JpaRepository<LectureSession, Long> {

    @EntityGraph(attributePaths = {"classSection", "subject", "teacher", "teacher.user", "classroom"})
    Optional<LectureSession> findWithDetailsByIdAndInstitutionId(Long id, Long institutionId);

    @EntityGraph(attributePaths = {"classSection", "subject", "teacher", "teacher.user", "classroom"})
    Page<LectureSession> findByInstitutionIdAndSessionDateBetweenOrderBySessionDateDescStartTimeAsc(
            Long institutionId, LocalDate start, LocalDate end, Pageable pageable);

    @EntityGraph(attributePaths = {"classSection", "subject", "teacher", "teacher.user", "classroom"})
    List<LectureSession> findByTeacherIdAndSessionDateBetweenOrderBySessionDateAscStartTimeAsc(
            Long teacherId, LocalDate start, LocalDate end);

    @EntityGraph(attributePaths = {"classSection", "subject", "teacher", "teacher.user", "classroom"})
    List<LectureSession> findByClassSectionIdInAndSessionDateBetweenOrderBySessionDateAscStartTimeAsc(
            List<Long> sectionIds, LocalDate start, LocalDate end);

    boolean existsByTimetableIdAndSessionDate(Long timetableId, LocalDate sessionDate);

    long countByInstitutionIdAndStatus(Long institutionId, LectureSession.SessionStatus status);
}
