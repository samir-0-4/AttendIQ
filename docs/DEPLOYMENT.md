# AttendIQ Deployment Guide

Complete instructions for running AttendIQ locally via Docker Compose or deploying to Neon PostgreSQL, Render, S3/R2, and Vercel.

---

## 1. Local Docker Compose Deployment

Ensure Docker Desktop is running on your workstation, then start the full 4-container stack (`postgres`, `mailpit`, `ai-service`, `backend`, `frontend`):

```bash
cp .env.example .env
# Edit .env with local development settings
docker compose config
docker compose up --build -d
docker compose ps
```

- **Frontend PWA (Nginx):** `http://localhost:3000`
- **Spring Boot Backend & Swagger UI (`dev`):** `http://localhost:8080/swagger-ui.html`
- **FastAPI AI Service Health:** `http://localhost:8000/health`
- **Mailpit Dev Email Inbox:** `http://localhost:8025`

---

## 2. Production Cloud Provisioning Order

See [PRODUCTION_ENVIRONMENT.md](PRODUCTION_ENVIRONMENT.md) for the exact variable contract across every service.

### Step A — Neon PostgreSQL Database

1. Create a Neon project (PostgreSQL 16+) and keep a separate `test` branch for staging migrations before migrating `main`.
2. Copy the JDBC connection string (`jdbc:postgresql://<host>/<db>?sslmode=require`), role, and password.
3. On startup (`APP_ENV=prod`), Flyway runs `V1__initial_schema.sql` through `V4__account_lifecycle_and_campus_setup.sql` automatically without resetting existing institutional records.

### Step B — S3 / Cloudflare R2 Private Object Storage

1. Create a private bucket (public access disabled) so excuse medical documents and uploads persist across backend restarts.
2. Generate scoped keys and configure `STORAGE_TYPE=s3`, `STORAGE_ENDPOINT`, `STORAGE_BUCKET`, `STORAGE_REGION`, `STORAGE_ACCESS_KEY`, and `STORAGE_SECRET_KEY`.

### Step C — Render (`backend` + `ai-service` via `render.yaml`)

1. Connect the GitHub repository (`samir-0-4/RollWise`) in Render via **New Blueprint Instance** using root `render.yaml`.
2. Provision:
   - `attendiq-ai-service` (`ai-service/Dockerfile`, `APP_ENV=production`, `ALLOW_MOCK_AI=false`, `/health`)
   - `attendiq-backend` (`backend/Dockerfile`, `APP_ENV=prod`, `/actuator/health`, `-Xmx350m -Xms128m`)
3. Set all `sync: false` secrets in Render (`DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `BIOMETRIC_ENCRYPTION_KEY`, `AI_SERVICE_TOKEN`, `FRONTEND_URL`, `STORAGE_*`, and optional `GROQ_API_KEY` / SMTP settings).
4. Render injects `attendiq-ai-service`'s `hostport` into `AI_SERVICE_URL`; `RestClientConfig` normalizes scheme-less `hostport` values automatically with `http://`.

### Step D — Vercel (`frontend/`)

1. Import the GitHub repository in Vercel with:
   - **Root Directory:** `frontend`
   - **Framework Preset:** `Vite`
   - **Install Command:** `npm ci`
   - **Build Command:** `npm run build`
   - **Output Directory:** `dist`
2. **Cookie-Reliable Routing (Recommended):** Before shipping to browsers with strict third-party cookie blocking, either:
   - Add `/api/(.*)` and `/ws/(.*)` rewrites in `frontend/vercel.json` pointing to `https://<your-render-backend>.onrender.com/api/$1` and set `VITE_API_BASE_URL=""` with `COOKIE_SAME_SITE=Lax`, OR
   - Set `VITE_API_BASE_URL=https://<your-render-backend>.onrender.com`, `FRONTEND_URL=https://<your-vercel-app>.vercel.app`, `COOKIE_SECURE=true`, and `COOKIE_SAME_SITE=None`.
3. Update `FRONTEND_URL` on Render after obtaining the live `https://*.vercel.app` URL so CORS and WebSocket origin checks allow requests cleanly.

### Step E — Live Smoke Verification

After connecting Vercel, Render, and Neon, verify in order:
1. Open the Vercel landing page `/` and `/calculator-public`.
2. Register an institution via `/register`, complete Campus Setup (`/admin/setup`), onboard a teacher & student, create a timetable slot, generate sessions, open a lecture session, check in with Dynamic QR, close the session, verify Reports/Calculator/Assistant consistency, test dark mode, nested route reload, and logout.
3. Confirm WebSocket/in-app notifications and private attachment upload/download work on S3.

---

## 3. Safe Public Demo Isolation

To run an isolated public demo (`APP_ENV=demo`, `VITE_DEMO_MODE=true`):
- Use a dedicated non-production database seeded only with synthetic `ATQ-UNI` records.
- Outbound emails are disabled, `@attendiq.dev` credentials cannot be disabled/reset/changed, and Groq LLM calls fall back to rate-limited deterministic answers (`8/60s`).
