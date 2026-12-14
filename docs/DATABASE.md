# AttendIQ Database Design & Operations

## Schema & Flyway Migrations

Managed via versioned Flyway migrations in `backend/src/main/resources/db/migration/` (`spring.jpa.hibernate.ddl-auto=validate`):

- **`V1__init_schema.sql`:** Core normalized schema covering multi-institution tenancy (`institutions`, `institution_settings`), auth (`users`, `refresh_tokens`, `verification_tokens`), academic entities (`departments`, `academic_years`, `semesters`, `courses`, `subjects`, `class_sections`, `classrooms`, `students`, `teachers`, `parents`, `parent_student_links`, `student_enrollments`, `teacher_assignments`), timetable & attendance 2.0 (`timetables`, `lecture_sessions`, `attendance_records` with unique `(lecture_session_id, student_id)` and idempotency keys, `attendance_corrections`, `qr_challenges`, `qr_redemptions`), biometrics & excuses (`biometric_consents`, `face_enrollments`, `face_embeddings`, `liveness_challenges`, `attachments`, `excuse_requests`, `ocr_results`), communications & intelligence (`holidays`, `announcements`, `notifications`, `notification_preferences`, `attendance_predictions`, `ai_inference_logs`, `audit_logs`).
- **`V2__controlled_account_onboarding.sql`:** Institution profile & onboarding wizard tracking columns (`institution_type`, `address`, `contact_email`, `contact_phone`, `logo_url`, `campus_setup_step`, `campus_setup_completed_at`), user lifecycle & membership review flags, student/teacher metadata, and guardian relationship consent enhancements.
- **`V3__academic_management.sql`:** Archival flags, program duration/semester counts, effective-dated teacher assignments and student enrollments, active enrollment uniqueness guards, and academic audit triggers/columns.
- **`V4__attendance_integrity.sql`:** Immutable timetable generation date keys and unique constraints preventing duplicate session generation under concurrent requests, attendance calculation/finalization integrity fields, and policy columns (`allow_parent_excuse_view`, `finalize_unmarked_as_absent`, etc.).

## PostgreSQL & Neon Production Configuration

- **Local Development:** PostgreSQL 14+ (via Docker Compose or local cluster). `DevDataSeeder` seeds `ATQ-UNI` synthetic data only under `dev` or `demo` profiles (`@Profile({"dev", "demo"})`).
- **Production (Neon PostgreSQL):** Configure `DB_URL` with `?sslmode=require` and bounded pool sizing (`DB_POOL_SIZE=5` default in `application-prod.yml`). Restarting or redeploying preserves all institutional data.

## Backup and Restore

```bash
# Logical backup (custom compressed format)
pg_dump -U "$DB_USER" -h "$DB_HOST" -Fc -f "attendiq_$(date +%Y%m%d_%H%M%S).dump" attendiq

# Restore into a fresh database
createdb -U "$DB_USER" attendiq_restored
pg_restore -U "$DB_USER" -d attendiq_restored --clean --if-exists attendiq_YYYYMMDD_HHMMSS.dump
```
