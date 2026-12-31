import { test, expect, type APIRequestContext, type Page } from '@playwright/test'
import { navigateSidebar } from './support/sidebar'

import { API_BASE } from './support/env'
const PASSWORD = 'StrongPass#2026'

type TenantSession = {
  email: string
  token: string
  adminFullName: string
}

function uniqueSuffix() {
  return `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
}

function dateOffset(days: number) {
  const date = new Date()
  date.setDate(date.getDate() + days)
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

async function registerTenant(
  request: APIRequestContext,
  prefix: string,
  adminFullName: string
): Promise<TenantSession> {
  const suffix = uniqueSuffix()
  const slug = `${prefix}-${suffix}`
  const email = `admin-${slug}@example.com`
  const registration = await request.post(`${API_BASE}/auth/register`, {
    data: {
      organizationName: `Org Chart ${suffix}`,
      slug,
      businessEmail: `hello-${slug}@example.com`,
      contactPerson: 'Org Chart Contact',
      contactNumber: '+91 90000 00000',
      adminFullName,
      adminEmail: email,
      adminPassword: PASSWORD,
    },
  })
  expect(registration.status(), await registration.text()).toBe(201)

  // Development defaults skip verification, but verify when a link was issued.
  const captured = await request
    .get(`${API_BASE}/auth/dev/email-links?email=${encodeURIComponent(email)}`)
    .catch(() => null)
  if (captured?.ok()) {
    const links = (await captured.json()) as Array<{ type: string; token: string }>
    const verification = links.find((link) => link.type === 'EMAIL_VERIFICATION')
    if (verification) {
      const verified = await request.post(`${API_BASE}/auth/verify-email`, {
        data: { token: verification.token },
      })
      expect(verified.status(), await verified.text()).toBe(204)
    }
  }

  const login = await request.post(`${API_BASE}/auth/login`, {
    data: { email, password: PASSWORD },
  })
  expect(login.status(), await login.text()).toBe(200)
  const session = (await login.json()) as { accessToken: string }
  return { email, token: session.accessToken, adminFullName }
}

async function loginViaUi(page: Page, email: string, adminFullName: string) {
  await page.goto('/login')
  await page.getByLabel('Email Address').fill(email)
  await page.locator('#password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await expect(
    page.locator(`h1:has-text("Welcome, ${adminFullName}")`)
  ).toBeVisible({ timeout: 20_000 })
}

async function expectNoPageOverflow(page: Page) {
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - window.innerWidth
  )
  expect(overflow, 'page must not overflow horizontally').toBeLessThanOrEqual(1)
}

test.describe('Organization chart and employee drawer', () => {
  test('searches, expands, opens the employee drawer and stays inside mobile width', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    const health = await request.get(`${API_BASE}/health`).catch(() => null)
    test.skip(!health || !health.ok(), 'Backend is not running on :18080')

    const adminFullName = 'Chart Admin'
    const tenant = await registerTenant(request, 'org-chart', adminFullName)
    const headers = { Authorization: `Bearer ${tenant.token}` }

    const profile = await request.get(`${API_BASE}/employees/me`, {
      headers,
    })
    expect(profile.status(), await profile.text()).toBe(200)
    const adminEmployee = (await profile.json()) as { employeeId: string }

    const suffix = uniqueSuffix().toUpperCase().slice(0, 4)
    const department = await request.post(`${API_BASE}/org/departments`, {
      headers,
      data: { departmentCode: `ENG${suffix}`, departmentName: 'Engineering' },
    })
    expect(department.status(), await department.text()).toBe(201)
    const departmentId = ((await department.json()) as { departmentId: string }).departmentId

    const designationManager = await request.post(`${API_BASE}/org/designations`, {
      headers,
      data: { designationCode: `MGR${suffix}`, designationName: 'Engineering Manager' },
    })
    expect(designationManager.status()).toBe(201)
    const managerDesignationId = (
      (await designationManager.json()) as { designationId: string }
    ).designationId

    const designationEngineer = await request.post(`${API_BASE}/org/designations`, {
      headers,
      data: { designationCode: `ENG${suffix}`, designationName: 'Software Engineer' },
    })
    expect(designationEngineer.status()).toBe(201)
    const engineerDesignationId = (
      (await designationEngineer.json()) as { designationId: string }
    ).designationId

    const branch = await request.post(`${API_BASE}/org/branches`, {
      headers,
      data: { branchCode: `BR${suffix}`, branchName: 'Hyderabad Office' },
    })
    expect(branch.status()).toBe(201)
    const branchId = ((await branch.json()) as { branchId: string }).branchId

    const location = await request.post(`${API_BASE}/org/work-locations`, {
      headers,
      data: {
        branchId,
        workLocationCode: `HQ${suffix}`,
        workLocationName: 'Hyderabad HQ',
      },
    })
    expect(location.status()).toBe(201)
    const workLocationId = ((await location.json()) as { workLocationId: string }).workLocationId

    async function createEmployee(input: {
      firstName: string
      lastName: string
      email: string
      designationId: string
      reportingManagerId: string
      contactNumber: string
    }) {
      const response = await request.post(`${API_BASE}/employees`, {
        headers,
        data: {
          firstName: input.firstName,
          lastName: input.lastName,
          officialEmail: input.email,
          dateOfJoining: dateOffset(-30),
          departmentId,
          designationId: input.designationId,
          workLocationId,
          reportingManagerId: input.reportingManagerId,
          contactNumber: input.contactNumber,
        },
      })
      expect(response.status(), await response.text()).toBe(201)
      return ((await response.json()) as { employeeId: string }).employeeId
    }

    const mayaEmail = `maya-${uniqueSuffix()}@example.com`
    const mayaId = await createEmployee({
      firstName: 'Maya',
      lastName: 'Rao',
      email: mayaEmail,
      designationId: managerDesignationId,
      reportingManagerId: adminEmployee.employeeId,
      contactNumber: '+91 90000 00000',
    })
    await createEmployee({
      firstName: 'Arjun',
      lastName: 'Nair',
      email: `arjun-${uniqueSuffix()}@example.com`,
      designationId: engineerDesignationId,
      reportingManagerId: mayaId,
      contactNumber: '+91 90000 00001',
    })
    await createEmployee({
      firstName: 'Priya',
      lastName: 'Iyer',
      email: `priya-${uniqueSuffix()}@example.com`,
      designationId: engineerDesignationId,
      reportingManagerId: mayaId,
      contactNumber: '+91 90000 00002',
    })

    await loginViaUi(page, tenant.email, adminFullName)
    await navigateSidebar(page, 'Org Chart')
    await expect(page.getByRole('heading', { name: 'Organization Chart' })).toBeVisible()

    const mayaCard = page.getByRole('button', { name: 'View details for Maya Rao' })
    const arjunCard = page.getByRole('button', { name: 'View details for Arjun Nair' })
    const priyaCard = page.getByRole('button', { name: 'View details for Priya Iyer' })
    await expect(mayaCard).toBeVisible({ timeout: 20_000 })
    await expect(arjunCard).toBeVisible()
    await expect(priyaCard).toBeVisible()

    // Collapse and expand a reporting line.
    await page.getByRole('button', { name: 'Collapse reports of Maya Rao' }).click()
    await expect(arjunCard).toHaveCount(0)
    await page.getByRole('button', { name: 'Expand reports of Maya Rao' }).click()
    await expect(arjunCard).toBeVisible()

    // Collapse all and expand all.
    await page.getByRole('button', { name: 'Collapse all' }).click()
    await expect(mayaCard).toHaveCount(0)
    await page.getByRole('button', { name: 'Expand all' }).click()
    await expect(mayaCard).toBeVisible()

    // Search an employee, verify highlight and reset.
    await page.getByLabel('Search the organization chart').fill('Arjun')
    await expect(page.getByText(/Showing results for “Arjun”/)).toBeVisible()
    await expect(arjunCard).toHaveAttribute('data-match', 'true')
    await expect(priyaCard).toHaveCount(0)
    await page.getByRole('button', { name: 'Reset search' }).click()
    await expect(priyaCard).toBeVisible()

    // Open the detail drawer and verify the requested fields.
    await mayaCard.click()
    const dialog = page.getByRole('dialog', { name: 'Maya Rao' })
    await expect(dialog).toBeVisible()
    await expect(dialog.getByText('Engineering Manager')).toBeVisible()
    await expect(dialog.getByText('Engineering', { exact: true })).toBeVisible()
    await expect(dialog.getByText('Official Email')).toBeVisible()
    await expect(dialog.getByText(mayaEmail)).toBeVisible()
    await expect(dialog.getByText('Contact Number')).toBeVisible()
    await expect(dialog.getByText('+91 90000 00000')).toBeVisible()
    await expect(dialog.getByText('Hyderabad HQ')).toBeVisible()
    await expect(dialog.getByText('Reporting Manager')).toBeVisible()
    await expect(dialog.getByText(adminFullName)).toBeVisible()
    await expect(dialog.getByText('Team / Direct reports')).toBeVisible()
    await expect(dialog.getByText('Arjun Nair')).toBeVisible()
    await expect(dialog.getByText('Priya Iyer')).toBeVisible()
    await expect(dialog.getByRole('link', { name: 'View full profile' })).toBeVisible()

    // Escape closes the drawer and restores focus to the node card.
    await page.keyboard.press('Escape')
    await expect(dialog).toBeHidden()
    await expect(mayaCard).toBeFocused()

    // Mobile width: the chart scrolls inside its canvas, not the page.
    await page.setViewportSize({ width: 390, height: 844 })
    await expect(mayaCard).toBeVisible()
    await expectNoPageOverflow(page)
  })
})
