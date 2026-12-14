package com.attendiq.student;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;

public interface StudentEnrollmentRepository extends JpaRepository<StudentEnrollment, Long> {

    @EntityGraph(attributePaths = {"student", "student.user", "classSection"})
    List<StudentEnrollment> findByClassSectionIdAndStatus(Long classSectionId, String status);

    @EntityGraph(attributePaths = {"classSection", "classSection.department"})
    List<StudentEnrollment> findByStudentIdAndStatus(Long studentId, String status);

    boolean existsByStudentIdAndClassSectionIdAndStatus(Long studentId, Long classSectionId, String status);

    @EntityGraph(attributePaths = {"classSection", "classSection.department"})
    List<StudentEnrollment> findByStudentIdAndInstitutionId(Long studentId, Long institutionId);

    @EntityGraph(attributePaths = {"student", "student.user", "classSection", "classSection.semester", "classSection.course"})
    List<StudentEnrollment> findByInstitutionIdOrderByEnrolledAtDesc(Long institutionId);

    @EntityGraph(attributePaths = {"student", "student.user", "classSection"})
    @Query("""
            select e from StudentEnrollment e where e.institution.id = :institutionId and e.classSection.id = :sectionId
            and (e.status = 'ACTIVE' or e.effectiveTo is not null)
            and (e.effectiveFrom is null or e.effectiveFrom <= :date)
            and (e.effectiveTo is null or e.effectiveTo >= :date)
            and e.id = (select max(candidate.id) from StudentEnrollment candidate
                where candidate.institution.id = e.institution.id and candidate.classSection.id = e.classSection.id
                and candidate.student.id = e.student.id
                and (candidate.status = 'ACTIVE' or candidate.effectiveTo is not null)
                and (candidate.effectiveFrom is null or candidate.effectiveFrom <= :date)
                and (candidate.effectiveTo is null or candidate.effectiveTo >= :date))
            """)
    List<StudentEnrollment> findEffectiveRoster(Long institutionId, Long sectionId, LocalDate date);

    @Query("""
            select count(e) > 0 from StudentEnrollment e where e.institution.id = :institutionId
            and e.student.id = :studentId and e.classSection.id = :sectionId
            and (e.status = 'ACTIVE' or e.effectiveTo is not null)
            and (e.effectiveFrom is null or e.effectiveFrom <= :date)
            and (e.effectiveTo is null or e.effectiveTo >= :date)
            """)
    boolean isEnrolledOn(Long institutionId, Long studentId, Long sectionId, LocalDate date);

    boolean existsByInstitutionIdAndClassSectionIdAndStatus(Long institutionId, Long classSectionId, String status);
}
