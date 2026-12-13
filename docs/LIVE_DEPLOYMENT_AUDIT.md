# AttendIQ Live Deployment Audit

**Audit Date:** 2026-12-13  
**Branch:** `v2-development`  

---

## 1. Live Cloud & Repository Readiness Matrix

| Layer | Configuration / Target | Verification Status | Observed Evidence & Notes |
| --- | --- | --- | --- |
| **Neon PostgreSQL (`AttendIQ`)** | `red-queen-68099293` (`aws-ap-southeast-1`, PG 16.16) | **LIVE & VERIFIED** | Branches: `main` (empty clean production schema V1–V4), `staging` (`22/22` SSL/TLS backend tests), `demo` (isolated `ATQ-UNI` synthetic dataset). |
| **FastAPI AI Service (Render Free)** | `https://attendiq-ai-service.onrender.com` (`srv-dcf963etlv9c73cqaosg`) | **LIVE & VERIFIED** | `/health` `200`; authenticated `/status` `200` (`yunet_sface_onnx_v1`, `onnx_models_loaded: true`, `cv2_available: true`, `ai_mode: REAL`, `401` unauthenticated); live OCR (`200`, `tesseract_ocr_v1`), prediction (`200`), blank-PNG non-face rejection verified. |
| **Spring Boot Production Backend (Render Free)** | `https://attendiq-backend-nzpl.onrender.com` (`srv-dcf9692vcj2c73cfatgg`) | **LIVE & VERIFIED** | `APP_ENV=prod`, `/actuator/health` `200 {"status":"UP"}`, `/swagger-ui.html` `404`, CORS verified for `https://attendiq-eight.vercel.app`, Flyway V1–V4 applied on Neon `main`. |
| **Spring Boot Isolated Demo Backend (Render Free)** | `https://attendiq-demo-backend.onrender.com` (`srv-dcf969utlv9c73cqbba0`) | **LIVE & VERIFIED** | `APP_ENV=demo`, `COOKIE_SECURE=true`, `/actuator/health` `200 {"status":"UP"}`, `/swagger-ui.html` `404`, CORS verified for `https://attendiq-demo-six.vercel.app`, Neon `demo` branch seeded cleanly. |
| **Vercel Production Frontend (Hobby)** | `https://attendiq-eight.vercel.app` (`samir3-0d8f/attendiq`) | **LIVE & VERIFIED** | Vite PWA (`navigateFallback: '/index.html'`), same-origin `/api/*` rewrite to `attendiq-backend-nzpl.onrender.com`, `VITE_DEMO_URL=https://attendiq-demo-six.vercel.app`. |
| **Vercel Isolated Demo Frontend (Hobby)** | `https://attendiq-demo-six.vercel.app` (`samir3-0d8f/attendiq-demo`) | **LIVE & VERIFIED** | `VITE_DEMO_MODE=true`, same-origin `/api/*` rewrite to `attendiq-demo-backend.onrender.com`, `18/18` live Playwright browser checks passed across Production + Demo. |
| **Backblaze B2 Object Storage** | `STORAGE_TYPE=disabled` fallback active | **EXTERNAL AUTH REQUIRED** | Private bucket `attendiq-documents` requires Backblaze B2 account login/KYC; disabled-storage `503` verified live so uploads are never lost on ephemeral Render disks. |
| **Brevo HTTPS Email** | `MAIL_ENABLED=false` fallback active | **EXTERNAL AUTH REQUIRED** | `AccountMailService` supports `MAIL_PROVIDER=brevo`; awaiting verified Brevo sender & `MAIL_API_KEY`. Temporary-password onboarding remains functional; email verification is never bypassed. |
| **Groq Free-Tier LLM** | Deterministic assistant active | **OPTIONAL KEY UNSET** | Optional `GROQ_API_KEY`; live Assistant (`/assistant`) verified serving role-scoped deterministic institutional responses. |
| **Docker Compose Stack** | `docker-compose.yml`, 3 Dockerfiles + `.dockerignore` | **CLOUD BUILT / LOCAL OPTIONAL** | Render cloud Docker builds succeeded across all 3 containers; host disk space is `33 GiB` and local Docker Desktop verification remains optional. |

---

## 2. Exact Verified Cloud URLs

- **GitHub Repository:** `https://github.com/samir-0-4/RollWise` (branch: `v2-development`)
- **Live Vercel Production App:** `https://attendiq-eight.vercel.app`
- **Live Vercel Isolated Demo App:** `https://attendiq-demo-six.vercel.app`
- **Live Render Production Backend:** `https://attendiq-backend-nzpl.onrender.com` (`/actuator/health` -> `200`)
- **Live Render Demo Backend:** `https://attendiq-demo-backend.onrender.com` (`/actuator/health` -> `200`)
- **Live Render FastAPI AI Service:** `https://attendiq-ai-service.onrender.com` (`/health` -> `200`)
- **Production Swagger UI:** Intentionally disabled (`404 Not Found`); local Swagger available in `dev`/`docker` at `http://localhost:8080/swagger-ui.html`

---

## 3. Hosting Cost, Quotas & Operational Notes

1. **Total Hosting Cost:** ₹0 / \$0 (`Neon Free`, `Render Free`, `Vercel Hobby`). No billing or paid plans activated.
2. **Render Free Tier Behavior:** Instances (512 MB RAM / 0.1 vCPU, Singapore) sleep after 15 minutes of inactivity. `-XX:TieredStopAtLevel=1 -Dspring.jmx.enabled=false` reduced backend cold JVM startup from ~237s to ~123s; warm `/actuator/health` responds in ~0.2s, and the frontend displays `ColdStartBanner` + retries transient `502/503/504` `GET`s once.
3. **Same-Origin First-Party Cookies:** Both Vercel apps proxy `/api/(.*)` cleanly to their respective Render backends in `frontend/vercel.json`, keeping `HttpOnly` JWT tokens and `XSRF-TOKEN` cookies first-party (`SameSite=Lax`).
4. **Hardware Biometric Scope:** Live FastAPI `yunet_sface_onnx_v1` (`REAL`) inference and non-face rejection are verified via backend proxy and direct API calls; interactive `getUserMedia` camera capture requires a physical webcam in a user browser.
