# AttendIQ — Complete User Guide (From Scratch)

**Tagline:** Intelligent Attendance. Smarter Education.

This guide walks you through setting up and operating **AttendIQ** end-to-end **exclusively through the web interface**—no Swagger, Postman, or SQL tools required.

---

## 1. Quick Start

### Demo Workspace (`dev` / `demo` profiles)
If seeded development or demonstration accounts are active, sign in at `/login` (`ATQ-UNI` — *AttendIQ Institute of Technology*):

| Role | Email | Password |
|---|---|---|
| **Admin** | `admin@attendiq.dev` | `AttendIQ@2026` |
| **Teacher** | `teacher@attendiq.dev` | `AttendIQ@2026` |
| **Student** | `student@attendiq.dev` | `AttendIQ@2026` |
| **Parent** | `parent@attendiq.dev` | `AttendIQ@2026` |

*(Public production deployments disable seeded dev/demo accounts by default unless `demo` mode is explicitly configured.)*

> **Signing Out & Navigation Shortcuts**  
> Click **Sign Out** in the **top-right header** (next to your name and role) or at the **bottom of the left sidebar** / mobile drawer. Press **`Cmd + K`** (macOS) or **`Ctrl + K`** (Windows/Linux) inside the workspace for the Command Palette, and toggle Light/Dark mode via the header icon.

---

## 2. Setting Up a New Institution From Scratch

### Step 1 — Register Your Institution & First Administrator
1. Open **`/register`** (or click **Create Institution** on the landing page).
2. Complete the form: Administrator full name, email, password + confirmation (8–72 characters), Institution name, Institution type (`College`, `University`, `School`, `Training center`, `Other`), optional unique Institution code, timezone, and Privacy Policy / Terms acceptance.
3. Open the verification email link (`/verify-email`) and confirm your password.
4. Sign in at **`/login`**. You are redirected automatically to **`/admin/setup`** (**Campus Setup Wizard**).

*(Teachers, students, and parents never self-register publicly; they receive invitations or one-time temporary passwords issued by an administrator.)*

### Step 2 — Complete the 9-Step Campus Setup Wizard (`/admin/setup`)
Progress saves automatically on the server so you can resume at any time:
1. **Institution Profile:** Confirm campus identity, timezone, address, contact email/phone, and optional logo URL.
2. **Academic Year:** Create your active academic year with start and end dates.
3. **Attendance Policies:** Set minimum attendance %, late/excused credit weights, check-in windows, QR rotation interval, automatic closure policy, delegated teacher student-onboarding toggle, admin MFA policy, and biometric/document retention days.
4. **Departments & Programs:** Add academic departments and degree/diploma programs.
5. **Semesters & Subjects:** Define terms within the active academic year and add subjects with codes and credits.
6. **Classrooms & Class Sections:** Configure room capacities/buildings and create class sections linked to departments, programs, and semesters.
7. **Teachers & Students (Optional in Wizard):** Add staff, assign teachers to subjects/sections, add or import students, and enroll them.
8. **Timetable (Optional in Wizard):** Create conflict-checked weekly timetable slots and generate lecture sessions.
9. **Review & Launch:** Verify every required academic prerequisite is satisfied and complete setup to unlock `/admin`.

All academic entities also remain fully manageable afterward in the Admin sidebar under **Academic management** (`/admin/academic/academic-years`, `departments`, `courses`, `semesters`, `subjects`, `classrooms`, `class-sections`) and **People** (`/admin/teachers`, `/admin/students`, `/admin/parents`, `/admin/invitations`, `/admin/academic/teacher-assignments`, `/admin/academic/student-enrollments`).

### Step 3 — Teacher, Student & Parent Onboarding (`/admin/teachers`, `/admin/students`, `/admin/parents`)
- **Email Invitation:** Sends a single-use expiring `/activate-account` token so the user chooses their own password.
- **Temporary Password (no-SMTP fallback):** Generates a secure one-time password shown **once** with a copyable credential summary; the user is forced onto `/change-temporary-password` on first login before seeing any dashboard.
- **Bulk Student Import:** Under **People -> Students -> Import students**, download the `.csv` or `.xlsx` template, preview row-by-row validation (duplicate emails, duplicate roll numbers, invalid dates), and confirm valid rows.
- **Semester Promotion & Transfers:** Use **People -> Student Enrollments** to enroll, transfer, or promote eligible cohorts to a new semester while preserving all previous semester enrollments and historical attendance.
- **Guardian Links:** Add parent/guardian links under **People -> Parents** and verify relationships; students also control sharing consent under **Biometrics & Privacy -> Guardian Attendance Access**.

### Step 4 — Running Classes, Attendance, Excuses & Reports
- **Timetable & Sessions (`/timetable`):** Admins schedule conflict-checked recurring slots and click **Generate Sessions** (automatically skipping declared holidays). Admins or the assigned teacher open/close lecture sessions.
- **Take Attendance (`/teacher/attendance`):** Mark roster manually (existing `PRESENT` attendance is protected), display rotating **Dynamic QR**, preview & import **Excel (`.xlsx`)** rosters, or capture/upload a **Classroom Photo** for teacher-confirmed face matching.
- **Student Check-In (`/student/checkin`) & Biometrics (`/student/biometrics`):** Students check in during `OPEN` lectures via **Dynamic QR** or opt-in **Live Face + Liveness** (`BLINK` / `HEAD_LEFT` / `HEAD_RIGHT`), and can grant/revoke biometric or guardian consent anytime.
- **Excuse Letters (`/excuses`):** Students select an optional affected lecture session or date range, upload evidence (`.jpg`/`.png`/`.pdf`), respond to clarifications, or withdraw open requests; assigned teachers review OCR advisory analysis and approve/reject excuses without overwriting existing `PRESENT` records.
- **Reports, Alerts, Calculator & Assistant:** Export **CSV / Excel / PDF** reports (`/reports`), declare holidays & announcements (`/alerts`), compute recovery plans (`/calculator`), and query read-only metrics via the **AI Assistant** (`/assistant`).

---

## Role-Specific & Technical Guides
- [Administrator Guide](ADMIN_GUIDE.md) · [Teacher Guide](TEACHER_GUIDE.md) · [Student Guide](STUDENT_GUIDE.md) · [Parent Guide](PARENT_GUIDE.md)
- [Account Management](ACCOUNT_MANAGEMENT.md) · [Role Permissions](ROLE_PERMISSIONS.md) · [Security](SECURITY.md) · [Deployment](DEPLOYMENT.md)
