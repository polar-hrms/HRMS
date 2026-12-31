/**
 * Playwright stack addresses. Never hardcode the developer defaults: the test
 * run must point at an isolated disposable stack on alternate ports.
 */
const trimTrailingSlash = (value: string) => value.replace(/\/+$/, '')

export const APP_BASE = trimTrailingSlash(
  process.env.PLAYWRIGHT_APP_BASE_URL ?? 'http://127.0.0.1:5174'
)

export const API_BASE = trimTrailingSlash(
  process.env.PLAYWRIGHT_API_BASE_URL ?? 'http://127.0.0.1:8081/api/v1'
)

export const DEV_APP_PORT = 5173
export const DEV_API_PORT = 8080
