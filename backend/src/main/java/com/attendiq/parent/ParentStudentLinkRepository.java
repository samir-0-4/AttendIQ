package com.attendiq.parent;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ParentStudentLinkRepository extends JpaRepository<ParentStudentLink, Long> {

    @EntityGraph(attributePaths = {"student", "student.user", "student.department"})
    @Query("""
            select l from ParentStudentLink l where l.parent.id = :parentId and l.authorized = true
            and l.consentGrantedByStudent = true and l.institution.id = l.parent.institution.id
            and l.institution.id = l.student.institution.id
            """)
    List<ParentStudentLink> findByParentIdAndAuthorizedTrueAndConsentGrantedByStudentTrue(Long parentId);

    @EntityGraph(attributePaths = {"parent", "parent.user"})
    List<ParentStudentLink> findByStudentId(Long studentId);

    @EntityGraph(attributePaths = {"parent", "parent.user", "student", "student.user"})
    List<ParentStudentLink> findByInstitutionId(Long institutionId);

    @EntityGraph(attributePaths = {"parent", "parent.user", "student", "student.user"})
    List<ParentStudentLink> findByInstitutionIdAndParentId(Long institutionId, Long parentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from ParentStudentLink l where l.id = :id")
    Optional<ParentStudentLink> lockById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ParentStudentLink> findByParentIdAndStudentId(Long parentId, Long studentId);

    boolean existsByParentIdAndStudentIdAndAuthorizedTrueAndConsentGrantedByStudentTrue(Long parentId, Long studentId);
}
