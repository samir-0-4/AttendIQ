# AttendIQ — Modernization & Upgrade Plan

## Target Architecture

AttendIQ uses a clean three-tier modular monolith architecture:
1. **`frontend/`** — React 19 + TypeScript + Vite + Tailwind CSS + TanStack Query + React Router + Recharts + Motion + PWA (`vite-plugin-pwa`).
2. **`backend/`** — Java 21 (compiled cleanly with `--release 21`) Spring Boot 3.4 modular monolith with Spring Security, Spring Data JPA, Flyway, Spring WebSocket (STOMP), Spring Mail, Springdoc OpenAPI, Apache POI, and OpenPDF.
3. **`ai-service/`** — Python 3.13 FastAPI + Uvicorn microservice using OpenCV (`FaceDetectorYN` YuNet + `FaceRecognizerSF` SFace / ONNX Runtime + fallback Haar/Histogram only when models unavailable, plus real OpenCV/SciPy/NumPy image quality, blur, lighting, multi-frame EAR blink + head-pose + anti-spoofing texture/moiré/replay checks), Tesseract + PyMuPDF (`fitz`) OCR, and Scikit-learn / deterministic attendance forecasting.

*(Note: Because `cmake` and `dlib` are not installed on the local Apple Silicon machine, replacing `face_recognition` with OpenCV YuNet + SFace ONNX models via `opencv-python-headless` + `onnxruntime` provides native Apple Silicon execution without C++ compilation, while delivering 128-d face embeddings, alignment, quality scoring, and deterministic inference. Model weights are downloaded/cached cleanly or validated at startup, with explicit `real` vs `unavailable` reporting and dev-only mock mode.)*

---

## Phased Execution Plan

1. **Phase 0 — Audit & Planning (Current):** Complete codebase inspection, create `v2-development` branch, author audit & status docs.
2. **Phase 1–3 — Backend Core, Security & PostgreSQL Schema:**
   - Scaffold `backend/` Spring Boot 3.4 Maven project (`com.attendiq`).
   - Author Flyway migrations (`V1__init_schema.sql`, `V2__seed_dev_data.sql` profile-gated).
   - Implement JWT + HttpOnly cookie auth with refresh rotation, CSRF/API rules, rate limiting, account lockout, TOTP MFA (optional for admins), password reset/email verification tokens, and strict RBAC (`ADMIN`, `TEACHER`, `STUDENT`, `PARENT`) with tenant/ownership isolation.
3. **Phase 4–5 — Academics, Timetable & Attendance Engine 2.0:**
   - Institutions, departments, academic years, semesters, courses, subjects, class sections, classrooms, enrollments, teacher assignments.
   - Weekly/daily timetables, conflict detection, holiday integration, automatic lecture session generation.
   - Lecture-session attendance (manual, Excel upload, dynamic rotating signed QR codes, bulk actions, PRESENT protection, correction requests & approval workflow, audit logging).
4. **Phase 6–11 — AI Service, Face Recognition, Excuses, Prediction, Assistant & Calculator:**
   - Scaffold `ai-service/` FastAPI service with shared internal auth (`X-AI-Service-Token`).
   - Implement multi-sample face enrollment + quality/blur/lighting + consent & revocation; live challenge-response verification (blink + head turn + anti-spoofing heuristics + replay protection); classroom photo detection with bounding boxes & teacher confirmation (no auto-absent for out-of-frame students); real-time camera frame recognition.
   - Implement OCR (images + PDFs via PyMuPDF + Tesseract), AI document analysis (category, dates, summary, duplicate hash/inconsistency flags), and private secure attachment storage.
   - Implement Attendance Prediction (deterministic forecasting + explainable risk factors + optional Scikit-learn Logistic Regression / Random Forest evaluation on real/consented datasets without fabricating accuracy metrics).
   - Implement Smart Attendance Calculator (exact formula, edge-case handling, recovery plans) and role-aware read-only AI Attendance Assistant (Groq optional integration + deterministic fallback).
5. **Phase 12–16 — Frontend Redesign, Notifications, Reports & PWA:**
   - Build `frontend/` React + TypeScript SaaS UI with landing page, light/dark themes, Cmd/Ctrl+K command palette, and complete Admin, Teacher, Student, and Parent dashboards.
   - Real-time WebSocket notifications + Mailpit-compatible email notifications + notification preferences.
   - Paginated reports with CSV/Excel/PDF exports (formula-injection safe).
   - PWA manifest, service worker, offline fallback, and conflict-aware teacher manual drafting (excluding sensitive biometric/medical caching).
6. **Phase 17–20 — Security Hardening, Testing, Docker, CI/CD & Documentation:**
   - Remove legacy `src/` and `python_services/` only after verifying AttendIQ builds & tests pass.
   - Complete backend JUnit/Mockito/Testcontainers tests, Python Pytest suite, frontend Vitest/RTL tests, and Playwright E2E checks.
   - Create Dockerfiles, `docker-compose.yml` (Postgres, Mailpit, ai-service, backend, frontend), GitHub Actions CI, `.env.example`, `docs/`, `README.md`, and `docs/FINAL_AUDIT.md`.
