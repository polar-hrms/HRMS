import { test, expect, type APIRequestContext } from '@playwright/test'

import { API_BASE, APP_BASE } from './support/env'
const ADMIN_PASSWORD = 'StrongPass#2026'
const EMPLOYEE_PASSWORD = 'EmployeePass#2026'

type TenantSession = {
  email: string
  slug: string
  tenantId: string
  token: string
  adminFullName: string
}

type Json = Record<string, any>

function bearer(token: string) {
  return { Authorization: `Bearer ${token}` }
}

async function post(
  request: APIRequestContext,
  path: string,
  token: string | null,
  data?: Json
) {
  return request.post(`${API_BASE}${path}`, {
    data,
    headers: token ? bearer(token) : undefined,
  })
}

async function get(request: APIRequestContext, path: string, token: string) {
  return request.get(`${API_BASE}${path}`, { headers: bearer(token) })
}

async function registerTenant(
  request: APIRequestContext,
  prefix: string
): Promise<TenantSession> {
  const suffix = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
  const slug = `${prefix}-${suffix}`
  const email = `admin-${slug}@example.com`
  const adminFullName = `Admin ${prefix}`
  const registration = await request.post(`${API_BASE}/auth/register`, {
    data: {
      organizationName: `Org ${slug}`,
      slug,
      businessEmail: `hello-${slug}@example.com`,
      contactPerson: 'Workflow Contact',
      contactNumber: '+91 90000 00000',
      adminFullName,
      adminEmail: email,
      adminPassword: ADMIN_PASSWORD,
    },
  })
  expect(registration.status(), await registration.text()).toBe(201)
  const registered = await registration.json()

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
    data: { email, password: ADMIN_PASSWORD },
  })
  expect(login.status(), await login.text()).toBe(200)
  const session = await login.json()

  return {
    email,
    slug,
    tenantId: registered.tenantId,
    token: session.accessToken,
    adminFullName,
  }
}

async function createOrgMasterData(
  request: APIRequestContext,
  tenant: TenantSession,
  suffix: string
) {
  const department = await post(request, '/org/departments', tenant.token, {
    departmentCode: `DEP${suffix}`,
    departmentName: 'Engineering',
  })
  expect(department.status()).toBe(201)
  const departmentId = (await department.json()).departmentId

  const designation = await post(request, '/org/designations', tenant.token, {
    designationCode: `DES${suffix}`,
    designationName: 'Software Engineer',
  })
  expect(designation.status()).toBe(201)
  const designationId = (await designation.json()).designationId

  const branch = await post(request, '/org/branches', tenant.token, {
    branchCode: `BR${suffix}`,
    branchName: 'Head Office',
  })
  expect(branch.status()).toBe(201)
  const branchId = (await branch.json()).branchId

  const location = await post(request, '/org/work-locations', tenant.token, {
    branchId,
    workLocationCode: `WL${suffix}`,
    workLocationName: 'HQ Floor 1',
  })
  expect(location.status()).toBe(201)
  const workLocationId = (await location.json()).workLocationId

  const employmentType = await post(
    request,
    '/org/employment-types',
    tenant.token,
    {
      employmentTypeCode: `ET${suffix}`,
      employmentTypeName: 'Full Time',
    }
  )
  expect(employmentType.status()).toBe(201)
  const employmentTypeId = (await employmentType.json()).employmentTypeId

  return { departmentId, designationId, branchId, workLocationId, employmentTypeId }
}

async function configureShift(request: APIRequestContext, tenant: TenantSession) {
  const shift = await post(request, '/shifts', tenant.token, {
    shiftCode: 'DAY',
    shiftName: 'General Day',
    startTime: '09:00:00',
    endTime: '18:00:00',
    breakDurationMinutes: 60,
    gracePeriodMinutes: 10,
    workingDays: [1, 2, 3, 4, 5],
    description: 'Phase 9 full-workflow shift',
    active: true,
  })
  expect(shift.status(), await shift.text()).toBe(201)
  return (await shift.json()).shiftId as string
}

async function createEmployee(
  request: APIRequestContext,
  tenant: TenantSession,
  details: {
    email: string
    firstName: string
    lastName: string
    departmentId: string
    designationId: string
    workLocationId: string
    employmentTypeId: string
  }
) {
  const response = await post(request, '/employees', tenant.token, {
    firstName: details.firstName,
    lastName: details.lastName,
    officialEmail: details.email,
    dateOfJoining: dateOffset(-30),
    departmentId: details.departmentId,
    designationId: details.designationId,
    workLocationId: details.workLocationId,
    employmentTypeId: details.employmentTypeId,
    contactNumber: '+91 90000 00000',
  })
  expect(response.status(), await response.text()).toBe(201)
  return (await response.json()).employeeId as string
}

function dateOffset(days: number) {
  const date = new Date()
  date.setDate(date.getDate() + days)
  return localDate(date)
}

function localDate(date: Date) {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

function futureWorkingDate() {
  const date = new Date()
  date.setDate(date.getDate() + 2)
  while (date.getDay() === 0 || date.getDay() === 6) {
    date.setDate(date.getDate() + 1)
  }
  return localDate(date)
}

test.describe('@phase9 full workflow', () => {
  test('covers the eleven critical journeys end to end', async ({
    page,
    request,
    browser,
  }) => {
    test.setTimeout(240_000)

    const health = await request.get(`${API_BASE}/health`).catch(() => null)
    test.skip(!health || !health.ok(), 'Backend is not running on :18080')

    // 1. Register tenant A.
    const tenantA = await registerTenant(request, 'workflow-a')

    // 2. Verify the tenant administrator can sign in (API + UI).
    expect(tenantA.token).toBeTruthy()

    // 3. Create the organization master data.
    const org = await createOrgMasterData(request, tenantA, '01')

    // 4. Configure a day shift.
    const shiftId = await configureShift(request, tenantA)

    // Configure a leave type and policy for journey 9.
    const leaveType = await post(request, '/leave/types', tenantA.token, {
      leaveTypeCode: 'CL',
      leaveTypeName: 'Casual Leave',
      paid: true,
      description: 'Full-workflow leave type',
      active: true,
    })
    expect(leaveType.status()).toBe(201)
    const leaveTypeId = (await leaveType.json()).leaveTypeId
    const leavePolicy = await post(request, '/leave/policies', tenantA.token, {
      leaveTypeId,
      annualEntitlementDays: 12,
      accrualFrequency: 'NONE',
      carryForwardEnabled: false,
      halfDayAllowed: true,
      allowsNegativeBalance: false,
      requiresManagerApproval: true,
      requiresHrFinalApproval: false,
      effectiveFrom: dateOffset(-365),
      active: true,
    })
    expect(leavePolicy.status(), await leavePolicy.text()).toBe(201)

    // 5. Add the employee and assign the shift.
    const employeeEmail = `employee-${tenantA.slug}@example.com`
    const employeeId = await createEmployee(request, tenantA, {
      email: employeeEmail,
      firstName: 'Eli',
      lastName: 'Workflow',
      ...org,
    })
    const assignment = await post(
      request,
      `/employees/${employeeId}/shift-assignments`,
      tenantA.token,
      { shiftId, effectiveFrom: dateOffset(-30) }
    )
    expect(assignment.status(), await assignment.text()).toBe(201)

    // 6. Provision the employee account (HR action).
    const provision = await post(
      request,
      `/employees/${employeeId}/provision-user`,
      tenantA.token
    )
    expect(provision.status(), await provision.text()).toBe(201)
    const provisioned = await provision.json()
    expect(provisioned.onboardingEmailSent).toBe(true)
    expect(provisioned.tenantUserId).toBeTruthy()

    // 7. Employee completes onboarding through the captured dev email link.
    const captured = await request.get(
      `${API_BASE}/auth/dev/email-links?email=${encodeURIComponent(employeeEmail)}`
    )
    expect(captured.status()).toBe(200)
    const links = (await captured.json()) as Array<{ type: string; token: string }>
    const onboarding = links.find((link) => link.type === 'EMPLOYEE_ONBOARDING')
    expect(onboarding, 'onboarding email must be captured').toBeTruthy()

    const employeeContext = await browser.newContext({ baseURL: APP_BASE })
    const employeePage = await employeeContext.newPage()
    await employeePage.goto(`/onboarding?token=${onboarding!.token}`)
    await expect(
      employeePage.locator('h2:has-text("Set up your account")')
    ).toBeVisible()
    await employeePage.getByLabel('New password').fill(EMPLOYEE_PASSWORD)
    await employeePage.getByLabel('Confirm password').fill(EMPLOYEE_PASSWORD)
    await employeePage.getByRole('button', { name: 'Activate account' }).click()
    await expect(
      employeePage.locator('h2:has-text("You are all set")')
    ).toBeVisible({ timeout: 15000 })

    const employeeLogin = await request.post(`${API_BASE}/auth/login`, {
      data: { email: employeeEmail, password: EMPLOYEE_PASSWORD },
    })
    expect(employeeLogin.status(), await employeeLogin.text()).toBe(200)
    const employeeSession = await employeeLogin.json()
    expect(employeeSession.roles).toContain('EMPLOYEE')
    const employeeToken = employeeSession.accessToken as string

    // 8. Employee checks in through the UI.
    await employeePage.goto('/login')
    await employeePage.getByLabel('Email').fill(employeeEmail)
    await employeePage.locator('#password').fill(EMPLOYEE_PASSWORD)
    await employeePage.getByRole('button', { name: 'Sign In' }).click()
    await expect(
      employeePage.locator('h1:has-text("Welcome,")')
    ).toBeVisible({ timeout: 15000 })
    await employeePage.goto('/dashboard/attendance/my')
    await expect(
      employeePage.locator('h1:has-text("My Attendance")')
    ).toBeVisible({ timeout: 15000 })
    await employeePage.getByRole('button', { name: 'Check in' }).click()
    await expect(
      employeePage.getByRole('button', { name: 'Check out' })
    ).toBeVisible({ timeout: 15000 })

    // 9. Employee applies for leave; HR approves it.
    const leaveDate = futureWorkingDate()
    const applied = await post(request, '/leave/requests', employeeToken, {
      leaveTypeId,
      startDate: leaveDate,
      endDate: leaveDate,
      halfDay: false,
      reason: 'Full workflow leave',
    })
    expect(applied.status(), await applied.text()).toBe(201)
    const appliedBody = await applied.json()
    const leaveRequestId = appliedBody.request.leaveRequestId as string
    expect(appliedBody.request.status).toBe('PENDING')

    const pending = await get(request, '/dashboard/admin', tenantA.token)
    expect(pending.status()).toBe(200)
    expect((await pending.json()).leave.pendingApprovals).toBeGreaterThanOrEqual(1)

    const approved = await post(
      request,
      `/leave/requests/${leaveRequestId}/approve`,
      tenantA.token,
      { reviewRemarks: 'Approved in full-workflow test' }
    )
    expect(approved.status(), await approved.text()).toBe(200)
    expect((await approved.json()).request.status).toBe('APPROVED')

    // 10. The admin dashboard reflects today and the approved leave.
    const dashboard = await get(request, '/dashboard/admin', tenantA.token)
    expect(dashboard.status()).toBe(200)
    const dashboardBody = await dashboard.json()
    expect(dashboardBody.attendanceToday.present).toBeGreaterThanOrEqual(1)
    expect(dashboardBody.leave.pendingApprovals).toBe(0)
    expect(dashboardBody.leave.approvedThisMonth).toBeGreaterThanOrEqual(1)
    // Phase 16: the registered administrator is auto-provisioned as an
    // employee, so the created employee plus the administrator totals two.
    expect(dashboardBody.employees.totalEmployees).toBe(2)

    await page.goto('/login')
    await page.getByLabel('Email').fill(tenantA.email)
    await page.locator('#password').fill(ADMIN_PASSWORD)
    await page.getByRole('button', { name: 'Sign In' }).click()
    await expect(
      page.locator(`h1:has-text("Welcome, ${tenantA.adminFullName}")`)
    ).toBeVisible({ timeout: 15000 })
    await expect(page.locator('text=Attendance Today')).toBeVisible({
      timeout: 15000,
    })
    await expect(page.locator('text=Total employees')).toBeVisible()

    // 11. A second tenant is isolated from the first.
    const tenantB = await registerTenant(request, 'workflow-b')
    expect(tenantB.tenantId).not.toBe(tenantA.tenantId)

    const crossEmployeeSearch = await get(
      request,
      `/employees?q=${encodeURIComponent(employeeEmail)}&size=10`,
      tenantB.token
    )
    expect(crossEmployeeSearch.status()).toBe(200)
    expect((await crossEmployeeSearch.json()).content).toHaveLength(0)

    const crossEmployeeDetail = await get(
      request,
      `/employees/${employeeId}`,
      tenantB.token
    )
    expect(crossEmployeeDetail.status()).toBe(404)

    const tenantBAudit = await get(request, '/audit/events?size=100', tenantB.token)
    expect(tenantBAudit.status()).toBe(200)
    const tenantBAuditRows = (await tenantBAudit.json()).content as Json[]
    expect(tenantBAuditRows.length).toBeGreaterThan(0)
    for (const event of tenantBAuditRows) {
      expect(event.tenantId).toBe(tenantB.tenantId)
    }

    const tenantAAudit = await get(request, '/audit/events?size=100', tenantA.token)
    expect(tenantAAudit.status()).toBe(200)
    const tenantAAuditRows = (await tenantAAudit.json()).content as Json[]
    expect(tenantAAuditRows.length).toBeGreaterThan(0)
    for (const event of tenantAAuditRows) {
      expect(event.tenantId).toBe(tenantA.tenantId)
    }

    const tenantBAdmin = await get(request, '/dashboard/admin', tenantB.token)
    expect(tenantBAdmin.status()).toBe(200)
    expect((await tenantBAdmin.json()).employees.totalEmployees).toBe(1)

    await employeeContext.close()
  })
})
