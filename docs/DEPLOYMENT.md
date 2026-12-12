# Deployment Guide

## 1. Local / Self-Hosted Docker Compose

```bash
cp .env.example .env
# Edit .env with strong generated secrets
docker compose up --build
```

Services:
- Frontend PWA: `http://localhost:3000`
- Backend API & Swagger: `http://localhost:8080/swagger-ui.html`
- Mailpit Web UI (dev SMTP): `http://localhost:8025`

## 2. Cloud Deployment Options & Practical Constraints

- **Frontend (`frontend/`):** Static build (`npm run build` -> `dist/`) deploys cleanly to **Vercel** or **Cloudflare Pages** with SPA rewrite rules and reverse proxy / `VITE_API_URL` configured for the backend origin.
- **Database:** **Neon PostgreSQL** or any managed PostgreSQL 14+ works directly via `DB_URL`, `DB_USER`, `DB_PASSWORD` with Flyway migrations.
- **Backend (`backend/`):** Spring Boot 3.4 JAR (`backend/Dockerfile`) runs on **Render**, **Railway**, or a small container VM (recommend >= 512MB–1GB RAM for JVM + Apache POI/OpenPDF).
- **AI Service (`ai-service/`):** FastAPI + OpenCV + ONNX Runtime (`ai-service/Dockerfile`) requires ~512MB–1GB RAM and native `tesseract-ocr` + `libgl1` system packages; deploy using the Docker runtime on Render/Railway/Fly.io rather than serverless functions (due to binary wheel size and cold-start timeouts).
- **Production Secrets:** Set `APP_ENV=prod`, `COOKIE_SECURE=true`, and provide cryptographically random `JWT_SECRET` (>= 48 chars), `BIOMETRIC_ENCRYPTION_KEY` (>= 32 chars), and `AI_SERVICE_TOKEN`. Do not expect always-on free tiers for multi-container stateful workloads without cold-start or RAM limits.
