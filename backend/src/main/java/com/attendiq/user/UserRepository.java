package com.attendiq.user;

import com.attendiq.security.Role;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.Collection;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> lockByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = (select r.user.id from RefreshToken r where r.tokenHash = :tokenHash)")
    Optional<User> lockByRefreshTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = (select v.user.id from VerificationToken v where v.tokenHash = :tokenHash and v.tokenType = :type)")
    Optional<User> lockByVerificationToken(String tokenHash, VerificationToken.TokenType type);
    boolean existsByEmailIgnoreCase(String email);
    Page<User> findByInstitutionId(Long institutionId, Pageable pageable);
    Page<User> findByInstitutionIdAndRole(Long institutionId, Role role, Pageable pageable);
    Page<User> findByInstitutionIdAndFullNameContainingIgnoreCaseOrInstitutionIdAndEmailContainingIgnoreCase(
            Long inst1, String name, Long inst2, String email, Pageable pageable);
    long countByInstitutionIdAndRole(Long institutionId, Role role);

    @Query("""
        select u from User u where u.institution.id = :institutionId and (:role is null or u.role = :role)
        and (:query = '' or lower(u.fullName) like :pattern or lower(u.email) like :pattern)
        """)
    Page<User> searchDirectory(Long institutionId, Role role, String query, String pattern, Pageable pageable);

    @Query("""
        select u from User u left join Teacher t on t.user.id = u.id left join Student s on s.user.id = u.id
        where u.institution.id = :institutionId and u.role in :roles
          and (:query = '' or lower(u.fullName) like :pattern or lower(u.email) like :pattern
               or lower(t.employeeCode) like :pattern or lower(s.rollNumber) like :pattern
               or lower(s.admissionNumber) like :pattern)
          and (:departmentId is null or t.department.id = :departmentId or s.department.id = :departmentId)
          and (:allSections = true or exists (select e.id from StudentEnrollment e
                where e.institution.id = :institutionId and e.student.id = s.id
                  and e.classSection.id in :sectionIds and e.status = 'ACTIVE'))
          and (:status = 'ALL'
               or (:status = 'ACTIVE' and u.enabled = true and u.mustChangePassword = false and u.archived = false)
               or (:status = 'PENDING' and u.invitationPending = true and u.archived = false)
               or (:status = 'TEMPORARY' and u.enabled = true and u.mustChangePassword = true and u.archived = false)
               or (:status = 'DISABLED' and u.enabled = false and u.invitationPending = false and u.archived = false)
               or (:status = 'ARCHIVED' and u.archived = true)
               or (:status = 'REVIEW_REQUIRED' and u.membershipReviewStatus = :reviewRequired))
        """)
    Page<User> findPeople(Long institutionId, Collection<Role> roles, String query, String pattern,
                          Long departmentId, boolean allSections, Collection<Long> sectionIds, String status,
                          User.MembershipReviewStatus reviewRequired, Pageable pageable);
}
