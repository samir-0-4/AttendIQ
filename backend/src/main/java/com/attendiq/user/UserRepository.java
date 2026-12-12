package com.attendiq.user;

import com.attendiq.security.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    Page<User> findByInstitutionId(Long institutionId, Pageable pageable);
    Page<User> findByInstitutionIdAndRole(Long institutionId, Role role, Pageable pageable);
    Page<User> findByInstitutionIdAndFullNameContainingIgnoreCaseOrInstitutionIdAndEmailContainingIgnoreCase(
            Long inst1, String name, Long inst2, String email, Pageable pageable);
    long countByInstitutionIdAndRole(Long institutionId, Role role);
}
