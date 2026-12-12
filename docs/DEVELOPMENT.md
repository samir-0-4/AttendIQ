# Local Development Guide

## Prerequisites

- Java 21+ and Maven 3.9+
- Node.js 20+ and npm 10+
- Python 3.13 (or 3.11+) and Tesseract OCR (`brew install tesseract` on macOS)
- PostgreSQL 14+ (or Docker Compose)

## Running Locally Without Docker

1. **Database:** Create a PostgreSQL database `attendiq` and export `DB_URL`, `DB_USER`, `DB_PASSWORD`.
2. **AI Service:**
   ```bash
   cd ai-service
   python3 -m venv .venv
   source .venv/bin/activate
   pip install -r requirements.txt
   # Optional: download OpenCV Zoo YuNet + SFace ONNX weights
   python scripts/download_models.py
   uvicorn app.main:app --reload --port 8000
   ```
3. **Backend:**
   ```bash
   cd backend
   APP_ENV=dev mvn spring-boot:run
   ```
4. **Frontend:**
   ```bash
   cd frontend
   npm install
   npm run dev
   ```

## Local Demo Credentials (`dev` profile only)

Institution Code: `ATQ-UNI` | Password for all seeded dev accounts: `AttendIQ@2026`
- Admin: `admin@attendiq.dev`
- Teacher: `teacher@attendiq.dev`
- Student: `student@attendiq.dev`
- Parent: `parent@attendiq.dev`
