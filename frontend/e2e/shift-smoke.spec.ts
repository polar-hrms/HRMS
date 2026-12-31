import { test, expect } from '@playwright/test'
import { navigateSidebar } from './support/sidebar'

import { API_BASE } from './support/env'
const PASSWORD = 'StrongPass#2026'

/**
 * Local-only Phase 5 smoke test. Tagged @smoke and not CI-gated.
 *
 * Requires the backend on :18080 with the dev profile (email capture enabled).
 * Registration auto-provisions the administrator's employee profile, so the
 * test renames that profile and assigns the shift to it.
 */
test.describe('@smoke Phase 5 shift management', () => {
  test('creates an overnight shift, assigns it and reads it on My Shift', async ({
    page,
    request,
  }) => {
    test.setTimeout(120_000)
    const health = await request.get(`${API_BASE}/health`).catch(() => null)
    test.skip(!health || !health.ok(), 'Backend is not running on :18080 with the dev profile')

    const suffix = Date.now().toString(36)
    const email = `shift-smoke-${suffix}@example.com`
    const slug = `shift-smoke-${suffix}`
    const organizationName = `Shift Smoke ${suffix}`

    const registration = await request.post(`${API_BASE}/auth/register`, {
      data: {
        organizationName,
        slug,
        businessEmail: `hello-${slug}@example.com`,
        contactPerson: 'Shift Smoke Contact',
        contactNumber: '+91 90000 00000',
        adminFullName: 'Shift Smoke Admin',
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
    const verification = links.find((link) => link.type === 'EMAIL_VERIFICATION')
    expect(verification).toBeTruthy()
    const verified = await request.post(`${API_BASE}/auth/verify-email`, {
      data: { token: verification!.token },
    })
    expect(verified.status()).toBe(204)

    await page.goto('/login')
    await page.getByLabel('Email').fill(email)
    await page.locator('#password').fill(PASSWORD)
    await page.click('button:has-text("Sign In")')
    await expect(page.locator('h1:has-text("Welcome, Shift Smoke Admin")')).toBeVisible({
      timeout: 10000,
    })

    // Create an overnight shift through the management UI.
    await navigateSidebar(page, 'Shifts')
    await expect(page.locator('h1:has-text("Shifts")')).toBeVisible()
    await page.getByRole('link', { name: 'New shift' }).click()
    await expect(page.locator('h1:has-text("New shift")')).toBeVisible()

    await page.getByLabel('Shift code').fill('SMOKE')
    await page.getByLabel('Shift name').fill('Smoke Night Shift')
    await page.getByLabel('Start time').fill('22:00')
    await page.getByLabel('End time').fill('06:00')
    await page.getByRole('button', { name: 'Create shift' }).click()

    await expect(page.locator('h1:has-text("Smoke Night Shift")')).toBeVisible({
      timeout: 10000,
    })
    await expect(page.locator('text=10:00 PM - 06:00 AM (next day)')).toBeVisible()
    await expect(
      page.locator('text=Monday, Tuesday, Wednesday, Thursday, Friday')
    ).toBeVisible()

    // Rename the auto-provisioned administrator employee, then assign the
    // shift to it from its detail page.
    await navigateSidebar(page, 'Employees')
    await expect(page.locator('h1:has-text("Employees")')).toBeVisible()
    await page.getByRole('link', { name: 'View', exact: true }).first().click()
    await page.getByRole('button', { name: 'Edit employee' }).click()
    await expect(page.getByLabel('First name *')).not.toHaveValue('')
    await page.getByLabel('First name *').fill('Smoke')
    await page.getByLabel('Last name *').fill('Shifter')
    await page.getByRole('button', { name: 'Save employee' }).click()
    await expect(page.locator('h1:has-text("Smoke Shifter")')).toBeVisible({
      timeout: 10000,
    })

    // Assign the shift from the employee shift panel.
    await page.getByRole('tab', { name: 'Shift' }).click()
    await expect(page.locator('h2:has-text("Shift")')).toBeVisible()
    const shiftPanel = page.getByRole('tabpanel', { name: 'Shift' })
    await shiftPanel
      .getByLabel('Shift')
      .selectOption({ label: 'SMOKE - Smoke Night Shift' })
    await page.getByRole('button', { name: 'Assign shift' }).click()
    await expect(page.locator('text=Assigned Smoke Night Shift from')).toBeVisible({
      timeout: 10000,
    })
    await expect(page.locator('text=Ends next day at 06:00')).toBeVisible()

    // Self-service page resolves the same assignment for the signed-in user.
    await navigateSidebar(page, 'My Shift')
    await expect(page.locator('h1:has-text("My Shift")')).toBeVisible()
    await expect(page.locator('text=Smoke Night Shift').first()).toBeVisible()
    await expect(page.locator('text=10:00 PM - 06:00 AM (next day)')).toBeVisible()
    await expect(page.locator('text=This shift ends on the next calendar day')).toBeVisible()
  })
})
