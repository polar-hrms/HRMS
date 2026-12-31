import { test, expect, type APIRequestContext, type Page } from '@playwright/test'

import { API_BASE } from './support/env'
const PASSWORD = 'StrongPass#2026'

type TenantSession = {
  email: string
  slug: string
  tenantId: string
  token: string
}

type EmploymentType = { employmentTypeId: string; employmentTypeCode: string }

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
  expect(verification, 'registration must emit an email-verification link').toBeTruthy()
  const verified = await request.post(`${API_BASE}/auth/verify-email`, {
    data: { token: verification!.token },
  })
  expect(verified.status(), await verified.text()).toBe(204)
}

async function registerTenant(request: APIRequestContext, prefix: string): Promise<TenantSession> {
  const suffix = uniqueSuffix()
  const slug = `${prefix}-${suffix}`
  const email = `admin-${slug}@example.com`
  const registration = await request.post(`${API_BASE}/auth/register`, {
    data: {
      organizationName: `Phase 14 ${suffix}`,
      slug,
      businessEmail: `hello-${slug}@example.com`,
      contactPerson: 'Phase 14 Contact',
      contactNumber: '+91 90000 00000',
      adminFullName: 'Phase 14 Admin',
      adminEmail: email,
      adminPassword: PASSWORD,
    },
  })
  expect(registration.status(), await registration.text()).toBe(201)
  const registered = (await registration.json()) as { tenantId: string }
  await verifyEmail(request, email)

  const login = await request.post(`${API_BASE}/auth/login`, {
    data: { email, password: PASSWORD },
  })
  expect(login.status(), await login.text()).toBe(200)
  const session = (await login.json()) as { accessToken: string }

  return { email, slug, tenantId: registered.tenantId, token: session.accessToken }
}

async function loginViaUi(page: Page, email: string) {
  await page.goto('/login')
  await page.getByLabel('Email Address').fill(email)
  await page.locator('#password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await expect(page.locator('h1:has-text("Welcome, Phase 14 Admin")')).toBeVisible({
    timeout: 20_000,
  })
}

function collectConsoleErrors(page: Page): { errors: string[]; unauthorizedUrls: string[] } {
  const errors: string[] = []
  const unauthorizedUrls: string[] = []
  page.on('console', (message) => {
    if (message.type() === 'error') {
      errors.push(message.text())
    }
  })
  page.on('pageerror', (error) => errors.push(error.message))
  page.on('response', (response) => {
    if (response.status() === 401) {
      unauthorizedUrls.push(new URL(response.url()).pathname)
    }
  })
  return { errors, unauthorizedUrls }
}

test.describe('Phase 14 global master synchronization', () => {
  test('TC-GF-15: a newly registered tenant sees Permanent and platform genders without setup', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    const console = collectConsoleErrors(page)
    const suffix = uniqueSuffix()
    const email = `phase14-ui-${suffix}@example.com`

    // 1. Register the tenant through the real registration screen.
    await page.goto('/register')
    await page.locator('#organizationName').fill(`Phase 14 UI ${suffix}`)
    await page.locator('#slug').fill(`phase14-ui-${suffix}`)
    await page.locator('#businessEmail').fill(`hello-phase14-ui-${suffix}@example.com`)
    await page.locator('#contactPerson').fill('Phase 14 UI Contact')
    await page.locator('#contactNumber').fill('+91 90000 00000')
    await page.locator('#adminFullName').fill('Phase 14 Admin')
    await page.locator('#adminEmail').fill(email)
    await page.locator('#adminPassword').fill(PASSWORD)
    await page.getByRole('button', { name: 'Create Tenant' }).click()
    await expect(page.locator('text=Registration Successful!')).toBeVisible({ timeout: 30_000 })

    await verifyEmail(request, email)

    // 2. Sign in as the new tenant admin.
    await page.getByRole('link', { name: 'Sign in to POLAR HRMS' }).click()
    await loginViaUi(page, email)

    // 3. Open the employee form directly, without visiting organization settings.
    await page.goto('/dashboard/employees/new')
    await expect(page.getByRole('heading', { name: 'New employee', exact: true })).toBeVisible()

    // 4. Employment type is provisioned automatically.
    const employmentType = page.getByLabel('Employment type')
    await expect(employmentType.locator('option', { hasText: 'Permanent' })).toHaveCount(1)
    await employmentType.selectOption({ label: 'Permanent' })
    await expect(employmentType).toHaveValue(/.+/)

    // 5. Gender comes from the platform master, including the new values.
    const gender = page.getByLabel('Gender')
    await expect(gender.locator('option', { hasText: 'Non-binary' })).toHaveCount(1)
    await expect(gender.locator('option', { hasText: 'Prefer not to say' })).toHaveCount(1)
    await gender.selectOption({ label: 'Non-binary' })
    await expect(gender.locator('option:checked')).toHaveText('Non-binary')

    // The anonymous bootstrap probes /auth/me and /auth/refresh before the
    // sign-in form is submitted; both legitimately return 401 and the browser
    // logs the failed resource. Every other console/page error is a failure.
    const unexpected = console.errors.filter(
      (message) =>
        !message.includes('Failed to load resource: the server responded with a status of 401')
    )
    expect(unexpected, `console errors: ${unexpected.join(' | ')}`).toEqual([])
    expect(
      console.unauthorizedUrls.every(
        (path) => path.endsWith('/auth/me') || path.endsWith('/auth/refresh')
      ),
      `unexpected 401 responses: ${console.unauthorizedUrls.join(', ')}`
    ).toBeTruthy()
  })

  test('TC-GF-15b: empty employment types show Import platform defaults and the import populates them', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    const tenant = await registerTenant(request, 'phase14-import')

    // Start from a genuinely empty tenant master table: remove every seeded row.
    const list = await request.get(`${API_BASE}/org/employment-types?size=100`, {
      headers: { Authorization: `Bearer ${tenant.token}` },
    })
    expect(list.status(), await list.text()).toBe(200)
    const pageBody = (await list.json()) as { content: EmploymentType[] }
    for (const type of pageBody.content) {
      const deleted = await request.delete(
        `${API_BASE}/org/employment-types/${type.employmentTypeId}`,
        { headers: { Authorization: `Bearer ${tenant.token}` } }
      )
      expect(deleted.status(), await deleted.text()).toBe(204)
    }

    await loginViaUi(page, tenant.email)
    await page.goto('/dashboard/organization/employment-types')
    await expect(page.locator('text=No employment types found.')).toBeVisible()

    const importButtons = page.getByRole('button', { name: 'Import platform defaults' })
    await expect(importButtons.last()).toBeVisible()
    await importButtons.last().click()

    await expect(page.locator('text=Permanent').first()).toBeVisible({ timeout: 20_000 })
    await expect(page.locator('text=No employment types found.')).toHaveCount(0)
    await expect(page.locator('table')).toBeVisible()
  })

  test('TC-GF-15c: an employee document saves with a platform document category', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    const tenant = await registerTenant(request, 'phase14-doc')
    const employeeEmail = `doc-${uniqueSuffix()}@example.com`
    const created = await request.post(`${API_BASE}/employees`, {
      headers: { Authorization: `Bearer ${tenant.token}` },
      data: {
        firstName: 'Doc',
        lastName: 'Owner',
        officialEmail: employeeEmail,
        dateOfJoining: '2025-01-06',
      },
    })
    expect(created.status(), await created.text()).toBe(201)
    const employee = (await created.json()) as { employeeId: string }

    await loginViaUi(page, tenant.email)
    await page.goto(`/dashboard/employees/${employee.employeeId}`)
    await expect(page.getByRole('heading', { name: 'Doc Owner', level: 1 })).toBeVisible()

    const documents = page.locator('section[aria-label="Employee documents"]')
    await expect(documents).toBeVisible()
    await documents.getByRole('button', { name: 'Add', exact: true }).click()

    // Keyboard-only selection: Enter opens, ArrowDown moves, Enter commits.
    const trigger = documents.getByRole('combobox', { name: 'Document category *' })
    await trigger.focus()
    await trigger.press('Enter')
    await expect(documents.getByRole('option')).toHaveCount(8)
    const search = documents.getByRole('textbox', { name: 'Search document category *' })
    await search.press('ArrowDown')
    await search.press('Enter')
    await expect(trigger).toHaveText('Address proof')

    await documents.getByLabel('Document name *').fill('Address proof scan')
    await documents.getByLabel('Document URL *').fill('https://files.example.com/address.pdf')
    await documents.getByRole('button', { name: 'Add document' }).click()

    await expect(documents.locator('text=Address proof scan')).toBeVisible({ timeout: 20_000 })
    await expect(documents.locator('text=Address proof')).toBeVisible()
  })

  test('TC-GF-15d: attendance shows human-readable punch labels instead of raw codes', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    const tenant = await registerTenant(request, 'phase14-punch')
    // Registration already provisions the administrator's employee profile.
    const created = await request.get(`${API_BASE}/employees/me`, {
      headers: { Authorization: `Bearer ${tenant.token}` },
    })
    expect(created.status(), await created.text()).toBe(200)

    await loginViaUi(page, tenant.email)
    await page.goto('/dashboard/attendance/my')
    await expect(page.getByRole('heading', { name: 'My Attendance' })).toBeVisible()
    const checkIn = page.getByRole('button', { name: 'Check in' })
    await expect(checkIn).toBeVisible()
    await checkIn.click()
    await expect(page.getByRole('button', { name: 'Check out' })).toBeVisible({ timeout: 20_000 })

    await page.goto('/dashboard/attendance/records')
    await expect(page.getByRole('heading', { name: 'Attendance Records' })).toBeVisible()
    const row = page.locator('tbody tr').filter({ hasText: 'Phase 14 Admin' }).first()
    await expect(row).toBeVisible({ timeout: 20_000 })
    await expect(row).toContainText('Self (Web)')
    await expect(row).not.toContainText('SELF_WEB')
  })
})
