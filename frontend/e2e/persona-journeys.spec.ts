import { test, expect, type Page } from '@playwright/test'
import { navigateSidebar } from './support/sidebar'

const demoPassword = () => process.env.DEMO_ADMIN_PASSWORD ?? ''

async function loginAsDemoPersona(page: Page, email: string) {
  await page.goto('/login')
  await page.getByLabel('Email').fill(email)
  await page.locator('#password').fill(demoPassword())
  await page.getByRole('button', { name: 'Sign In' }).click()
  await page.waitForURL(/\/dashboard(\/|$)/, { timeout: 20_000 })
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible({ timeout: 15_000 })
}

test.describe('Demo tenant persona journeys', () => {
  test('Manager sees team and approval surfaces without tenant admin navigation', async ({
    page,
  }) => {
    test.setTimeout(90_000)
    await loginAsDemoPersona(page, 'rohan.desai@polar.org')

    const sidebar = page.locator('aside[aria-label="Primary sidebar"]')
    await navigateSidebar(page, 'My Team')
    await expect(page.getByRole('heading', { name: 'My Team' })).toBeVisible({
      timeout: 15_000,
    })
    await expect(page.getByText('Arjun Mehta').first()).toBeVisible({ timeout: 15_000 })

    await navigateSidebar(page, 'Leave Approvals')
    await expect(page.getByRole('heading', { name: 'Leave Approvals' })).toBeVisible({
      timeout: 15_000,
    })

    await navigateSidebar(page, 'Regularization Review')
    await expect(page.getByRole('heading', { name: 'Regularization Requests' })).toBeVisible({
      timeout: 15_000,
    })

    await expect(sidebar.getByRole('link', { name: 'Employees', exact: true })).toHaveCount(0)
  })

  test('HR Admin manages employees, holidays and leave approvals', async ({ page }) => {
    test.setTimeout(90_000)
    await loginAsDemoPersona(page, 'priya.sharma@polar.org')

    await navigateSidebar(page, 'Employees')
    await expect(page.getByRole('heading', { name: 'Employees' })).toBeVisible({
      timeout: 15_000,
    })
    await expect(page.getByText('Asha Rao').first()).toBeVisible({ timeout: 15_000 })

    await navigateSidebar(page, 'Holidays')
    await expect(page.getByRole('heading', { name: 'Holidays' })).toBeVisible({
      timeout: 15_000,
    })

    await navigateSidebar(page, 'Attendance Policy')
    await expect(page.getByRole('heading', { name: 'Attendance Policy' })).toBeVisible({
      timeout: 15_000,
    })

    await navigateSidebar(page, 'Leave Approvals')
    await expect(page.getByRole('heading', { name: 'Leave Approvals' })).toBeVisible({
      timeout: 15_000,
    })
  })

  test('Employee sees only self-service navigation and own data', async ({ page }) => {
    test.setTimeout(90_000)
    await loginAsDemoPersona(page, 'arjun.mehta@polar.org')

    const sidebar = page.locator('aside[aria-label="Primary sidebar"]')
    await navigateSidebar(page, 'My Profile')
    await expect(page.getByRole('heading', { name: 'My Profile' })).toBeVisible({
      timeout: 15_000,
    })
    await expect(page.getByText('Arjun Mehta').first()).toBeVisible({ timeout: 15_000 })

    await navigateSidebar(page, 'My Attendance')
    await expect(page.getByRole('heading', { name: 'My Attendance' })).toBeVisible({
      timeout: 15_000,
    })

    await navigateSidebar(page, 'My Leave')
    await expect(page.getByRole('heading', { name: 'My Leave' })).toBeVisible({
      timeout: 15_000,
    })

    await expect(sidebar.getByRole('link', { name: 'Employees', exact: true })).toHaveCount(0)
    await expect(
      sidebar.getByRole('link', { name: 'Leave Approvals', exact: true })
    ).toHaveCount(0)
  })
})
