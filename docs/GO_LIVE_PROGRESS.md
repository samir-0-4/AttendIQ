# AttendIQ Go-Live Progress

**Started:** 2026-12-13  
**Branch:** `v2-development`  

## Phase Status Tracker

- [x] **Phase 1 — Repository & Deployment Config Audit**: Inspected `.env.example`, `docker-compose.yml`, all 3 Dockerfiles, `render.yaml`, `frontend/vercel.json`, `.github/workflows/ci.yml`, `application*.yml`, `StorageService.java`, `AccountMailService.java`, `face_engine.py`, and `SecurityConfig.java`. Fixed ONNX model loading & SFace thresholds, added `MAIL_PROVIDER=resend` HTTPS email support, tightened `ProductionConfigValidator` for cloud demo mode, and added `frontend/.dockerignore`, `backend/.dockerignore`, and `ai-service/.dockerignore`.
- [!] **Phase 2 — Docker Runtime Verification (BLOCKED BY HOST DISK SPACE)**:
  - `docker compose config -q` validated cleanly and Docker Desktop (`27.4.0`, `aarch64`) started successfully.
  - `ai-service` image (`74.5s`, with YuNet & SFace ONNX models) and `backend` image (`262.6s`, Java 21 JAR) built successfully before `frontend` failed due to missing `.dockerignore` causing host `node_modules` transfer and exhausting the host APFS volume (`370 MiB` remaining of `228 GiB`, causing VM containerd `input/output error`).
  - Added `.dockerignore` for all three services and quit Docker Desktop cleanly without deleting existing volumes. Requires freeing >= 6–10 GB on the host Mac before re-running `docker compose up --build -d`.
- [x] **Phase 6 (Pre-Deploy Code & Model Audit)**: Downloaded official Apache-2.0 OpenCV Zoo YuNet (`face_detection_yunet_2023mar.onnx`, 227 KB) and SFace (`face_recognition_sface_2021dec.onnx`, 37 MB), added them to `ai-service/Dockerfile`, added thread locks around reused ONNX instances in `face_engine.py`, and calibrated cosine similarity defaults (`0.38` default / `0.42` classroom endpoint, `>= 0.36` vs OpenCV's `0.363` recommendation). Verified locally with `APP_ENV=production`: `onnx_models_loaded: true`, `ai_available: true`, `model_version: yunet_sface_onnx_v1`, `ai_mode: REAL`.
- [x] **Phase 8 (HTTPS Email Support Added)**: Updated `AccountMailService.java` to support both SMTP/Mailpit (`MAIL_PROVIDER=smtp`) and HTTPS delivery via Resend (`MAIL_PROVIDER=resend`, `RESEND_API_KEY`, `MAIL_FROM`), keeping `MAIL_ENABLED=false` safe when unconfigured.
- [ ] **Phase 3 — Neon PostgreSQL Cloud Database Setup**: Checking authenticated browser/CLI access next.
- [ ] **Phase 4 — Production Secrets & Env Configuration**: Ready to generate cryptographically random secrets with `openssl rand -hex 32` once cloud targets are provisioned.
- [ ] **Phase 5 — Persistent Cloud Document Storage (Cloudflare R2 / S3)**: Pending browser/account check.
- [ ] **Phase 6/7 — Deploy AI Service & Spring Boot Backend (Render)**: Pending browser/account check.
- [ ] **Phase 9 — Deploy React Frontend (Vercel)**: Authenticated CLI (`samiralam04`, team `samir3-0d8f`) confirmed; no existing `attendiq` project found; awaiting live backend URL before publishing.
- [ ] **Phase 10–15 — Groq, Safe Demo, Live Browser Verification, Final Docs**: Pending cloud provisioning.
