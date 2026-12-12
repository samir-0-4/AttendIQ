package com.attendiq.parent;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ParentStudentLinkRepository extends JpaRepository<ParentStudentLink, Long> {

    @EntityGraph(attributePaths = {"student", "student.user", "student.department"})
    List<ParentStudentLink> findByParentIdAndAuthorizedTrueAndConsentGrantedByStudentTrue(Long parentId);

    @EntityGraph(attributePaths = {"parent", "parent.user"})
    List<ParentStudentLink> findByStudentId(Long studentId);

    @EntityGraph(attributePaths = {"parent", "parent.user", "student", "student.user"})
    List<ParentStudentLink> findByInstitutionId(Long institutionId);

    Optional<ParentStudentLink> findByParentIdAndStudentId(Long parentId, Long studentId);

    boolean existsByParentIdAndStudentIdAndAuthorizedTrueAndConsentGrantedByStudentTrue(Long parentId, Long studentId);
}
