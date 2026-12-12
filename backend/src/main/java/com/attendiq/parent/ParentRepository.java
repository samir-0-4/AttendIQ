package com.attendiq.parent;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ParentRepository extends JpaRepository<Parent, Long> {
    @EntityGraph(attributePaths = {"user"})
    Optional<Parent> findByUserId(Long userId);

    @EntityGraph(attributePaths = {"user"})
    Optional<Parent> findByIdAndInstitutionId(Long id, Long institutionId);

    @EntityGraph(attributePaths = {"user"})
    Page<Parent> findByInstitutionId(Long institutionId, Pageable pageable);
}
