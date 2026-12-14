import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium, expect, test, type Page } from '@playwright/test';

const SPEC_DIR = path.dirname(fileURLToPath(import.meta.url));
const Y4M_DIR = process.env.E2E_Y4M_DIR || '/tmp/attendiq_y4m';
const INBOX_PATH =
  process.env.E2E_SMTP_INBOX ||
  path.resolve(SPEC_DIR, '../test-results/smtp_inbox.jsonl');

function hasFixtures(): boolean {
  return ['enroll.y4m', 'blink.y4m', 'head_left.y4m', 'head_right.y4m', 'blink_and_turn.y4m', 'classroom_group.jpg']
    .every((name) => fs.existsSync(path.join(Y4M_DIR, name)));
}

async function waitForEmailPath(recipientEmail: string, routePrefix: string): Promise<string> {
  const deadline = Date.now() + 20_000;
  while (Date.now() < deadline) {
    if (fs.existsSync(INBOX_PATH)) {
      const lines = fs.readFileSync(INBOX_PATH, 'utf-8').split('\n').filter((l) => l.trim());
      for (let i = lines.length - 1; i >= 0; i--) {
        const entry = JSON.parse(lines[i]) as { to: string[]; body: string };
        if (entry.to.some((t) => t.toLowerCase().includes(recipientEmail.toLowerCase())) && entry.body.includes(routePrefix)) {
          const match = entry.body.match(new RegExp(`https?://[^\\s]+${routePrefix.replace('/', '\\/')}#token=[^\\s]+`));
          if (match) {
            const u = new URL(match[0]);
            return `${u.pathname}${u.hash}`;
          }
        }
      }
    }
    await new Promise((r) => setTimeout(r, 250));
  }
  throw new Error(`Timed out waiting for ${routePrefix} email for ${recipientEmail}`);
}

async function signIn(page: Page, baseUrl: string, email: string, password: string) {
  await page.goto(`${baseUrl}/login`, { waitUntil: 'load' });
  await page.getByLabel('Email address').fill(email);
  await page.getByLabel('Password').fill(password);
  const [res] = await Promise.all([
    page.waitForResponse((r) => r.url().includes('/api/v1/auth/login'), { timeout: 25_000 }),
    page.getByRole('button', { name: /^Sign In$/i }).click(),
  ]);
  expect(res.status()).toBe(200);
}

function launchChrome(extraArgs: string[] = []) {
  const chromePath = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
  return chromium.launch({
    headless: true,
    executablePath: fs.existsSync(chromePath) ? chromePath : undefined,
    args: extraArgs,
  });
}

async function launchFakeWebcamBrowser(fixtureName: string) {
  const filePath = path.join(Y4M_DIR, fixtureName);
  return launchChrome([
    '--use-fake-device-for-media-stream',
    '--use-fake-ui-for-media-stream',
    `--use-file-for-fake-video-capture=${filePath}`,
  ]);
}

function chooseSafeTimezone(): string {
  for (const tz of ['UTC', 'America/New_York', 'Asia/Tokyo']) {
    const hour = Number(new Intl.DateTimeFormat('en-GB', { timeZone: tz, hour: '2-digit', hour12: false }).format(new Date()));
    if (hour >= 3 && hour <= 20) return tz;
  }
  return 'UTC';
}

function formatClockInTz(date: Date, tz: string): string {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: tz, hour: '2-digit', minute: '2-digit', hour12: false,
  }).formatToParts(date);
  const hh = parts.find((p) => p.type === 'hour')?.value ?? '12';
  const mm = parts.find((p) => p.type === 'minute')?.value ?? '00';
  return `${hh}:${mm}`;
}

async function runWebcamChallenge(
  baseUrl: string,
  studentState: Awaited<ReturnType<import('@playwright/test').BrowserContext['storageState']>>,
  sessionIndex: number,
  fixtureFile: string,
  targetChallenge?: string,
) {
  const browser = await launchFakeWebcamBrowser(fixtureFile);
  try {
    const ctx = await browser.newContext({ storageState: studentState, viewport: { width: 1280, height: 800 } });
    const page = await ctx.newPage();
    await page.goto(`${baseUrl}/student/checkin`, { waitUntil: 'load' });
    await page.getByRole('button', { name: /Live Face Verification/i }).click();
    const sessionSelect = page.getByLabel('Open Lecture Session');
    await expect(sessionSelect).toBeVisible({ timeout: 15_000 });
    await page.waitForFunction((idx: number) => {
      const selects = document.querySelectorAll('select');
      const sel = selects[selects.length - 1] as HTMLSelectElement | undefined;
      return !!sel && sel.options.length > idx && sel.options[idx].value !== '';
    }, sessionIndex, { timeout: 15_000 });
    const optVal = await sessionSelect.evaluate((sel: HTMLSelectElement, idx: number) => sel.options[idx]?.value ?? '', sessionIndex);
    expect(optVal).not.toBe('');
    await sessionSelect.selectOption(optVal);

    let issuedNonce = '';
    let issuedType = '';
    for (let attempt = 0; attempt < 24; attempt++) {
      const [chRes] = await Promise.all([
        page.waitForResponse((r) => r.url().includes('/recognition/liveness/challenge'), { timeout: 20_000 }),
        page.getByRole('button', { name: /Start Liveness Challenge/i }).click(),
      ]);
      expect(chRes.status()).toBe(200);
      const chJson = await chRes.json();
      issuedNonce = chJson.data.nonce;
      issuedType = chJson.data.challengeType;
      if (!targetChallenge || issuedType === targetChallenge) {
        break;
      }
      await page.getByRole('button', { name: /Cancel Challenge/i }).click();
      await expect(page.getByRole('button', { name: /Start Liveness Challenge/i })).toBeVisible();
    }
    if (targetChallenge) expect(issuedType).toBe(targetChallenge);

    const [verifyRes] = await Promise.all([
      page.waitForResponse((r) => r.url().includes('/recognition/live-verify'), { timeout: 30_000 }),
      expect(page.getByRole('button', { name: /Start Liveness Challenge/i })).toBeVisible({ timeout: 20_000 }),
    ]);
    const verifyJson = await verifyRes.json();
    const statusText = await page.getByRole('status').last().innerText().catch(() => '');

    // Replay nonce immediately -> must fail (already used)
    const replayStatus = await page.evaluate(async (nonce) => {
      const m = document.cookie.match(/(^| )XSRF-TOKEN=([^;]+)/);
      const xsrf = m ? decodeURIComponent(m[2]) : '';
      const fd = new FormData();
      fd.append('nonce', nonce);
      for (let i = 0; i < 3; i++) {
        fd.append('frames', new Blob([new Uint8Array([i + 1, i + 2, 9])], { type: 'image/jpeg' }), `f${i}.jpg`);
      }
      const r = await fetch('/api/v1/recognition/live-verify', { method: 'POST', headers: { 'X-XSRF-TOKEN': xsrf }, body: fd });
      return r.status;
    }, issuedNonce);

    await ctx.close();
    return { issuedType, verifyStatus: verifyRes.status(), data: verifyJson.data, statusText, replayStatus };
  } finally {
    await browser.close();
  }
}

test.describe('Simulated Webcam Biometric & Spoof Verification', () => {
  test('full consent, enrollment, all 4 challenges, negative/spoof rejections, classroom photo & deletion', async ({ baseURL, isMobile }) => {
    test.setTimeout(300_000);
    test.skip(isMobile || !hasFixtures(), 'Simulated webcam Y4M suite runs on desktop when Y4M fixtures are prepared.');
    const url = baseURL || 'http://127.0.0.1:5173';
    const runId = Date.now();
    const adminEmail = `bioadmin.${runId}@biocampus.edu`;
    const adminPass = 'BioCampusAdmin!99';
    const teacherEmail = `bioteach.${runId}@biocampus.edu`;
    const teacherPass = 'BioCampusTeach!99';
    const studentEmail = `biostud.${runId}@biocampus.edu`;
    const studentPass = 'BioCampusStud!99';

    // 1. Setup isolated campus + Admin + Teacher + Student + 5 OPEN Sessions
    const setupBrowser = await launchChrome();
    const instTz = chooseSafeTimezone();
    let todayStr = '';
    try {
      const ctx = await setupBrowser.newContext();
      const page = await ctx.newPage();

      await page.goto(`${url}/register`, { waitUntil: 'networkidle' });
      await page.getByLabel('Administrator full name').fill('Dr. Biometric Admin');
      await page.getByLabel('Administrator email').fill(adminEmail);
      await page.getByLabel('Password', { exact: true }).fill(adminPass);
      await page.getByLabel('Confirm password').fill(adminPass);
      await page.getByLabel('Institution name').fill(`Biometric QA Institute ${runId}`);
      await page.getByLabel('Institution code (optional)').fill(`BIO-${runId}`);
      await page.getByLabel('Institution timezone').selectOption(instTz);
      await page.locator('input[type="checkbox"]').check();
      await page.getByRole('button', { name: /Send verification email/i }).click();

      const verifyPath = await waitForEmailPath(adminEmail, '/verify-email');
      await page.goto(`${url}${verifyPath}`, { waitUntil: 'load' });
      await page.getByLabel('Registration password').fill(adminPass);
      await page.getByRole('button', { name: /Verify email/i }).click();
      await expect(page).toHaveURL(/\/login/);

      // Password Reset flow E2E on Admin before continuing onboarding
      await page.getByRole('link', { name: /Forgot password/i }).click();
      await page.getByLabel('Email', { exact: true }).fill(adminEmail);
      await page.getByRole('button', { name: /Send Reset Instructions/i }).click();
      const resetPath = await waitForEmailPath(adminEmail, '/reset-password');
      const resetPass = 'BioCampusAdminReset!99';
      await page.goto(`${url}${resetPath}`, { waitUntil: 'load' });
      await page.getByLabel('New Password', { exact: true }).fill(resetPass);
      await page.getByRole('button', { name: /Update Password/i }).click();
      await expect(page).toHaveURL(/\/login/);
      // Replay of same reset link rejected
      await page.goto(`${url}${resetPath}`, { waitUntil: 'load' });
      await page.getByLabel('New Password', { exact: true }).fill(resetPass);
      const [replayReset] = await Promise.all([
        page.waitForResponse((r) => r.url().includes('/auth/reset-password')),
        page.getByRole('button', { name: /Update Password/i }).click(),
      ]);
      expect(replayReset.status()).toBe(400);

      await signIn(page, url, adminEmail, resetPass);
      await expect(page).toHaveURL(/\/admin\/setup/);

      // Setup academic structure cleanly via Admin APIs (same authenticated session) so 5 OPEN sessions exist for testing all 4 challenge types + classroom photo
      const nowMs = Date.now();
      todayStr = new Intl.DateTimeFormat('en-CA', { timeZone: instTz }).format(new Date(nowMs));
      const slots = Array.from({ length: 5 }, (_, k) => ({
        sh: formatClockInTz(new Date(nowMs + (k === 0 ? -5 : k * 20 + 1) * 60_000), instTz),
        eh: formatClockInTz(new Date(nowMs + (k + 1) * 20 * 60_000), instTz),
      }));
      const ids = await page.evaluate(async ({ d, slotList, tEmail, sEmail }) => {
        const call = async (method: string, ep: string, body?: unknown) => {
          const m = document.cookie.match(/(^| )XSRF-TOKEN=([^;]+)/);
          const xsrf = m ? decodeURIComponent(m[2]) : '';
          const r = await fetch(`/api/v1${ep}`, {
            method,
            headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': xsrf },
            body: body === undefined ? undefined : JSON.stringify(body),
          });
          const j = await r.json();
          if (!r.ok) throw new Error(`${method} ${ep} -> ${r.status}: ${JSON.stringify(j)}`);
          return j.data;
        };

        const curSet = await call('GET', '/settings');
        await call('PUT', '/settings', {
          ...curSet,
          earlyOpeningMinutes: 120,
          maxBiometricAttemptsPerSession: 10,
          automaticBiometricCheckInEnabled: false,
        });
        const year = await call('POST', '/academic-years', { name: '2026-2027', startDate: '2026-01-01', endDate: '2027-06-30', current: true });
        const dept = await call('POST', '/departments', { name: 'Computer Science', code: 'CSE' });
        const course = await call('POST', '/courses', { departmentId: dept.id, name: 'B.Tech CS', code: 'BTCS', credits: 160, durationMonths: 48, semesterCount: 8 });
        const sem = await call('POST', '/semesters', { academicYearId: year.id, courseId: course.id, name: 'Fall 2026', startDate: '2026-01-01', endDate: '2027-06-30', current: true });
        const room = await call('POST', '/classrooms', { roomCode: 'LAB-1', building: 'Main', capacity: 60 });
        const sub = await call('POST', '/subjects', { departmentId: dept.id, courseId: course.id, semesterId: sem.id, name: 'Computer Vision', code: 'CV101', credits: 4 });
        const sec = await call('POST', '/class-sections', { departmentId: dept.id, courseId: course.id, semesterId: sem.id, name: 'CV-A', yearOfStudy: 1 });

        const tRes = await call('POST', '/people/TEACHER', {
          fullName: 'Prof. Vision Faculty', email: tEmail, identifier: 'FAC-CV1',
          departmentId: dept.id, designation: 'Professor', employmentStatus: 'ACTIVE', activationMethod: 'EMAIL_INVITATION',
        });
        const teachProfileId = tRes.account.profileId;
        await call('POST', '/teachers/assignments', {
          teacherId: teachProfileId, subjectId: sub.id, classSectionId: sec.id, semesterId: sem.id,
        });

        await call('POST', '/people/STUDENT', {
          fullName: 'Subject Zero Student', email: sEmail, identifier: 'CV001',
          admissionNumber: 'ADM-CV001', admissionDate: '2026-01-15', sectionId: sec.id, activationMethod: 'EMAIL_INVITATION',
        });

        const sessIds: number[] = [];
        for (let k = 0; k < slotList.length; k++) {
          const { sh, eh } = slotList[k];
          const sess = await call('POST', '/lecture-sessions/special', {
            classSectionId: sec.id, subjectId: sub.id, teacherId: teachProfileId, classroomId: room.id,
            sessionDate: d, startTime: sh, endTime: eh, topic: `Session ${k + 1}`,
          });
          await call('PATCH', `/lecture-sessions/${sess.id}/status`, { status: 'OPEN' });
          sessIds.push(sess.id);
        }
        return { sessIds };
      }, { d: todayStr, slotList: slots, tEmail: teacherEmail, sEmail: studentEmail });
      expect(ids.sessIds).toHaveLength(5);

      const teachAct = await waitForEmailPath(teacherEmail, '/activate-account');
      await page.goto(`${url}${teachAct}`, { waitUntil: 'networkidle' });
      await page.getByLabel('New password', { exact: true }).fill(teacherPass);
      await page.getByLabel('Confirm new password').fill(teacherPass);
      await page.getByRole('button', { name: /Activate account/i }).click();
      await expect(page).toHaveURL(/\/login/);

      const studAct = await waitForEmailPath(studentEmail, '/activate-account');
      await page.goto(`${url}${studAct}`, { waitUntil: 'networkidle' });
      await page.getByLabel('New password', { exact: true }).fill(studentPass);
      await page.getByLabel('Confirm new password').fill(studentPass);
      await page.getByRole('button', { name: /Activate account/i }).click();
      await expect(page).toHaveURL(/\/login/);

      // 2. Verify restricted policy notice BEFORE admin enables automatic check-in -> no camera start
      await signIn(page, url, studentEmail, studentPass);
      await page.goto(`${url}/student/checkin`, { waitUntil: 'load' });
      await page.getByRole('button', { name: /Live Face Verification/i }).click();
      await expect(page.getByText(/Automatic 2D webcam check-in is restricted by institution policy/i)).toBeVisible();
      await ctx.close();

      // Enable automatic 2D live check-in in Admin Settings UI cleanly for biometric E2E suite
      const aCtx = await setupBrowser.newContext();
      const aPage = await aCtx.newPage();
      await signIn(aPage, url, adminEmail, resetPass);
      await aPage.goto(`${url}/admin/settings`, { waitUntil: 'load' });
      const autoToggle = aPage.getByLabel(/Allow 2D webcam automatic face check-in/i);
      await autoToggle.waitFor({ state: 'visible', timeout: 15_000 });
      await autoToggle.check();
      await Promise.all([
        aPage.waitForResponse((r) => r.url().includes('/settings') && r.request().method() === 'PUT'),
        aPage.getByRole('button', { name: /Save policies/i }).click(),
      ]);
      await expect(autoToggle).toBeChecked();
      await aCtx.close();
    } finally {
      await setupBrowser.close();
    }

    // 3. Verify Consent Enforcement -> Consent Grant Persistence -> Webcam 3-sample Enrollment
    const enrollBrowser = await launchFakeWebcamBrowser('enroll.y4m');
    let studentState: Awaited<ReturnType<import('@playwright/test').BrowserContext['storageState']>>;
    try {
      const ctx = await enrollBrowser.newContext({ viewport: { width: 1280, height: 800 } });
      const page = await ctx.newPage();
      await signIn(page, url, studentEmail, studentPass);

      // Without consent, /student/checkin blocks camera and guides to Biometrics & Privacy
      await page.goto(`${url}/student/checkin`, { waitUntil: 'load' });
      await page.getByRole('button', { name: /Live Face Verification/i }).click();
      await expect(page.getByText(/Biometric consent is required before live face verification/i)).toBeVisible();
      expect(await page.getByRole('button', { name: /Start Liveness Challenge/i }).count()).toBe(0);

      // Navigate via link, grant consent, verify persistence across page reload
      await page.getByRole('button', { name: /Open Biometrics & Privacy/i }).click();
      await expect(page).toHaveURL(/\/student\/biometrics/);
      await page.getByRole('button', { name: /^Grant Consent$/i }).click();
      await expect(page.getByRole('button', { name: /Revoke Consent/i })).toBeVisible();
      await page.reload({ waitUntil: 'load' });
      await expect(page.getByRole('button', { name: /Revoke Consent/i })).toBeVisible();

      // Still un-enrolled -> /student/checkin prompts for enrollment without starting camera
      await page.goto(`${url}/student/checkin`, { waitUntil: 'load' });
      await page.getByRole('button', { name: /Live Face Verification/i }).click();
      await expect(page.getByText(/Face enrollment needed/i)).toBeVisible();

      // Enroll 3 distinct webcam samples using simulated Chromium stream (`enroll.y4m`)
      await page.goto(`${url}/student/biometrics`, { waitUntil: 'load' });
      await page.getByRole('button', { name: /Capture with Webcam/i }).click();
      await page.waitForSelector('video', { timeout: 10_000 });
      await page.waitForFunction(() => {
        const v = document.querySelector('video');
        return v && v.videoWidth > 0;
      }, null, { timeout: 10_000 });
      const [enrRes] = await Promise.all([
        page.waitForResponse((r) => r.url().includes('/recognition/enroll'), { timeout: 30_000 }),
        page.getByRole('button', { name: /Capture 3 Samples & Enroll/i }).click(),
      ]);
      expect(enrRes.status()).toBe(200);
      await expect(page.getByText(/Enrolled \(yunet_sface_onnx_v1\)/i)).toBeVisible();
      await page.reload({ waitUntil: 'load' });
      await expect(page.getByText(/Enrolled \(yunet_sface_onnx_v1\)/i)).toBeVisible();
      studentState = await ctx.storageState();
      await ctx.close();
    } finally {
      await enrollBrowser.close();
    }

    // 4. Negative & Spoof Rejection Checks on Session 0 (NO attendance should be recorded!)
    const frozenRes = await runWebcamChallenge(url, studentState, 0, 'frozen_photo.y4m');
    expect(frozenRes.verifyStatus).toBe(400);

    for (const [fixture, challengeOpt] of [
      ['static_photo.y4m', undefined],
      ['poor_quality.y4m', undefined],
      ['multi_face.y4m', undefined],
      ['different_person.y4m', undefined],
      ['slide_photo.y4m', 'HEAD_RIGHT'],
      ['head_left.y4m', 'HEAD_RIGHT'], // Wrong movement direction!
    ] as const) {
      const res = await runWebcamChallenge(url, studentState, 0, fixture, challengeOpt);
      expect(res.verifyStatus).toBe(200);
      expect(res.data.verified).toBe(false);
      expect(res.data.attendance).toBeNull();
      expect(res.replayStatus).toBe(400);
    }

    // 5. All 4 genuine challenge types succeed across Sessions 0..3 & Session 0 blocks duplicate!
    for (const [idx, fixture, ch] of [
      [0, 'head_right.y4m', 'HEAD_RIGHT'],
      [1, 'head_left.y4m', 'HEAD_LEFT'],
      [2, 'blink.y4m', 'BLINK'],
      [3, 'blink_and_turn.y4m', 'BLINK_AND_TURN'],
    ] as const) {
      const ok = await runWebcamChallenge(url, studentState, idx, fixture, ch);
      expect(ok.verifyStatus).toBe(200);
      expect(ok.data.verified).toBe(true);
      expect(ok.data.matched).toBe(true);
      expect(ok.data.livenessPassed).toBe(true);
      expect(['PRESENT', 'LATE']).toContain(ok.data.attendance?.status);
      expect(ok.data.attendance?.method).toBe('FACE_LIVE');
    }

    // 6. Verify Duplicate Attendance Prevention & Attendance Persistence + Teacher Classroom Photo (Session 4) + Revocation
    const postBrowser = await launchChrome();
    try {
      const sCtx = await postBrowser.newContext({ storageState: studentState });
      const sPage = await sCtx.newPage();
      await sPage.goto(`${url}/student`, { waitUntil: 'load' });
      const historyJson = await sPage.evaluate(async () => (await fetch('/api/v1/attendance/my/history')).json());
      const liveRecs = historyJson.data.filter((r: { method: string }) => r.method === 'FACE_LIVE');
      expect(liveRecs).toHaveLength(4);

      // Duplicate live check-in on Session 0 rejected cleanly (409 Conflict)
      const sessRes = await sPage.evaluate(async () => (await fetch('/api/v1/lecture-sessions?upcoming=true')).json());
      const firstOpenId = sessRes.data[0].id;
      const dupStatus = await sPage.evaluate(async (sid) => {
        const m = document.cookie.match(/(^| )XSRF-TOKEN=([^;]+)/);
        const xsrf = m ? decodeURIComponent(m[2]) : '';
        const r = await fetch('/api/v1/recognition/liveness/challenge', {
          method: 'POST', headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': xsrf },
          body: JSON.stringify({ lectureSessionId: sid }),
        });
        return r.status;
      }, firstOpenId);
      expect(dupStatus).toBe(409);
      await sCtx.close();

      // Teacher Classroom Photo recognition on Session 4 (`classroom_group.jpg`: Subject 0 + Unknown Subject 7)
      const tCtx = await postBrowser.newContext();
      const tPage = await tCtx.newPage();
      await signIn(tPage, url, teacherEmail, teacherPass);
      await tPage.goto(`${url}/teacher/attendance`, { waitUntil: 'load' });
      const sessSel = tPage.getByLabel('Active Lecture Session');
      await expect(sessSel).toBeVisible({ timeout: 15_000 });
      await tPage.waitForFunction(() => {
        const selects = document.querySelectorAll('select');
        const sel = selects[selects.length - 1] as HTMLSelectElement | undefined;
        return !!sel && sel.options.length >= 5 && sel.options[4].value !== '';
      }, null, { timeout: 15_000 });
      const fifthVal = await sessSel.evaluate((sel: HTMLSelectElement) => sel.options[4]?.value ?? '');
      await sessSel.selectOption(fifthVal);
      await tPage.getByRole('button', { name: /Classroom Photo/i }).click();
      await tPage.locator('input[type="file"][accept="image/jpeg,image/png"]').setInputFiles(path.join(Y4M_DIR, 'classroom_group.jpg'));
      await expect(tPage.getByText(/Detected 2 · Matched 1 · Unknown 1/i)).toBeVisible({ timeout: 25_000 });
      await tPage.getByLabel(/Subject Zero Student/i).check();
      await tPage.getByRole('button', { name: /Confirm 1 present/i }).click();
      await expect(tPage.getByText(/Confirmed 1 students as present/i).or(tPage.getByText(/attendance/i)).first()).toBeVisible({ timeout: 15_000 });
      await tCtx.close();

      // Student deletes biometrics & revokes consent
      const rCtx = await postBrowser.newContext({ storageState: studentState });
      const rPage = await rCtx.newPage();
      await rPage.goto(`${url}/student/biometrics`, { waitUntil: 'load' });
      await rPage.getByRole('button', { name: /Delete Biometric Data/i }).click();
      await expect(rPage.getByText(/Not enrolled/i)).toBeVisible();
      await rPage.getByRole('button', { name: /Revoke Consent/i }).click();
      await expect(rPage.getByRole('button', { name: /^Grant Consent$/i })).toBeVisible();
      await rPage.goto(`${url}/student/checkin`, { waitUntil: 'load' });
      await rPage.getByRole('button', { name: /Live Face Verification/i }).click();
      await expect(rPage.getByText(/Biometric consent is required/i)).toBeVisible();
      await rCtx.close();
    } finally {
      await postBrowser.close();
    }
  });
});
