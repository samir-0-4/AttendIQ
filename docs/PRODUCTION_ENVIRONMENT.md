# AttendIQ Production Environment Specification

Never commit real secret values or credentials to Git. All secrets below are supplied via platform environment variables (Render, Vercel, Neon, S3/R2, SMTP/Groq).

---

## 1. Database (Neon PostgreSQL)

| Variable | Target Service | Required | Format / Constraints |
| --- | --- | --- | --- |
| `DB_URL` | Backend | Yes | `jdbc:postgresql://<neon-host>/<db>?sslmode=require` |
| `FLYWAY_DB_URL` | Backend | Optional | Defaults to `DB_URL`; set to Neon direct non-pooled host if `DB_URL` uses `-pooler` and Flyway advisory locks require direct TCP |
| `DB_USER` | Backend | Yes | Neon database role username |
| `DB_PASSWORD` | Backend | Yes | Neon database password |
| `DB_POOL_SIZE` | Backend | No | Set to `"5"` on free/starter Neon + Render tiers |

---

## 2. Spring Boot Backend (`backend/`)

| Variable | Required | Value / Guidance |
| --- | --- | --- |
| `APP_ENV` | Yes | `prod` (`application-prod.yml` activates fail-fast secret checks, disables Swagger UI & dev seeds, sets `COOKIE_SECURE=true`) |
| `PORT` | Auto | Provided automatically by Render (`server.port=${PORT:${BACKEND_PORT:8080}}`) |
| `JAVA_OPTS` | Recommended | `-XX:MaxRAMPercentage=75.0 -Xmx350m -Xms128m` |
| `JWT_SECRET` | Yes | Random >= 48 chars (must NOT contain `dev-only`) |
| `BIOMETRIC_ENCRYPTION_KEY` | Yes | Random >= 32 chars (must NOT contain `dev-only`; AES-256-GCM key derivation) |
| `AI_SERVICE_URL` | Yes | Internal `hostport` (automatically normalized with `http://`) or `https://<ai-service>.onrender.com` |
| `AI_SERVICE_TOKEN` | Yes | High-entropy random token shared with AI service (must NOT contain `dev-ai-service-token`) |
| `FRONTEND_URL` | Yes | Exact Vercel origin(s), comma-separated (e.g., `https://attendiq.vercel.app`) |
| `COOKIE_SECURE` | Yes | `true` in production |
| `COOKIE_SAME_SITE` | Yes | `Lax` when using same-origin Vercel API proxy; `None` if direct cross-origin Vercel -> Render requests |
| `STORAGE_TYPE` | Recommended | `s3` for persistent cloud files (`local` loses files when Render containers restart) |
| `STORAGE_ENDPOINT` | If `s3` | S3/R2/B2 endpoint URL (e.g., `https://<account>.r2.cloudflarestorage.com`) |
| `STORAGE_BUCKET` | If `s3` | Private bucket name (block all public access) |
| `STORAGE_REGION` | If `s3` | e.g., `auto` (R2) or AWS region (`us-east-1`) |
| `STORAGE_ACCESS_KEY` | If `s3` | Scoped bucket read/write/delete key ID |
| `STORAGE_SECRET_KEY` | If `s3` | Secret key |
| `MAIL_ENABLED` | Optional | `false` by default in `render.yaml` (disables `/actuator/health` SMTP failure when SMTP is omitted) |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_FROM`, `SMTP_AUTH`, `SMTP_STARTTLS` | If `MAIL_ENABLED=true` | Production transactional SMTP relay (HTTPS/API or allowed SMTP port) |
| `GROQ_API_KEY` | Optional | Free-tier Groq API key; system gracefully uses deterministic answers when blank |
| `LLM_MODEL` | Optional | `llama-3.1-8b-instant` |

---

## 3. Python FastAPI AI Service (`ai-service/`)

| Variable | Required | Value / Guidance |
| --- | --- | --- |
| `APP_ENV` | Yes | `production` |
| `AI_SERVICE_TOKEN` | Yes | Exact match to backend `AI_SERVICE_TOKEN` |
| `ALLOW_MOCK_AI` | Yes | `false` (never enable mock recognition in production) |
| `PORT` | Auto | Provided automatically by Render |

---

## 4. Vercel React PWA Frontend (`frontend/`)

| Variable | Required | Value / Guidance |
| --- | --- | --- |
| `VITE_API_BASE_URL` | Conditional | Leave empty `""` if using Vercel `/api` rewrite proxy (recommended); otherwise set `https://<backend>.onrender.com` |
| `VITE_DEMO_MODE` | Optional | Leave unset or `"false"` in production |

*(Never place `JWT_SECRET`, database credentials, `AI_SERVICE_TOKEN`, or `GROQ_API_KEY` in `VITE_*` variables.)*
