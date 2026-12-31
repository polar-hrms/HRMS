import AxeBuilder from '@axe-core/playwright'
import { test, expect, type Page } from '@playwright/test'
import { API_BASE } from './support/env'
import {
  getPlatformAccessToken,
  loginAsPlatformAdmin,
  platformStepUpToken,
} from './support/platform-auth'

const PASSWORD = 'StrongPass#2026'
const BLOCKING_IMPACTS = new Set(['serious', 'critical'])

async function axeViolations(page: Page) {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze()
  return results.violations
    .filter((violation) => BLOCKING_IMPACTS.has(violation.impact ?? ''))
    .map((violation) => ({
      id: violation.id,
      impact: violation.impact,
      nodes: violation.nodes.map((node) => node.target.join(' ')),
    }))
}

async function expectNoOverflow(page: Page, label: string) {
  for (const width of [360, 768, 1440]) {
    await page.setViewportSize({ width, height: 900 })
    await page.waitForTimeout(300)
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - window.innerWidth,
    )
    expect(overflow, `${label} overflows at ${width}px`).toBeLessThanOrEqual(1)
  }
}

async function registerAndLoginTenant(page: Page, request: import('@playwright/test').APIRequestContext) {
  const suffix = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
  const email = `billing-e2e-${suffix}@example.com`
  const slug = `billing-e2e-${suffix}`
  const registration = await request.post(`${API_BASE}/auth/register`, {
    data: {
      organizationName: `Billing E2E ${suffix}`,
      slug,
      businessEmail: `hello-${slug}@example.com`,
      contactPerson: 'Billing Contact',
      contactNumber: '+91 90000 00000',
      adminFullName: 'Billing Admin',
      adminEmail: email,
      adminPassword: PASSWORD,
    },
  })
  expect(registration.status(), await registration.text()).toBe(201)
  const linksResponse = await request.get(
    `${API_BASE}/auth/dev/email-links?email=${encodeURIComponent(email)}`,
  )
  if (linksResponse.ok()) {
    const links = (await linksResponse.json()) as Array<{ type: string; token: string }>
    const verification = links.find((link) => link.type === 'EMAIL_VERIFICATION')
    if (verification) {
      const verified = await request.post(`${API_BASE}/auth/verify-email`, {
        data: { token: verification.token },
      })
      expect(verified.status(), await verified.text()).toBe(204)
    }
  }
  await page.goto('/login')
  await page.getByLabel('Email').fill(email)
  await page.locator('#password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await page.waitForURL(/\/dashboard(\/|$)/, { timeout: 30000 })
  return { email, slug }
}

test.describe('@billing Part A billing and Part B legal review', () => {
  // Shared platform MFA TOTP steps are single-use; keep these tests sequential.
  test.describe.configure({ mode: 'serial' })
  test('tenant pays through the simulated signed flow with axe, keyboard and responsive checks', async ({
    page,
    request,
  }) => {
    test.setTimeout(180000)
    test.skip(
      !process.env.APP_PLATFORM_ADMIN_PASSWORD,
      'APP_PLATFORM_ADMIN_PASSWORD is required to reset billing settings',
    )
    // Keep live payments disabled so the simulated signed flow is used.
    const token = await getPlatformAccessToken(request)
    const stepUp = await platformStepUpToken(request, token)
    const reset = await request.put(`${API_BASE}/platform/settings`, {
      headers: { Authorization: `Bearer ${token}`, 'X-Step-Up-Token': stepUp },
      data: {
        values: {
          'billing.gst_rate_percent': 18,
          'billing.sac_code': '998314',
          'billing.supplier_legal_name': 'Polar Technologies Pvt Ltd',
          'billing.supplier_address': '1 Test Street, Bengaluru 560001',
          'billing.supplier_state': 'Karnataka',
          'billing.supplier_gstin': '29ABCDE1234F1Z5',
          'billing.invoice_prefix': 'INV',
          'billing.settings_confirmed': false,
        },
      },
    })
    expect(reset.status(), await reset.text()).toBe(200)

    await registerAndLoginTenant(page, request)
    await page.goto('/dashboard/settings/billing')
    await expect(page.getByRole('heading', { level: 1, name: 'Billing & Invoices' })).toBeVisible({
      timeout: 20000,
    })
    await page.waitForLoadState('networkidle')

    // Billing profile: legal name, state, address, optional GSTIN.
    await page.getByLabel('Billing legal name').fill('Billing E2E Pvt Ltd')
    await page.getByLabel('Billing state').fill('Karnataka')
    await page.getByLabel('Billing address').fill('42 Tenant Road, Bengaluru')
    await page.getByRole('button', { name: 'Save billing profile' }).click()
    await expect(page.getByText('Billing profile saved.')).toBeVisible({ timeout: 15000 })

    // Quote and pay using the keyboard only.
    const monthly = page.getByRole('button', { name: 'Monthly' }).first()
    await monthly.focus()
    await page.keyboard.press('Enter')
    await expect(page.getByText(/Total: ₹/)).toBeVisible({ timeout: 15000 })
    const pay = page.getByRole('button', { name: 'Pay now' })
    await pay.focus()
    await page.keyboard.press('Enter')
    await expect(page.getByText(/Tax Invoice INV.* issued for/)).toBeVisible({ timeout: 20000 })
    await expect(page.getByRole('cell', { name: /^INV\d+$/ })).toBeVisible()
    await expect(page.getByText('ACTIVE', { exact: true })).toBeVisible()

    await expectNoOverflow(page, '/dashboard/settings/billing')
    const violations = await axeViolations(page)
    expect(violations, 'Serious/critical axe violations on tenant billing').toEqual([])
  })

  test('platform billing and legal sign-off screens have no axe violations and fit 360/768/1440 px', async ({
    page,
    request,
  }) => {
    test.setTimeout(240000)
    test.skip(
      !process.env.APP_PLATFORM_ADMIN_PASSWORD,
      'APP_PLATFORM_ADMIN_PASSWORD is required for the platform billing screen check',
    )
    await loginAsPlatformAdmin(page, request)
    for (const route of ['/dashboard/platform/billing', '/dashboard/platform/compliance']) {
      await page.setViewportSize({ width: 1440, height: 900 })
      await page.goto(route)
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible({ timeout: 20000 })
      await page.waitForLoadState('networkidle')
      await expectNoOverflow(page, route)
      const violations = await axeViolations(page)
      expect(violations, `Serious/critical axe violations on ${route}`).toEqual([])
    }

    // Keyboard reaches the billing write controls in the platform console.
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.goto('/dashboard/platform/billing')
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible({ timeout: 20000 })
    await expect(page.getByText('Billing console')).toBeVisible({ timeout: 20000 })
    await page.getByRole('button', { name: 'Export GST register' }).focus()
    await expect(page.getByRole('button', { name: 'Export GST register' })).toBeFocused()
    await page.keyboard.press('Tab')
    const focusedTag = await page.evaluate(() => document.activeElement?.tagName ?? '')
    expect(['BUTTON', 'A', 'INPUT', 'SELECT', 'TEXTAREA']).toContain(focusedTag)
  })
})
