package com.attendiq.excuse;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExcuseRequestRepository extends JpaRepository<ExcuseRequest, Long> {

    @EntityGraph(attributePaths = {"student", "student.user", "attachment", "lectureSession", "lectureSession.subject"})
    List<ExcuseRequest> findByStudentIdOrderByCreatedAtDesc(Long studentId);

    @EntityGraph(attributePaths = {"student", "student.user", "attachment", "lectureSession", "lectureSession.subject"})
    Page<ExcuseRequest> findByInstitutionIdOrderByCreatedAtDesc(Long institutionId, Pageable pageable);

    @EntityGraph(attributePaths = {"student", "student.user", "attachment", "lectureSession", "lectureSession.subject"})
    Page<ExcuseRequest> findByInstitutionIdAndStatusOrderByCreatedAtDesc(Long institutionId, ExcuseRequest.ExcuseStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"student", "student.user", "attachment", "lectureSession", "lectureSession.subject"})
    @Query("""
            select e from ExcuseRequest e
            where e.institution.id = :institutionId
              and (:status is null or e.status = :status)
              and (
                   (e.lectureSession is not null and e.lectureSession.teacher.id = :teacherId)
                   or exists (
                       select 1 from StudentEnrollment se
                       where se.student.id = e.student.id
                         and se.institution.id = :institutionId
                         and se.status = 'ACTIVE'
                         and se.classSection.id in :sectionIds
                   )
              )
            order by e.createdAt desc
            """)
    Page<ExcuseRequest> findTeacherScoped(Long institutionId, Long teacherId, Collection<Long> sectionIds,
                                          ExcuseRequest.ExcuseStatus status, Pageable pageable);

    Optional<ExcuseRequest> findByIdAndInstitutionId(Long id, Long institutionId);

    Optional<ExcuseRequest> findByAttachmentIdAndInstitutionId(Long attachmentId, Long institutionId);

    boolean existsByStudentIdAndLectureSessionIdAndStatusIn(Long studentId, Long lectureSessionId, Collection<ExcuseRequest.ExcuseStatus> statuses);
}
