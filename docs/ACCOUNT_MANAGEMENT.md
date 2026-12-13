# Account management

## New institution registration

Select **Register an institution** from the sign-in page. Enter the first administrator’s details, institutional name and type, timezone, and optional unique campus code. Accept the privacy policy and terms and submit the form. Open the email verification link and confirm the password you chose. After verification, sign in and finish campus setup. The verification link expires after 24 hours.

Administrators, teachers, students, and guardians use the same sign-in page. Each institution controls its existing membership. An institution code identifies a campus and cannot authorize a new person to join it.

## Create and activate staff and student accounts

1. Open **People → Teachers** or **People → Students** and select **Add teacher** or **Add student**.
2. Enter the profile and choose the department for a teacher or the assigned class section for a student. The section determines a student’s academic placement.
3. Choose **Email invitation** to submit a one-time activation link through the configured email service. The recipient creates a personal password on the activation page.
4. Choose **Temporary password** if email is unavailable. Copy the credential summary before dismissing it and share it privately. The recipient signs in with those credentials, changes the password, then signs in again.
5. Set the teacher’s subjects and sections in **People → Teacher Assignments**. Change a student’s section or semester through **People → Student Enrollments**.

The email invitation lifetime is 24 hours by default. A submitted invitation confirms acceptance by the outbound mail server. Check delivery through the mail service or the recipient before treating it as received. Test deployments can use Mailpit.

Teachers who need to add students require both the **Teacher student onboarding** institution setting and individual permission on their teacher profile. Their **Student Management** screen limits onboarding to their current assigned sections. Institution administrators handle the remaining account and enrollment actions.

## Import students

Open **People → Students → Import students**. Download the CSV or Excel template, complete up to 50 rows, and preserve the column headings. Use the `YYYY-MM-DD` date format and one class section per file. Select the class section and activation method and preview the file. Correct the reported row errors or import the valid rows. A conflicting account or delivery failure is reported on the row where it occurs. Copy any issued temporary passwords from the one-time credential panel.

## Guardian access

Open **People → Parents**, add the guardian, and open their profile details. Verify the relationship to each linked student. Each student can approve or withdraw attendance sharing from **Guardian Access**. An administrator can revoke a relationship from the guardian’s account. The guardian dashboard displays attendance through active, authorized links with student approval.

## Account access and migration

Open an account’s **Details** to unlock it, resend a pending email invitation, reset access, deactivate sign-in, or revoke sessions. An access reset uses the same invitation or temporary-password process as initial activation. Archive former staff to end their access and retain academic records. Change a student’s enrollment status to inactive or graduated when their academic participation ends. This ends the active enrollment and retains previous attendance.

Open **People → Account Invitations**, then filter by **Membership review required** for legacy accounts without trusted provisioning evidence. Verify each person’s identity, institutional role, and academic assignment before selecting **Verify membership**. Deactivate an account that cannot be validated. Existing accounts and attendance records remain in place while this review is performed. Legacy guardian links that relied on a default approval require fresh student consent before attendance is shared.

## Email configuration

Public institution registration needs an email transport. Configure `MAIL_ENABLED`, `SMTP_HOST`, `SMTP_PORT`, `SMTP_FROM`, and the provider’s authentication and encryption settings. Set `FRONTEND_URL` to the public application origin. Configure `INVITATION_TTL_MINUTES` if a shorter activation window is needed. Email delivery failures can be retried from the appropriate account action or handled with a temporary password.
