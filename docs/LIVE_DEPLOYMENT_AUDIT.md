# AttendIQ Live Deployment Audit

**Audit Date:** 2026-12-13  
**Branch:** `v2-development`  

---

## 1. Local & Repository Readiness Matrix

| Layer | Configuration File(s) | Verification Status | Notes |
| --- | --- | --- | --- |
| **PostgreSQL + Flyway** | `V1__initial_schema.sql` .. `V4__account_lifecycle_and_campus_setup.sql` | **VERIFIED** | Executed cleanly on empty PostgreSQL 14.17 (`attendiq_pg_test` and `attendiq_e2e_empty`). `22/22` backend tests passed directly against PostgreSQL. |
| **Spring Boot Production Profile** | `application-prod.yml`, `ProductionConfigValidator.java`, `RestClientConfig.java`, `application.yml` | **VERIFIED** | Confirmed fail-fast rejection of weak/missing `JWT_SECRET`; confirmed clean boot (`200 {"status":"UP"}` on `/actuator/health`, `404` on `/swagger-ui.html`, scheme-less `hostport` normalization, `COOKIE_SAME_SITE` binding). |
| **FastAPI AI Service** | `ai-service/Dockerfile`, `ai-service/app/main.py` | **VERIFIED (Local)** | `pytest` (`6/6`), `ruff` (`0` issues), live `/status` (`cv2_available: true`, `ai_available: true`, `ai_mode: REAL`, `opencv_haar_descriptor_v1`), `/documents/analyze` OCR verified under Spring Boot orchestration. |
| **React TypeScript PWA** | `frontend/vercel.json`, `frontend/vite.config.ts`, `frontend/Dockerfile` | **VERIFIED (Local Build & E2E)** | `npm run lint` (`0` errors), `npm test` (`6/6`), `npm run build` cleanly built `dist/` + service worker; Playwright E2E verified rendered desktop & mobile routes. |
| **Docker Compose Stack** | `docker-compose.yml`, all 3 Dockerfiles | **CONFIG VALIDATED / RUNTIME BLOCKED** | `docker compose config` succeeded; `docker compose up --build` could not run because Docker Desktop daemon is not started on the host. |
| **Git / GitHub Remote** | `.gitignore`, `.github/workflows/ci.yml` | **VERIFIED** | `origin` (`https://github.com/samir-0-4/RollWise.git`) reachable cleanly via `git ls-remote`; `.env`, `storage/`, `node_modules/`, and `target/` ignored cleanly. |
| **Vercel CLI** | `frontend/vercel.json` | **LOGGED IN (NOT DEPLOYED)** | `vercel whoami` confirmed CLI logged in as `samiralam04`. Frontend is intentionally not deployed to a public URL yet because live Render backend URL + Neon DB URL do not exist yet. |
| **Neon & Render Accounts** | `render.yaml`, `.env.example` | **EXTERNAL CREDENTIALS REQUIRED** | `neonctl` and `render` CLI tools are not installed/authenticated; no free-tier cloud databases or services have been provisioned autonomously. |

---

## 2. Exact Verified Cloud / Local URLs

- **GitHub Repository:** `https://github.com/samir-0-4/RollWise` (current development branch: `v2-development`)
- **Live Vercel URL:** Not provisioned yet (awaiting Render backend URL)
- **Live Render Backend URL:** Not provisioned yet (awaiting Neon PostgreSQL + Render deploy)
- **Live Render AI Service URL:** Not provisioned yet (awaiting Render deploy)
- **Production Swagger UI:** Intentionally disabled in `prod` (`404 Not Found`); local Swagger available in `dev`/`docker` at `http://localhost:8080/swagger-ui.html`

---

## 3. Hosting Constraints & Same-Origin Guidance

1. **Render Free Tier Cold Starts & RAM:** Render Free instances sleep after 15 minutes (~30–60s cold start) and cap RAM at 512 MB. `render.yaml` applies `-XX:MaxRAMPercentage=75.0 -Xmx350m -Xms128m` to Spring Boot and `--workers 1` to Uvicorn OpenCV.
2. **Cross-Site Cookie Policies:** When Vercel (`*.vercel.app`) calls Render (`*.onrender.com`) directly, modern browsers with strict third-party cookie blocking (Safari ITP, Chrome Incognito) can drop `SameSite=None` cookies unless you either:
   - **Recommended:** Add a Vercel rewrite in `frontend/vercel.json` forwarding `/api/(.*)` and `/ws/(.*)` to `https://<your-render-backend>.onrender.com/...` so authentication cookies are **same-origin** (`COOKIE_SAME_SITE=Lax`), OR
   - Set `COOKIE_SECURE=true`, `COOKIE_SAME_SITE=None`, and `FRONTEND_URL=https://<your-vercel-app>.vercel.app`.
3. **Ephemeral Filesystems:** Render container disks reset on redeploy; configure Cloudflare R2 / S3 (`STORAGE_TYPE=s3`) before accepting real production document uploads.
