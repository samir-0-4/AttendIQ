# Migration Guide: RollWise (v1) to AttendIQ (v2)

## Overview

Legacy `RollWise` stored calendar-day attendance against `(student_id, date)` with mixed `users`/`students`/`teacher`/`teachers` tables. AttendIQ v2 introduces normalized multi-institution tables and lecture-session attendance via Flyway `V1__init_schema.sql`.

## Non-Destructive Data Migration Steps

1. **Back up the legacy database first:**
   ```bash
   pg_dump -U postgres -Fc -f rollwise_pre_v2_backup.dump attendance_system
   ```
2. **Initialize the AttendIQ v2 database** by starting the Spring Boot backend once (Flyway runs `V1__init_schema.sql`).
3. **Map legacy records into v2 tables** (run inside a transaction after creating a target institution, default department, and default legacy `class_section` / `subject` / `lecture_session` per legacy date):
   - Legacy `users` -> `users` (keep existing `$2a$` BCrypt hashes verbatim!).
   - Legacy `students` -> `students` + `student_enrollments`.
   - Legacy `teacher` / `teachers` -> `teachers`.
   - Legacy `attendance` -> create one legacy migration `lecture_sessions` row per distinct `(date, teacher_id)` and insert `attendance_records` with `ON CONFLICT (lecture_session_id, student_id) DO NOTHING`.
   - Legacy `holiday` -> `holidays` (`ON CONFLICT DO NOTHING`).
   - Legacy `emergency` -> `announcements` with `severity = 'EMERGENCY'`.
   - Legacy `student_face_data` -> require fresh student biometric consent (`biometric_consents`) and re-enrollment using the v2 encrypted AES-GCM format (legacy plain JSON vectors should not be reused without consent).
4. **Verify row counts and application health** before retiring the legacy database. Never drop legacy tables automatically.
