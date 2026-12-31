import { test, expect } from '@playwright/test'
import { API_BASE } from './support/env'
import { getPlatformAccessToken, loginAsPlatformAdmin } from './support/platform-auth'

/**
 * Verifies every platform route renders an h1 and has no page-level horizontal
 * overflow at 360, 768 and 1440 px. Platform operators must never see tenant
 * employee/HR content; this spec only uses platform metadata endpoints.
 */
test.describe('@platform Platform console responsive layout', () => {
  test('every platform route has no page overflow at 360, 768 and 1440 px', async ({
    page,
    request,
  }) => {
    test.setTimeout(240_000)
    test.skip(
      !process.env.APP_PLATFORM_ADMIN_PASSWORD,
      'APP_PLATFORM_ADMIN_PASSWORD is required for the platform layout check',
    )
    await loginAsPlatformAdmin(page, request)
    const token = await getPlatformAccessToken(request)
    const suffix = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
    const slug = `layout-platform-${suffix}`
    const registration = await request.post(`${API_BASE}/auth/register`, {
      data: {
        organizationName: `Layout Platform ${suffix}`,
        slug,
        businessEmail: `hello-${slug}@example.com`,
        contactPerson: 'Layout Contact',
        contactNumber: '+91 90000 00000',
        adminFullName: 'Layout Admin',
        adminEmail: `admin-${slug}@example.com`,
        adminPassword: 'StrongPass#2026',
      },
    })
    expect(registration.status(), await registration.text()).toBe(201)
    const tenants = await request.get(`${API_BASE}/platform/tenants?q=${slug}&size=1`, {
      headers: { Authorization: `Bearer ${token}` },
    })
    expect(tenants.status(), await tenants.text()).toBe(200)
    const tenantId = ((await tenants.json()) as { content: Array<{ tenantId: string }> }).content[0]
      .tenantId

    const routes = [
      '/dashboard',
      '/dashboard/platform/tenants',
      `/dashboard/platform/tenants/${tenantId}`,
      '/dashboard/platform/billing',
      '/dashboard/platform/settings',
      '/dashboard/platform/features',
      '/dashboard/platform/compliance',
      '/dashboard/platform/support',
      '/dashboard/platform/masters',
      '/dashboard/platform/plans',
      '/dashboard/platform/notifications',
      '/dashboard/platform/workflows',
      '/dashboard/platform/breach-incidents',
      '/dashboard/platform/audit',
      '/dashboard/platform/health',
      '/dashboard/platform/security',
    ]

    for (const route of routes) {
      await page.setViewportSize({ width: 1440, height: 900 })
      await page.goto(route)
      await expect(
        page.getByRole('heading', { level: 1 }),
        `${route} must render an h1`,
      ).toBeVisible({ timeout: 20000 })
      await page.waitForLoadState('networkidle')
      for (const width of [360, 768, 1440]) {
        await page.setViewportSize({ width, height: 900 })
        await page.waitForTimeout(350)
        const overflow = await page.evaluate(
          () => document.documentElement.scrollWidth - window.innerWidth,
        )
        expect(overflow, `${route} overflows at ${width}px`).toBeLessThanOrEqual(1)
      }
    }
  })
})
