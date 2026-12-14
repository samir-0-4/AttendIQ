# AttendIQ API Reference

OpenAPI / Swagger UI is served by the backend at `/swagger-ui.html` and raw JSON at `/v3/api-docs`.

## Spring Boot Backend (`/api/v1`)

| Prefix | Capabilities |
|---|---|
| `/api/v1/auth` | `login`, `register`, `refresh`, `logout`, `logout-all`, `me`, `change-password`, `forgot-password`, `reset-password`, `verify-email`, `mfa/setup`, `mfa/enable`, `mfa/disable`, `csrf` |
| `/api/v1/users` | Admin user directory, create, update, unlock |
| `/api/v1/institutions`, `/api/v1/settings` | Institution profile & policy settings (thresholds, late window, QR rotation, retention) |
| `/api/v1/departments`, `/api/v1/academic-years`, `/api/v1/semesters`, `/api/v1/courses`, `/api/v1/subjects`, `/api/v1/class-sections`, `/api/v1/classrooms` | Academic structure CRUD |
| `/api/v1/students`, `/api/v1/teachers`, `/api/v1/parents` | Profiles, section enrollments, bulk CSV/Excel import, teacher assignments, parent-student authorization & student consent |
| `/api/v1/timetable`, `/api/v1/lecture-sessions` | Conflict-checked weekly timetables, session generation (skipping holidays), special sessions, open/close/cancel/reschedule |
| `/api/v1/attendance`, `/api/v1/attendance/qr`, `/api/v1/attendance/corrections` | Roster fetch, single/bulk mark, Excel import, rotating QR generation & redemption, correction requests & review |
| `/api/v1/calculator/attendance` | Deterministic attendance recovery & miss-margin calculator |
| `/api/v1/recognition` | Consent management, biometric deletion, multi-sample enrollment, liveness challenge & verification, classroom photo & live recognition confirmation |
| `/api/v1/excuses`, `/api/v1/attachments/{id}/download` | Student submission, OCR flags, clarification, teacher review, authorized private download |
| `/api/v1/analytics`, `/api/v1/predictions` | Overview charts, student predictions, class risk radar |
| `/api/v1/assistant/ask` | Role-aware read-only AI assistant |
| `/api/v1/notifications`, `/api/v1/holidays`, `/api/v1/announcements` | Alerts, preferences, holidays, broadcasts |
| `/api/v1/reports`, `/api/v1/audit` | Paginated attendance reports, CSV/XLSX/PDF exports, audit trail |

## FastAPI AI Service (Internal, `X-AI-Service-Token`)

| Endpoint | Method | Purpose |
|---|---|---|
| `/health` | GET | Liveness probe |
| `/status` | GET | OpenCV/ONNX availability and model version |
| `/api/v1/faces/enroll` | POST | Multi-sample quality checks & 128-d embedding extraction |
| `/api/v1/liveness/verify` | POST | Multi-frame replay, passive anti-spoof heuristic, challenge & 1:1 face verification |
| `/api/v1/faces/recognize-class` | POST | Multi-face bounding boxes & roster-scoped matching |
| `/api/v1/documents/ocr`, `/api/v1/documents/analyze` | POST | Tesseract & PyMuPDF text extraction, dates, category suggestion, missing info flags |
| `/api/v1/predictions/attendance` | POST | Deterministic attendance forecast & risk classification |
