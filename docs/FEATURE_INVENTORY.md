# AttendIQ — Feature Inventory (Baseline Audit)

Status definitions:
- **Implemented:** Code exists and performs the intended end-to-end behavior.
- **Partially Implemented:** Core pieces exist, but broken edge cases, missing auth, or inconsistent schemas prevent reliable operation.
- **Broken:** Fails at runtime or compile/render time due to missing dependencies, wrong queries, or invalid mappings.
- **Missing:** Required for AttendIQ v2; does not exist in `RollWise`.

| Category | Feature | Baseline Status | Evidence & Findings |
|---|---|---|---|
| **Auth & RBAC** | User registration (Admin/Teacher/Student) | Partially Implemented | `RegisterServlet` hashes with BCrypt, but hardcodes admin backdoor and mixes `UserService` student/attendance auto-inserts. |
| | Login & session management | Partially Implemented | `LoginServlet` uses BCrypt + HttpSession, but `StudentServlet` & `system_status.jsp` expect mismatched session keys (`studentId`, `user`). |
| | Parent role & linking | Missing | Only `parents(id, parent_email)` email list exists; no Parent login or dashboard. |
| | Password reset, email verification, MFA, lockout | Missing | Not present. |
| **User Management** | Student CRUD & class assignment | Partially Implemented | `StudentServlet` / `StudentDAO` work partially; `addStudent` hardcodes `"password123"`; edit button in `manage-student.jsp` has no handler. |
| | Teacher CRUD | Broken / Inconsistent | Split across `teacher` (`TeacherServlet`), `teachers` (`AdminServlet`), and `users` (`TeacherDAO`). |
| **Attendance Core** | Manual daily attendance | Partially Implemented | `AttendanceServlet` works for teachers, preserves `Present` in `AttendanceDAO` (though `AttendanceServlet` itself overwrites `Present` if status differs!). |
| | Excel attendance upload | Partially Implemented | `UploadExcelServlet` parses `.xlsx`, but uses hardcoded DB credentials, lacks auth, and bypasses `Present` protection. |
| | Lecture / session-based attendance | Missing | Only single `(student_id, date)` model exists. |
| | Attendance correction workflow | Missing | No student request / teacher approval flow. |
| | Dynamic QR attendance | Missing | Not present. |
| **AI & Biometrics** | Face enrollment | Partially Implemented | `FaceEnrollmentServlet` + `/enroll-face`; lacks auth, multi-sample quality checks, consent tracking, and fails without `face_recognition` (falls back to mock). |
| | Live face attendance + blink liveness | Partially Implemented | `LiveAttendanceServlet` + `/verify-live-student`; single-frame EAR blink is trivially spoofable, no challenge-response or replay protection. |
| | Anti-spoofing (print/screen/replay) | Missing | Not present. |
| | Classroom photo batch recognition | Partially Implemented | `ClassroomAttendanceServlet` + `/recognize-class`; marks out-of-frame students `Absent`, lacks bounding-box preview/confirmation. |
| | Real-time classroom camera recognition | Missing | Not present. |
| **Academics & Timetable** | Institutions, departments, courses, subjects | Missing | Only flat `classes(id, class_name)` table exists. |
| | Timetable & lecture session generation | Missing | Not present. |
| **Excuse Letters** | Student submission & OCR | Partially Implemented | `ExcuseLetterServlet` + `/process-excuse`; crashes on PDFs, keyword-only classifier, insecure webroot file storage. |
| | Teacher review (Approve/Reject/Hold/Clarify) | Partially Implemented | Approve/Reject/Hold exist in `dashboard-teacher.jsp`, but `handleReview` lacks auth and `TODO` for updating attendance is unimplemented. |
| **Analytics & AI** | Attendance percentage & reports | Broken / Partial | `ReportServlet` returns raw unescaped HTML and crashes on `users.name` (column is `username`); `dashboard-teacher.jsp` fails to compile due to missing `Gson`. |
| | Predictive risk radar | Partially Implemented | `AttendanceRiskService` computes 4-week heuristic, coupled to broken JSP. |
| | Attendance calculator | Missing | Not present. |
| | AI conversational assistant | Missing | Not present. |
| **Comms & Ops** | Holiday & emergency management | Partially Implemented | `HolidayServlet` & `EmergencyServlet` work with DB + `EmailNotifier`, but lack auth and use hardcoded/placeholder SMTP credentials. |
| | Email & in-app/WebSocket notifications | Partially Implemented | Hardcoded Gmail SMTP in `util/SMSService.java`; Fast2SMS placeholder; no in-app or WebSocket notifications. |
| | Audit logs | Partially Implemented | `AuditLogDAO` logs some face/self-attendance events; not integrated across auth, admin, or attendance edits. |
| | System health status | Broken | `system_status.jsp` checks `session.getAttribute("user")` which is never set. |
| **Frontend & Infra** | Modern React PWA UI | Missing | Legacy Bootstrap/JSP pages only. |
| | Flyway migrations, Docker, CI/CD, Tests | Missing | Zero tests, no Dockerfiles, no CI, no Flyway. |
