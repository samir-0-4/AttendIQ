# AttendIQ Live Deployment Audit

13 December 2026 · `v2-development`

## Targets

| Environment | Frontend | Backend | Expected Neon branch |
| --- | --- | --- | --- |
| Production | [attendiq-eight.vercel.app](https://attendiq-eight.vercel.app) | [Production health](https://attendiq-backend-nzpl.onrender.com/actuator/health) | `main` |
| Public demo | [attendiq-demo-six.vercel.app](https://attendiq-demo-six.vercel.app) | [Demo health](https://attendiq-demo-backend.onrender.com/actuator/health) | `demo` |
| Shared inference | | [AI service health](https://attendiq-ai-service.onrender.com/health) | |

The source branch is [v2-development](https://github.com/samir-0-4/RollWise/tree/v2-development). Both backends run `44d4da2`. Both public Vercel frontends were promoted from the tested `e9a1c19` camera fix. The frontend-only push did not trigger a Render redeploy.

## Release changes

- Opening sign-in, registration, or a protected route checks `GET /api/v1/readiness`. The exact HTTP `200` JSON status `UP` indicates Spring is accepting traffic and the database is reachable. The client uses one request at a time, a 15-second request deadline, capped exponential backoff, at most 12 attempts and an overall limit of 200 seconds. Closing the route cancels the check. A sign-in request with an uncertain result requires a fresh user submission. The Docker image starts with Spring Boot’s extracted layers.
- Each canonical Vercel hostname proxies to its own backend. Unrecognized deployment hostnames have no backend rewrite. Authentication still uses first-party cookies and the existing CSRF checks.
- The demo keeps shared institutional data read-only. Session actions still work, and the calculator and attendance assistant accept read-only questions. Local predictions and AI status avoid shared inference calls. Global session, read, and export rate limits bound traffic within each running demo instance. A maintainer reseed, if needed, must target a verified demo branch and coordinate with active sessions.
- Production registration checks email availability before displaying its form. The server uses the same check before creating a pending registration. The verification step still requires the emailed token and registration password.

## Provider and physical verification

| Item | Status and evidence |
| --- | --- |
| Backblaze B2 | The provider sign-in page requested credentials. No authenticated bucket or key was available. Render has no B2 credentials configured. Production document uploads default to off. Local coverage exercises signed object requests, version-aware deletion and retention behavior. |
| Brevo | The provider requires sign-in and a verified sender. Render has no Brevo API key configured. The application supports HTTPS delivery for verification, role invitations, reset, and opted-in attendance notifications. Delivery to a real inbox is pending. The demo does not send mail. |
| Groq | The Groq console requires sign-in, and Render has no Groq key configured. Optional requests send a fixed intent and numeric or boolean attendance aggregates. Names, raw questions, medical details, and biometric data stay in the application. Provider errors fall back to deterministic answers. |
| Physical face verification | The preceding audit recorded live YuNet/SFace model readiness and blank-input rejection. No authorized physical test participants or inputs were available for this release. Enrollment, same-person verification, different-person rejection, unknown faces, poor lighting, liveness and print/replay rejection still require consented camera testing. Blink/liveness heuristics and model availability do not establish reliable anti-spoofing. |

Before enabling uploads, create a private B2 bucket and use an application key restricted to that bucket and the required object operations, including deletion by version ID. Store the credentials in production Render as `STORAGE_ENDPOINT`, `STORAGE_BUCKET`, `STORAGE_REGION`, `STORAGE_ACCESS_KEY` and `STORAGE_SECRET_KEY`. With `STORAGE_TYPE=s3` and `STORAGE_UPLOADS_ENABLED=false`, verify a synthetic file’s upload, download, and version deletion through the provider. Then verify app authorization, expiry and restart persistence from an isolated test configuration before enabling production uploads. Use synthetic, non-medical test files. [Backblaze S3 key permissions](https://www.backblaze.com/docs/cloud-storage-s3-compatible-app-keys)

Brevo uses a verified `MAIL_FROM`, `MAIL_PROVIDER=brevo`, `MAIL_API_KEY`, and `MAIL_ENABLED=true` in production Render. Prove delivery in approved test inboxes, then finish each real verification, activation, or reset link in the browser. The registration-availability endpoint checks configuration; it cannot prove inbox delivery. If Groq is enabled, use a free-tier `GROQ_API_KEY` in production Render and leave the demo on deterministic responses. [Brevo sender verification](https://help.brevo.com/hc/en-us/articles/208836149-Create-a-new-sender-From-name-and-From-email)

## Verification record

- Neon CLI confirmed distinct `main`, `demo`, and `staging` branches. No reset or branch writes were performed.
- A packaged local backend with a fresh PostgreSQL demo seed returned readiness `200` in eight seconds and accepted its first demo student login with `200`.
- At 21:03 IST on 13 December, after the Render idle window, Chrome opened both login pages. Render logs recorded fresh Spring Boot starts on both backends. Each page reached sign-in in 144.15 seconds. Chrome displayed the initial connection, service starting, and longer startup messages. Six readiness requests timed out as bounded and the next probe confirmed readiness. The demo student submitted once, received HTTP `200`, reached the student dashboard, and received secure HttpOnly session cookies. The production registration page showed email unavailable, so this check stopped at sign-in readiness.
- GitHub Actions passed all four jobs on `1bdadd0`, including OCR and the Docker build. [Run 49126682943](https://github.com/samir-0-4/RollWise/actions/runs/49126682943)
- Chrome tested the deployed demo frontend with all API requests intercepted. After simulated 502, 503, 504, timeout, and a 200 HTML startup response, the UI capped retries at 12 attempts. It offered manual recovery and sent one login POST after a separate simulated login timeout.
- Frontend lint, production build, and all 13 Vitest tests passed. Tests cover camera release and a fresh challenge after rejection or timeout, plus disabled camera check-in in the demo. GitHub Actions passed all four jobs on `e9a1c19`. Facial inference remains a separate physical test. [Run 49128059042](https://github.com/samir-0-4/RollWise/actions/runs/49128059042)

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
