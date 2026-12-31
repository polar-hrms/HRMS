import { chromium, request } from '@playwright/test'
import { API_BASE, APP_BASE, DEV_API_PORT, DEV_APP_PORT } from './env'

const LOOPBACK_HOSTS = new Set(['localhost', '127.0.0.1', '::1', '[::1]'])

function hostOf(url: string): string {
  return new URL(url).hostname.toLowerCase()
}

function portOf(url: string): number {
  const parsed = new URL(url)
  if (parsed.port) {
    return Number(parsed.port)
  }
  return parsed.protocol === 'https:' ? 443 : 80
}

/**
 * Refuses to start the Playwright suite unless it targets a verified disposable
 * stack. The persistent dev backend (18080), dev frontend (15173) and any
 * non-loopback host are always rejected.
 */
export default async function globalSetup(): Promise<void> {
  if (process.env.PLAYWRIGHT_DISPOSABLE_STACK !== 'true') {
    throw new Error(
      'Refusing to run Playwright tests: set PLAYWRIGHT_DISPOSABLE_STACK=true only for a disposable stack.'
    )
  }
  const apiHost = hostOf(API_BASE)
  const appHost = hostOf(APP_BASE)
  if (!LOOPBACK_HOSTS.has(apiHost) || !LOOPBACK_HOSTS.has(appHost)) {
    throw new Error(
      `Refusing to run Playwright tests: API (${API_BASE}) and app (${APP_BASE}) must use loopback hosts.`
    )
  }
  const apiPort = portOf(API_BASE)
  const appPort = portOf(APP_BASE)
  if (apiPort === DEV_API_PORT) {
    throw new Error(
      `Refusing to run Playwright tests: API port ${DEV_API_PORT} is the persistent dev backend. Use an alternate port.`
    )
  }
  if (appPort === DEV_APP_PORT) {
    throw new Error(
      `Refusing to run Playwright tests: app port ${DEV_APP_PORT} is the persistent dev frontend. Use an alternate port.`
    )
  }
  if (apiPort === appPort) {
    throw new Error('Refusing to run Playwright tests: API and app ports must differ.')
  }

  const client = await request.newContext()
  try {
    const healthResponse = await client.get(`${API_BASE}/health`, { timeout: 10_000 })
    if (!healthResponse.ok()) {
      throw new Error(
        `Refusing to run Playwright tests: disposable backend health check failed with HTTP ${healthResponse.status()} at ${API_BASE}/health.`
      )
    }
    const health = (await healthResponse.json()) as {
      status?: string
      disposable?: string | boolean
    }
    if (health.status !== 'UP') {
      throw new Error('Refusing to run Playwright tests: backend health status is not UP.')
    }
    if (health.disposable !== true && health.disposable !== 'true') {
      throw new Error(
        'Refusing to run Playwright tests: backend is not marked disposable. Start the backend with DISPOSABLE_STACK=true.'
      )
    }
    const appResponse = await client.get(APP_BASE, { timeout: 15_000 }).catch(() => null)
    if (!appResponse || !appResponse.ok()) {
      throw new Error(
        `Refusing to run Playwright tests: app is not reachable at ${APP_BASE}.`
      )
    }
    // When EMAIL_VERIFICATION_REQUIRED=true, the seeded demo administrator
    // starts unverified. Complete its dev verification link so demo logins work.
    const demoAdminEmail =
      process.env.PLAYWRIGHT_DEMO_ADMIN_EMAIL?.trim() ||
      'asha.rao@polar.org'
    const linksResponse = await client.get(
      `${API_BASE}/auth/dev/email-links?email=${encodeURIComponent(demoAdminEmail)}`,
      { timeout: 10_000 }
    )
    if (linksResponse.ok()) {
      const links = (await linksResponse.json()) as Array<{
        type?: string
        token?: string
      }>
      const verification = links.find(
        (link) => link.type === 'EMAIL_VERIFICATION' && link.token
      )
      if (verification?.token) {
        await client.post(`${API_BASE}/auth/verify-email`, {
          data: { token: verification.token },
        })
      }
    }
  } finally {
    await client.dispose()
  }

  // Prove the running frontend was built with the disposable API target and
  // actually calls only that target. The first check imports the app's own API
  // module from the served page and reads its exported API_BASE_URL. The login
  // probe then sends one failed login with a synthetic account; any request to
  // the dev backend (or another API origin) fails the guard before tests start.
  const browser = await chromium.launch()
  try {
    const context = await browser.newContext()
    const page = await context.newPage()
    const apiRequests: string[] = []
    const loginBase = `${API_BASE}/auth/login`
    page.on('request', (browserRequest) => {
      if (browserRequest.resourceType() === 'xhr' || browserRequest.resourceType() === 'fetch') {
        apiRequests.push(browserRequest.url())
      }
    })
    await page.goto(`${APP_BASE}/login`, { waitUntil: 'domcontentloaded', timeout: 30_000 })
    const runtimeApiBase = await page.evaluate(async () => {
      const modulePath = '/src/services/api.ts'
      const module = (await import(/* @vite-ignore */ modulePath)) as {
        API_BASE_URL?: string
      }
      return module.API_BASE_URL ?? null
    })
    if (runtimeApiBase !== API_BASE) {
      throw new Error(
        `Refusing to run Playwright tests: frontend API_BASE_URL is ${runtimeApiBase ?? 'missing'}, expected ${API_BASE}. Configure VITE_API_BASE_URL for the app server.`
      )
    }
    await page.getByLabel('Email Address').fill(`guard-${Date.now()}@example.invalid`)
    await page.locator('#password').fill('GuardCheck#2026')
    await page.getByRole('button', { name: 'Sign In' }).click()
    const loginResponse = await page.waitForResponse(
      (response) => response.url().includes('/auth/login'),
      { timeout: 15_000 }
    )
    if (new URL(loginResponse.url()).origin !== new URL(API_BASE).origin) {
      throw new Error(
        `Refusing to run Playwright tests: frontend login hit ${loginResponse.url()}, expected ${loginBase}.`
      )
    }
    await page.waitForTimeout(500)
    if (apiRequests.length === 0) {
      throw new Error(
        'Refusing to run Playwright tests: the frontend did not call any API during the login probe.'
      )
    }
    const unexpected = apiRequests.filter((url) => !url.startsWith(`${API_BASE}/`))
    if (unexpected.length > 0) {
      throw new Error(
        `Refusing to run Playwright tests: frontend called an unexpected API (${unexpected[0]}). Configure VITE_API_BASE_URL to ${API_BASE}.`
      )
    }
    if (!apiRequests.some((url) => url.startsWith(loginBase))) {
      throw new Error(
        `Refusing to run Playwright tests: frontend login did not call ${loginBase}.`
      )
    }
    await context.close()
  } finally {
    await browser.close()
  }
}
