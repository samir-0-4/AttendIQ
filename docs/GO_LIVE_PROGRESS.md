# AttendIQ Go-Live Progress

**Updated:** 2026-12-13  
**Branch:** `v2-development`  

## Current release checkpoint

| Item | State | Evidence or dependency |
| --- | --- | --- |
| GitHub Actions rerun | Passed | All four jobs on `1bdadd0`, including OCR and Docker. [Run 49126682943](https://github.com/samir-0-4/RollWise/actions/runs/49126682943) |
| Sign-in recovery | Passed | Both live sign-in forms reached readiness in 144.15 seconds after natural Render idle, and the first demo student login returned `200`. The separate browser fault test verified the 12-probe limit and manual recovery. |
| Webcam retry fix | Live | Both Vercel frontends use `e9a1c19`. A failed or timed-out check-in closes the camera and requires a new challenge. All 13 frontend tests and all four GitHub jobs passed. [Run 49128059042](https://github.com/samir-0-4/RollWise/actions/runs/49128059042) |
| Brevo production email | Authentication required | Brevo opened at sign-in in connected Chrome. A verified sender and Render secret are needed before production institution registration, account activation, invitations, and reset delivery can be verified. |
| Backblaze B2 | Authentication required | Backblaze opened at sign-in. A private bucket and restricted key are needed for the real object lifecycle test. Production uploads are disabled. |
| Physical webcam | Participant required | Use authorized test accounts, an open test lecture, and consented participants. See the test procedure in the [live deployment audit](LIVE_DEPLOYMENT_AUDIT.md#consented-webcam-verification). |
| Groq Free | Authentication required | Groq opened at sign-in. Deterministic answers remain available while the production key is unset. |

## Deployment history

The original rollout below records earlier infrastructure and smoke checks. The [live deployment audit](LIVE_DEPLOYMENT_AUDIT.md) records the current verification results.

- [x] **Phase 1 — Repository & Deployment Config Audit**: Completed across `.env.example`, `docker-compose.yml`, all 3 Dockerfiles, `render.yaml`, `frontend/vercel.json`, `.github/workflows/ci.yml`, `application*.yml`, `StorageService.java`, `AccountMailService.java`, `face_engine.py`, and `SecurityConfig.java`.
- [!] **Phase 2 — Local Docker Verification (Deferred / Optional per User Instructions)**: `33 GiB` host disk space is now free; `docker compose config -q` validated cleanly, `.dockerignore` added for all 3 services, and cloud-hosted Docker builds selected for Go-Live without blocking on heavy local VM rebuilds.
- [x] **Phase 3 — Neon PostgreSQL Cloud Database (PROVISIONED & VERIFIED)**:
  - Provisioned free-tier Neon project **`AttendIQ`** (`red-queen-68099293`, region `aws-ap-southeast-1`, PostgreSQL `16`, `0.25-2` CU) with database `attendiq`.
  - Created isolated branches: `main` (production, zero dev seed data), `staging` (`br-icy-pond-bijakpr6`), and `demo` (`br-dry-king-biwy5t53`, isolated `ATQ-UNI` synthetic dataset).
  - Verified full Spring Boot integration suite (**22/22 passed**, Flyway `V1`–`V4`) over SSL/TLS against Neon `staging`.
  - Verified `APP_ENV=prod` (`DB_URL` pooled + `FLYWAY_DB_URL` direct) boot against Neon `main`: `/actuator/health` returned `200 {"status":"UP"}`.
  - Verified `APP_ENV=demo` (`COOKIE_SECURE=true` strong-secret enforcement + `ATQ-UNI` seeding) against Neon `demo`: `/actuator/health` returned `200 {"status":"UP"}`, `/swagger-ui.html` returned `404`.
- [x] **Phase 4 — Production Secrets Generated**: Generated independent random cryptographic keys (`JWT_SECRET` 96 hex chars, `BIOMETRIC_ENCRYPTION_KEY` 64 hex chars, `AI_SERVICE_TOKEN` 64 hex chars) into local `0600` scratch storage (never printed or committed).
- [!] **Phase 5 — Backblaze B2 Private Storage (Safeguarded with `STORAGE_TYPE=disabled`, Awaiting Provider Auth)**: `StorageService.java` AWS SigV4 path-style implementation and `STORAGE_TYPE=disabled` explicit `503` safeguard verified both locally (`22/22` tests) and live on Demo (`503` returned cleanly on multipart upload; no ephemeral container disk storage). Requires user sign-in/KYC on Backblaze B2 to provision the private `attendiq-documents` bucket and scoped key.
- [x] **Phase 6 — Render FastAPI AI Service (LIVE)**: Deployed `attendiq-ai-service` (`srv-dcf963etlv9c73cqaosg`, Free, Singapore) at `https://attendiq-ai-service.onrender.com` with baked YuNet + SFace ONNX weights (`APP_ENV=production`, `ALLOW_MOCK_AI=false`). Verified live `GET /health` (`200 {"status":"healthy"}`), authenticated `GET /status` (`model_version: "yunet_sface_onnx_v1"`, `onnx_models_loaded: true`, `ai_mode: "REAL"`, `cv2_available: true`, `401` when unauthenticated), `POST /api/v1/predictions/attendance` (`200`), `POST /api/v1/documents/ocr` (`200`, `tesseract_ocr_v1`), `POST /api/v1/faces/enroll` (blank PNG rejected with `"No face detected in sample #1."`), and backend proxy `GET /api/v1/recognition/ai-status`.
- [x] **Phase 7 — Render Spring Boot Backends (LIVE)**:
  - Fixed root-folder anchoring in `.gitignore` (`/storage/`, `/backend/storage/`) so `com.attendiq.storage` tracks and builds cleanly on Render.
  - Deployed Production Backend **`attendiq-backend`** (`srv-dcf9692vcj2c73cfatgg`, Free, Singapore) at `https://attendiq-backend-nzpl.onrender.com` wired to Neon `main` (`DB_URL` pooled + `FLYWAY_DB_URL` direct) with `APP_ENV=prod`: `/actuator/health` `200 {"status":"UP","groups":["liveness","readiness"]}`, `/swagger-ui.html` `404`, CORS verified for `https://attendiq-eight.vercel.app`.
  - Deployed Isolated Demo Backend **`attendiq-demo-backend`** (`srv-dcf969utlv9c73cqbba0`, Free, Singapore) at `https://attendiq-demo-backend.onrender.com` wired to Neon `demo` (`ATQ-UNI`) with `APP_ENV=demo` & `COOKIE_SECURE=true`: `/actuator/health` `200 {"status":"UP","groups":["liveness","readiness"]}`, `/swagger-ui.html` `404`, CORS verified for `https://attendiq-demo-six.vercel.app`.
  - Applied `JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -Xmx350m -Xms128m -XX:TieredStopAtLevel=1 -Dspring.jmx.enabled=false"`, cutting Render Free 0.1-vCPU startup from `237s` to `123s`.
- [!] **Phase 8 & 10 — Brevo Email & Groq Assistant (Safeguarded, Awaiting External Keys)**: `AccountMailService.java` supports `MAIL_PROVIDER=brevo`; awaiting verified Brevo sender/API key (`MAIL_ENABLED=false`, temporary-password onboarding preserved without bypassing email verification). `AssistantService.java` runs deterministic institutional responses while `GROQ_API_KEY` is unset.
- [x] **Phase 9 — Vercel Production & Isolated Demo Frontends (LIVE)**:
  - Fixed PWA Workbox `navigateFallback` in `frontend/vite.config.ts` (`/offline.html` -> `/index.html`) discovered during live browser testing so online deep-link routes & browser refreshes render the React SPA cleanly once the Service Worker activates.
  - Configured same-origin `/api/(.*)` rewrite in `frontend/vercel.json` so `HttpOnly` JWT & CSRF cookies stay strictly first-party (`SameSite=Lax`).
  - Deployed Production Frontend (**`attendiq`**) at `https://attendiq-eight.vercel.app` (`VITE_DEMO_URL=https://attendiq-demo-six.vercel.app`).
  - Deployed Isolated Demo Frontend (**`attendiq-demo`**) at `https://attendiq-demo-six.vercel.app` (`VITE_DEMO_MODE=true`).
- [x] **Phase 11–15 — Live Cloud Browser Verification & Documentation**: Executed `18/18` live Playwright Chromium checks directly across `https://attendiq-eight.vercel.app` and `https://attendiq-demo-six.vercel.app` (landing desktop/mobile, restricted `/register`, calculator, SPA route refresh, PWA active routing, all 4 demo roles, Neon DB reload persistence, Render AI proxy `yunet_sface_onnx_v1`, `@attendiq.dev` mutation guard, `503` disabled-storage guard, RBAC rejections, Teacher QR + Student duplicate-protected QR check-in, Student/Parent `70.0%` calculation parity, dark mode, mobile responsiveness). Hardware `getUserMedia` physical webcam capture remains deferred to physical camera testing.
