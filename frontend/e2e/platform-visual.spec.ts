import { test, expect } from '@playwright/test'
import { loginAsPlatformAdmin } from './support/platform-auth'

const UUID_1 = '11111111-1111-1111-1111-111111111111'
const UUID_2 = '22222222-2222-2222-2222-222222222222'

const platformDashboard = {
  tenants: { totalTenants: 12, activeTenants: 9, suspendedTenants: 1, inactiveTenants: 2 },
  recentTenants: [
    {
      tenantId: UUID_1,
      slug: 'acme',
      displayName: 'Acme Pvt Ltd',
      status: 1,
      createdAt: '2026-12-01T10:00:00Z',
    },
    {
      tenantId: UUID_2,
      slug: 'globex',
      displayName: 'Globex Pvt Ltd',
      status: 1,
      createdAt: '2026-11-15T10:00:00Z',
    },
  ],
  suspendedTenants: [
    {
      tenantId: '33333333-3333-3333-3333-333333333333',
      slug: 'dormant',
      displayName: 'Dormant Pvt Ltd',
      status: 2,
      createdAt: '2026-11-01T10:00:00Z',
    },
  ],
  trialTenants: 2,
  pastDueTenants: 1,
  trialsExpiringSoon: [
    {
      tenantId: '44444444-4444-4444-4444-444444444444',
      slug: 'trial-co',
      displayName: 'Trial Co',
      status: 1,
      createdAt: '2026-12-10T10:00:00Z',
    },
  ],
  nearLimitTenants: [
    {
      tenantId: UUID_1,
      tenantName: 'Acme Pvt Ltd',
      featureCode: 'MAX_EMPLOYEES',
      current: 21,
      limit: 25,
    },
  ],
  failedJobs: [
    {
      jobRunId: '55555555-5555-5555-5555-555555555555',
      tenantId: UUID_1,
      jobName: 'LEAVE_ACCRUAL',
      status: 'FAILED',
      startedAt: '2026-12-25T21:30:00Z',
      errorMessage: 'Lock timeout',
    },
  ],
  openIncidents: [
    {
      incidentId: '66666666-6666-6666-6666-666666666666',
      tenantId: null,
      referenceNumber: 'BR-20261225-ABC123',
      title: 'Exposed export link',
      severity: 'HIGH',
      status: 'ASSESSED',
      detectedAt: '2026-12-25T08:00:00Z',
      boardNotificationDeadline: '2026-12-28T08:00:00Z',
    },
  ],
  onboardingIncomplete: 1,
  actionsNeeded: ['Review 1 past-due subscription.', 'Review 1 failed job.'],
}

const tenantPage = {
  content: [
    {
      tenantId: UUID_1,
      slug: 'acme',
      displayName: 'Acme Pvt Ltd',
      businessEmail: 'hello@acme.example',
      status: 1,
      createdAt: '2026-12-01T10:00:00Z',
      planCode: 'FREE',
      planStatus: 'ACTIVE',
      trialEndsAt: null,
      trialDaysRemaining: 0,
      onboardingStatus: 'COMPLETE',
    },
    {
      tenantId: UUID_2,
      slug: 'globex',
      displayName: 'Globex Pvt Ltd',
      businessEmail: 'hello@globex.example',
      status: 2,
      createdAt: '2026-11-15T10:00:00Z',
      planCode: 'STARTER',
      planStatus: 'SUSPENDED',
      trialEndsAt: null,
      trialDaysRemaining: 0,
      onboardingStatus: 'PENDING',
    },
  ],
  page: 0,
  size: 10,
  totalElements: 2,
  totalPages: 1,
}

const auditPage = {
  content: [
    {
      auditId: '77777777-7777-7777-7777-777777777777',
      tenantId: null,
      actorUserId: UUID_1,
      actorType: 'PLATFORM_ADMIN',
      actorName: 'Platform Admin',
      action: 'PLATFORM_MASTER_UPDATED',
      entityType: 'GENDERS',
      entityId: UUID_2,
      requestId: 'req-visual-1',
      ipAddress: '127.0.0.1',
      userAgent: 'Playwright',
      safeMetadata: { changedFields: ['name'] },
      occurredAt: '2026-12-26T15:10:00Z',
    },
    {
      auditId: '88888888-8888-8888-8888-888888888888',
      tenantId: UUID_1,
      actorUserId: UUID_2,
      actorType: 'USER',
      actorName: 'Asha Rao',
      action: 'EMPLOYEE_CREATED',
      entityType: 'EMPLOYEE',
      entityId: '99999999-9999-9999-9999-999999999999',
      requestId: 'req-visual-2',
      ipAddress: '127.0.0.1',
      userAgent: 'Playwright',
      safeMetadata: { employeeCode: 'VRE-0001' },
      occurredAt: '2026-12-26T14:45:00Z',
    },
  ],
  page: 0,
  size: 20,
  totalElements: 2,
  totalPages: 1,
}

const breachIncidents = [
  {
    incidentId: 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa',
    tenantId: null,
    scope: 'PLATFORM',
    referenceNumber: 'BR-20261225-ABC123',
    title: 'Exposed export link',
    description: 'A personal-data export link was shared with a third party.',
    category: 'CONFIDENTIALITY',
    severity: 'HIGH',
    status: 'ASSESSED',
    detectedAt: '2026-12-25T08:00:00Z',
    assessedAt: '2026-12-25T09:00:00Z',
    containedAt: null,
    notifiedBoardAt: null,
    notifiedAffectedAt: null,
    closedAt: null,
    boardNotificationDeadline: '2026-12-28T08:00:00Z',
    detailedReportDeadline: '2027-01-24T08:00:00Z',
    certInDueAt: '2026-12-25T14:00:00Z',
    certInReportedAt: null,
    dpdpInitialNotifiedAt: null,
    dpdpDetailedDueAt: '2026-12-28T08:00:00Z',
    dpdpDetailedReportedAt: null,
    boardNotificationOverdue: false,
    certInOverdue: false,
    dpdpDetailedOverdue: false,
    rootCause: null,
    remediation: null,
    affectedTenantIds: [UUID_1, UUID_2],
  },
]

/**
 * PADM-013: deterministic screenshot baselines for the four platform screens
 * named by the audit: dashboard, tenants, audit and breach register. API
 * responses are fixed fixtures so the comparison never depends on live data
 * or time of day; the dashboard "As of" timestamp is masked.
 */
test.describe('@platform Platform visual regression', () => {
  test('dashboard, tenants, audit and breach match their baselines', async ({
    page,
    request,
  }) => {
    test.setTimeout(180_000)
    test.skip(
      !process.env.APP_PLATFORM_ADMIN_PASSWORD,
      'APP_PLATFORM_ADMIN_PASSWORD is required for the platform visual regression',
    )
    await page.setViewportSize({ width: 1440, height: 900 })
    await loginAsPlatformAdmin(page, request)
    await page.clock.setFixedTime(new Date('2026-12-28T00:00:00Z'))

    await page.route('**/api/v1/**', async (route) => {
      const url = new URL(route.request().url())
      const path = url.pathname.replace(/^\/api\/v1/, '')
      if (path === '/dashboard/platform') {
        await route.fulfill({ json: platformDashboard })
        return
      }
      if (path === '/platform/tenants') {
        await route.fulfill({ json: tenantPage })
        return
      }
      if (path === '/platform/audit/events') {
        await route.fulfill({ json: auditPage })
        return
      }
      if (path === '/platform/privacy/breach-incidents') {
        await route.fulfill({ json: breachIncidents })
        return
      }
      await route.fallback()
    })

    const clockMask = page
      .locator('aside')
      .getByText(/^\d{2}-\d{2}-\d{4}$/)
      .locator('..')
    const screenshotOptions = {
      fullPage: true,
      animations: 'disabled' as const,
      caret: 'hide' as const,
      maxDiffPixelRatio: 0.02,
      mask: [clockMask],
    }

    await page.goto('/dashboard')
    await expect(page.getByRole('heading', { name: 'Platform dashboard' })).toBeVisible()
    await expect(page.getByText('Acme Pvt Ltd').first()).toBeVisible()
    await expect(page).toHaveScreenshot('platform-dashboard.png', {
      ...screenshotOptions,
      mask: [clockMask, page.getByText(/^As of /)],
    })

    await page.goto('/dashboard/platform/tenants')
    await expect(page.getByRole('heading', { name: 'Tenants' })).toBeVisible()
    await expect(page.getByText('Acme Pvt Ltd').first()).toBeVisible()
    await expect(page).toHaveScreenshot('platform-tenants.png', screenshotOptions)

    await page.goto('/dashboard/platform/audit')
    await expect(page.getByRole('heading', { name: 'Platform audit' })).toBeVisible()
    await expect(page.getByText('PLATFORM_MASTER_UPDATED')).toBeVisible()
    await expect(page).toHaveScreenshot('platform-audit.png', screenshotOptions)

    await page.goto('/dashboard/platform/breach-incidents')
    await expect(page.getByRole('heading', { name: 'Breach Register' })).toBeVisible()
    await expect(page.getByText('Exposed export link')).toBeVisible()
    await expect(page).toHaveScreenshot('platform-breach.png', screenshotOptions)
  })
})
