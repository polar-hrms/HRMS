import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PlatformBillingPage } from './PlatformBillingPage'
import { PlatformSettingsPage } from './PlatformSettingsPage'
import { PlatformTenantDetailPage } from './PlatformTenantDetailPage'
import { PlatformSupportPage } from './PlatformSupportPage'
import { PlatformFeaturesPage } from './PlatformFeaturesPage'
import { PlatformCompliancePage } from './PlatformCompliancePage'
import { GlobalMastersPage } from './GlobalMastersPage'
import { api } from '../../services/api'

const authState = vi.hoisted(() => ({
  roles: ['PLATFORM_ADMIN'] as string[],
  mfaEnabled: true as boolean | undefined,
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'platform-1',
      tenantId: null,
      tenantSlug: null,
      email: 'platform@example.com',
      fullName: 'Platform Admin',
      roles: authState.roles,
      permissions: [],
      emailVerified: true,
      mfaEnabled: authState.mfaEnabled,
    },
  }),
}))

vi.mock('../../components/ui/toastContext', () => ({
  useToast: () => ({ push: vi.fn() }),
}))

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    patch: vi.fn(),
    delete: vi.fn(),
  },
}))

function renderPage(ui: React.ReactElement, path = '/') {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter>
    </QueryClientProvider>,
  )
}

const tenantDetail = {
  tenant: {
    tenantId: 'tenant-1',
    slug: 'acme',
    displayName: 'Acme Pvt Ltd',
    businessEmail: 'hello@acme.example',
    status: 1,
    createdAt: '2026-11-01T00:00:00Z',
    planCode: 'FREE',
    planStatus: 'ACTIVE',
    trialEndsAt: null,
    trialDaysRemaining: 0,
    onboardingStatus: 'COMPLETE',
  },
  subscription: {
    subscriptionId: 'sub-1',
    planCode: 'FREE',
    planName: 'Free',
    status: 'ACTIVE',
    currentPeriodStart: '2026-12-01',
    currentPeriodEnd: '2026-12-31',
    trialEndsAt: null,
    trialDaysRemaining: 0,
    usage: [{ featureCode: 'MAX_EMPLOYEES', featureName: 'Employees', currentValue: 2, limitValue: 5 }],
  },
  usage: [{ featureCode: 'MAX_EMPLOYEES', featureName: 'Employees', currentValue: 2, limitValue: 5 }],
  offboarding: [],
}

describe('Platform console pages', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.roles = ['PLATFORM_ADMIN']
    authState.mfaEnabled = true
  })

  it('billing overview shows separated status and plan splits with a keyboard link', async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: {
        generatedAt: '2026-12-27T10:00:00Z',
        tenantCount: 4,
        trialCount: 1,
        activeCount: 3,
        pastDueCount: 1,
        mrr: 12000,
        currency: 'INR',
        byStatus: { ACTIVE: 3, PAST_DUE: 1 },
        byPlan: { FREE: 2, GROWTH: 2 },
      },
    } as AxiosResponse)
    renderPage(<PlatformBillingPage />)
    expect(await screen.findByRole('heading', { name: 'Billing overview' })).toBeInTheDocument()
    expect(await screen.findByText('By status')).toBeInTheDocument()
    expect(screen.getByText('By plan')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Manage subscription plans' })).toHaveAttribute(
      'href',
      '/dashboard/platform/plans',
    )
  })

  it('billing pending requests approve after step-up and show the outcome', async () => {
    authState.roles = ['PLATFORM_ADMIN', 'PLATFORM_OWNER']
    authState.mfaEnabled = true
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/platform/dashboard/billing') {
        return Promise.resolve({
          data: {
            generatedAt: '2026-12-27T10:00:00Z',
            tenantCount: 1,
            trialCount: 0,
            activeCount: 1,
            pastDueCount: 0,
            mrr: 1499,
            currency: 'INR',
            byStatus: { ACTIVE: 1 },
            byPlan: { STARTER: 1 },
          },
        } as AxiosResponse)
      }
      if (url === '/platform/subscription-requests') {
        return Promise.resolve({
          data: [
            {
              requestId: 'req-1',
              tenantId: 'tenant-1',
              tenantName: 'Acme Pvt Ltd',
              tenantSlug: 'acme',
              planCode: 'STARTER',
              planName: 'Starter',
              status: 'PENDING',
              note: 'Need more seats',
              decisionNote: null,
              decidedBy: null,
              decidedAt: null,
              subscriptionId: null,
              requestedBy: 'user-1',
              createdAt: '2026-12-27T10:00:00Z',
            },
          ],
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url === '/auth/step-up') {
        return Promise.resolve({ data: { stepUpToken: 'step-1' } } as AxiosResponse)
      }
      return Promise.resolve({ data: {} } as AxiosResponse)
    })
    const actor = userEvent.setup()
    renderPage(<PlatformBillingPage />)

    expect(await screen.findByText('Acme Pvt Ltd')).toBeInTheDocument()
    expect(screen.getByText(/Starter \(STARTER\)/)).toBeInTheDocument()
    await actor.click(screen.getByRole('button', { name: 'Approve' }))
    await actor.type(screen.getByLabelText('Decision note (optional)'), 'Payment received')
    await actor.type(
      screen.getByLabelText('Authenticator or recovery code (step-up)'),
      '123456',
    )
    await actor.click(screen.getByRole('button', { name: 'Confirm approve' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/step-up', { code: '123456' })
      expect(api.post).toHaveBeenCalledWith(
        '/platform/subscription-requests/req-1/approve',
        { note: 'Payment received' },
        { headers: { 'X-Step-Up-Token': 'step-1' } },
      )
    })
  })

  it('settings editor disables inputs for non-owners and saves with step-up for owners', async () => {
    authState.roles = ['PLATFORM_SUPPORT']
    vi.mocked(api.get).mockResolvedValue({
      data: {
        values: { 'registration.open': true, 'security.ip_allowlist_enabled': false },
        secretStatus: { smtp: 'CONFIGURED', jwt: 'CONFIGURED' },
        allowlistedKeys: ['registration.open', 'security.ip_allowlist_enabled'],
        legalNotice: 'Compliance clocks are configuration defaults and are pending legal review.',
      },
    } as AxiosResponse)
    const first = renderPage(<PlatformSettingsPage />)
    expect(await screen.findByLabelText('Registration open')).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Save settings' })).not.toBeInTheDocument()
    first.unmount()

    authState.roles = ['PLATFORM_ADMIN', 'PLATFORM_OWNER']
    vi.mocked(api.post).mockResolvedValue({ data: { stepUpToken: 'step-1' } } as AxiosResponse)
    vi.mocked(api.put).mockResolvedValue({
      data: {
        values: { 'registration.open': true, 'security.ip_allowlist_enabled': false },
        secretStatus: { smtp: 'CONFIGURED', jwt: 'CONFIGURED' },
        allowlistedKeys: ['registration.open', 'security.ip_allowlist_enabled'],
        legalNotice: 'pending legal review',
      },
    } as AxiosResponse)
    const actor = userEvent.setup()
    renderPage(<PlatformSettingsPage />)
    await actor.type(await screen.findByLabelText('Step-up code'), '123456')
    await actor.click(screen.getByRole('button', { name: 'Save settings' }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/step-up', { code: '123456' })
      expect(api.put).toHaveBeenCalledWith(
        '/platform/settings',
        expect.any(Object),
        { headers: { 'X-Step-Up-Token': 'step-1' } },
      )
    })
  })

  it('asks for the account password for step-up when an operator has no MFA', async () => {
    authState.roles = ['PLATFORM_ADMIN', 'PLATFORM_OWNER']
    authState.mfaEnabled = false
    vi.mocked(api.get).mockResolvedValue({
      data: {
        values: { 'registration.open': true },
        secretStatus: { smtp: 'CONFIGURED', jwt: 'CONFIGURED' },
        allowlistedKeys: ['registration.open'],
        legalNotice: 'pending legal review',
      },
    } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({ data: { stepUpToken: 'step-password' } } as AxiosResponse)
    vi.mocked(api.put).mockResolvedValue({ data: { values: {}, secretStatus: {}, allowlistedKeys: [], legalNotice: '' } } as AxiosResponse)
    const actor = userEvent.setup()
    renderPage(<PlatformSettingsPage />)

    expect(await screen.findByText('Password (step-up)')).toBeInTheDocument()
    const input = screen.getByLabelText('Step-up password')
    expect(input).toHaveAttribute('type', 'password')
    await actor.type(input, 'StrongPass#2026')
    await actor.click(screen.getByRole('button', { name: 'Save settings' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/step-up', { password: 'StrongPass#2026' })
      expect(api.put).toHaveBeenCalledWith(
        '/platform/settings',
        expect.any(Object),
        { headers: { 'X-Step-Up-Token': 'step-password' } },
      )
    })
  })

  it('tenant 360 requires reason and step-up for plan change and hides actions for auditors', async () => {
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/platform/tenants/tenant-1') return Promise.resolve({ data: tenantDetail } as AxiosResponse)
      if (url === '/platform/tenants/tenant-1/subscription/history') {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      if (url === '/platform/subscription-plans') {
        return Promise.resolve({
          data: [{ planId: 'p2', code: 'GROWTH', name: 'Growth', active: true }],
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url === '/auth/step-up') return Promise.resolve({ data: { stepUpToken: 'step-2' } } as AxiosResponse)
      return Promise.resolve({ data: {} } as AxiosResponse)
    })
    const actor = userEvent.setup()
    const first = renderPage(
      <Routes>
        <Route path="/dashboard/platform/tenants/:tenantId" element={<PlatformTenantDetailPage />} />
      </Routes>,
      '/dashboard/platform/tenants/tenant-1',
    )
    expect(await screen.findByText('Acme Pvt Ltd')).toBeInTheDocument()
    expect(screen.getByText('2 / 5')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Change plan' })).toBeDisabled()
    await actor.selectOptions(screen.getByLabelText('Target plan'), 'GROWTH')
    await actor.type(screen.getByLabelText('Plan change reason'), 'Upgrade request')
    await actor.type(screen.getByLabelText('Plan change step-up code'), '654321')
    await actor.click(screen.getByRole('button', { name: 'Change plan' }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/platform/tenants/tenant-1/subscription/change',
        { planCode: 'GROWTH', reason: 'Upgrade request' },
        { headers: { 'X-Step-Up-Token': 'step-2' } },
      )
    })
    first.unmount()

    authState.roles = ['PLATFORM_AUDITOR']
    renderPage(
      <Routes>
        <Route path="/dashboard/platform/tenants/:tenantId" element={<PlatformTenantDetailPage />} />
      </Routes>,
      '/dashboard/platform/tenants/tenant-1',
    )
    expect(await screen.findByText('Acme Pvt Ltd')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Change plan' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Confirm offboarding' })).not.toBeInTheDocument()
  })

  it('support page shows the personal-data warning and previews announcements', async () => {
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/platform/announcements') return Promise.resolve({ data: [] } as AxiosResponse)
      if (url === '/platform/contact-log') return Promise.resolve({ data: [] } as AxiosResponse)
      if (url === '/platform/support-requests') return Promise.resolve({ data: [] } as AxiosResponse)
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    const actor = userEvent.setup()
    renderPage(<PlatformSupportPage />)
    expect(await screen.findByRole('note')).toHaveTextContent(/personal-data warning/i)
    await actor.type(screen.getByLabelText('Announcement title'), 'Maintenance')
    await actor.type(screen.getByLabelText('Announcement message'), 'Planned window')
    await actor.click(screen.getByRole('button', { name: 'Preview announcement' }))
    expect(screen.getByText('Maintenance')).toBeInTheDocument()
    expect(screen.getByText(/send now/)).toBeInTheDocument()
  })

  it('feature catalog disables editing for non-owners and lets the owner create a feature', async () => {
    authState.roles = ['PLATFORM_BILLING']
    vi.mocked(api.get).mockResolvedValue({
      data: [{
        featureId: 'f1', featureCode: 'MAX_EMPLOYEES', name: 'Employees',
        description: null, defaultLimit: 5, metered: true, sortOrder: 1, active: true,
      }],
    } as AxiosResponse)
    const first = renderPage(<PlatformFeaturesPage />)
    expect(await screen.findByText('MAX_EMPLOYEES')).toBeInTheDocument()
    expect(screen.getByLabelText('Feature code')).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Create feature' })).not.toBeInTheDocument()
    first.unmount()

    authState.roles = ['PLATFORM_ADMIN', 'PLATFORM_OWNER']
    vi.mocked(api.post).mockResolvedValue({ data: {} } as AxiosResponse)
    const actor = userEvent.setup()
    renderPage(<PlatformFeaturesPage />)
    await actor.type(await screen.findByLabelText('Feature code'), 'new_feature')
    await actor.type(screen.getByLabelText('Feature name'), 'New Feature')
    await actor.click(screen.getByRole('button', { name: 'Create feature' }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/platform/features', expect.objectContaining({
        featureCode: 'NEW_FEATURE', name: 'New Feature',
      }))
    })
  })

  it('global masters lists broadcast coverage and states why unsupported kinds cannot be broadcast', async () => {
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/platform/masters/broadcast-capabilities') {
        return Promise.resolve({
          data: [
            { master: 'EMPLOYMENT_TYPES', label: 'Employment types', supported: true, reason: null },
            { master: 'COUNTRIES', label: 'Countries', supported: false,
              reason: 'Tenants reference the platform country list live; there is no per-tenant copy to seed.' },
          ],
        } as AxiosResponse)
      }
      if (url === '/platform/countries') {
        return Promise.resolve({
          data: { content: [], page: 0, size: 300, totalElements: 0, totalPages: 0 },
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    renderPage(<GlobalMastersPage />)

    expect(await screen.findByRole('heading', { name: 'Broadcast coverage' })).toBeInTheDocument()
    expect(await screen.findByText('Not supported')).toBeInTheDocument()
    expect(
      screen.getByText(/Tenants reference the platform country list live/),
    ).toBeInTheDocument()
    expect(screen.getByText('Employment types')).toBeInTheDocument()
  })

  it('compliance page labels legal review as pending and guards publish controls', async () => {
    authState.roles = ['PLATFORM_AUDITOR']
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/platform/privacy/notices') {
        return Promise.resolve({
          data: {
            platformDefaultVersion: 'v1', effectiveVersion: 'v1', tenantOverride: false,
            notices: [{
              noticeId: 'n1', version: 'v1', title: 'Privacy', content: 'Text',
              purposeSummary: 'HR', effectiveFrom: null, publishedAt: '2026-12-01T00:00:00Z',
              tenantSpecific: false, current: true,
            }],
          },
        } as AxiosResponse)
      }
      if (url === '/platform/privacy/retention') {
        return Promise.resolve({
          data: {
            dryRunDefault: true,
            categories: [{
              category: 'EMPLOYEES', platformMinimumDays: 365, tenantRetentionDays: null,
              effectiveDays: 365, action: 'ANONYMIZE', legalHold: false,
              updatedAt: '2026-12-01T00:00:00Z',
            }],
            lastRun: null,
          },
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    renderPage(<PlatformCompliancePage />)
    expect(await screen.findByText(/Legal review pending/)).toBeInTheDocument()
    expect(await screen.findByText('EMPLOYEES')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Publish notice version' })).not.toBeInTheDocument()
    expect(screen.getByLabelText('Retention days for EMPLOYEES')).toBeDisabled()
  })
})
