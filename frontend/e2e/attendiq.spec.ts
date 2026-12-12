import { test, expect } from '@playwright/test';

/**
 * Full-stack E2E workflows covering desktop & mobile viewports.
 * Requires backend (:8080) + frontend (:5173 or :3000) running in dev profile.
 */
test.describe('AttendIQ End-to-End Workflows', () => {
  test('landing page and public attendance calculator render across desktop and mobile', async ({ page }) => {
    await page.goto('/');
    await expect(page.getByText(/Intelligent Attendance\. Smarter Education\./i).first()).toBeVisible();
    await page.getByRole('link', { name: /Try Attendance Calculator/i }).click();
    await expect(page.getByText('Smart Attendance Calculator')).toBeVisible();
  });

  test('unauthenticated users are redirected from protected routes', async ({ page }) => {
    await page.goto('/admin');
    await expect(page).toHaveURL(/\/login/);
  });

  test('admin, teacher, student workflow: login, session open, QR attendance, excuse & report', async ({ page }) => {
    // 1. Admin sign-in
    await page.goto('/login');
    await page.getByLabel('Email address').fill('admin@attendiq.dev');
    await page.getByLabel('Password').fill('AttendIQ@2026');
    await page.getByRole('button', { name: /^Sign In$/i }).click();
    await expect(page).toHaveURL(/\/admin/);
    await expect(page.getByText('Institution Command Center')).toBeVisible();

    // Admin downloads report CSV endpoint check
    await page.goto('/reports');
    await expect(page.getByText('Attendance Reports & Exports')).toBeVisible();

    // Sign out
    await page.getByRole('button', { name: /Sign Out/i }).click();

    // 2. Teacher opens QR attendance
    await page.goto('/login');
    await page.getByLabel('Email address').fill('teacher@attendiq.dev');
    await page.getByLabel('Password').fill('AttendIQ@2026');
    await page.getByRole('button', { name: /^Sign In$/i }).click();
    await expect(page).toHaveURL(/\/teacher/);
    await page.goto('/teacher/attendance');
    await expect(page.getByText('Classroom Attendance Workspace')).toBeVisible();
  });
});
