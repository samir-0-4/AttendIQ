# AttendIQ — Phase 0 Project Audit (`RollWise` Legacy Codebase)

**Audit Date:** 2026-12-12  
**Branch:** `v2-development`  
**Source Audited:** `RollWise` (`pom.xml`, `src/main/java/com/attendance/**`, `src/main/webapp/**`, `python_services/**`, `src/main/resources/ai-config.properties`)

---

## 1. Executive Summary

The existing repository (`StudentAttendanceManagementSystem` / `RollWise`) is a Java 8 Servlet/JSP monolith backed by PostgreSQL (raw JDBC) and an optional Python Flask AI service. While the core Java classes compile cleanly (`mvn compile` succeeds across 46 source files), there are **no automated tests** (`src/test/` does not exist), multiple **critical security vulnerabilities** (hardcoded credentials, plaintext password paths, missing authorization checks, unescaped JSP output), **schema/ID inconsistencies** across DAOs and JSPs, and **non-functional AI dependencies** (`face_recognition` / `dlib` missing on the host environment, causing fallback to mock mode).

---

## 2. Build & Runtime Verification

| Check | Command | Outcome | Notes |
|---|---|---|---|
| Maven Compile | `mvn compile` | **PASS** (1.32s) | Compiles 46 `.java` files on Java 23 targeting 1.8; deprecation warning in `PythonAIService.java`. |
| Maven Test | `mvn test` | **NO TESTS** | `src/test/` does not exist. |
| JSP Runtime Check | Static inspection | **BROKEN** | `dashboard-teacher.jsp:378` uses `com.google.gson.Gson`, which is not declared in `pom.xml`. |
| `web.xml` Mapping | Static inspection | **BROKEN** | Maps `/attendancePage` to `/pages/attendance.jsp` (file does not exist). Uses Jakarta EE 5.0 XSD while servlets import `javax.servlet.*`. |
| Python AI Service | `python_services/python_service.log` | **DEGRADED (MOCK)** | `No module named 'face_recognition'` (`cmake`/`dlib` absent). Running in mock mode. |

---

## 3. Existing Database Schema (Reconstructed from SQL Queries)

There is no schema migration script or `schema.sql` in the repository. The inferred tables from DAOs, Servlets, and JSPs are:

1. **`users`** — `(id, username, email, password, role, phone?, parent_phone?)`
   - *Inconsistency:* `UserDAO.addUser` inserts `name`, whereas `getUserById`, `UserService`, `StudentDAO`, and JSPs select `username`. `TeacherDAO` selects `name, phone, subject` from `users`.
2. **`classes`** — `(id, class_name)`
3. **`students`** — `(id, user_id, roll_number, class_id, student_email)`
   - *Bug:* `UserService.registerUser` forces `students.id = users.id`, whereas `StudentDAO.addStudent` uses serial auto-increment. Attendance queries interchangeably pass `users.id` and `students.id`.
4. **`teacher` / `teachers`** — Two different table names are queried:
   - `teacher (id, name, email, phone, subject, username, password)` in `TeacherDAO`, `TeacherServlet`, `LoginServlet`, `dashboard-admin.jsp`.
   - `teachers (id, name, email)` in `AdminServlet`.
5. **`parents`** — `(id, parent_email)`
6. **`attendance`** — `(id, student_id, date, status, recorded_at, teacher_id, parent_email_id, parent_email?)`
   - Calendar-day unique constraint `(student_id, date)` with `ON CONFLICT ... WHERE attendance.status != 'Present' OR EXCLUDED.status = 'Present'`.
7. **`student_face_data`** — `(student_id, face_encoding, encoding_model_version)`
8. **`excuse_requests`** — `(id, student_id, document_path, extracted_text, category, confidence, recommendation, status, absence_date, reason, teacher_id, created_at)`
9. **`holiday`** — `(id, date, reason)`
10. **`emergency`** — `(id, title, description, date)`
11. **`attendance_audit_log`** — `(student_id, action, details, actor_role, action_result)`

---

## 4. Security & Privacy Findings

### Critical
1. **Hardcoded SMTP Credentials:** `src/main/java/com/attendance/util/SMSService.java` lines 9–10 contain a hardcoded personal Gmail address and App Password.
2. **Hardcoded Database Credentials:** `DBConnection.java` (`postgres` / `mark47`) and `UploadExcelServlet.java` (`attendance_system` / `mark47`).
3. **Hardcoded Admin Backdoor:** `RegisterServlet.java` lines 51–54 allow admin registration only with hardcoded `"admin@gmail.com"` / `"admin123"`.
4. **Plaintext Password Storage/Checks:** `StudentDAO.addStudent()` inserts literal `"password123"`. `UserDAO.validateUser()`, `UserService.validateUser()`, and `TeacherDAO.validateTeacher()` query plaintext `password = ?`.
5. **Unauthenticated & Unauthorized Endpoints:**
   - `AdminServlet`, `EmergencyServlet`, `HolidayServlet`, `UploadExcelServlet`, and `FaceEnrollmentServlet` perform no session or role validation.
   - `ExcuseLetterServlet.handleReview` accepts `teacher_id` directly from request parameters without verifying session role (`IDOR`/privilege escalation).
   - `ClassroomAttendanceServlet` falls back to `teacherId = 1` if unauthenticated.
6. **Public Exposure of Uploaded Excuse Documents:** `ExcuseLetterServlet` writes files inside the servlet webroot (`uploads/excuses/...`) using `getFileName(filePart)` without sanitizing path traversal or restricting downloads.
7. **Unauthenticated AI Service:** Flask service on `:5000` has no shared secret/auth token, and in mock mode returns `verified: true` and marks every student in the class present.

### High / Medium
8. **XSS Vulnerabilities:** `dashboard-teacher.jsp`, `manage-teachers.jsp`, `emergency.jsp`, and `ReportServlet` render unescaped database values directly into HTML.
9. **No CSRF Protection:** All mutating POST forms and AJAX endpoints lack CSRF tokens.
10. **Session/Connection Anti-patterns:**
    - `DBConnectionListener` stores a single shared `java.sql.Connection` in `ServletContext`, which is not thread-safe and breaks if Postgres drops idle connections.
    - Session attributes are inconsistent (`userId` vs `studentId` in `StudentServlet`, `user` vs `email`/`role` in `system_status.jsp`, `"Student"` vs `"student"` case sensitivity in `dashboard-student.jsp` and `ReportServlet`).
11. **Biometric & Liveness Weaknesses:**
    - Single-frame EAR (`< 0.22`) blink detection accepts static photos of closed eyes and has no challenge-response or replay protection.
    - No biometric consent tracking or deletion workflow.

---

## 5. Business Logic & Architectural Debt

- **Calendar-day attendance model:** Only one record per `(student_id, date)` exists; students cannot have per-lecture/per-subject attendance.
- **Classroom photo auto-absent bug:** `ClassroomAttendanceServlet` marks every student in `classStudents` who was not detected in the photo as `Absent`, penalizing students outside camera view.
- **OCR PDF gap:** `dashboard-student.jsp` allows `.pdf` uploads, but `app.py` uses `PIL.Image.open(file.stream)` which crashes on PDFs.
- **Unused / Duplicated Code:**
  - `hibernate-core` and `google-api-client` in `pom.xml` are unused.
  - `com.attendance.service.SMSService` (Fast2SMS placeholder) vs `com.attendance.util.SMSService` (Gmail SMTP).
  - `EmailNotifier` vs `util.SMSService` duplicate SMTP logic.
  - `AttendanceRiskService` computes heuristic risk scores inside JSP rendering.

---

## 6. Safe Migration & Rollback Strategy

1. **Git Isolation:** All modernization work occurs on branch `v2-development`; `master` preserves the original `RollWise` snapshot verbatim.
2. **Non-Destructive Coexistence During Migration:** Keep legacy `src/` and `python_services/` intact until the new `backend/`, `ai-service/`, and `frontend/` stacks pass build, unit, integration, and verification checks.
3. **Backward-Compatible Database Strategy:** Flyway migrations (`V1__...`) will establish the clean normalized schema in a dedicated/upgraded database while providing documented SQL migration scripts (`docs/MIGRATION.md`) to map legacy `users`, `students`, `teacher`, `attendance`, `student_face_data`, `excuse_requests`, `holiday`, and `emergency` rows without dropping legacy tables.
4. **Rollback:** Because `master` is untouched and legacy data is never auto-dropped, rolling back requires only checking out `master` or restoring the pre-migration `pg_dump`.
