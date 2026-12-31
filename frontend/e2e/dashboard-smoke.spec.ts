import { test, expect } from '@playwright/test'
import { navigateSidebar } from './support/sidebar'

import { API_BASE } from './support/env'
import { loginAsPlatformAdmin } from './support/platform-auth'
const PASSWORD = 'StrongPass#2026'

/**
 * Local-only Phase 8 dashboard smoke test. Tagged @smoke and not CI-gated.
 *
 * Requires the backend on :18080 with the dev profile (email capture enabled)
 * and a configured platform administrator password. The tenant admin path
 * covers the admin dashboard; the second sign-in covers the platform dashboard.
 * Manager and employee views are covered by Vitest and the backend integration
 * tests because this local flow has no UI to mint those roles.
 */
test.describe('@smoke Phase 8 dashboards', () => {
  test('tenant admin sees live cards and platform admin sees tenant counts', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    const health = await request.get(`${API_BASE}/health`).catch(() => null)
    test.skip(!health || !health.ok(), 'Backend is not running on :18080 with the dev profile')

    page.on('dialog', (dialog) => dialog.accept())

    const suffix = Date.now().toString(36)
    const email = `dashboard-smoke-${suffix}@example.com`
    const slug = `dashboard-smoke-${suffix}`
    const organizationName = `Dashboard Smoke ${suffix}`

    const registration = await request.post(`${API_BASE}/auth/register`, {
      data: {
        organizationName,
        slug,
        businessEmail: `hello-${slug}@example.com`,
        contactPerson: 'Dashboard Smoke Contact',
        contactNumber: '+91 90000 00000',
        adminFullName: 'Dashboard Smoke Admin',
        adminEmail: email,
        adminPassword: PASSWORD,
      },
    })
    expect(registration.status()).toBe(201)

    const captured = await request.get(
      `${API_BASE}/auth/dev/email-links?email=${encodeURIComponent(email)}`
    )
    expect(captured.ok()).toBeTruthy()
    const links = (await captured.json()) as Array<{ type: string; token: string }>
    // Dev defaults email verification off, so registration may already be
    // verified; when the policy is on, consume the captured token first.
    const verification = links.find((link) => link.type === 'EMAIL_VERIFICATION')
    if (verification) {
      const verified = await request.post(`${API_BASE}/auth/verify-email`, {
        data: { token: verification.token },
      })
      expect(verified.status()).toBe(204)
    }

    // Tenant admin lands on the admin dashboard.
    await page.goto('/login')
    await page.getByLabel('Email').fill(email)
    await page.locator('#password').fill(PASSWORD)
    await page.click('button:has-text("Sign In")')
    await expect(page.locator('h1:has-text("Welcome, Dashboard Smoke Admin")')).toBeVisible({
      timeout: 10000,
    })

    await page
      .getByRole('navigation', { name: 'Main navigation' })
      .getByRole('link', { name: 'Dashboard', exact: true })
      .click()
    await expect(page.locator('text=Total employees')).toBeVisible({ timeout: 10000 })
    await expect(
      page.getByRole('link', { name: /^Pending requests/ })
    ).toBeVisible()
    await expect(page.locator('text=Attendance Today')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Employee Trend' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Employee Status' })).toBeVisible()
    // Registration writes a TENANT_CREATED audit row, so the Phase 9 feed is
    // already populated rather than empty.
    await expect(page.getByRole('heading', { name: 'Recent Activity' })).toBeVisible()
    await expect(page.locator('text=created the workspace')).toBeVisible()

    // Creating an employee refreshes the counts and the activity feed.
    await navigateSidebar(page, 'Employees')
    await expect(page.locator('h1:has-text("Employees")')).toBeVisible()
    await page.getByRole('link', { name: 'New employee' }).click()
    await expect(page.locator('h1:has-text("New employee")')).toBeVisible()
    await page.getByLabel('First name *').fill('Dash')
    await page.getByLabel('Last name *').fill('Board')
    await page.getByLabel('Official email *').fill(`dash-${suffix}@example.com`)
    await page.getByRole('button', { name: 'Create employee' }).click()
    await expect(page.locator('h1:has-text("Dash Board")')).toBeVisible({ timeout: 10000 })

    await page
      .getByRole('navigation', { name: 'Main navigation' })
      .getByRole('link', { name: 'Dashboard', exact: true })
      .click()
    await expect(page.locator('text=Total employees')).toBeVisible({ timeout: 10000 })
    await expect(
      page.getByRole('link', { name: /Total employees \d+/ })
    ).toBeVisible({ timeout: 10000 })

    // Sign out and verify the platform dashboard exposes tenant counts only.
    await page.getByRole('button', { name: 'Sign out' }).click()
    await expect(page).toHaveURL(/\/login$/, { timeout: 10000 })
    await loginAsPlatformAdmin(page, request)
    await expect(page.getByText('Total tenants', { exact: true })).toBeVisible()
    await expect(page.getByText('Active tenants', { exact: true })).toBeVisible()
    await expect(page.getByText('Recently created tenants', { exact: true })).toBeVisible()
    await expect(page.locator(`text=${organizationName}`)).toBeVisible({
      timeout: 10000,
    })
  })
})
