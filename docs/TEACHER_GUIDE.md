# Teacher Guide

## 1. Account Activation & Sign In
Teachers are onboarded by an **Institution Administrator** (never via public self-registration):
- **Email Invitation:** Open the single-use `/activate-account` link from your email and choose a personal password.
- **Temporary Password:** Sign in at `/login` with the temporary password provided privately by your administrator; you are immediately directed to `/change-temporary-password` before accessing `/teacher`.

## 2. Teaching Console (`/teacher`)
Your dashboard displays:
- **Today's & Upcoming Assigned Lectures** (strictly scoped to your active teacher assignments)
- **Open Sessions**, **Pending Excuses**, **Pending Corrections**, and **At-Risk Students** in your classes
- **Assigned Subjects & Class Sections**

## 3. Taking Attendance (`/teacher/attendance`)
Only the assigned teacher (or institution administrator) can open, record attendance for, or close a lecture session:
1. Open **Take Attendance** and select your session.
2. Click **Open Session** when class begins (within your institution's configured early-opening window).
3. Record attendance using any supported method:
   - **Manual Roster:** Search students by name/roll number, mark individual or unmarked students (`PRESENT`, `LATE`, `ABSENT`, `EXCUSED`), review timestamps and existing `PRESENT` protection (manual override confirmation required).
   - **Dynamic Rotating QR:** Display a rotating HMAC-signed token with live countdown (`QrCode` scanner or manual token fallback for students). Closing the session invalidates active QR tokens immediately.
   - **Excel Import (`.xlsx`):** Download the roster-bound template, preview valid/invalid/duplicate/unknown rows, and import only valid rows.
   - **Classroom Photo AI:** Upload or capture a classroom image, review face bounding detections and confidence scores against enrolled section students only, and confirm selected matches. Out-of-frame students are never marked absent automatically.
4. Click **Close Session** when finished; if any students remain unmarked, confirm whether to finalize according to institution policy or review the roster first.

## 4. Reviewing Excuses & Corrections (`/excuses`, `/teacher/attendance`)
- **Excuse Requests:** You see and can review only requests submitted for your lecture sessions or students enrolled in your assigned sections (`Approve`, `Reject`, `Hold`, `Request Clarification`). Automated OCR summaries and mismatch flags are advisory only and never authenticate documents. Approving an excuse never overwrites an existing `PRESENT` record.
- **Attendance Corrections:** Approve or reject correction requests submitted for closed lectures in your classes with a required decision reason.

## 5. Student Management (Delegated Permission Only)
If your administrator enables **Teacher student onboarding** in institution settings and grants permission on your teacher profile, **Student Management** (`/teacher/student-management`) appears in your sidebar, strictly limited to students in your currently assigned active sections. Teachers cannot create admins, other teachers, or parents, and cannot edit campus-wide timetables or settings.
