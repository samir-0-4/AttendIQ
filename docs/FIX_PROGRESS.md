# AttendIQ Fix Progress

## Baseline Audit (2026-12-12)

| Priority | Finding | Initial Verification |
| --- | --- | --- |
| Critical | Public signup accepted staff and student roles against an existing institution code. Existing account provenance needed verification. | Verified `AuthPages.tsx` and `AuthService.java`. |
| Critical | Staff authorization gaps existed across attendance, excuse reviews, private attachments, and WebSocket subscriptions. | Audited controllers, repositories, and `WebSocketConfig`. |
| Critical | Frontend `App.tsx` did not mount routes for the Campus Setup Wizard, Academic Management CRUD modules, People Management, temporary password change, or email/account activation. | Verified `App.tsx` vs `AppLayout.tsx` and bundle output. |
| Critical | Three Spring Boot integration tests failed when `AttendIQIntegrationTest` mutated JVM global `TimeZone.setDefault("UTC")` mid-suite. | Observed surefire failure logs in `AcademicSetupIntegrationTest` and `AttendIQIntegrationTest`. |
| High | Excuse review & attachment download allowed any teacher in an institution to access other sections' requests and private files, lacked withdrawal, and passed `allowOverridePresent=true` on session excuses. | Audited `ExcuseController`, `ExcuseService`, `AttachmentController`, and `ExcusesPage`. |
| High | `AssistantService` hardcoded 20 remaining lectures instead of using `summary.remainingLectures()` and weighted credit, and included teacher comments in LLM context. | Audited `AssistantService.java`. |
| High | Storage supported local filesystem only; deployment lacked `vercel.json`, `render.yaml`, dynamic `$PORT` Docker commands, cross-origin `SameSite` config, and safe `demo` profile. | Audited `StorageService`, `Dockerfile`s, and Spring configs. |

---

## Implemented Fixes & Verification

### 1. Registration, Account Lifecycle & Auth Routing
- **Implemented:** Public `/register` restricted strictly to new Institution + first Administrator with email verification (`InstitutionRegistrationService`); controlled Staff/Student/Parent onboarding (`PeopleController` / `PeopleService`) with single-use hashed invitation tokens and one-time temporary passwords (`mustChangePassword`).
- **Fixed:** Mounted `/verify-email`, `/activate-account`, `/change-temporary-password`, `/privacy`, `/terms`, `/admin/setup`, `/admin/academic/:module`, `/admin/teachers`, `/admin/students`, `/admin/parents`, `/admin/invitations`, and `/teacher/student-management` in `frontend/src/App.tsx`. Added `campusSetupCompleted` and `demoMode` flags to `UserProfileDto` so first-time admins redirect to `/admin/setup`.
- **Verified:** `AccountOnboardingIntegrationTest` and `mvn test` pass.

### 2. Campus Setup Wizard, Academic CRUD & Role Dashboards
- **Implemented:** 9-step resumable Campus Setup Wizard, 9 academic CRUD modules (`AcademicManager.tsx`), bulk student CSV/XLSX template download + row preview + import, teacher assignment effective dates, and semester promotion with historical preservation.
- **Fixed:** Replaced legacy `AdminManagePage` with `/admin/teachers` redirect and upgraded `AdminPages.tsx` (`AdminDashboard` setup banner & empty states; `AdminSettingsPage` integrating `InstitutionProfileCard` + `AttendancePoliciesCard` + AI health + audit logs). Added pending excuses & assigned subject/section summary to `TeacherDashboard`, first-login guide + webcam enrollment + Guardian Access consent toggles to `StudentPages.tsx`, and top-right header Sign Out button in `AppLayout.tsx`.
- **Verified:** `AcademicSetupIntegrationTest`, Vitest `App.test.tsx` + `academic.test.tsx` (6/6), ESLint, and `vite build` pass.

### 3. Attendance, Excuses, Attachments & AI Assistant Security
- **Fixed Test Suite & Timezone Stability:** Removed global `TimeZone.setDefault(UTC)` mutation from `AttendIQIntegrationTest.java`; all 18 baseline tests now pass reliably in non-UTC host timezones.
- **Fixed Excuse & Attachment Scoping:** Restricted teacher `listForReview`, `review`, and `AttachmentController.download` strictly to students in the teacher's active assigned sections or owned lecture sessions (`403 Forbidden` otherwise). Blocked duplicate session excuses (`409 Conflict`), preserved existing `PRESENT` attendance (`allowOverridePresent = false`), added `POST /api/v1/excuses/{id}/withdraw` (`WITHDRAWN` status + UI action), and added affected lecture selector + advisory disclaimer in `ExcusesPage.tsx`.
- **Fixed AI Assistant:** `AssistantService` now uses `summary.weightedAttended()`, actual `summary.remainingLectures()`, institutional timezone dates, and redacts raw comments from external Groq prompts.
- **Verified:** `MultiTenantSecurityIntegrationTest` verified cross-tenant denial (`404`), unrelated teacher `403` on excuses/attachments, parent `403` without student consent & on private documents, `PRESENT` protection, withdrawal, and deterministic assistant output (`19/19` Maven tests pass).

### 4. Production Storage, Demo Profile & Cloud Deployment (Vercel + Render + Neon)
- **Implemented:** S3-compatible AWS SigV4 REST upload/download in `StorageService.java` (`STORAGE_TYPE=s3|local`), safe public `demo` profile (`application-demo.yml`, locking shared `@attendiq.dev` passwords/MFA and disabling mail), `frontend/vercel.json`, `render.yaml`, dynamic `${PORT}` in `backend/Dockerfile` & `ai-service/Dockerfile`, `VITE_API_BASE_URL` support in `api.ts`, and configurable `COOKIE_SAME_SITE`.

---

## Remaining / External Verification Notes
- Full live Docker Compose build (`docker compose up --build`), Neon PostgreSQL cloud deploy, Vercel/Render remote deploys, and external S3/Groq/SMTP credentials cannot be executed inside this offline local verification pass without external secrets and a running Docker daemon.
- Real camera hardware and live browser Playwright suite were not run against external remote infrastructure; `frontend/e2e/attendiq.spec.ts` is updated and ready to execute against a live local/staging stack.
