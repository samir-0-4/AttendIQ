package com.attendiq.auth;

import com.attendiq.institution.Institution;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "institution_registration_requests")
class InstitutionRegistration {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "full_name", nullable = false, length = 150)
    String fullName;

    @Column(nullable = false, unique = true, length = 200)
    String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    String passwordHash;

    @Column(name = "institution_name", nullable = false, length = 200)
    String institutionName;

    @Column(name = "institution_code", nullable = false, length = 64)
    String institutionCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "institution_type", nullable = false, length = 32)
    Institution.Type institutionType;

    @Column(nullable = false, length = 64)
    String timezone;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    String tokenHash;

    @Column(name = "expires_at", nullable = false)
    Instant expiresAt;

    @Column(name = "terms_accepted_at", nullable = false)
    Instant termsAcceptedAt;
}
