import { test, expect } from '@playwright/test'

import { API_BASE } from './support/env'
const PASSWORD = 'StrongPass#2026'

/**
 * Local-only login smoke test. Tagged @smoke and not CI-gated.
 *
 * The full flow requires the backend on :18080 with the dev profile, where
 * email capture is enabled. When the backend is unavailable the flow test is
 * skipped so UI-only checks still run.
 */
test.describe('@smoke Login', () => {
  test('renders the login form and validation errors', async ({ page }) => {
    await page.goto('/login')

    await expect(page.getByRole('heading', { name: 'Sign in to your workspace' })).toBeVisible()
    await expect(page.locator('label:has-text("Email")')).toBeVisible()
    await expect(page.locator('label:has-text("Password")')).toBeVisible()

    await page.click('button:has-text("Sign In")')
    await expect(page.locator('text=Email is required')).toBeVisible()
    await expect(page.locator('text=Password is required')).toBeVisible()
  })

  test('registers, verifies, signs in, and restores the session', async ({ page, request }) => {
    test.setTimeout(60_000)
    const health = await request.get(`${API_BASE}/health`).catch(() => null)
    test.skip(!health || !health.ok(), 'Backend is not running on :18080 with the dev profile')

    const suffix = Date.now().toString(36)
    const email = `smoke-${suffix}@example.com`
    const slug = `smoke-${suffix}`

    const registration = await request.post(`${API_BASE}/auth/register`, {
      data: {
        organizationName: `Smoke Org ${suffix}`,
        slug,
        businessEmail: `hello-${slug}@example.com`,
        contactPerson: 'Smoke Contact',
        contactNumber: '+91 90000 00000',
        adminFullName: 'Smoke Admin',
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

    await expect(page.locator('h1:has-text("Welcome, Smoke Admin")')).toBeVisible({
      timeout: 10000,
    })
    await expect(page.locator(`text=Smoke Org ${suffix}`).first()).toBeVisible()

    // A reload has no in-memory access token; the httpOnly refresh cookie must
    // restore the session through the axios refresh interceptor.
    await page.reload()
    await expect(page.locator('h1:has-text("Welcome, Smoke Admin")')).toBeVisible({
      timeout: 10000,
    })
  })
})
