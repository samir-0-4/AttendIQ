# AttendIQ End-to-End Verification Report

**Branch:** `v2-development`  
**Verification Environment:** Isolated empty PostgreSQL 14.17 database (`attendiq_e2e_empty`), Spring Boot 3.4.2 (`e2e` profile), FastAPI + OpenCV + Tesseract AI service, local Python SMTP capture sink, Vite + React frontend (`http://127.0.0.1:5173`), Playwright 1.56 / Chromium Headless Shell (`159.0.8154.6`) across desktop (`1280x720`) and mobile (`Pixel 7`).

---

## 1. Playwright Execution Summary

Command:
```bash
npx --prefix frontend playwright test --config=frontend/playwright.config.ts --reporter=list
```

- **Total test slots (2 projects x 3 specs):** 6
- **Passed:** 4 (0 failures)
- **Skipped:** 2 (viewport-filtered: full multi-role desktop lifecycle skipped on `mobile-chrome`; mobile viewport overflow spec skipped on `desktop-chrome`)
- **Failed:** 0

---

## 2. Verified Browser Journeys

| Scenario | Browser Coverage | Database / Services | Result |
| --- | --- | --- | --- |
| Public landing, calculator redirect, auth redirect, restricted `/register` (no Student/Teacher/Parent roles) | Desktop + Mobile Chrome | Vite + Spring Boot | **PASSED** |
| Institution A admin registration + real SMTP email verification (`/verify-email`) | Desktop Chrome | PostgreSQL + SMTP sink | **PASSED** |
| Forced redirect to 9-step Campus Setup Wizard (`Step 1`..`9`) -> completion -> `/admin` | Desktop Chrome | PostgreSQL (`Flyway V1-V4`) | **PASSED** |
| Nested route hard reload (`/admin/academic/subjects`), Dark/Light theme toggle, desktop horizontal overflow check | Desktop Chrome | Browser + Spring Boot | **PASSED** |
| Admin creates Teacher (`TEMPORARY_PASSWORD` -> one-time credential box) + Assigns Teacher to `CS101` / `CSE-1A` | Desktop Chrome | PostgreSQL + Spring Boot | **PASSED** |
| Admin creates Student (`EMAIL_INVITATION` -> activation URL extracted from SMTP inbox) | Desktop Chrome | PostgreSQL + SMTP sink | **PASSED** |
| Admin creates Parent (`TEMPORARY_PASSWORD`) + links verified Parent-Student guardian relationship | Desktop Chrome | PostgreSQL + Spring Boot | **PASSED** |
| Admin creates Timetable slot (matching UTC weekday) + generates 14 days of Lecture Sessions | Desktop Chrome | PostgreSQL + Spring Boot | **PASSED** |
| Teacher first login -> forced `/change-temporary-password` -> re-login -> RBAC denial on `/admin/settings` | Desktop Chrome | Spring Boot Security | **PASSED** |
| Teacher opens session -> Classroom Photo AI guard (`No enrolled face embeddings`) + Excel template `.xlsx` download & POI preview + 4-part signed Dynamic QR generation | Desktop Chrome | FastAPI `/status` + POI + Spring Boot | **PASSED** |
| Student activates invite -> dashboard academic placement (`CSE-1A`) -> Dynamic QR check-in + replay rejection | Desktop Chrome | PostgreSQL + Spring Boot | **PASSED** |
| Student grants Parent viewing consent -> submits PNG excuse letter (`OCR` + advisory disclaimer) -> withdraws request -> Calculator check | Desktop Chrome | FastAPI OCR + Spring Boot | **PASSED** |
| Teacher reviews Manual Roster -> closes session -> Reports page + CSV / XLSX / PDF export (`HTTP 200`) -> Student, AI Assistant (`100.0%`), and Parent (`100.0%`) consistency check | Desktop Chrome | PostgreSQL + Spring Boot | **PASSED** |
| Institution B registration -> verify zero cross-tenant data visibility on `/admin/teachers` and `/admin/students` | Desktop Chrome | PostgreSQL Tenant Isolation | **PASSED** |
| Mobile viewport (`Pixel 7`) landing responsiveness + zero horizontal overflow | Mobile Chrome | Vite + Chromium | **PASSED** |

---

## 3. Issues Discovered & Fixed During E2E + Production Verification

1. **Playwright E2E screenshot output path (`frontend/e2e/attendiq.spec.ts`)**: Used `../docs/screenshots` relative to workspace `cwd` instead of `frontend/`, attempting writes outside the repository. Fixed using `import.meta.url` to resolve `docs/screenshots/`.
2. **Same-Origin Proxy Fallback (`frontend/src/services/api.ts`)**: Used `import.meta.env?.VITE_API_BASE_URL || ''` so Node-side Playwright evaluation doesn't fail on `import.meta.env`.
3. **Render `hostport` URL Normalization (`backend/src/main/java/com/attendiq/config/RestClientConfig.java`)**: Automatically prepends `http://` when `AI_SERVICE_URL` uses Render's scheme-less `hostport` syntax.
4. **`COOKIE_SAME_SITE` Property Binding (`backend/src/main/resources/application.yml`)**: Explicitly bound `attendiq.cookie-same-site: ${COOKIE_SAME_SITE:Lax}` so cross-origin `None` settings in `render.yaml` take effect cleanly.
5. **Production `/actuator/health` Mail Check (`backend/src/main/resources/application-prod.yml`)**: Scoped `management.health.mail.enabled: ${MAIL_ENABLED:false}` so Render health checks return `200 UP` instead of `503 DOWN` when SMTP is disabled.
6. **Disabled Swagger Resource 404 (`backend/src/main/java/com/attendiq/common/GlobalExceptionHandler.java`)**: Mapped `NoResourceFoundException` to HTTP `404` instead of falling through to `500` when Swagger UI is disabled in `prod`.

---

## 4. Visual Artifacts

Screenshots inspected directly in `docs/screenshots/`:
- `docs/screenshots/landing-desktop.png`
- `docs/screenshots/setup-wizard.png`
- `docs/screenshots/teacher-qr.png`
- `docs/screenshots/student-dashboard.png`
- `docs/screenshots/mobile-landing.png`

---

## 5. Hardware & External Scope Distinction

- **Simulated vs. Hardware Webcam:** File uploads and token paste tests verified end-to-end backend/FastAPI workflows without live camera hardware access (`navigator.mediaDevices.getUserMedia` requires HTTPS/localhost browser permission with physical hardware).
- **Live Cloud Hosting:** E2E tests verified against local PostgreSQL 14.17, Spring Boot, FastAPI, and Vite; live Render/Neon/Vercel URLs remain pending user cloud provisioning.
