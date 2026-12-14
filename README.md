# AttendIQ (v2.0.0)

**Intelligent Attendance. Smarter Education.**

AttendIQ (`main` branch, released `v2.0.0`) is a multi-institution attendance platform evolved from the legacy `RollWise` Servlet/JSP project (preserved on the `legacy-rollwise-v1` backup branch). It supports lecture-session attendance, signed QR check-ins, consent-gated face verification, attendance recovery planning, risk forecasting, and role-based analytics.

---

## Live Cloud Deployment & Portfolio Demo (₹0 Stack)

- [Production portal](https://attendiq-eight.vercel.app) uses the production Render backend and Neon `main`.
- [Public demo](https://attendiq-demo-six.vercel.app/login) uses a separate Render backend and Neon `demo`. Choose a role and select **Sign In** to browse the read-only sample campus.

**Interactive Demo Accounts (`https://attendiq-demo-six.vercel.app/login`, institution `ATQ-UNI`, password `AttendIQ@2026`):**
- **Admin:** `admin@attendiq.dev`
- **Teacher:** `teacher@attendiq.dev`
- **Student:** `student@attendiq.dev`
- **Parent:** `parent@attendiq.dev`

Sign-in checks that the API and database are ready. A cold start can take several minutes on Render Free. When the check reaches its time limit, select **Try again** to check again.

New institution registration requires a verification email delivered via Brevo (`MAIL_PROVIDER=brevo`). Medical document uploads use private S3-compatible Backblaze B2 storage (`STORAGE_TYPE=s3`), the AI attendance assistant supports free-tier Groq (`openai/gpt-oss-20b`) with deterministic fallback, and unsupervised 2D webcam automatic check-in defaults to restricted (`automatic_biometric_checkin_enabled=false` via Flyway `V5`) because 2D RGB cameras cannot reliably stop clean pre-recorded HD video replays. Dynamic QR, manual marking, and teacher-confirmed Classroom Photo remain enabled by default. See the [live deployment audit](docs/LIVE_DEPLOYMENT_AUDIT.md) for verified production results and biometric test distinctions.

---

## Architecture

```text
Admin / Teacher / Student / Parent
                 |
        React TypeScript PWA (Vite / Vercel / Nginx)
                 |  REST (/api/v1) + STOMP WebSocket (/ws)
                 v
        Spring Boot 3.4 Backend (Java 21)
          /       |       \
         /        |        \
 PostgreSQL   FastAPI AI   Private Storage
 (Flyway)     (Uvicorn)    (Local / S3 SigV4)
```

- **Spring Boot (`backend/`):** Authoritative source for authentication, `HttpOnly` JWT + refresh token rotation, CSRF protection, institution multi-tenancy, timetables, attendance transactions, encrypted biometric templates, private attachments, notifications, and exports.
- **FastAPI (`ai-service/`):** Stateless inference microservice authenticated via `X-AI-Service-Token` for OpenCV face detection/embeddings (YuNet/SFace ONNX or OpenCV descriptor fallback), challenge liveness & passive checks, Tesseract + PyMuPDF OCR, and deterministic risk forecasting.
- **React TypeScript PWA (`frontend/`):** Responsive light/dark UI with `Cmd/Ctrl + K` command palette, Recharts visualizations, PWA offline fallback & teacher draft sync, and role-specific dashboards.

---

## Screenshots

### Landing & Mobile Responsive Experience
![AttendIQ Desktop Landing](docs/screenshots/landing-desktop.png)
![AttendIQ Mobile Responsive View](docs/screenshots/mobile-landing.png)

### Guided Campus Setup, Dynamic QR Attendance & Student Portal
![Campus Setup Wizard](docs/screenshots/setup-wizard.png)
![Teacher Dynamic QR Attendance](docs/screenshots/teacher-qr.png)
![Student Dashboard](docs/screenshots/student-dashboard.png)

---

## Key Capabilities

- **Controlled Account Lifecycle:** Only `ADMIN` + new Institution registration is public (`/register`). Teachers, Students, and Parents are onboarded by administrators (or permitted teachers) via single-use email invitations or forced-change temporary passwords.
- **Guided 9-Step Campus Onboarding & Full Academic CRUD:** Academic years, departments, programs/courses, semesters, subjects, classrooms, class sections, teacher assignments, student enrollments, and semester promotion are completely manageable from the UI.
- **Attendance Engine 2.0:** `SCHEDULED` -> `OPEN` -> `CLOSED` / `CANCELLED` lecture sessions, manual roster marking, Excel `.xlsx` template download & validated workbook preview/import, rotating HMAC-SHA256 QR check-in with replay protection, consent-based face verification, and student correction workflows with `PRESENT` protection.
- **Intelligent Excuses, Calculator, Risk Radar & Assistant:** Private attachment uploads with magic-byte checks, Tesseract/PyMuPDF OCR & advisory date/duplicate checks, deterministic target calculator, and role-scoped assistant (works offline/without external LLM keys; optional Groq integration).
- **Reporting & Security Audit:** Filterable paginated attendance reports exported cleanly as CSV, Excel (`.xlsx`), and PDF with formula-injection protection, cross-tenant IDOR defenses, and production secret fail-fast validation.

---

## Project Structure

```text
├── backend/       # Java 21 + Spring Boot 3.4 + Flyway (V1-V5) + Spring Security
├── ai-service/    # Python 3.13 + FastAPI + OpenCV + Tesseract + PyMuPDF + Scikit-learn
├── frontend/      # React + TypeScript + Vite + Tailwind + Playwright E2E + PWA
├── docs/          # Architecture, API, Database, Security, E2E & Deployment Docs
├── .github/       # GitHub Actions CI workflows
├── docker-compose.yml
├── render.yaml
└── .env.example
```

---

## Quick Start

### Option 1: Docker Compose

```bash
cp .env.example .env
docker compose up --build -d
```

- Frontend PWA: `http://localhost:3000`
- Backend API & Swagger UI (`dev`): `http://localhost:8080/swagger-ui.html`
- Mailpit Dev Email UI: `http://localhost:8025`

### Option 2: Run Services Locally

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for local non-Docker execution and `dev` / `demo` profile usage.

---

## Verification Commands

```bash
# Backend integration & unit tests (default H2 or real PostgreSQL)
mvn -f backend/pom.xml test

# AI service lint & unit tests
ai-service/.venv/bin/ruff check ai-service/app ai-service/tests
ai-service/.venv/bin/pytest ai-service/tests -v

# Frontend lint, unit tests, and production PWA build
npm --prefix frontend run lint && npm --prefix frontend test && npm --prefix frontend run build

# Full Empty-DB Playwright E2E verification (requires running local stack)
npx --prefix frontend playwright test --config=frontend/playwright.config.ts --reporter=list
```

---

## Documentation

- [End-to-End Test Report](docs/E2E_TEST_REPORT.md) · [Final Production Audit](docs/FINAL_AUDIT.md) · [Go-Live Progress](docs/GO_LIVE_PROGRESS.md)
- [Deployment Guide](docs/DEPLOYMENT.md) · [Live Deployment Audit](docs/LIVE_DEPLOYMENT_AUDIT.md) · [Production Env Vars](docs/PRODUCTION_ENVIRONMENT.md)
- [User Guides](docs/USER_GUIDE.md) · [Admin](docs/ADMIN_GUIDE.md) · [Teacher](docs/TEACHER_GUIDE.md) · [Student](docs/STUDENT_GUIDE.md) · [Parent](docs/PARENT_GUIDE.md)
- [Architecture](docs/ARCHITECTURE.md) · [API Reference](docs/API.md) · [Database](docs/DATABASE.md) · [Security](docs/SECURITY.md) · [Migration](docs/MIGRATION.md)
