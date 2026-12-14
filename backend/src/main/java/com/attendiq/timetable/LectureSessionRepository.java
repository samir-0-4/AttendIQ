package com.attendiq.timetable;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LectureSessionRepository extends JpaRepository<LectureSession, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from LectureSession s where s.id = :id and s.institution.id = :institutionId")
    Optional<LectureSession> lockByIdAndInstitutionId(Long id, Long institutionId);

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

    @EntityGraph(attributePaths = {"classSection", "subject", "teacher", "teacher.user"})
    List<LectureSession> findByInstitutionIdAndClassSectionIdInAndSessionDateGreaterThanEqualAndStatusIn(
            Long institutionId, List<Long> sectionIds, LocalDate firstDate, Collection<LectureSession.SessionStatus> statuses);

    boolean existsByTimetableIdAndGeneratedForDate(Long timetableId, LocalDate generatedForDate);

    boolean existsByInstitutionIdAndClassSectionIdAndStatusIn(
            Long institutionId, Long sectionId, Collection<LectureSession.SessionStatus> statuses);

    boolean existsByInstitutionIdAndSubjectIdAndStatusIn(
            Long institutionId, Long subjectId, Collection<LectureSession.SessionStatus> statuses);

    boolean existsByInstitutionIdAndClassroomIdAndStatusIn(
            Long institutionId, Long classroomId, Collection<LectureSession.SessionStatus> statuses);

    List<LectureSession> findByInstitutionIdAndSessionDateAndStatusNot(
            Long institutionId, LocalDate sessionDate, LectureSession.SessionStatus status);

    @Query("""
            select s.id as sessionId, s.institution.id as institutionId
            from LectureSession s, InstitutionSettings policy
            where s.institution.id = policy.institution.id and policy.autoCloseSessions = true
            and s.status = :status and s.sessionDate <= :latestDate
            """)
    List<AutoCloseCandidate> findAutoCloseCandidates(LectureSession.SessionStatus status, LocalDate latestDate);

    interface AutoCloseCandidate {
        Long getSessionId();
        Long getInstitutionId();
    }

    long countByInstitutionIdAndStatus(Long institutionId, LectureSession.SessionStatus status);
}
