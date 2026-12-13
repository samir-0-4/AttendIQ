# AttendIQ Security & Privacy Architecture

## Implemented Controls

- **Controlled Institutional Onboarding:** Public registration (`/api/v1/auth/register`) only creates a new institution + first administrator after email verification. Public signup for `TEACHER`, `STUDENT`, `PARENT`, and additional `ADMIN` accounts is disabled on both UI and backend (`InstitutionRegistrationService`). Institutions can never be joined via an institution code alone.
- **Authentication & Sessions:** BCrypt (cost 12) password hashing, short-lived HS512 JWT access tokens in `HttpOnly` cookies (`SameSite` configurable via `COOKIE_SAME_SITE`), refresh token rotation with family-wide reuse revocation, account lockout (5 failed attempts -> 15 min lock), temporary password forced rotation (`mustChangePassword`), login/API rate limiting, and optional RFC 6238 TOTP MFA.
- **CSRF, CSP & Transport:** `CookieCsrfTokenRepository` (`XSRF-TOKEN` / `X-XSRF-TOKEN`), Content-Security-Policy, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, and explicit CORS + WebSocket origin allowlists.
- **Multi-Tenant & Resource-Level Authorization:** Every query scopes by `institution_id` derived strictly from authenticated `UserPrincipal` (never client-supplied IDs).
  - **Teachers:** Scoped to active assignments/sessions (`LectureSessionAccess`, `TeacherStudentScope`, `ExcuseService`, `AttachmentController`). Unrelated teachers receive `403 Forbidden` when accessing excuse reviews or medical document downloads outside their classes.
  - **Students:** Can view/download only their own attendance, excuses, and attachments, and explicitly grant/withdraw guardian viewing consent.
  - **Parents:** Can access attendance summaries only for explicitly Admin-linked **and** student-consented children; receive `403 Forbidden` on private attachments, biometrics, assistant, and write endpoints.
- **Biometric Privacy:** Explicit opt-in consent (`biometric_consents`), AES-256-GCM encryption at rest (`face_embeddings.embedding_encrypted`), challenge-response server-validated liveness, instant deletion on consent revocation, and non-biometric Dynamic QR + manual alternatives always preserved.
- **File & Export Security:** Magic-byte validation (`JPG`, `PNG`, `PDF`), SHA-256 deduplication, private local or S3-compatible SigV4 object storage (`StorageService`), and CSV/Excel formula-injection sanitization.
- **Production Fail-Fast:** `ProductionConfigValidator` aborts startup under `prod` if `JWT_SECRET`, `BIOMETRIC_ENCRYPTION_KEY`, or `AI_SERVICE_TOKEN` use development placeholders; Swagger UI & OpenAPI docs are disabled in `prod`.

## Known Limitations & Institutional Responsibilities

- Passive anti-spoofing heuristics (blur/glare/static-frame detection) raise the bar against casual photo/replay spoofing, but cannot guarantee hardware-level Presentation Attack Detection without specialized depth/IR sensors.
- Dynamic QR codes expire rapidly (`qr_rotation_seconds`) and prevent replay, but physical presence verification remains the responsibility of classroom supervision.
- Institutions remain responsible for HTTPS/TLS termination, rotating production keys and S3 credentials, and complying with regional privacy laws (e.g., FERPA, GDPR, local student data protection regulations).
