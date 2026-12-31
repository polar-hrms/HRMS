import { test, expect, type APIRequestContext, type Page } from '@playwright/test'
import { mkdirSync } from 'node:fs'
import { resolve } from 'node:path'

import { API_BASE } from './support/env'
import { loginAsPlatformAdmin } from './support/platform-auth'
const PASSWORD = 'StrongPass#2026'
const EVIDENCE_DIR = resolve(process.cwd(), '../docs/assets/phase-14')

type TenantSession = { email: string; token: string }

function uniqueSuffix() {
  return `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
}

async function verifyEmail(request: APIRequestContext, email: string) {
  const captured = await request.get(
    `${API_BASE}/auth/dev/email-links?email=${encodeURIComponent(email)}`
  )
  expect(captured.ok(), await captured.text()).toBeTruthy()
  const links = (await captured.json()) as Array<{ type: string; token: string }>
  const verification = links.find((link) => link.type === 'EMAIL_VERIFICATION')
  expect(verification).toBeTruthy()
  const verified = await request.post(`${API_BASE}/auth/verify-email`, {
    data: { token: verification!.token },
  })
  expect(verified.status()).toBe(204)
}

async function registerTenant(request: APIRequestContext, prefix: string): Promise<TenantSession> {
  const suffix = uniqueSuffix()
  const slug = `${prefix}-${suffix}`
  const email = `admin-${slug}@example.com`
  const registration = await request.post(`${API_BASE}/auth/register`, {
    data: {
      organizationName: `Evidence ${suffix}`,
      slug,
      businessEmail: `hello-${slug}@example.com`,
      contactPerson: 'Evidence Contact',
      contactNumber: '+91 90000 00000',
      adminFullName: 'Evidence Admin',
      adminEmail: email,
      adminPassword: PASSWORD,
    },
  })
  expect(registration.status(), await registration.text()).toBe(201)
  await verifyEmail(request, email)
  const login = await request.post(`${API_BASE}/auth/login`, {
    data: { email, password: PASSWORD },
  })
  expect(login.status(), await login.text()).toBe(200)
  const session = (await login.json()) as { accessToken: string }
  return { email, token: session.accessToken }
}

async function loginViaUi(
  page: Page,
  email: string,
  password = PASSWORD,
  heading = 'Welcome, Evidence Admin'
) {
  await page.goto('/login')
  await page.getByLabel('Email Address').fill(email)
  await page.locator('#password').fill(password)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await expect(page.locator(`h1:has-text("${heading}")`)).toBeVisible({
    timeout: 20_000,
  })
}

async function expectNoPageOverflow(page: Page) {
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - window.innerWidth
  )
  expect(overflow, 'page must not overflow horizontally').toBeLessThanOrEqual(1)
}

async function shot(page: Page, name: string) {
  await page.screenshot({ path: `${EVIDENCE_DIR}/${name}.png` })
}

async function resize(page: Page, width: number, height: number) {
  await page.setViewportSize({ width, height })
  // The shell animates its sidebar padding when the breakpoint changes; let
  // the 300ms transition finish before asserting or capturing.
  await page.waitForTimeout(400)
}

test.describe('@evidence Phase 14 visual verification', () => {
  test.beforeAll(() => {
    mkdirSync(EVIDENCE_DIR, { recursive: true })
  })

  test('employee, family, documents and attendance screens', async ({ page, request }) => {
    test.setTimeout(240_000)
    const tenant = await registerTenant(request, 'phase14-evidence')
    // Registration auto-provisions the administrator employee. Rename it so the
    // evidence screens show a distinct test subject.
    const selfResponse = await request.get(`${API_BASE}/employees/me`, {
      headers: { Authorization: `Bearer ${tenant.token}` },
    })
    expect(selfResponse.status(), await selfResponse.text()).toBe(200)
    const self = (await selfResponse.json()) as {
      employeeId: string
      employeeCode: string
      officialEmail: string
      dateOfJoining: string
    }
    const updated = await request.put(`${API_BASE}/employees/${self.employeeId}`, {
      headers: { Authorization: `Bearer ${tenant.token}` },
      data: {
        employeeCode: self.employeeCode,
        firstName: 'Evidence',
        lastName: 'Subject',
        officialEmail: self.officialEmail,
        dateOfJoining: self.dateOfJoining,
      },
    })
    expect(updated.status(), await updated.text()).toBe(200)
    const employee = { employeeId: self.employeeId }

    await loginViaUi(page, tenant.email)

    // 1. Employee form — platform gender and provisioned employment type.
    await resize(page, 1440, 900)
    await page.goto('/dashboard/employees/new')
    await page.getByLabel('Gender').selectOption({ label: 'Non-binary' })
    await page.getByLabel('Marital status').selectOption({ label: 'Married' })
    await page.getByLabel('Employment type').selectOption({ label: 'Permanent' })
    await page.getByLabel('Gender').scrollIntoViewIfNeeded()
    await expect(page.getByLabel('Gender')).toHaveValue(/.+/)
    await expectNoPageOverflow(page)
    await shot(page, 'employee-form-gender-dropdown')

    await resize(page, 390, 844)
    await page.reload()
    await page.getByLabel('Gender').selectOption({ label: 'Non-binary' })
    await page.getByLabel('Marital status').selectOption({ label: 'Married' })
    await page.getByLabel('Employment type').selectOption({ label: 'Permanent' })
    await page.getByLabel('Gender').scrollIntoViewIfNeeded()
    await expectNoPageOverflow(page)
    await shot(page, 'employee-form-gender-dropdown-mobile')

    // 2. Family dialog — gender and marital status from platform masters.
    await resize(page, 1440, 900)
    await page.goto(`/dashboard/employees/${employee.employeeId}`)
    await page.getByRole('tab', { name: 'Family' }).click()
    await page.getByRole('button', { name: 'Add family member' }).click()
    const dialog = page.getByRole('dialog')
    await dialog.getByLabel('Full name *').fill('Evidence Spouse')
    await dialog.getByLabel('Gender').selectOption({ label: 'Non-binary' })
    await dialog.getByLabel('Marital status').selectOption({ label: 'Married' })
    await dialog.getByLabel('Gender').scrollIntoViewIfNeeded()
    await expectNoPageOverflow(page)
    await shot(page, 'employee-family-marital-status')

    await resize(page, 390, 844)
    await dialog.getByLabel('Gender').scrollIntoViewIfNeeded()
    await expectNoPageOverflow(page)
    await shot(page, 'employee-family-marital-status-mobile')
    await dialog.getByRole('button', { name: 'Cancel' }).click()

    // 3. Documents — category combobox with the eight platform categories.
    await resize(page, 1440, 900)
    await page.goto(`/dashboard/employees/${employee.employeeId}`)
    const documents = page.locator('section[aria-label="Employee documents"]')
    await documents.scrollIntoViewIfNeeded()
    await documents.getByRole('button', { name: 'Add', exact: true }).click()
    const category = documents.getByRole('combobox', { name: 'Document category *' })
    await category.click()
    await expect(documents.getByRole('option')).toHaveCount(8)
    await documents.scrollIntoViewIfNeeded()
    await expectNoPageOverflow(page)
    await shot(page, 'employee-document-category-combobox')

    await resize(page, 390, 844)
    await documents.scrollIntoViewIfNeeded()
    await expectNoPageOverflow(page)
    await shot(page, 'employee-document-category-combobox-mobile')

    // 4. Attendance — punch source resolves to the platform display name.
    await resize(page, 1440, 900)
    await page.goto('/dashboard/attendance/my')
    await page.getByRole('button', { name: 'Check in' }).click()
    await expect(page.getByRole('button', { name: 'Check out' })).toBeVisible({ timeout: 20_000 })
    await page.goto('/dashboard/attendance/records')
    const row = page.locator('tbody tr').filter({ hasText: 'Evidence Subject' }).first()
    await expect(row).toBeVisible({ timeout: 20_000 })
    await expect(row).toContainText('Self (Web)')
    await expectNoPageOverflow(page)
    await shot(page, 'attendance-punch-labels')

    await resize(page, 390, 844)
    await page.goto('/dashboard/attendance/records')
    await expect(page.locator('tbody tr').filter({ hasText: 'Evidence Subject' }).first()).toBeVisible({
      timeout: 20_000,
    })
    const tableScroller = page.locator('div.overflow-x-auto').first()
    await tableScroller.evaluate((element) => {
      element.scrollLeft = element.scrollWidth
    })
    await expectNoPageOverflow(page)
    await shot(page, 'attendance-punch-labels-mobile')
  })

  test('employment type empty state and import', async ({ page, request }) => {
    test.setTimeout(240_000)
    const tenant = await registerTenant(request, 'phase14-evidence-import')
    const list = await request.get(`${API_BASE}/org/employment-types?size=100`, {
      headers: { Authorization: `Bearer ${tenant.token}` },
    })
    const body = (await list.json()) as { content: Array<{ employmentTypeId: string }> }
    for (const type of body.content) {
      const deleted = await request.delete(
        `${API_BASE}/org/employment-types/${type.employmentTypeId}`,
        { headers: { Authorization: `Bearer ${tenant.token}` } }
      )
      expect(deleted.status()).toBe(204)
    }

    await resize(page, 1440, 900)
    await loginViaUi(page, tenant.email)
    await page.goto('/dashboard/organization/employment-types')
    await expect(page.locator('text=No employment types found.')).toBeVisible()
    await expectNoPageOverflow(page)
    await shot(page, 'employment-types-empty-import-state')

    await resize(page, 390, 844)
    await page.reload()
    await expect(page.locator('text=No employment types found.')).toBeVisible()
    await expectNoPageOverflow(page)
    await shot(page, 'employment-types-empty-import-state-mobile')

    await page.getByRole('button', { name: 'Import platform defaults' }).last().click()
    await expect(page.locator('text=Permanent').first()).toBeVisible({ timeout: 20_000 })
    await expectNoPageOverflow(page)
    await shot(page, 'employment-types-after-import-mobile')

    await resize(page, 1440, 900)
    await page.reload()
    await expect(page.locator('text=Permanent').first()).toBeVisible({ timeout: 20_000 })
    await expectNoPageOverflow(page)
    await shot(page, 'employment-types-after-import')

    // Leave types use the same import affordance and arrive with the seeded
    // policy baseline; no separate screenshot is required by the evidence set.
    await page.goto('/dashboard/leave/types')
    await expect(page.getByText('Sick Leave')).toBeVisible({ timeout: 20_000 })
    await expect(page.getByText('Maternity Leave')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Import platform defaults' })).toBeVisible()
    await expectNoPageOverflow(page)
    await resize(page, 390, 844)
    await expectNoPageOverflow(page)
  })

  test('organization profile geography validation', async ({ page, request }) => {
    test.setTimeout(120_000)
    const tenant = await registerTenant(request, 'phase14-evidence-profile')
    await resize(page, 1440, 900)
    await loginViaUi(page, tenant.email)
    await page.goto('/dashboard/organization/profile')

    const country = page.getByRole('combobox', { name: 'Country' })
    await country.click()
    await page.getByRole('textbox', { name: 'Search country' }).fill('India')
    await page.getByRole('option', { name: /^India/ }).click()

    const state = page.getByRole('combobox', { name: 'State' })
    await state.click()
    await page.getByRole('textbox', { name: 'Search state' }).fill('Karnataka')
    await page.getByRole('option', { name: /^Karnataka/ }).click()

    const city = page.getByRole('combobox', { name: 'City' })
    await city.click()
    await page.getByRole('textbox', { name: 'Search city' }).fill('Bengaluru')
    await page.getByRole('option', { name: /^Bengaluru/ }).click()
    await expect(city).toContainText('Bengaluru')

    // A stale reference is rejected by the API; the message must land on the
    // field that owns it, not only in the page banner.
    await page.route('**/api/v1/org/profile', async (route) => {
      if (route.request().method() !== 'PUT') {
        await route.continue()
        return
      }
      await route.fulfill({
        status: 400,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 'VALIDATION_ERROR',
          message: "Unknown city 'Nowhere' for the selected state",
          correlationId: 'evidence',
        }),
      })
    })
    await page.getByRole('button', { name: 'Save profile' }).click()
    await expect(city).toHaveAttribute('aria-invalid', 'true')
    await expect(
      page.getByRole('alert').filter({ hasText: "Unknown city 'Nowhere'" }).first()
    ).toBeVisible()

    await resize(page, 390, 844)
    await expectNoPageOverflow(page)
  })

  test('platform document categories tab', async ({ page, request }) => {
    test.setTimeout(120_000)
    await resize(page, 1440, 900)
    await loginAsPlatformAdmin(page, request)
    // Navigate through the platform menu to confirm the active navigation tree.
    await page.getByRole('button', { name: 'Platform', exact: true }).click()
    await page.getByRole('link', { name: 'Global Masters' }).click()
    await expect(page.getByRole('heading', { name: 'Global Masters' })).toBeVisible()
    await page.getByRole('tab', { name: 'Document Categories' }).click()
    await expect(page.locator('tbody tr')).toHaveCount(8)
    await expectNoPageOverflow(page)
    await shot(page, 'document-categories-platform-tab')

    await resize(page, 390, 844)
    await expect(page.locator('tbody tr')).toHaveCount(8)
    await expectNoPageOverflow(page)
    await shot(page, 'document-categories-platform-tab-mobile')
  })
})
