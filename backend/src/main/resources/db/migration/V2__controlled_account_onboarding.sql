ALTER TABLE institutions ADD COLUMN institution_type VARCHAR(32) NOT NULL DEFAULT 'OTHER';
ALTER TABLE institution_settings ADD COLUMN teacher_student_onboarding_enabled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE users ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN invitation_pending BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN password_access_ready BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE users ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN session_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN membership_review_status VARCHAR(32) NOT NULL DEFAULT 'REVIEW_REQUIRED';
ALTER TABLE users ADD CONSTRAINT users_membership_review_status_check
    CHECK (membership_review_status IN ('REVIEW_REQUIRED', 'VERIFIED'));

-- Keep all legacy accounts and historical activity. Admin-created accounts can be
-- distinguished from public registrations only when their creation audit exists.
UPDATE users u SET membership_review_status = 'VERIFIED'
WHERE u.role = 'ADMIN' OR EXISTS (
    SELECT 1 FROM audit_logs a WHERE a.institution_id = u.institution_id
    AND a.action = 'USER_CREATED' AND a.outcome = 'SUCCESS'
    AND a.resource_type = 'USER' AND a.resource_id = CAST(u.id AS VARCHAR)
);

ALTER TABLE teachers ADD COLUMN employment_status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE teachers ADD COLUMN student_management_allowed BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE students ADD COLUMN admission_number VARCHAR(64);
ALTER TABLE students ADD COLUMN admission_date DATE;
ALTER TABLE students ADD COLUMN enrollment_status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE students ADD CONSTRAINT students_institution_admission_number_unique UNIQUE (institution_id, admission_number);
ALTER TABLE parent_student_links ALTER COLUMN authorized SET DEFAULT FALSE;
ALTER TABLE parent_student_links ALTER COLUMN consent_granted_by_student SET DEFAULT FALSE;

-- A default-true legacy link does not demonstrate explicit student consent.
UPDATE parent_student_links p SET consent_granted_by_student = FALSE
WHERE p.consent_granted_by_student = TRUE AND NOT EXISTS (
    SELECT 1 FROM audit_logs a WHERE a.institution_id = p.institution_id
    AND a.action = 'PARENT_CONSENT_UPDATED' AND a.outcome = 'SUCCESS' AND a.details = 'Student consent=true'
    AND a.resource_type = 'PARENT_STUDENT_LINK' AND a.resource_id = CAST(p.id AS VARCHAR)
);

CREATE TABLE institution_registration_requests (
    id BIGSERIAL PRIMARY KEY,
    full_name VARCHAR(150) NOT NULL,
    email VARCHAR(200) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    institution_name VARCHAR(200) NOT NULL,
    institution_code VARCHAR(64) NOT NULL,
    institution_type VARCHAR(32) NOT NULL,
    timezone VARCHAR(64) NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    terms_accepted_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_registration_requests_expiry ON institution_registration_requests(expires_at);
CREATE INDEX idx_verification_tokens_user_type ON verification_tokens(user_id, token_type);
