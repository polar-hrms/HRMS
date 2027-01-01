import { test, expect } from '@playwright/test'
import { navigateSidebar } from './support/sidebar'

import { API_BASE } from './support/env'
const PASSWORD = 'StrongPass#2026'

/**
 * Local-only Phase 4 smoke test. Tagged @smoke and not CI-gated.
 *
 * Requires the backend on :18080 with the dev profile (email capture enabled).
 * The created employee uses the administrator's sign-in email as its official
 * email because tenant-user provisioning for employees is outside Phase 4
 * scope; that mapping makes /employees/me resolvable for this flow.
 */
test.describe('@smoke Phase 4 organization and core HR', () => {
  test('maintains org masters and creates an employee seen on My Profile', async ({
    page,
    request,
  }) => {
    test.setTimeout(90_000)
    const health = await request.get(`${API_BASE}/health`).catch(() => null)
    test.skip(!health || !health.ok(), 'Backend is not running on :18080 with the dev profile')

    const suffix = Date.now().toString(36)
    const email = `org-smoke-${suffix}@example.com`
    const slug = `org-smoke-${suffix}`
    const organizationName = `Org Smoke ${suffix}`

    const registration = await request.post(`${API_BASE}/auth/register`, {
      data: {
        organizationName,
        slug,
        businessEmail: `hello-${slug}@example.com`,
        contactPerson: 'Org Smoke Contact',
        contactNumber: '+91 90000 00000',
        adminFullName: 'Org Smoke Admin',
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
    await expect(page.locator('h1:has-text("Welcome, Org Smoke Admin")')).toBeVisible({
      timeout: 10000,
    })

    // Organization profile is provisioned during registration.
    await navigateSidebar(page, 'Organization Profile')
    await expect(page.locator('h1:has-text("Organization Profile")')).toBeVisible()
    await expect(page.getByLabel('Legal name')).toHaveValue(organizationName)
    await expect(page.getByLabel('Employee code prefix')).toHaveValue('POL')

    // Create a department.
    await navigateSidebar(page, 'Departments')
    await expect(page.locator('h1:has-text("Departments")')).toBeVisible()
    await page.getByRole('button', { name: 'New department' }).click()
    await page.getByLabel('Department code *').fill('ENG')
    await page.getByLabel('Department name *').fill('Engineering')
    await page.getByRole('button', { name: 'Save' }).click()
    await expect(page.getByRole('cell', { name: 'Engineering', exact: true })).toBeVisible()

    // Rename the auto-provisioned administrator employee (its official email
    // is already the signed-in user) and assign the new department.
    await navigateSidebar(page, 'Employees')
    await expect(page.locator('h1:has-text("Employees")')).toBeVisible()
    await page.getByRole('link', { name: 'View', exact: true }).first().click()
    await page.getByRole('button', { name: 'Edit employee' }).click()
    await expect(page.getByLabel('First name *')).not.toHaveValue('')
    await page.getByLabel('First name *').fill('Smoke')
    await page.getByLabel('Last name *').fill('Employee')
    await page.getByLabel('Department').selectOption({ label: 'ENG · Engineering' })
    await page.getByRole('button', { name: 'Save employee' }).click()

    await expect(page.locator('h1:has-text("Smoke Employee")')).toBeVisible({
      timeout: 10000,
    })
    await expect(page.getByText('POL-0001', { exact: true })).toBeVisible()

    // The employee record is visible through the self-service endpoint.
    await navigateSidebar(page, 'My Profile')
    await expect(page.getByRole('heading', { name: 'My Profile', level: 1 })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Smoke Employee', level: 2 })).toBeVisible()
    await expect(page.locator(`text=${email}`).first()).toBeVisible()

    // The directory list remains free of private fields.
    await navigateSidebar(page, 'Employees')
    await expect(page.getByRole('heading', { name: 'Employees', level: 1 })).toBeVisible()
    await expect(
      page.getByRole('cell', { name: /Smoke Employee POL-\d+/ })
    ).toBeVisible()
    await expect(page.locator('text=Date of birth')).toHaveCount(0)
  })
})
