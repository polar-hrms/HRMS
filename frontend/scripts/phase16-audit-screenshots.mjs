import { chromium } from '@playwright/test'
import { mkdirSync } from 'node:fs'

/**
 * Phase 16 audit screenshots. Requires the local stack and the tenant
 * registered by the audit run (testadmin@example.com / StrongPass#2026).
 */
const EMAIL = process.env.AUDIT_EMAIL ?? 'testadmin@example.com'
const PASSWORD = process.env.AUDIT_PASSWORD ?? 'StrongPass#2026'
const OUT = '../docs/assets/phase-16'

async function main() {
  mkdirSync(OUT, { recursive: true })
  const browser = await chromium.launch()
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })

  await page.goto('http://localhost:15173/login')
  await page.getByLabel('Email').fill(EMAIL)
  await page.locator('#password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await page.waitForURL('**/dashboard', { timeout: 30_000 })
  await page.locator('h1').first().waitFor({ timeout: 30_000 })
  await page.waitForTimeout(1500)
  await page.screenshot({ path: `${OUT}/admin-dashboard.png`, fullPage: true })

  await page.goto('http://localhost:15173/dashboard/settings/roles')
  await page.getByRole('heading', { name: 'Roles & Permissions' }).waitFor({ timeout: 30_000 })
  await page.locator('table tbody tr').first().waitFor({ timeout: 30_000 })
  await page.waitForTimeout(800)
  await page.screenshot({ path: `${OUT}/rbac-table.png`, fullPage: true })

  await page.getByRole('button', { name: 'View permissions' }).first().click()
  await page.getByRole('dialog').waitFor({ timeout: 30_000 })
  await page.getByText('TENANT_ADMIN').first().waitFor({ timeout: 30_000 })
  await page.waitForTimeout(800)
  await page.screenshot({ path: `${OUT}/permissions-drawer.png`, fullPage: false })
  await page.getByRole('button', { name: 'Close permissions' }).click()

  await page.goto('http://localhost:15173/dashboard/my-profile')
  await page.locator('h1').first().waitFor({ timeout: 30_000 })
  await page.waitForTimeout(1200)
  await page.screenshot({ path: `${OUT}/my-profile.png`, fullPage: true })

  await browser.close()
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})
