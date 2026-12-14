# Student Guide

## 1. Account Activation & Academic Placement
Students receive accounts from their Institution Administrator (or a teacher explicitly permitted to onboard students for their section). Your department, program, semester, class section, subjects, and timetable are assigned automatically by your institution and cannot be edited by students.
- Open your `/activate-account` invitation link to set a password, **or** sign in with a temporary password and set a permanent password on `/change-temporary-password`.

## 2. Student Dashboard (`/student`)
- View overall weighted attendance, subject-wise progress bars, semester selector (historical semesters remain accessible), today's/upcoming lectures, and explainable risk forecast (`LOW`, `MODERATE`, `HIGH`, `CRITICAL`).
- Click **Request Correction** on an attendance record from a closed lecture to dispute a status (`PENDING` -> faculty review).

## 3. Checking In (`/student/checkin`)
Check-in is available only while a lecture for your enrolled section is `OPEN` (not cancelled, not closed, and not a holiday):
- **Dynamic QR (Always Available):** Scan your teacher's live rotating QR with your device camera or paste the current session token manually.
- **Live Face Check-In (Opt-In Only):** Only available after granting biometric consent and enrolling face samples. Requires completing a live server-issued challenge (`BLINK`, `HEAD_LEFT`, `HEAD_RIGHT`) against your enrolled template.

## 4. Biometrics, Privacy & Guardian Access (`/student/biometrics`)
- **Biometric Consent:** Facial recognition is strictly optional. Grant or revoke consent and delete stored encrypted face embeddings at any time without losing QR or manual attendance eligibility. Enroll using your webcam or uploaded photos.
- **Guardian Access:** View parents/guardians linked by your administrator and explicitly grant or withdraw consent for them to see your attendance summaries. Guardians never receive access to biometric data, medical excuse files, or assistant chats.

## 5. Excuse Letters (`/excuses`)
- Submit an absence excuse linked to an optional lecture session or date range, select a category, add an explanation, and optionally attach `.jpg`, `.png`, or `.pdf` evidence.
- Respond to teacher clarification requests (`CLARIFICATION_REQUIRED`), or click **Withdraw Request** while a request is still `PENDING`, `ON_HOLD`, or awaiting clarification.

## 6. Attendance Calculator & Assistant (`/calculator`, `/assistant`)
- **Calculator:** Preloads your conducted/weighted attended counts and actual remaining scheduled lectures so you can test recovery scenarios (`ceil((target * total - attended) / (1 - target))`).
- **AI Assistant:** Ask questions about your verified attendance percentage, lowest subject, tomorrow's lectures, or excuse statuses using read-only deterministic calculations.
