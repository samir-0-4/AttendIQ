# AttendIQ Database Design & Operations

## Schema Overview

Managed via Flyway (`backend/src/main/resources/db/migration/V1__init_schema.sql`).

Key normalized domains:
- **Multi-Tenancy & Config:** `institutions`, `institution_settings`
- **Identity & Auth:** `users`, `refresh_tokens`, `verification_tokens`
- **Academics:** `departments`, `academic_years`, `semesters`, `courses`, `subjects`, `class_sections`, `classrooms`, `students`, `teachers`, `parents`, `parent_student_links`, `student_enrollments`, `teacher_assignments`
- **Timetable & Attendance 2.0:** `timetables`, `lecture_sessions`, `attendance_records` (unique `(lecture_session_id, student_id)` and idempotency key), `attendance_corrections`, `qr_challenges`, `qr_redemptions`
- **Biometrics & Excuses:** `biometric_consents`, `face_enrollments`, `face_embeddings` (AES-256-GCM encrypted), `liveness_challenges`, `attachments`, `excuse_requests`, `ocr_results`
- **Comms & Intelligence:** `holidays`, `announcements`, `notifications`, `notification_preferences`, `attendance_predictions`, `ai_inference_logs`, `audit_logs`

## Backup and Restore

```bash
# Logical backup (custom compressed format)
pg_dump -U "$DB_USER" -h localhost -Fc -f "attendiq_$(date +%Y%m%d_%H%M%S).dump" attendiq

# Restore into a fresh database
createdb -U "$DB_USER" attendiq_restored
pg_restore -U "$DB_USER" -d attendiq_restored --clean --if-exists attendiq_YYYYMMDD_HHMMSS.dump
```
