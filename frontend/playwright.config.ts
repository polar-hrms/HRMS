import { defineConfig, devices } from '@playwright/test'
import { API_BASE, APP_BASE } from './e2e/support/env'

const appPort = new URL(APP_BASE).port || '15174'
const startWebServer = process.env.PLAYWRIGHT_START_WEB_SERVER !== 'false'
const webServerTarget = new URL(APP_BASE)

export default defineConfig({
  testDir: './e2e',
  globalSetup: './e2e/support/global-setup.ts',
  snapshotPathTemplate: '{testDir}/__screenshots__/{arg}{ext}',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  // The local smoke suite shares one disposable dev backend and creates
  // tenants. Running serially keeps the cold Vite transform from timing out UI
  // specs. The disposable stack starts with the auth limiter disabled because
  // the suite registers several tenants; the limiter itself is covered by
  // RateLimitFilterTest.
  workers: 1,
  reporter: 'html',
  use: {
    baseURL: APP_BASE,
    trace: 'on-first-retry',
  },
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
    },
  ],
  webServer: startWebServer
    ? {
        command: `npm run dev -- --host ${webServerTarget.hostname} --port ${appPort} --strictPort`,
        env: {
          ...process.env,
          VITE_API_BASE_URL: API_BASE,
        },
        url: APP_BASE,
        reuseExistingServer: false,
        timeout: 120000,
      }
    : undefined,
})

export { API_BASE }
