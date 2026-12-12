# AttendIQ Security & Privacy Architecture

## Implemented Controls

- **Authentication & Sessions:** BCrypt (cost 12) password hashing, short-lived HS512 JWT access tokens in `HttpOnly`, `SameSite=Lax` cookies, refresh token rotation with family-wide reuse revocation, account lockout (5 failed attempts -> 15 min lock), and optional RFC 6238 TOTP MFA.
- **CSRF & Headers:** `CookieCsrfTokenRepository` (`XSRF-TOKEN` / `X-XSRF-TOKEN`) for browser cookie sessions, Content-Security-Policy, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, and strict CORS origin allowlisting.
- **Authorization & Tenant Isolation:** Every query scopes by `institution_id` from the authenticated `UserPrincipal`, enforces role checks via `@PreAuthorize`, and enforces ownership (students see only own records; teachers see assigned sessions/sections; parents see only explicitly linked and student-consented children without medical documents or biometrics).
- **Biometric Privacy:** Explicit opt-in consent (`biometric_consents`), AES-256-GCM encryption at rest (`face_embeddings.embedding_encrypted`), instant deletion on consent revocation, and non-biometric Dynamic QR + manual alternatives.
- **File & Export Security:** Magic-byte validation (`JPG`, `PNG`, `PDF`) + SHA-256 deduplication + private storage outside webroot + formula-injection sanitization (`=`, `+`, `-`, `@`, `\t`, `\r`) on CSV/Excel exports.
- **Production Fail-Fast:** `ProductionConfigValidator` aborts startup under `prod` if `JWT_SECRET`, `BIOMETRIC_ENCRYPTION_KEY`, or `AI_SERVICE_TOKEN` are missing or use development placeholders.

## Known Limitations & Institutional Responsibilities

- Passive anti-spoofing heuristics (blur/glare/static-frame detection) raise the bar against casual photo/replay spoofing, but cannot guarantee hardware-level Presentation Attack Detection without specialized depth/IR sensors.
- Dynamic QR codes expire rapidly (`qr_rotation_seconds`) and prevent replay, but classroom physical presence verification should still be backed by teacher oversight.
- Institutions deploying AttendIQ in production remain responsible for TLS termination (HTTPS), periodic key rotation, and regional biometric/student privacy compliance (e.g., FERPA, GDPR, local data protection laws).
