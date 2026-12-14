# AttendIQ Live Deployment Audit

14 December 2026 · `main` (`AttendIQ v2.0.0`)

## Targets

| Environment | Frontend | Backend | Expected Neon branch |
| --- | --- | --- | --- |
| Production | [attendiq-eight.vercel.app](https://attendiq-eight.vercel.app) | [Production health](https://attendiq-backend-nzpl.onrender.com/actuator/health) | `main` |
| Public demo | [attendiq-demo-six.vercel.app](https://attendiq-demo-six.vercel.app) | [Demo health](https://attendiq-demo-backend.onrender.com/actuator/health) | `demo` |
| Shared inference | | [AI service health](https://attendiq-ai-service.onrender.com/health) | |

The production branch is [main](https://github.com/samir-0-4/RollWise/tree/main) (merged from `v2-development` via PR #1, with legacy RollWise V1 backed up on `legacy-rollwise-v1`). Both Render backends and the FastAPI AI service automatically deploy from `main`, and both Vercel frontends deploy directly from the checked-out `main` `frontend/` workspace via Vercel CLI.

## Release changes

- Opening sign-in, registration, or a protected route checks `GET /api/v1/readiness`. The exact HTTP `200` JSON status `UP` indicates Spring is accepting traffic and the database is reachable. The client uses one request at a time, a 15-second request deadline, capped exponential backoff, at most 12 attempts and an overall limit of 200 seconds. Closing the route cancels the check. A sign-in request with an uncertain result requires a fresh user submission. The Docker image starts with Spring Boot’s extracted layers.
- Each canonical Vercel hostname proxies to its own backend. Unrecognized deployment hostnames have no backend rewrite. Authentication still uses first-party cookies and the existing CSRF checks.
- The demo keeps shared institutional data read-only. Session actions still work, and the calculator and attendance assistant accept read-only questions. Local predictions and AI status avoid shared inference calls. Global session, read, and export rate limits bound traffic within each running demo instance. A maintainer reseed, if needed, must target a verified demo branch and coordinate with active sessions.
- Production registration checks email availability before displaying its form. The server uses the same check before creating a pending registration. The verification step still requires the emailed token and registration password.

## Provider, biometric, and physical verification

| Item | Status and evidence |
| --- | --- |
| Backblaze B2 | **Live & Verified** (`attendiq-documents`, private SSE-B2, `STORAGE_TYPE=s3`, `STORAGE_UPLOADS_ENABLED=true` on production backend only; demo remains disabled). Verified synthetic JPG+PDF uploads, OCR extraction, authorized download, unauthorized download block, and version-aware object deletion (`404` on re-download). Direct B2 Web Console screenshot check deferred behind expired B2 portal sign-in. |
| Brevo | **Live & Verified** (`MAIL_PROVIDER=brevo`, `MAIL_ENABLED=true` on production backend only; demo keeps outbound mail disabled). `9/9` transactional emails delivered with `0` bounces (Admin registration verify, Teacher/Student/Parent invitations, Admin password reset delivered & opened in Brevo logs, alerts). |
| Groq | **Live & Verified** (`openai/gpt-oss-20b` on production backend only; demo remains deterministic). Student & teacher metric prompts returned `llmEnhanced=true`; timetable & excuse prompts remained deterministic without leaking private records. |
| Biometric debugging & simulated webcam (`YuNet + SFace`) | **Fixed & Verified in Automated + Simulated Chromium Y4M Tests**. Root causes resolved: (1) missing `GET /recognition/consent` gate on `/student/checkin` & stale non-auth cache on account switch, (2) un-mirrored `<video>` preview (`-scale-x-100`), pre-click turn instruction before Frame-0 baseline, coarse bbox-center-shift failing on in-place yaw rotation while allowing 2D slide photos, and loose Haar eye boxes. Fixed with YuNet landmark yaw `(nose_x - eye_mid_x) / eye_span`, tight iris pupil-depth blink check, SFace threshold `0.45`, guided `baseline -> action` capture, and `V5` institutional default `automatic_biometric_checkin_enabled=false`. Playwright `--use-file-for-fake-video-capture` Y4M suite verified consent guard, 3-sample enrollment, `BLINK`, `HEAD_LEFT`, `HEAD_RIGHT`, `BLINK_AND_TURN`, frozen/static/slide/multi-face/blur/imposter/wrong-direction rejections, `409` duplicate block, Teacher Classroom Photo (`Detected 2 · Matched 1 · Unknown 1`), deletion & revocation. |
| Physical human-camera verification & spoof limit | **Separated from Simulated Media**. Physical webcam runs rely on consented hardware participation; automated Y4M tests prove Chrome WebRTC + real `YuNet + SFace` inference behavior, not live 3D human physics. **Security limitation:** standard 2D RGB webcams cannot reliably prevent high-resolution pre-recorded video replay (`static_photo`/flat-`slide_photo` are caught, whereas clean recorded video replays with natural blink/turn pass 2D landmarks). Automatic 2D webcam check-in therefore defaults to **off** (`V5`) until depth/hardware liveness exists, leaving Dynamic QR, manual marking, and teacher-confirmed Classroom Photo enabled. |

Before enabling uploads, create a private B2 bucket and use an application key restricted to that bucket and the required object operations, including deletion by version ID. Store the credentials in production Render as `STORAGE_ENDPOINT`, `STORAGE_BUCKET`, `STORAGE_REGION`, `STORAGE_ACCESS_KEY` and `STORAGE_SECRET_KEY`. With `STORAGE_TYPE=s3` and `STORAGE_UPLOADS_ENABLED=false`, verify a synthetic file’s upload, download, and version deletion through the provider. Then verify app authorization, expiry and restart persistence from an isolated test configuration before enabling production uploads. Use synthetic, non-medical test files. [Backblaze S3 key permissions](https://www.backblaze.com/docs/cloud-storage-s3-compatible-app-keys)

Brevo uses a verified `MAIL_FROM`, `MAIL_PROVIDER=brevo`, `MAIL_API_KEY`, and `MAIL_ENABLED=true` in production Render. Prove delivery in approved test inboxes, then finish each real verification, activation, or reset link in the browser. The registration-availability endpoint checks configuration; it cannot prove inbox delivery. If Groq is enabled, use a free-tier `GROQ_API_KEY` in production Render and leave the demo on deterministic responses. [Brevo sender verification](https://help.brevo.com/hc/en-us/articles/208836149-Create-a-new-sender-From-name-and-From-email)

## Latest Verification Record

- **Backend (`mvn -f backend/pom.xml -o test`):** **48/48 passed** (`0` failures, `0` skipped), adding `BiometricSecurityIntegrationTest` over Flyway `V1`–`V5`.
- **Frontend (`npm run lint && npm test -- --run && npm run build`):** ESLint clean, **15/15 Vitest passed**, production PWA built.
- **AI Service (`ruff check && MODELS_DIR=models pytest`):** Ruff clean, **8/8 passed** using real `YuNet + SFace` ONNX models (`face_match_threshold=0.45`).
- **Playwright Full-Stack E2E (Empty PostgreSQL 14 + SMTP + FastAPI ONNX + Spring Boot + Vite):** **5 passed, 3 viewport-filtered skips, 0 failed** across `desktop-chrome` and `mobile-chrome`, including `biometric-webcam.spec.ts` (`--use-file-for-fake-video-capture` Y4M) and full browser Password Reset (`Forgot -> Reset -> replay 400 -> login`).
- **Production Integration (`attendiq-eight.vercel.app`, `ATQ-TEST` & Demo `attendiq-demo-six.vercel.app`):** Verified end-to-end Admin registration via Brevo inbox link, Campus Setup Wizard, Teacher/Student/Parent activations & `AUTH_PASSWORD_RESET` completions, Manual/QR/Excel attendance + cancelled lecture handling, `100.0%` calculation parity, Groq AI assistant, Backblaze B2 upload/OCR/delete -> `0` rows remaining, Flyway `V1`–`V5` (`automatic_biometric_checkin_enabled=false`), natural Render idle cold-start recoveries (`110.7s` prod / `104.3s` demo), `attendiq-ai-service` `healthy`, and strict Demo isolation (`change-password` `403`, `llmEnhanced: false`, `registration-status` `available: false`).

## Consented webcam verification

Use an authorized production test institution and separate test teacher and student accounts. Assign the teacher and enroll the consenting student in the same subject and section, then open an unmarked test lecture during its check-in window. Use a separate unmarked lecture for each successful check-in or when repeating scenarios after a successful submission.

1. In the student portal, open **Biometrics & Privacy**, grant consent, choose **Capture with Webcam**, and wait for the preview. Choose **Capture 3 Samples & Enroll**. Record the enrollment result and displayed model version.
2. Open **Check In → Live Face Verification** and select the open lecture. Choose **Start Liveness Challenge** and allow camera access. Wait for the visible preview, then choose **Complete Challenge & Mark Present** while performing the displayed instruction. The app issues blink, left-head-turn, or right-head-turn challenges. Use fresh challenges to observe each type.
3. For different-person rejection, have a second consenting participant appear in front of the camera while the test student is signed in. Use fresh challenges for the authorized printed-photo and recorded-video samples. Record each actual decision and check that a rejected attempt adds no attendance record. Test negatives before marking the lecture present.
4. To verify the separate unknown-face result, an authorized test teacher uses **Take Attendance → Classroom Photo AI Recognition** with a consenting, unenrolled participant. Check the review for the unmatched face and leave attendance unchanged.
5. After a successful same-person check-in, verify that the test teacher’s roster shows `PRESENT` or `LATE` and the face check-in method. Record test outcomes and relevant reasons without storing images or footage in the audit.

The blink and head-direction checks are frame-based heuristics. A printed photo or video rejected in this procedure establishes the outcome for that sample. Physical enrollment, recognition, attendance recording and print/replay outcomes await the authorized test session.

## Free-tier limits

| Service | Operational limit |
| --- | --- |
| Render Free | Sleeps after 15 idle minutes. Running free services share 750 instance hours per workspace each month, and local files are ephemeral. The workspace also has bandwidth and build limits. [Render Free](https://render.com/docs/free) |
| Vercel Hobby | Personal, noncommercial use and plan quotas. External rewrites time out after 120 seconds per request. [Hobby plan](https://vercel.com/docs/plans/hobby) · [Proxy limits](https://vercel.com/docs/limits#proxied-request-timeout) |
| Neon Free | Usage is bounded by compute, storage, and data-transfer quotas. Production and demo branches share project-level quotas. [Neon pricing](https://neon.com/pricing) |
| Backblaze B2 | Charges can apply to stored bytes, downloads, or operations outside the applicable allowances. Confirm account allowances and caps before enabling uploads. [B2 pricing](https://www.backblaze.com/cloud-storage/pricing) |
| Brevo Free | Up to 300 sends per day with an additional bounded transactional queue. [Brevo Free limits](https://help.brevo.com/hc/en-us/articles/208580669-FAQs-What-are-the-limits-of-the-Free-plan) |
| Groq Free | Limits vary by model and include request and token caps. [Groq rate limits](https://console.groq.com/docs/rate-limits) |

Public traffic can still consume shared hosting and database quotas. This release uses no paid resources or scheduled keep-alive traffic.
