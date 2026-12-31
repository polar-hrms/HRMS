import { createHmac } from 'node:crypto'
import { readFileSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { expect, type APIRequestContext, type Page } from '@playwright/test'
import { API_BASE } from './env'

const PLATFORM_EMAIL =
  process.env.APP_PLATFORM_ADMIN_EMAIL?.trim() || 'platform.admin@polar.local'
const PLATFORM_PASSWORD = process.env.APP_PLATFORM_ADMIN_PASSWORD ?? ''
let cachedSecret = ''
let lastTotpStep = -1
const TOTP_CACHE_FILE = join(
  tmpdir(),
  `polar-platform-mfa-${new URL(API_BASE).port || '80'}.secret`,
)

function loadSecret(): string {
  const fromEnv = process.env.APP_PLATFORM_ADMIN_MFA_SECRET ?? ''
  if (fromEnv) return fromEnv
  if (cachedSecret) return cachedSecret
  try {
    const stored = readFileSync(TOTP_CACHE_FILE, 'utf8').trim()
    if (stored) cachedSecret = stored
  } catch {
    // No cached enrolment secret yet; the first helper call enrols the admin.
  }
  return cachedSecret
}

function storeSecret(secret: string): void {
  cachedSecret = secret
  try {
    writeFileSync(TOTP_CACHE_FILE, secret, { encoding: 'utf8', mode: 0o600 })
  } catch {
    // The in-memory secret still covers the current worker.
  }
}

function base32Decode(secret: string): Buffer {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'
  const normalized = secret.toUpperCase().replace(/=+$/, '').replace(/\s+/g, '')
  let bits = 0
  let value = 0
  const bytes: number[] = []
  for (const char of normalized) {
    const index = alphabet.indexOf(char)
    if (index < 0) continue
    value = (value << 5) | index
    bits += 5
    if (bits >= 8) {
      bytes.push((value >>> (bits - 8)) & 0xff)
      bits -= 8
    }
  }
  return Buffer.from(bytes)
}

function totpCodeAt(secret: string, counter: number): string {
  const key = base32Decode(secret)
  const buffer = Buffer.alloc(8)
  buffer.writeUInt32BE(Math.floor(counter / 0x100000000), 0)
  buffer.writeUInt32BE(counter >>> 0, 4)
  const hmac = createHmac('sha1', key).update(buffer).digest()
  const offset = hmac[hmac.length - 1] & 0x0f
  const code =
    (((hmac[offset] & 0x7f) << 24) |
      ((hmac[offset + 1] & 0xff) << 16) |
      ((hmac[offset + 2] & 0xff) << 8) |
      (hmac[offset + 3] & 0xff)) %
    1000000
  return code.toString().padStart(6, '0')
}

/**
 * RFC 6238 TOTP (SHA-1, 30 s, 6 digits). The server rejects a replayed TOTP
 * step, so each call waits for the next 30-second window when needed.
 */
/** Generates a code for the current TOTP window for a fresh secret. */
export function totpCodeNow(secret: string): string {
  return totpCodeAt(secret, Math.floor(Date.now() / 30000))
}

async function freshTotpCode(secret: string): Promise<string> {
  let step = Math.floor(Date.now() / 30000)
  if (step <= lastTotpStep) {
    const waitMs = (step + 1) * 30000 - Date.now() + 350
    if (waitMs > 0) {
      await new Promise((resolve) => setTimeout(resolve, waitMs))
    }
    step = Math.floor(Date.now() / 30000)
  }
  lastTotpStep = step
  return totpCodeAt(secret, step)
}

/**
 * Ensures the disposable platform administrator has MFA enrolled (the first
 * login is a pending token that may only enroll/verify), then signs the browser
 * in through the normal login + MFA challenge UI. The secret stays in memory
 * and is never logged.
 */
export async function loginAsPlatformAdmin(
  page: Page,
  request: APIRequestContext,
  expectedHeading = 'Platform dashboard',
): Promise<string> {
  expect(PLATFORM_PASSWORD, 'APP_PLATFORM_ADMIN_PASSWORD is required').not.toBe('')
  let secret = loadSecret()
  const probe = await request.post(`${API_BASE}/auth/login`, {
    data: { email: PLATFORM_EMAIL, password: PLATFORM_PASSWORD },
  })
  expect(probe.status(), await probe.text()).toBe(200)
  const probeBody = (await probe.json()) as {
    accessToken?: string | null
    mfaRequired?: boolean
    mfaEnrollmentRequired?: boolean
  }

  if (probeBody.mfaEnrollmentRequired && probeBody.accessToken) {
    const enroll = await request.post(`${API_BASE}/auth/mfa/enroll`, {
      headers: { Authorization: `Bearer ${probeBody.accessToken}` },
    })
    expect(enroll.status(), await enroll.text()).toBe(200)
    const enrolled = (await enroll.json()) as { secret: string }
    secret = enrolled.secret
    storeSecret(secret)
    const verify = await request.post(`${API_BASE}/auth/mfa/verify`, {
      headers: { Authorization: `Bearer ${probeBody.accessToken}` },
      data: { code: await freshTotpCode(secret) },
    })
    expect(verify.status(), await verify.text()).toBe(200)
  } else if (probeBody.mfaRequired && !secret) {
    throw new Error(
      'Platform admin MFA is already enrolled; set APP_PLATFORM_ADMIN_MFA_SECRET for this disposable stack.',
    )
  }

  await page.goto('/login')
  await page.getByLabel('Email Address').fill(PLATFORM_EMAIL)
  await page.locator('#password').fill(PLATFORM_PASSWORD)
  await page.getByRole('button', { name: 'Sign In' }).click()

  const mfaField = page.locator('#mfaCode')
  const heading = page.locator(`h1:has-text("${expectedHeading}")`)
  await Promise.race([
    mfaField.waitFor({ state: 'visible', timeout: 15000 }),
    heading.waitFor({ state: 'visible', timeout: 15000 }),
  ]).catch(() => undefined)
  if (await mfaField.isVisible().catch(() => false)) {
    expect(secret, 'MFA secret is required for the platform challenge').not.toBe('')
    await mfaField.fill(await freshTotpCode(secret))
    await page.getByRole('button', { name: 'Verify' }).click()
  }
  await expect(page).toHaveURL(/\/dashboard(\/|$)/, { timeout: 30000 })
  await expect(heading).toBeVisible({ timeout: 20000 })
  return secret
}

/** Returns a platform access token for API setup calls in the disposable stack. */
/** Requests a step-up token for the bootstrap Owner (MFA code or password). */
export async function platformStepUpToken(
  request: APIRequestContext,
  accessToken: string,
): Promise<string> {
  const me = await request.get(`${API_BASE}/auth/me`, {
    headers: { Authorization: `Bearer ${accessToken}` },
  })
  expect(me.status(), await me.text()).toBe(200)
  const body = (await me.json()) as { mfaEnabled?: boolean }
  const secret = loadSecret()
  const data = body.mfaEnabled
    ? { code: await freshTotpCode(secret) }
    : { password: PLATFORM_PASSWORD }
  const step = await request.post(`${API_BASE}/auth/step-up`, {
    headers: { Authorization: `Bearer ${accessToken}` },
    data,
  })
  expect(step.status(), await step.text()).toBe(200)
  return ((await step.json()) as { stepUpToken: string }).stepUpToken
}

export async function getPlatformAccessToken(request: APIRequestContext): Promise<string> {
  expect(PLATFORM_PASSWORD, 'APP_PLATFORM_ADMIN_PASSWORD is required').not.toBe('')
  let secret = loadSecret()
  let login = await request.post(`${API_BASE}/auth/login`, {
    data: { email: PLATFORM_EMAIL, password: PLATFORM_PASSWORD },
  })
  expect(login.status(), await login.text()).toBe(200)
  let body = (await login.json()) as {
    accessToken?: string | null
    mfaRequired?: boolean
    mfaChallengeToken?: string | null
    mfaEnrollmentRequired?: boolean
  }
  if (body.mfaEnrollmentRequired && body.accessToken) {
    const enroll = await request.post(`${API_BASE}/auth/mfa/enroll`, {
      headers: { Authorization: `Bearer ${body.accessToken}` },
    })
    expect(enroll.status(), await enroll.text()).toBe(200)
    secret = ((await enroll.json()) as { secret: string }).secret
    storeSecret(secret)
    const verify = await request.post(`${API_BASE}/auth/mfa/verify`, {
      headers: { Authorization: `Bearer ${body.accessToken}` },
      data: { code: await freshTotpCode(secret) },
    })
    expect(verify.status(), await verify.text()).toBe(200)
    login = await request.post(`${API_BASE}/auth/login`, {
      data: { email: PLATFORM_EMAIL, password: PLATFORM_PASSWORD },
    })
    body = (await login.json()) as typeof body
  }
  if (body.mfaRequired && body.mfaChallengeToken) {
    expect(secret, 'MFA secret is required for the platform challenge').not.toBe('')
    const challenge = await request.post(`${API_BASE}/auth/mfa/challenge`, {
      data: { challengeToken: body.mfaChallengeToken, code: await freshTotpCode(secret) },
    })
    expect(challenge.status(), await challenge.text()).toBe(200)
    return ((await challenge.json()) as { accessToken: string }).accessToken
  }
  expect(body.accessToken).toBeTruthy()
  return body.accessToken ?? ''
}
