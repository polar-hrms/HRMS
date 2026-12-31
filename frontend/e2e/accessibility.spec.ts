import AxeBuilder from '@axe-core/playwright'
import { test, expect, type Page } from '@playwright/test'
import { API_BASE } from './support/env'
import { getPlatformAccessToken, loginAsPlatformAdmin } from './support/platform-auth'

const demoPassword = () => process.env.DEMO_ADMIN_PASSWORD ?? ''

const BLOCKING_IMPACTS = new Set(['serious', 'critical'])

async function analyze(page: Page) {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze()
  return results.violations
    .filter((violation) => BLOCKING_IMPACTS.has(violation.impact ?? ''))
    .map((violation) => ({
      id: violation.id,
      impact: violation.impact,
      help: violation.help,
      nodes: violation.nodes.map((node) => node.target.join(' ')),
    }))
}

async function expectAccessible(page: Page, route: string) {
  await page.goto(route)
  await page.waitForLoadState('networkidle')
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible({ timeout: 15000 })
  const violations = await analyze(page)
  expect(violations, `Serious/critical axe violations on ${route}`).toEqual([])
}

async function loginAsDemoAdmin(page: Page) {
  await page.goto('/login')
  await page.getByLabel('Email').fill('asha.rao@polar.org')
  await page.locator('#password').fill(demoPassword())
  await page.getByRole('button', { name: 'Sign In' }).click()
  await page.waitForURL(/\/dashboard(\/|$)/, { timeout: 30000 })
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible({ timeout: 15000 })
}

test.describe('@a11y WCAG 2.1 AA accessibility gate', () => {
  test('public pages have no serious or critical axe violations', async ({ page }) => {
    test.setTimeout(90000)
    await expectAccessible(page, '/login')
    await expectAccessible(page, '/register')
  })

  test('login supports keyboard focus visibility and tab order', async ({ page }) => {
    await page.goto('/login')
    await page.keyboard.press('Tab')
    const firstFocusable = page.locator(':focus')
    await expect(firstFocusable).toBeVisible()
    const tag = await firstFocusable.evaluate((element) => element.tagName)
    expect(['A', 'BUTTON', 'INPUT', 'SELECT', 'TEXTAREA']).toContain(tag)
    await page.getByLabel('Email').focus()
    await page.keyboard.press('Tab')
    await expect(page.getByRole('link', { name: 'Forgot password?' })).toBeFocused()
    await page.keyboard.press('Tab')
    await expect(page.locator('#password')).toBeFocused()
  })

  test('authenticated key pages have no serious or critical axe violations', async ({ page }) => {
    test.setTimeout(180000)
    test.skip(!demoPassword(), 'DEMO_ADMIN_PASSWORD is required for the authenticated a11y gate')
    await loginAsDemoAdmin(page)
    const routes = [
      '/dashboard',
      '/dashboard/employees',
      '/dashboard/employees/new',
      '/dashboard/leave/my',
      '/dashboard/audit-log',
      '/dashboard/notifications',
      '/dashboard/announcements',
      '/dashboard/settings/subscription',
      '/dashboard/my-profile',
    ]
    for (const route of routes) {
      await expectAccessible(page, route)
    }
  })

  test('platform routes have no serious or critical axe violations', async ({ page, request }) => {
    test.setTimeout(300000)
    test.skip(
      !process.env.APP_PLATFORM_ADMIN_PASSWORD,
      'APP_PLATFORM_ADMIN_PASSWORD is required for the platform a11y gate',
    )
    await loginAsPlatformAdmin(page, request)
    const token = await getPlatformAccessToken(request)
    const suffix = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
    const slug = `a11y-platform-${suffix}`
    const registration = await request.post(`${API_BASE}/auth/register`, {
      data: {
        organizationName: `A11y Platform ${suffix}`,
        slug,
        businessEmail: `hello-${slug}@example.com`,
        contactPerson: 'A11y Contact',
        contactNumber: '+91 90000 00000',
        adminFullName: 'A11y Admin',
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
      await expectAccessible(page, route)
    }
  })

  test('collapsed sidebar and open flyout have no serious or critical axe violations', async ({
    page,
  }) => {
    test.setTimeout(90000)
    test.skip(!demoPassword(), 'DEMO_ADMIN_PASSWORD is required for the authenticated a11y gate')
    await loginAsDemoAdmin(page)

    await page.getByRole('button', { name: 'Collapse sidebar' }).click()
    await expect(page.getByRole('button', { name: 'Expand sidebar' })).toBeVisible()
    const collapsedViolations = await analyze(page)
    expect(collapsedViolations, 'Serious/critical axe violations on the collapsed sidebar').toEqual(
      []
    )

    const trigger = page.locator('aside[aria-label="Primary sidebar"] [data-flyout-trigger]').first()
    await trigger.focus()
    await page.keyboard.press('Enter')
    const flyout = page.locator('[data-sidebar-flyout]')
    await expect(flyout).toBeVisible()
    const flyoutViolations = await analyze(page)
    expect(flyoutViolations, 'Serious/critical axe violations on the open flyout').toEqual([])
  })
})
