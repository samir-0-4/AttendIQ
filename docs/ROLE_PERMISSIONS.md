# Role Permissions & Access Matrix

Every permission below is enforced on the backend (`Spring Security` + service-level resource & tenant checks scoped by `SecurityUtils.currentInstitutionId()`), never solely in the frontend.

| Capability | ADMIN | TEACHER | STUDENT | PARENT |
| --- | :---: | :---: | :---: | :---: |
| Register new campus (`/auth/register`) | Public endpoint creates 1st Admin + new Institution only | Blocked | Blocked | Blocked |
| Campus Setup Wizard & Academic CRUD | Full (own campus only) | Read assigned subjects/sections only | Read own placement | — |
| Teacher / Parent onboarding & lifecycle | Full (own campus only) | Blocked | Blocked | Blocked |
| Student onboarding & CSV/XLSX bulk import | Full (own campus only) | Only if setting + per-teacher flag enabled; scoped to assigned active sections; no bulk import | Blocked | Blocked |
| Weekly timetable slots & lecture generation | Full (own campus only) | Blocked | Blocked | — |
| Open / Close / Reopen / Cancel lecture sessions | Full (own campus only) | Assigned active sessions only (Open/Close; Cancel/Reopen audited) | Blocked | Blocked |
| Mark attendance (Manual / Excel / Classroom AI / QR issue) | Any session in campus | Assigned active sessions only | Blocked | Blocked |
| Student check-in (QR redeem / Live Face verify) | Blocked | Blocked | Enrolled section while `OPEN` only | Blocked |
| Excuse submission & withdrawal | Blocked | Blocked | Own requests only | Blocked |
| Excuse review & attachment download | Any request in campus | Assigned sections/sessions only | Own attachment download only | Blocked (`403`) |
| Attendance corrections | Review any in campus | Review assigned sessions | Submit for own closed sessions | Blocked |
| Biometric consent & template deletion | Admin roster view (no raw embeddings in logs) | Blocked | Own consent & delete | Blocked |
| Analytics, Risk Radar & Exports | Campus-wide | Assigned sections/students | Own summary & risk | Linked + consented student summary only |
| Institution Policies & Audit Logs | Full (own campus only) | Blocked | Blocked | Blocked |
