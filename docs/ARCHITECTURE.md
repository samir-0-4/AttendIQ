# AttendIQ Architecture

## System Overview

AttendIQ is structured as a modular monolith (`backend/`) paired with a dedicated Python AI inference service (`ai-service/`) and a React TypeScript Progressive Web App (`frontend/`).

```text
Admin / Teacher / Student / Parent
                 |
        React TypeScript PWA (Vite / Nginx)
                 |  REST (/api/v1) + WebSocket (/ws)
                 v
        Spring Boot 3.4 Backend (Java 21)
          /       |       \
         /        |        \
 PostgreSQL   FastAPI AI   Private Storage
 (Flyway)     (Uvicorn)    (Local / S3-ready)
                  |
       Face Detection & Embeddings
       Challenge-Response Liveness
       OCR & Document Analysis
       Attendance Forecasting
```

## Architectural Boundaries

1. **Spring Boot (`backend/`)** is the single authoritative owner of:
   - Authentication, refresh token rotation, TOTP MFA, RBAC, and institution tenant isolation
   - Lecture session lifecycle, PRESENT-record protection, QR challenge signing, and idempotent attendance transactions
   - Encrypted biometric storage (AES-256-GCM) and private excuse document storage
   - Audit logging, WebSocket STOMP notifications, SMTP dispatch, and formula-safe exports
2. **FastAPI (`ai-service/`)** is stateless and handles computer vision, OCR, and predictive inference. It never writes directly to PostgreSQL and requires `X-AI-Service-Token` on all inference routes.
3. **Frontend (`frontend/`)** stores no sensitive tokens in `localStorage` (auth relies on `HttpOnly` cookies + `XSRF-TOKEN` double-submit protection), and uses route-based code splitting.
