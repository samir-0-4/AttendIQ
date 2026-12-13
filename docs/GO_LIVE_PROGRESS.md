# AttendIQ Go-Live Progress

**Updated:** 2026-12-13  
**Branch:** `v2-development`  

## Phase Status Tracker

- [x] **Phase 1 — Repository & Deployment Config Audit**: Completed across `.env.example`, `docker-compose.yml`, all 3 Dockerfiles, `render.yaml`, `frontend/vercel.json`, `.github/workflows/ci.yml`, `application*.yml`, `StorageService.java`, `AccountMailService.java`, `face_engine.py`, and `SecurityConfig.java`.
- [!] **Phase 2 — Local Docker Verification (Deferred / Optional per User Instructions)**: `33 GiB` host disk space is now free; `docker compose config -q` validated cleanly, `.dockerignore` added for all 3 services, and cloud-hosted Docker builds selected for Go-Live without blocking on heavy local VM rebuilds.
- [x] **Phase 3 — Neon PostgreSQL Cloud Database (PROVISIONED & VERIFIED)**:
  - Provisioned free-tier Neon project **`AttendIQ`** (`red-queen-68099293`, region `aws-ap-southeast-1`, PostgreSQL `16`, `0.25-2` CU) with database `attendiq`.
  - Created isolated branches: `main` (production, zero dev seed data), `staging` (`br-icy-pond-bijakpr6`), and `demo` (`br-dry-king-biwy5t53`, isolated `ATQ-UNI` synthetic dataset).
  - Verified full Spring Boot integration suite (**22/22 passed**, Flyway `V1`–`V4`) over SSL/TLS against Neon `staging`.
  - Verified `APP_ENV=prod` (`DB_URL` pooled + `FLYWAY_DB_URL` direct) boot against Neon `main`: `/actuator/health` returned `200 {"status":"UP"}`.
  - Verified `APP_ENV=demo` (`COOKIE_SECURE=true` strong-secret enforcement + `ATQ-UNI` seeding) against Neon `demo`: `/actuator/health` returned `200 {"status":"UP"}`, `/swagger-ui.html` returned `404`.
- [x] **Phase 4 — Production Secrets Generated**: Generated independent random cryptographic keys (`JWT_SECRET` 96 hex chars, `BIOMETRIC_ENCRYPTION_KEY` 64 hex chars, `AI_SERVICE_TOKEN` 64 hex chars) into local `0600` scratch storage (never printed or committed).
- [!] **Phase 5 — Backblaze B2 Private Storage (Awaiting Provider Auth)**: `StorageService.java` AWS SigV4 path-style implementation and `STORAGE_TYPE=disabled` safeguard verified (`22/22` tests). Requires Backblaze B2 login / restricted bucket key setup (`attendiq-documents`).
- [!] **Phase 6 & 7 — Render Deployments (Awaiting Render Auth)**: Installed Render CLI (`v2.43.0`) and updated `render.yaml` (`region: singapore`, `FLYWAY_DB_URL`, HTTPS `AI_SERVICE_URL`). `render login` waiting for user approval (`https://dashboard.render.com/device-authorization/FCLR-CWDJ-RHZA-PEH9`).
- [!] **Phase 8 & 10 — Brevo Email & Groq Assistant (Code Ready, Awaiting API Keys)**: `AccountMailService.java` supports `MAIL_PROVIDER=brevo` (`https://api.brevo.com/v3/smtp/email`) and `AssistantService.java` supports optional `GROQ_API_KEY`; awaiting authenticated Brevo/Groq provider setup.
- [ ] **Phase 9 — Vercel Production Deploy**: Vercel CLI authenticated (`samiralam04`, team `samir3-0d8f`); ready to configure same-origin API routing and deploy immediately once Render backend URL is live.
- [ ] **Phase 11–15 — Live Verification & Final URL Report**: Pending Render + Vercel deployment URLs.
