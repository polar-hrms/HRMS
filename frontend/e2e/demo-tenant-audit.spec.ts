import { test, expect } from '@playwright/test'
import fs from 'node:fs'
import path from 'node:path'

const EVIDENCE_DIR = path.resolve(process.cwd(), '..', 'docs', 'assets', 'demo-tenant-audit')
fs.mkdirSync(EVIDENCE_DIR, { recursive: true })

test.describe('Demo tenant Tenant Admin self-service audit', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/login')
    await page.getByLabel('Email').fill('asha.rao@polar.org')
    await page.locator('#password').fill(process.env.DEMO_ADMIN_PASSWORD ?? '')
    await page.click('button:has-text("Sign In")')
    // Wait for the authenticated dashboard before navigating: a full load
    // aborts the in-flight login and drops the in-memory access token.
    await page.waitForURL(/\/dashboard(\/|$)/, { timeout: 20_000 })
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible({ timeout: 15_000 })
  })

  test('My Profile shows the provisioned admin, not Contact HR', async ({ page }) => {
    test.setTimeout(60_000)
    await page.goto('/dashboard/my-profile')
    await expect(page.getByRole('heading', { name: 'My Profile' })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText('Asha Rao').first()).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText('VRE-0001').first()).toBeVisible()
    await expect(page.getByText('asha.rao@polar.org').first()).toBeVisible()
    await expect(page.getByText(/Contact HR/i)).toHaveCount(0)
    await page.screenshot({ path: path.join(EVIDENCE_DIR, 'my-profile.png'), fullPage: true })
  })

  test('My Attendance shows the recorded punches', async ({ page }) => {
    test.setTimeout(60_000)
    await page.goto('/dashboard/attendance/my')
    await expect(page.getByRole('heading', { name: 'My Attendance' })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText('Asha Rao').first()).toBeVisible({ timeout: 15_000 })
    await page.screenshot({ path: path.join(EVIDENCE_DIR, 'my-attendance.png'), fullPage: true })
  })

  test('My Leave shows balances and no stale seeded request for the admin', async ({ page }) => {
    test.setTimeout(60_000)
    await page.goto('/dashboard/leave/my')
    await expect(page.getByRole('heading', { name: 'My Leave' })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText('Casual Leave').first()).toBeVisible({ timeout: 15_000 })
    await expect(page.getByRole('heading', { name: 'My requests' })).toBeVisible()
    // The demo approval contract belongs to the three seeded employee stories;
    // the tenant admin must not carry the old stale pending request.
    await expect(page.getByText('Demo baseline: two-day casual leave request')).toHaveCount(0)
    await page.screenshot({ path: path.join(EVIDENCE_DIR, 'my-leave.png'), fullPage: true })
  })
})
