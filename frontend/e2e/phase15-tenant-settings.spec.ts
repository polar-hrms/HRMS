import { test, expect, type APIRequestContext, type Page } from '@playwright/test'
import { navigateSidebar } from './support/sidebar'

import { API_BASE } from './support/env'
const PASSWORD = 'StrongPass#2026'

type TenantSession = {
  email: string
  tenantId: string
  token: string
}

function uniqueSuffix() {
  return `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
}

async function registerTenant(
  request: APIRequestContext,
  prefix: string
): Promise<TenantSession> {
  const suffix = uniqueSuffix()
  const slug = `${prefix}-${suffix}`
  const email = `admin-${slug}@example.com`
  const registration = await request.post(`${API_BASE}/auth/register`, {
    data: {
      organizationName: `Phase 15 ${suffix}`,
      slug,
      businessEmail: `hello-${slug}@example.com`,
      contactPerson: 'Phase 15 Contact',
      contactNumber: '+91 90000 00000',
      adminFullName: 'Phase 15 Admin',
      adminEmail: email,
      adminPassword: PASSWORD,
    },
  })
  expect(registration.status(), await registration.text()).toBe(201)
  const registered = (await registration.json()) as { tenantId: string }

  const captured = await request.get(
    `${API_BASE}/auth/dev/email-links?email=${encodeURIComponent(email)}`
  )
  expect(captured.ok(), await captured.text()).toBeTruthy()
  const links = (await captured.json()) as Array<{ type: string; token: string }>
  const verification = links.find((link) => link.type === 'EMAIL_VERIFICATION')
  expect(verification, 'registration must emit a verification link').toBeTruthy()
  const verified = await request.post(`${API_BASE}/auth/verify-email`, {
    data: { token: verification!.token },
  })
  expect(verified.status(), await verified.text()).toBe(204)

  const login = await request.post(`${API_BASE}/auth/login`, {
    data: { email, password: PASSWORD },
  })
  expect(login.status(), await login.text()).toBe(200)
  const session = (await login.json()) as { accessToken: string }
  return { email, tenantId: registered.tenantId, token: session.accessToken }
}

async function loginViaUi(page: Page, email: string) {
  await page.goto('/login')
  await page.getByLabel('Email Address').fill(email)
  await page.locator('#password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await expect(page.locator('h1:has-text("Welcome, Phase 15 Admin")')).toBeVisible({
    timeout: 20_000,
  })
}

test.describe('Phase 15 tenant settings', () => {
  test('TC-P15-01: a tenant admin saves a notification override that survives reload', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    const tenant = await registerTenant(request, 'phase15-notify')
    await loginViaUi(page, tenant.email)

    await navigateSidebar(page, 'Notification Overrides')
    await expect(page.locator('h1:has-text("Notification Overrides")')).toBeVisible()

    const row = page.getByRole('row').filter({ hasText: 'LEAVE_APPROVED' }).first()
    await expect(row).toBeVisible({ timeout: 15_000 })
    await row.getByRole('button', { name: 'Edit LEAVE_APPROVED' }).click()

    const subject = `Tenant approval copy ${uniqueSuffix()}`
    await page.getByLabel('Subject').fill(subject)
    await page.getByLabel('Body').fill('Hello {{employeeName}}, tenant copy is active.')
    await expect(page.getByText('Preview', { exact: true })).toBeVisible()
    await page.getByRole('button', { name: 'Save override' }).click()
    await expect(page.getByText('Notification override saved')).toBeVisible({
      timeout: 15_000,
    })
    await expect(row.getByText('Overridden')).toBeVisible()

    await page.reload()
    await expect(page.locator('h1:has-text("Notification Overrides")')).toBeVisible()
    const reloadedRow = page.getByRole('row').filter({ hasText: 'LEAVE_APPROVED' }).first()
    await expect(reloadedRow.getByText(subject)).toBeVisible({ timeout: 15_000 })
  })

  test('TC-P15-02: a branch saves the selected country, state and city ids', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    const tenant = await registerTenant(request, 'phase15-branch')
    await loginViaUi(page, tenant.email)

    await navigateSidebar(page, 'Branches')
    await expect(page.locator('h1:has-text("Branches")')).toBeVisible()
    await page.getByRole('button', { name: 'New branch' }).click()

    const suffix = uniqueSuffix()
    const branchCode = `P15${suffix.slice(0, 3).toUpperCase()}`
    await page.getByLabel('Branch code').fill(branchCode)
    await page.getByLabel('Branch name').fill(`Phase 15 Branch ${suffix}`)

    await page.getByRole('combobox', { name: 'Country' }).click()
    await page.getByRole('option', { name: 'IndiaIN', exact: true }).click()
    await page.getByRole('combobox', { name: 'State' }).click()
    await page.getByRole('option').first().click()
    await page.getByRole('combobox', { name: 'City' }).click()
    await page.getByRole('option').first().click()
    await page.getByRole('button', { name: 'Save' }).click()

    await expect(page.getByRole('cell', { name: branchCode })).toBeVisible({
      timeout: 15_000,
    })

    const response = await request.get(
      `${API_BASE}/org/branches?page=0&size=10&q=${encodeURIComponent(branchCode)}`,
      { headers: { Authorization: `Bearer ${tenant.token}` } }
    )
    expect(response.ok(), await response.text()).toBeTruthy()
    const body = (await response.json()) as {
      content: Array<{ countryId: string; stateId: string; cityId: string }>
    }
    expect(body.content[0]?.countryId).toBeTruthy()
    expect(body.content[0]?.stateId).toBeTruthy()
    expect(body.content[0]?.cityId).toBeTruthy()
  })
})
