import { test, expect } from '@playwright/test'

/**
 * Smoke test for the registration page.
 * Tagged with @smoke - not CI-gated, run manually for verification.
 */
test.describe('@smoke Registration Page', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('/register')
  })

  test('loads registration page with all form fields', async ({ page }) => {
    await expect(
      page.getByRole('heading', { name: 'Create your organization' })
    ).toBeVisible()
    await expect(page.getByRole('img', { name: 'POLAR HRMS' })).toBeVisible()
    await expect(page.locator('label:has-text("Organization Name")')).toBeVisible()
    await expect(page.locator('label:has-text("Slug")')).toBeVisible()
    await expect(page.locator('label:has-text("Business Email")')).toBeVisible()
    await expect(page.locator('label:has-text("Contact Person")')).toBeVisible()
    await expect(page.locator('label:has-text("Contact Number")')).toBeVisible()
    await expect(page.locator('label[for="adminFullName"]')).toBeVisible()
    await expect(page.locator('label[for="adminEmail"]')).toBeVisible()
    await expect(page.locator('label[for="adminPassword"]')).toBeVisible()
    await expect(page.locator('button:has-text("Create Tenant")')).toBeVisible()
  })

  test('shows validation errors on empty submit', async ({ page }) => {
    await page.click('button:has-text("Create Tenant")')

    await expect(page.locator('text=Organization name is required')).toBeVisible()
    await expect(page.locator('text=Slug must be at least 3 characters')).toBeVisible()
    await expect(page.locator('text=Business email is required')).toBeVisible()
    await expect(page.locator('text=Contact person is required')).toBeVisible()
    await expect(page.locator('text=Contact number is required')).toBeVisible()
    await expect(page.locator('text=Administrator name is required')).toBeVisible()
    await expect(page.locator('text=Administrator email is required')).toBeVisible()
    await expect(page.locator('text=Password must be at least 12 characters')).toBeVisible()
  })

  test('shows slug format error for invalid slug', async ({ page }) => {
    await page.fill('#slug', 'invalid slug!')
    await page.locator('#organizationName').click()

    await expect(page.locator('text=Slug may contain letters, numbers, and hyphens')).toBeVisible()
  })

  test('shows email format error for invalid email', async ({ page }) => {
    await page.fill('#businessEmail', 'invalid-email')
    await page.locator('#organizationName').click()

    await expect(page.locator('text=Business email must be valid')).toBeVisible()
  })

  test('shows password complexity error for weak password', async ({ page }) => {
    await page.fill('#adminPassword', 'weakpassword')
    await page.locator('#organizationName').click()

    await expect(page.locator('text=Password must contain at least one letter, one number, and one symbol')).toBeVisible()
  })

  test('successful registration shows success state', async ({ page }) => {
    // Mock the API response
    await page.route('**/api/v1/auth/register', async (route) => {
      await route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          tenantId: 'test-tenant-id',
          slug: 'acme-tech',
          tenantAdminEmail: 'asha@acme.example',
        }),
      })
    })

    // Fill valid form data
    await page.fill('#organizationName', 'Acme Technologies')
    await page.fill('#slug', 'acme-tech')
    await page.fill('#businessEmail', 'hello@acme.example')
    await page.fill('#contactPerson', 'Asha Rao')
    await page.fill('#contactNumber', '+91 98765 43210')
    await page.fill('#adminFullName', 'Asha Rao')
    await page.fill('#adminEmail', 'asha@acme.example')
    await page.fill('#adminPassword', 'StrongPass#2026')

    await page.click('button:has-text("Create Tenant")')

    // Wait for success state
    await expect(page.locator('text=Registration Successful!')).toBeVisible({ timeout: 10000 })
    await expect(page.locator('text=test-tenant-id')).toBeVisible()
    await expect(page.locator('text=acme-tech')).toBeVisible()
    await expect(page.locator('text=asha@acme.example')).toBeVisible()
  })
})