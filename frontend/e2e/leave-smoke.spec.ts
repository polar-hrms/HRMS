import { test, expect } from '@playwright/test'
import { navigateSidebar } from './support/sidebar'

import { API_BASE } from './support/env'
const PASSWORD = 'StrongPass#2026'

function nextWorkingDate(): string {
  const date = new Date()
  date.setDate(date.getDate() + 7)
  while (date.getDay() === 0 || date.getDay() === 6) {
    date.setDate(date.getDate() + 1)
  }
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(
    date.getDate()
  ).padStart(2, '0')}`
}

/**
 * Local-only Phase 7 leave smoke test. Tagged @smoke and not CI-gated.
 *
 * Requires the backend on :18080 with the dev profile (email capture enabled).
 * The employee uses the administrator's sign-in email as its official email so
 * self-service leave balances and requests resolve for the signed-in account.
 */
test.describe('@smoke Phase 7 leave management', () => {
  test('configures leave, applies and cancels, then initializes and adjusts balances', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    const health = await request.get(`${API_BASE}/health`).catch(() => null)
    test.skip(!health || !health.ok(), 'Backend is not running on :18080 with the dev profile')

    page.on('dialog', (dialog) => dialog.accept())

    const suffix = Date.now().toString(36)
    const email = `leave-smoke-${suffix}@example.com`
    const slug = `leave-smoke-${suffix}`
    const organizationName = `Leave Smoke ${suffix}`
    const year = new Date().getFullYear()

    const registration = await request.post(`${API_BASE}/auth/register`, {
      data: {
        organizationName,
        slug,
        businessEmail: `hello-${slug}@example.com`,
        contactPerson: 'Leave Smoke Contact',
        contactNumber: '+91 90000 00000',
        adminFullName: 'Leave Smoke Admin',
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
    await expect(page.locator('h1:has-text("Welcome, Leave Smoke Admin")')).toBeVisible({
      timeout: 10000,
    })

    // Rename the auto-provisioned administrator employee for self-service.
    await navigateSidebar(page, 'Employees')
    await expect(page.locator('h1:has-text("Employees")')).toBeVisible()
    await page.getByRole('link', { name: 'View', exact: true }).first().click()
    await page.getByRole('button', { name: 'Edit employee' }).click()
    await expect(page.getByLabel('First name *')).not.toHaveValue('')
    await page.getByLabel('First name *').fill('Smoke')
    await page.getByLabel('Last name *').fill('Leaver')
    await page.getByRole('button', { name: 'Save employee' }).click()
    await expect(page.locator('h1:has-text("Smoke Leaver")')).toBeVisible({
      timeout: 10000,
    })

    // Leave type.
    await navigateSidebar(page, 'Leave Types')
    await expect(page.locator('h1:has-text("Leave Types")')).toBeVisible()
    await page.getByLabel('Code').fill('SMK')
    await page.getByLabel('Name').fill('Smoke Leave')
    await page.getByRole('button', { name: 'Create leave type' }).click()
    await expect(page.locator('text=Leave type created.')).toBeVisible({ timeout: 10000 })
    await expect(page.locator('td').getByText('Smoke Leave')).toBeVisible()

    // Effective from the start of the year so initialization can resolve it.
    await navigateSidebar(page, 'Leave Policies')
    await expect(page.locator('h1:has-text("Leave Policies")')).toBeVisible()
    await page.getByLabel('Leave type').selectOption({ label: 'SMK · Smoke Leave' })
    await page.getByLabel('Annual entitlement (days)').fill('5')
    await page.getByLabel('Effective from').fill(`${year}-01-01`)
    await page.getByRole('button', { name: 'Create leave policy' }).click()
    await expect(page.locator('text=Leave policy created.')).toBeVisible({
      timeout: 10000,
    })

    // Apply for a working day and then cancel the pending request.
    const leaveDate = nextWorkingDate()
    await navigateSidebar(page, 'My Leave')
    await expect(page.locator('h1:has-text("My Leave")')).toBeVisible()
    await page.getByLabel('Leave type').selectOption({ label: 'SMK · Smoke Leave' })
    await page.getByLabel('Start date').fill(leaveDate)
    await page.getByLabel('End date').fill(leaveDate)
    await page.getByLabel('Reason').fill('Leave smoke test request')
    await page.getByRole('button', { name: 'Calculate working days' }).click()
    await expect(page.locator('text=/1 working day/')).toBeVisible({ timeout: 10000 })
    await page.getByRole('button', { name: 'Submit leave request' }).click()
    await expect(
      page.locator('text=Leave request submitted for approval.')
    ).toBeVisible({ timeout: 10000 })
    await expect(page.locator('td').getByText('Leave smoke test request')).toBeVisible()

    await page.getByRole('button', { name: 'Cancel', exact: true }).click()
    await page.getByRole('button', { name: 'Cancel request', exact: true }).click()
    await expect(page.locator('text=Leave request cancelled.')).toBeVisible({
      timeout: 10000,
    })

    // The approvals queue is reachable and empty once the only request is cancelled.
    await navigateSidebar(page, 'Leave Approvals')
    await expect(page.locator('h1:has-text("Leave Approvals")')).toBeVisible()
    await expect(page.locator('text=No pending leave requests need review.')).toBeVisible({
      timeout: 10000,
    })

    // Initialize the year and record an auditable adjustment.
    await navigateSidebar(page, 'Leave Balances')
    await expect(page.locator('h1:has-text("Leave Balances")')).toBeVisible()
    await page.getByRole('button', { name: `Initialize ${year}` }).click()
    await expect(
      page.locator('text=/Leave balances initialized for \\d{4}: \\d+ created, \\d+ skipped\\./')
    ).toBeVisible({ timeout: 10000 })
    await expect(page.locator('td').getByText('Smoke Leaver').first()).toBeVisible({
      timeout: 10000,
    })

    await page
      .locator('tbody tr')
      .filter({ has: page.getByRole('cell', { name: 'Smoke Leave', exact: true }) })
      .first()
      .getByRole('button', { name: 'Adjust' })
      .click()
    await page.getByLabel('Days').fill('2')
    await page.getByLabel('Reason').fill('Leave smoke test adjustment')
    await page.getByRole('button', { name: 'Save adjustment' }).click()
    await expect(
      page.locator('text=/Balance updated to 7 day\\(s\\) for Smoke Leave\\./')
    ).toBeVisible({ timeout: 10000 })
  })
})
