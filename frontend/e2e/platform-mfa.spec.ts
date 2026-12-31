import { test, expect } from '@playwright/test'
import { API_BASE } from './support/env'
import {
  getPlatformAccessToken,
  platformStepUpToken,
  totpCodeNow,
} from './support/platform-auth'

/**
 * Task 1: a real first-time platform operator signs in through the UI. With
 * APP_PLATFORM_MFA_REQUIRED=true the operator is taken to MFA setup (QR code,
 * manual key, code confirmation, recovery codes) and then reaches the
 * platform dashboard. With the flag off the password login gives the full
 * platform role directly. Run this spec once per backend flag setting with
 * PLAYWRIGHT_PLATFORM_MFA_REQUIRED matching the backend.
 */
test.describe('@platform Platform first-time operator MFA', () => {
  test('first-time operator signs in through the UI', async ({ page, request }) => {
    test.setTimeout(120_000)
    test.skip(
      !process.env.APP_PLATFORM_ADMIN_PASSWORD,
      'APP_PLATFORM_ADMIN_PASSWORD is required for the platform MFA check',
    )
    const mfaRequired = process.env.PLAYWRIGHT_PLATFORM_MFA_REQUIRED !== 'false'
    const ownerToken = await getPlatformAccessToken(request)
    const stepUp = await platformStepUpToken(request, ownerToken)

    const suffix = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`
    const email = `first-operator-${suffix}@example.com`
    const password = 'StrongPass#2026'
    const created = await request.post(`${API_BASE}/platform/operator-users`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'X-Step-Up-Token': stepUp,
      },
      data: {
        email,
        displayName: `First Operator ${suffix}`,
        role: 'BILLING',
        initialPassword: password,
      },
    })
    expect(created.status(), await created.text()).toBe(201)

    await page.goto('/login')
    await page.getByLabel('Email Address').fill(email)
    await page.locator('#password').fill(password)
    await page.getByRole('button', { name: 'Sign In' }).click()

    if (mfaRequired) {
      await expect(page).toHaveURL(/\/mfa-setup$/, { timeout: 30000 })
      await expect(
        page.getByRole('heading', { name: 'Set up two-factor authentication' }),
      ).toBeVisible({ timeout: 20000 })
      await expect(page.getByAltText('QR code for your authenticator app')).toBeVisible({
        timeout: 20000,
      })
      const manualKey = await page.getByLabel('Manual setup key').textContent()
      const secret = (manualKey ?? '').trim()
      expect(secret).toMatch(/^[A-Z2-7]+=*$/)
      await expect(page.getByText('Access denied')).toHaveCount(0)

      await page.getByLabel('Authenticator code').fill(totpCodeNow(secret))
      await page.getByRole('button', { name: 'Verify and enable' }).click()

      await expect(
        page.getByRole('heading', { name: 'Save your recovery codes' }),
      ).toBeVisible({ timeout: 30000 })
      await expect(
        page.getByRole('list', { name: 'Recovery codes' }).getByRole('listitem'),
      ).toHaveCount(8)
      await page.getByRole('button', { name: 'Continue to platform dashboard' }).click()

      await expect(page).toHaveURL(/\/dashboard(\/|$)/, { timeout: 30000 })
      await expect(page.getByRole('heading', { name: 'Platform dashboard' })).toBeVisible({
        timeout: 20000,
      })
      await expect(page.getByText('Access denied')).toHaveCount(0)

      await page.goto('/dashboard/my-profile')
      await expect(page.getByRole('heading', { name: 'My account' })).toBeVisible({
        timeout: 20000,
      })
      await expect(page.getByText(email)).toBeVisible()
      await expect(page.getByText('Access denied')).toHaveCount(0)
    } else {
      await expect(page).toHaveURL(/\/dashboard(\/|$)/, { timeout: 30000 })
      await expect(page.getByRole('heading', { name: 'Platform dashboard' })).toBeVisible({
        timeout: 20000,
      })
      await expect(page.getByText('Access denied')).toHaveCount(0)

      await page.goto('/dashboard/my-profile')
      await expect(page.getByRole('heading', { name: 'My account' })).toBeVisible({
        timeout: 20000,
      })
      await expect(page.getByText(email)).toBeVisible()
    }
  })
})
