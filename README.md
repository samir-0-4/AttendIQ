# AttendIQ

**Intelligent Attendance. Smarter Education.**

AttendIQ is a production-oriented, multi-institution smart campus and attendance intelligence platform evolved from the legacy `RollWise` Servlet/JSP system. It unifies lecture-session attendance tracking, consent-gated computer vision verification, rotating dynamic QR check-ins, OCR-assisted excuse management, deterministic attendance forecasting, and role-based analytics inside a clean three-tier monorepo.

---

## Architecture

```text
Admin / Teacher / Student / Parent
                 |
        React TypeScript PWA (Vite / Nginx)
                 |  REST (/api/v1) + STOMP WebSocket (/ws)
                 v
        Spring Boot 3.4 Backend (Java 21)
          /       |       \
         /        |        \
 PostgreSQL   FastAPI AI   Private Storage
 (Flyway)     (Uvicorn)    (Local / S3-ready)
```

- **Spring Boot (`backend/`)**: Authoritative system of record for authentication, RBAC, tenant isolation, timetables, attendance transactions, encrypted biometric templates, private attachments, notifications, and exports.
- **FastAPI (`ai-service/`)**: Stateless inference service secured by `X-AI-Service-Token` for face detection/embeddings (OpenCV YuNet/SFace ONNX or OpenCV Haar/Descriptor fallback), challenge-response liveness & passive anti-spoof checks, Tesseract + PyMuPDF OCR, and deterministic attendance risk forecasting.
- **React TypeScript PWA (`frontend/`)**: Responsive, light/dark-themed SaaS interface with `Cmd/Ctrl + K` command palette, route code-splitting, Recharts analytics, WebSocket/polling alerts, and PWA offline fallback + teacher draft queuing.

---

## Key Features

- **Role-Based Access & Security:** `ADMIN`, `TEACHER`, `STUDENT`, and `PARENT` roles with `HttpOnly` JWT + refresh token rotation (reuse detection), CSRF double-submit protection, account lockout, login/API rate limiting, optional TOTP MFA, and institution-scoped multi-tenancy.
- **Smart Timetable & Attendance Engine 2.0:** Conflict-checked weekly timetables, holiday-aware session generation, `PRESENT`/`LATE`/`ABSENT`/`EXCUSED`/`NOT_MARKED` statuses, `PRESENT` protection against automated overwrites, idempotent submissions, Excel `.xlsx` import, and student correction workflows.
- **Dynamic QR Attendance:** Teacher-generated short-lived HMAC-SHA256 signed rotating QR codes with expiration countdown, enrollment checks, and replay protection.
- **Consent-Gated Face Recognition:** Explicit opt-in consent & biometric deletion, AES-256-GCM encrypted embeddings, multi-sample quality checks, challenge-response liveness (`BLINK`, `HEAD_LEFT`, `HEAD_RIGHT`), and teacher-confirmed classroom photo & live camera recognition (never auto-marking out-of-frame students absent).
- **Intelligent Excuse Management:** Private attachment storage with magic-byte verification, Tesseract + PyMuPDF OCR extraction, duplicate-hash and date-inconsistency flags, and multi-stage teacher review (`PENDING`, `UNDER_REVIEW`, `APPROVED`, `REJECTED`, `ON_HOLD`, `CLARIFICATION_REQUIRED`).
- **Attendance Calculator, Risk Radar & Assistant:** Exact deterministic recovery calculator, explainable semester risk forecasting, and a role-scoped read-only assistant (with optional Groq LLM enhancement).
- **Reporting & Exports:** Paginated, filterable reports with CSV, Excel (`.xlsx`), and PDF exports protected against spreadsheet formula injection.

---

## Project Structure

```text
├── backend/       # Java 21 + Spring Boot 3.4 + Flyway + Spring Security
├── ai-service/    # Python 3.13 + FastAPI + OpenCV + Tesseract + PyMuPDF + Scikit-learn
├── frontend/      # React + TypeScript + Vite + Tailwind + PWA
├── docs/          # Architecture, API, Database, Security, Migration & Audit docs
├── .github/       # CI workflows
├── docker-compose.yml
└── .env.example
```

---

## Quick Start

### Option 1: Docker Compose

```bash
cp .env.example .env
docker compose up --build
```

- Frontend PWA: `http://localhost:3000`
- Backend API & Swagger UI: `http://localhost:8080/swagger-ui.html`
- Mailpit Dev Email UI: `http://localhost:8025`

### Option 2: Run Services Locally

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for local setup without Docker and seeded `dev` profile demo credentials.

---

## Testing Commands

```bash
# Backend unit & integration tests (JUnit 5 + Spring Boot Test + Flyway on H2)
mvn -f backend/pom.xml test

# AI service lint & unit tests
cd ai-service && .venv/bin/ruff check app tests && .venv/bin/pytest -v

# Frontend lint, unit tests, and production PWA build
npm --prefix frontend run lint && npm --prefix frontend test && npm --prefix frontend run build
```

---

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [API Reference](docs/API.md)
- [Database & Backups](docs/DATABASE.md)
- [Security & Privacy](docs/SECURITY.md)
- [Development Guide](docs/DEVELOPMENT.md)
- [Deployment Guide](docs/DEPLOYMENT.md)
- [Legacy Migration Guide](docs/MIGRATION.md)
- [Final Production Audit](docs/FINAL_AUDIT.md)

---

## License

MIT License © 2026 Samir Alam. See [LICENSE](LICENSE).
