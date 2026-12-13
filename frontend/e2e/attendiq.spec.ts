import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import zlib from 'node:zlib';
import { test, expect, type Page } from '@playwright/test';

function makeSolidPng(width = 32, height = 32): Buffer {
  const sig = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  const crc32 = (buf: Buffer) => {
    let crc = 0xffffffff;
    for (const byte of buf) {
      crc ^= byte;
      for (let i = 0; i < 8; i++) crc = (crc >>> 1) ^ (crc & 1 ? 0xedb88320 : 0);
    }
    return (crc ^ 0xffffffff) >>> 0;
  };
  const chunk = (type: string, data: Buffer) => {
    const len = Buffer.alloc(4);
    len.writeUInt32BE(data.length, 0);
    const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
    const crc = Buffer.alloc(4);
    crc.writeUInt32BE(crc32(body), 0);
    return Buffer.concat([len, body, crc]);
  };
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 2; // RGB
  const raw = Buffer.alloc((width * 3 + 1) * height, 180);
  for (let y = 0; y < height; y++) raw[y * (width * 3 + 1)] = 0;
  const idat = zlib.deflateSync(raw);
  return Buffer.concat([sig, chunk('IHDR', ihdr), chunk('IDAT', idat), chunk('IEND', Buffer.alloc(0))]);
}

const SPEC_DIR = path.dirname(fileURLToPath(import.meta.url));
const INBOX_PATH =
  process.env.E2E_SMTP_INBOX ||
  '/Users/samiralam/.gemini/antigravity/brain/2276bbe6-e2a6-4ff8-a387-597dd5cb4b54/scratch/smtp_inbox.jsonl';
const SCREENSHOT_DIR = path.resolve(SPEC_DIR, '../../docs/screenshots');

fs.mkdirSync(SCREENSHOT_DIR, { recursive: true });

async function waitForEmailLink(recipientEmail: string, routePrefix: string): Promise<string> {
  const deadline = Date.now() + 15_000;
  while (Date.now() < deadline) {
    if (fs.existsSync(INBOX_PATH)) {
      const lines = fs
        .readFileSync(INBOX_PATH, 'utf-8')
        .split('\n')
        .filter((l) => l.trim().length > 0);
      for (let i = lines.length - 1; i >= 0; i--) {
        const entry = JSON.parse(lines[i]) as { to: string[]; body: string };
        const matchedRecipient = entry.to.some((t) =>
          t.toLowerCase().includes(recipientEmail.toLowerCase()),
        );
        if (matchedRecipient && entry.body.includes(routePrefix)) {
          const re = new RegExp(`https?://[^\\s]+${routePrefix.replace('/', '\\/')}#token=[^\\s]+`);
          const m = entry.body.match(re);
          if (m) {
            const url = new URL(m[0]);
            return `${url.pathname}${url.hash}`;
          }
        }
      }
    }
    await new Promise((r) => setTimeout(r, 250));
  }
  throw new Error(`Timed out waiting for ${routePrefix} email for ${recipientEmail}`);
}

async function signOut(page: Page) {
  await page.getByRole('button', { name: /Sign Out/i }).first().click();
  await expect(page).toHaveURL(/\/login/);
}

async function signIn(page: Page, email: string, password: string) {
  await page.goto('/login');
  await page.getByLabel('Email address').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: /^Sign In$/i }).click();
}

test.describe('AttendIQ Empty-DB End-to-End Verification', () => {
  test('public landing, restricted registration, calculator, and auth redirect', async ({ page, isMobile }) => {
    await page.goto('/');
    await expect(page.getByText(/Intelligent Attendance\. Smarter Education\./i).first()).toBeVisible();

    if (!isMobile) {
      await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'landing-desktop.png'), fullPage: false });
    }

    await page.goto('/register');
    await expect(page.getByRole('heading', { name: /Register a new institution/i })).toBeVisible();
    // Confirm public signup never exposes Student, Teacher, or Parent role selectors
    await expect(page.locator('option[value="STUDENT"]')).toHaveCount(0);
    await expect(page.locator('option[value="TEACHER"]')).toHaveCount(0);
    await expect(page.locator('option[value="PARENT"]')).toHaveCount(0);

    await page.goto('/calculator-public');
    await expect(page.getByRole('heading', { name: 'Attendance Calculator' })).toBeVisible();

    await page.goto('/admin');
    await expect(page).toHaveURL(/\/login/);
  });

  test('complete institutional lifecycle from empty database with multi-tenant isolation', async ({ page, isMobile }) => {
    test.skip(isMobile, 'Full multi-role lifecycle runs on desktop viewport; mobile suite verifies responsive UX separately.');
    page.on('dialog', (dialog) => dialog.accept());

    const runId = Date.now().toString().slice(-6);
    const adminEmail = `admin.${runId}@novacollege.edu`;
    const adminPass = 'AdminSecure!2026';
    const teacherEmail = `alan.${runId}@novacollege.edu`;
    const teacherNewPass = 'TeacherPass!2026';
    const studentEmail = `ada.${runId}@novacollege.edu`;
    const studentPass = 'StudentPass!2026';
    const parentEmail = `byron.${runId}@novacollege.edu`;
    const parentNewPass = 'ParentPass!2026';

    const today = new Date();
    const todayStr = today.toISOString().slice(0, 10);
    const startDate = new Date(today.getTime() - 30 * 86_400_000).toISOString().slice(0, 10);
    const endDate = new Date(today.getTime() + 180 * 86_400_000).toISOString().slice(0, 10);
    const isoWeekday = ((today.getUTCDay() + 6) % 7) + 1;

    // 1. Register Institution A + Admin A
    await page.goto('/register');
    await page.getByLabel('Administrator full name').fill('Dr. Grace Hopper');
    await page.getByLabel('Administrator email').fill(adminEmail);
    await page.getByLabel('Password', { exact: true }).fill(adminPass);
    await page.getByLabel('Confirm password').fill(adminPass);
    await page.getByLabel('Institution name').fill(`Nova Science College ${runId}`);
    await page.getByLabel('Institution code (optional)').fill(`NSC-${runId}`);
    await page.getByLabel('Institution timezone').selectOption('UTC');
    await page.locator('input[type="checkbox"]').check();
    await page.getByRole('button', { name: /Send verification email/i }).click();
    await expect(page.getByRole('heading', { name: /Check your email/i })).toBeVisible();

    // 2. Verify email via SMTP capture
    const verifyPath = await waitForEmailLink(adminEmail, '/verify-email');
    await page.goto(verifyPath);
    await page.getByLabel('Registration password').fill(adminPass);
    await page.getByRole('button', { name: /Verify email/i }).click();
    await expect(page).toHaveURL(/\/login/);

    // 3. Sign in -> confirm automatic redirect to Campus Setup Wizard
    await signIn(page, adminEmail, adminPass);
    await expect(page).toHaveURL(/\/admin\/setup/);
    await expect(page.getByRole('heading', { name: 'Campus Setup' })).toBeVisible();

    // Step 1: Institution Profile -> Save profile and continue
    await page.getByLabel('Institution address').fill('42 University Way');
    await page.getByLabel('Contact email').fill(`office.${runId}@novacollege.edu`);
    await page.getByRole('button', { name: /Save profile and continue/i }).click();
    await expect(page.getByText('Step 2 of 9')).toBeVisible();

    // Step 2: Academic Year
    await page.getByRole('button', { name: /Add Academic Year/i }).click();
    await page.getByLabel('Academic year name').fill('2026-2027');
    await page.getByLabel('Start date').fill(startDate);
    await page.getByLabel('End date').fill(endDate);
    await page.getByRole('button', { name: /^Save$/i }).click();
    await expect(page.getByRole('heading', { name: /^New Academic Year$/i })).toBeHidden();
    await page.getByRole('button', { name: /Next step/i }).click();
    await expect(page.getByText('Step 3 of 9')).toBeVisible();

    // Step 3: Attendance Policies (enable teacher student onboarding & 0 early opening issue)
    await page.getByLabel(/Allow authorized teachers to manage students/i).check();
    await page.getByRole('button', { name: /Save policies and continue/i }).click();
    await expect(page.getByText('Step 4 of 9')).toBeVisible();

    // Step 4: Departments & Programs
    await page.getByRole('button', { name: /Add Department/i }).click();
    await page.getByLabel('Department name').fill('Computer Science');
    await page.getByLabel('Department code').fill('CSE');
    await page.getByRole('button', { name: /^Save$/i }).click();
    await expect(page.getByRole('heading', { name: /^New Department$/i })).toBeHidden();

    await page.getByRole('button', { name: /Add Program/i }).click();
    await page.getByLabel('Program name').fill('B.Tech Computer Science');
    await page.getByLabel('Program code').fill('BTCS');
    await page.getByRole('combobox', { name: /^Department$/i }).selectOption({ label: 'Computer Science · CSE' });
    await page.getByRole('button', { name: /^Save$/i }).click();
    await expect(page.getByRole('heading', { name: /^New Program$/i })).toBeHidden();
    await page.getByRole('button', { name: /Next step/i }).click();
    await expect(page.getByText('Step 5 of 9')).toBeVisible();

    // Step 5: Semesters & Subjects
    await page.getByRole('button', { name: /Add Semester/i }).click();
    await page.getByLabel('Semester name').fill('Semester 1');
    await page.getByRole('combobox', { name: /^Academic year$/i }).selectOption({ label: '2026-2027' });
    await page.getByRole('combobox', { name: /^Program$/i }).selectOption({ label: 'B.Tech Computer Science · BTCS' });
    await page.getByLabel('Start date').fill(startDate);
    await page.getByLabel('End date').fill(endDate);
    await page.getByRole('button', { name: /^Save$/i }).click();
    await expect(page.getByRole('heading', { name: /^New Semester$/i })).toBeHidden();

    await page.getByRole('button', { name: /Add Subject/i }).click();
    await page.getByLabel('Subject name').fill('Data Structures');
    await page.getByLabel('Subject code').fill('CS101');
    await page.getByRole('combobox', { name: /^Department$/i }).selectOption({ label: 'Computer Science · CSE' });
    await page.getByRole('combobox', { name: /^Program$/i }).selectOption({ label: 'B.Tech Computer Science · BTCS' });
    await page.getByRole('combobox', { name: /^Semester$/i }).selectOption({ index: 1 });
    await page.getByRole('button', { name: /^Save$/i }).click();
    await expect(page.getByRole('heading', { name: /^New Subject$/i })).toBeHidden();
    await page.getByRole('button', { name: /Next step/i }).click();
    await expect(page.getByText('Step 6 of 9')).toBeVisible();

    // Step 6: Classrooms & Class Sections
    await page.getByRole('button', { name: /Add Classroom/i }).click();
    await page.getByLabel('Room code').fill('LH-101');
    await page.getByLabel('Seat capacity').fill('60');
    await page.getByRole('button', { name: /^Save$/i }).click();
    await expect(page.getByRole('heading', { name: /^New Classroom$/i })).toBeHidden();

    await page.getByRole('button', { name: /Add Class Section/i }).click();
    await page.getByLabel('Section name').fill('CSE-1A');
    await page.getByRole('combobox', { name: /^Department$/i }).selectOption({ label: 'Computer Science · CSE' });
    await page.getByRole('combobox', { name: /^Program$/i }).selectOption({ label: 'B.Tech Computer Science · BTCS' });
    await page.getByRole('combobox', { name: /^Semester$/i }).selectOption({ index: 1 });
    await page.getByRole('button', { name: /^Save$/i }).click();
    await expect(page.getByRole('heading', { name: /^New Class Section$/i })).toBeHidden();
    await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'setup-wizard.png'), fullPage: false });
    await page.getByRole('button', { name: /Next step/i }).click();

    // Step 7 -> Step 8 -> Step 9 -> Complete setup
    await expect(page.getByText('Step 7 of 9')).toBeVisible();
    await page.getByRole('button', { name: /Continue/i }).click();
    await expect(page.getByText('Step 8 of 9')).toBeVisible();
    await page.getByRole('button', { name: /Continue/i }).click();
    await expect(page.getByText('Step 9 of 9')).toBeVisible();
    await page.getByRole('button', { name: /Complete setup/i }).click();
    await expect(page).toHaveURL(/\/admin$/);

    // 4. Nested route reload, Dark Mode & Command Palette
    await page.goto('/admin/academic/subjects');
    await expect(page.getByText('Data Structures')).toBeVisible();
    await page.reload();
    await expect(page.getByText('Data Structures')).toBeVisible();

    await page.getByRole('button', { name: /Toggle theme/i }).click();
    await expect(page.locator('html')).toHaveClass(/dark/);
    await page.getByRole('button', { name: /Toggle theme/i }).click();

    // Check no horizontal overflow on desktop
    const desktopOverflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 2);
    expect(desktopOverflow).toBeFalsy();

    // 5. Onboard Teacher with Temporary Password
    await page.goto('/admin/teachers');
    await page.getByRole('button', { name: /Add teacher/i }).click();
    await page.getByLabel('Full name').fill('Prof. Alan Turing');
    await page.getByLabel('Login email').fill(teacherEmail);
    await page.getByLabel('Employee ID').fill(`EMP-${runId}`);
    await page.locator('form').getByRole('combobox', { name: /^Department$/i }).selectOption({ label: 'Computer Science' });
    await page.getByLabel('Designation').fill('Associate Professor');
    await page.getByLabel('Activation method').selectOption('TEMPORARY_PASSWORD');
    await page.getByRole('button', { name: /Create account/i }).click();

    const teacherCredBox = page.getByLabel('One-time credential summary');
    await expect(teacherCredBox).toBeVisible();
    const teacherCredText = await teacherCredBox.inputValue();
    const teacherTempPass = teacherCredText.match(/Temporary password:\s*(.+)/)?.[1]?.trim() ?? '';
    expect(teacherTempPass.length).toBeGreaterThanOrEqual(8);

    // Assign Teacher to Subject & Section
    await page.goto('/admin/academic/teacher-assignments');
    await page.getByRole('button', { name: /Add Assignment/i }).click();
    await page.locator('form').getByRole('combobox', { name: /^Teacher$/i }).selectOption({ index: 1 });
    await page.locator('form').getByRole('combobox', { name: /^Subject$/i }).selectOption({ index: 1 });
    await page.locator('form').getByRole('combobox', { name: /^Class section$/i }).selectOption({ index: 1 });
    await page.getByRole('button', { name: /^Save$/i }).click();
    await expect(page.getByRole('heading', { name: /^New Assignment$/i })).toBeHidden();
    await expect(page.getByText('Prof. Alan Turing').first()).toBeVisible();

    // 6. Onboard Student via Email Invitation
    await page.goto('/admin/students');
    await page.getByRole('button', { name: /Add student/i }).click();
    await page.getByLabel('Full name').fill('Ada Lovelace');
    await page.getByLabel('Login email').fill(studentEmail);
    await page.getByLabel('Roll number').fill(`CS-${runId}`);
    await page.getByLabel('Admission number').fill(`ADM-${runId}`);
    await page.getByLabel('Admission date').fill(todayStr);
    await page.locator('form').getByRole('combobox', { name: /^Class section$/i }).selectOption({ index: 1 });
    await page.getByLabel('Activation method').selectOption('EMAIL_INVITATION');
    await page.getByRole('button', { name: /Create account/i }).click();
    await expect(page.getByText('Ada Lovelace').first()).toBeVisible();
    const studentInvitePath = await waitForEmailLink(studentEmail, '/activate-account');

    // 7. Onboard Parent via Temporary Password and link to Ada
    await page.goto('/admin/parents');
    await page.getByRole('button', { name: /Add guardian/i }).click();
    await page.getByLabel('Full name').fill('Lord Byron');
    await page.getByLabel('Login email').fill(parentEmail);
    await page.getByLabel('Activation method').selectOption('TEMPORARY_PASSWORD');
    await page.getByRole('button', { name: /Create account/i }).click();

    const parentCredText = await page.getByLabel('One-time credential summary').inputValue();
    const parentTempPass = parentCredText.match(/Temporary password:\s*(.+)/)?.[1]?.trim() ?? '';
    expect(parentTempPass.length).toBeGreaterThanOrEqual(8);
    await page.getByRole('button', { name: /Dismiss credentials/i }).click();

    await page.getByRole('button', { name: /View details for Lord Byron/i }).click();
    await page.getByLabel(/Find a student/i).fill('Ada');
    await page.getByRole('combobox', { name: /^Student$/i }).selectOption({ index: 1 });
    await page.getByLabel(/verified this guardian/i).check();
    await page.getByRole('button', { name: /Verify relationship/i }).click();
    await expect(page.getByText(/Ada Lovelace ·/i)).toBeVisible();

    // 8. Admin creates Timetable Slot covering all-day today + generates Lecture Sessions
    await page.goto('/timetable');
    await page.getByRole('button', { name: /Add Timetable Slot/i }).click();
    await page.getByRole('combobox', { name: /^Class Section$/i }).selectOption({ index: 1 });
    await page.getByRole('combobox', { name: /^Subject$/i }).selectOption({ index: 1 });
    await page.getByRole('combobox', { name: /^Teacher$/i }).selectOption({ index: 1 });
    await page.getByRole('combobox', { name: /^Classroom$/i }).selectOption({ index: 1 });
    await page.getByLabel('Day of Week').selectOption(String(isoWeekday));
    await page.getByLabel('Start Time').fill('00:01');
    await page.getByLabel('End Time').fill('23:59');
    await page.getByRole('button', { name: /Save Slot/i }).click();
    await expect(page.getByText(/Timetable slot added/i)).toBeVisible();
    await page.getByRole('button', { name: /Generate Next 14 Days/i }).click();
    await expect(page.getByText(/Generated \d+ lecture session/i)).toBeVisible();
    await expect(page.getByText('CS101').first()).toBeVisible();

    await signOut(page);

    // 9. Teacher first login -> forced password change -> re-login -> Open Session + Dynamic QR
    await signIn(page, teacherEmail, teacherTempPass);
    await expect(page).toHaveURL(/\/change-temporary-password/);
    await page.getByLabel('Temporary password').fill(teacherTempPass);
    await page.getByLabel('New password', { exact: true }).fill(teacherNewPass);
    await page.getByLabel('Confirm new password').fill(teacherNewPass);
    await page.getByRole('button', { name: /Update password/i }).click();
    await expect(page).toHaveURL(/\/login/);

    await signIn(page, teacherEmail, teacherNewPass);
    await expect(page).toHaveURL(/\/teacher/);
    await expect(page.getByText('Faculty Teaching Console')).toBeVisible();

    // Teacher cannot access admin settings
    await page.goto('/admin/settings');
    await expect(page).toHaveURL(/\/teacher/);

    await page.goto('/teacher/attendance');
    await page.getByRole('button', { name: /Open Session/i }).click();
    await expect(page.getByRole('button', { name: /Close Session/i })).toBeVisible();

    // Classroom Photo check against live FastAPI /status + empty biometric roster guard
    await page.getByRole('button', { name: /^Classroom Photo$/i }).click();
    await page.locator('input[accept="image/jpeg,image/png"]').setInputFiles({
      name: 'room.png',
      mimeType: 'image/png',
      buffer: makeSolidPng(48, 48),
    });
    await expect(page.getByText(/No enrolled face embeddings found/i)).toBeVisible();

    // Excel roster template download & workbook preview
    await page.getByRole('button', { name: /^Excel Upload$/i }).click();
    const downloadPromise = page.waitForEvent('download');
    await page.getByRole('button', { name: /Download roster template/i }).click();
    const templateDownload = await downloadPromise;
    const templatePath = await templateDownload.path();
    expect(templatePath).toBeTruthy();
    if (templatePath) {
      await page.locator('input[accept=".xlsx"]').setInputFiles({
        name: templateDownload.suggestedFilename() || 'attendance.xlsx',
        mimeType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        buffer: fs.readFileSync(templatePath),
      });
      await page.getByRole('button', { name: /Preview workbook/i }).click();
      await expect(page.getByText(/0 ready · 1 skipped or invalid/i)).toBeVisible();
    }

    await page.getByRole('button', { name: /^Dynamic QR$/i }).click();
    await page.getByRole('button', { name: /Generate Dynamic QR/i }).click();
    const qrTokenBox = page.locator('p.break-all.font-mono');
    await expect(qrTokenBox).toBeVisible();
    const qrToken = (await qrTokenBox.textContent())?.trim() ?? '';
    expect(qrToken.split('.').length).toBe(4);
    await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'teacher-qr.png'), fullPage: false });

    await signOut(page);

    // 10. Student activates email invitation, logs in, checks placement, QR check-in, guardian consent, excuse + withdraw, calculator & assistant
    await page.goto(studentInvitePath);
    await page.getByLabel('New password', { exact: true }).fill(studentPass);
    await page.getByLabel('Confirm new password').fill(studentPass);
    await page.getByRole('button', { name: /Activate account/i }).click();
    await expect(page).toHaveURL(/\/login/);

    await signIn(page, studentEmail, studentPass);
    await expect(page).toHaveURL(/\/student/);
    await expect(page.getByRole('heading', { name: 'Ada Lovelace' })).toBeVisible();
    await expect(page.getByText(/CSE-1A/).first()).toBeVisible();
    await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'student-dashboard.png'), fullPage: false });

    // QR Check-In + Replay rejection
    await page.goto('/student/checkin');
    await page.getByPlaceholder(/Paste QR token/i).fill(qrToken);
    await page.getByRole('button', { name: /^Verify QR$/i }).click();
    await expect(page.getByText(/Attendance marked via QR!/i)).toBeVisible();
    await page.getByPlaceholder(/Paste QR token/i).fill(qrToken);
    await page.getByRole('button', { name: /^Verify QR$/i }).click();
    await expect(page.getByText(/QR check-in failed/i)).toBeVisible();

    // Grant guardian viewing consent
    await page.goto('/student/biometrics');
    await expect(page.getByText('Lord Byron')).toBeVisible();
    await page.getByRole('button', { name: /Allow Viewing/i }).click();
    await expect(page.getByRole('button', { name: /Withdraw Access/i })).toBeVisible();

    // Submit excuse + inspect + withdraw another excuse
    await page.goto('/excuses');
    await page.getByPlaceholder(/Describe the reason/i).fill('Attending science symposium');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'note.png',
      mimeType: 'image/png',
      buffer: makeSolidPng(120, 60),
    });
    await page.getByRole('button', { name: /Submit Request/i }).click();
    await expect(page.getByText(/Excuse request submitted/i)).toBeVisible();
    await page.getByRole('button', { name: /Inspect/i }).first().click();
    await expect(page.getByText(/Does Not Verify Authenticity/i)).toBeVisible();
    await page.getByRole('button', { name: /Withdraw Request/i }).click();
    await expect(page.getByText('WITHDRAWN', { exact: true })).toBeVisible();

    // Calculator & Assistant
    await page.goto('/calculator');
    await expect(page.getByRole('heading', { name: 'Attendance Calculator' })).toBeVisible();

    await signOut(page);

    // 10b. Teacher verifies Manual Roster & closes Session -> finalizes 100.0% across Reports, Student, Assistant & Parent
    await signIn(page, teacherEmail, teacherNewPass);
    await expect(page).toHaveURL(/\/teacher/);
    await page.goto('/teacher/attendance');
    await expect(page.getByText('Ada Lovelace')).toBeVisible();
    await page.getByRole('button', { name: /Close Session/i }).click();
    await expect(page.getByText(/All students in the roster have an attendance record/i)).toBeVisible();
    await page.locator('dialog').getByRole('button', { name: /^Close session$/i }).click();
    await expect(page.getByText('CLOSED', { exact: true }).first()).toBeVisible();

    await page.goto('/reports');
    await expect(page.getByText('Ada Lovelace').first()).toBeVisible();
    const csvExport = await page.request.get('/api/v1/reports/attendance/export?format=csv');
    expect(csvExport.status()).toBe(200);
    const xlsxExport = await page.request.get('/api/v1/reports/attendance/export?format=xlsx');
    expect(xlsxExport.status()).toBe(200);
    const pdfExport = await page.request.get('/api/v1/reports/attendance/export?format=pdf');
    expect(pdfExport.status()).toBe(200);
    await signOut(page);

    // Student & Assistant consistency check (100.0%)
    await signIn(page, studentEmail, studentPass);
    await expect(page).toHaveURL(/\/student/);
    await expect(page.getByText('100.0%').first()).toBeVisible();
    await page.goto('/assistant');
    await page.getByPlaceholder(/Ask about your attendance/i).fill('What is my attendance percentage?');
    await page.getByRole('button', { name: /^Send$/i }).click();
    await expect(page.getByText(/100\.0%/).first()).toBeVisible();

    await signOut(page);

    // 11. Parent first login -> temp password change -> sees Ada's linked summary
    await signIn(page, parentEmail, parentTempPass);
    await expect(page).toHaveURL(/\/change-temporary-password/);
    await page.getByLabel('Temporary password').fill(parentTempPass);
    await page.getByLabel('New password', { exact: true }).fill(parentNewPass);
    await page.getByLabel('Confirm new password').fill(parentNewPass);
    await page.getByRole('button', { name: /Update password/i }).click();
    await expect(page).toHaveURL(/\/login/);

    await signIn(page, parentEmail, parentNewPass);
    await expect(page).toHaveURL(/\/parent/);
    await expect(page.locator('main select')).toContainText('Ada Lovelace');
    await expect(page.getByText('100.0%').first()).toBeVisible();
    await expect(page.getByText(/Privacy notice: Medical documents/i)).toBeVisible();
    await signOut(page);

    // 12. Multi-tenant UI check: register second Institution B -> verify zero bleed
    const adminBEmail = `adminb.${runId}@apexarts.edu`;
    await page.goto('/register');
    await page.getByLabel('Administrator full name').fill('Dr. Ada Second');
    await page.getByLabel('Administrator email').fill(adminBEmail);
    await page.getByLabel('Password', { exact: true }).fill(adminPass);
    await page.getByLabel('Confirm password').fill(adminPass);
    await page.getByLabel('Institution name').fill(`Apex Arts University ${runId}`);
    await page.getByLabel('Institution code (optional)').fill(`AAU-${runId}`);
    await page.getByLabel('Institution timezone').selectOption('UTC');
    await page.locator('input[type="checkbox"]').check();
    await page.getByRole('button', { name: /Send verification email/i }).click();

    const verifyBPath = await waitForEmailLink(adminBEmail, '/verify-email');
    await page.goto(verifyBPath);
    await page.getByLabel('Registration password').fill(adminPass);
    await page.getByRole('button', { name: /Verify email/i }).click();
    await expect(page).toHaveURL(/\/login/);
    await signIn(page, adminBEmail, adminPass);
    await expect(page).toHaveURL(/\/admin\/setup/);
    await page.goto('/admin/teachers');
    await expect(page.getByText('Prof. Alan Turing')).toHaveCount(0);
    await page.goto('/admin/students');
    await expect(page.getByText('Ada Lovelace')).toHaveCount(0);
  });

  test('mobile viewport navigation, overflow check, and screenshot', async ({ page, isMobile }) => {
    test.skip(!isMobile, 'Mobile layout check runs on mobile viewport project.');
    await page.goto('/');
    await expect(page.getByText(/Intelligent Attendance\. Smarter Education\./i).first()).toBeVisible();
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 2);
    expect(overflow).toBeFalsy();
    await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'mobile-landing.png'), fullPage: false });
  });
});
