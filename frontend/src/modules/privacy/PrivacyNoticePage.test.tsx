import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../../components/ui/Toast'
import { PrivacyNoticePage } from './PrivacyNoticePage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const authState = vi.hoisted(() => ({
  permissions: [] as string[],
  roles: [] as string[],
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'employee@example.com',
      fullName: 'Employee User',
      roles: authState.roles,
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    verifyMfaLogin: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

const baseNotice = {
  noticeId: 'notice-1',
  version: '2026-01',
  title: 'Polar HRMS Privacy Notice',
  content: 'We process employee data for HR administration.',
  purposeSummary: 'Core HR and optional bank data.',
  effectiveFrom: '2026-01-01T00:00:00Z',
  publishedAt: '2026-01-01T00:00:00Z',
  tenantSpecific: false,
  current: true,
  accepted: false,
  optionalSensitiveWithdrawn: false,
}

const acceptedHistory = [
  {
    consentId: 'consent-1',
    noticeId: 'notice-1',
    noticeVersion: '2026-01',
    purpose: 'CORE_HR',
    action: 'ACCEPTED',
    recordedAt: '2026-01-02T10:00:00Z',
    ipAddress: '127.0.0.1',
    userAgent: 'Vitest',
  },
]

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={queryClient}>
        <MemoryRouter>
          <PrivacyNoticePage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('PrivacyNoticePage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['EMPLOYEE_READ_SELF']
    authState.roles = ['EMPLOYEE']
  })

  it('shows the current notice and records acceptance', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/privacy/notice') {
        return Promise.resolve({ data: baseNotice } as AxiosResponse)
      }
      if (url === '/privacy/consent/history') {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url === '/privacy/notice/accept') {
        return Promise.resolve({
          data: { ...baseNotice, accepted: true },
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected POST ${url}`))
    })

    renderPage()

    expect(await screen.findByText('Polar HRMS Privacy Notice')).toBeInTheDocument()
    expect(screen.getByText(/Version 2026-01/)).toBeInTheDocument()
    expect(screen.getByText('Acceptance needed')).toBeInTheDocument()
    expect(screen.queryByText('Manage notice versions')).not.toBeInTheDocument()

    await user.click(screen.getByTestId('accept-privacy-notice'))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/privacy/notice/accept')
    })
  })

  it('shows consent history and allows optional consent withdrawal', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/privacy/notice') {
        return Promise.resolve({
          data: { ...baseNotice, accepted: true },
        } as AxiosResponse)
      }
      if (url === '/privacy/consent/history') {
        return Promise.resolve({ data: acceptedHistory } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    vi.mocked(api.post).mockResolvedValue({
      data: { ...acceptedHistory[0], consentId: 'consent-2', action: 'WITHDRAWN' },
    } as AxiosResponse)

    renderPage()

    expect(await screen.findByText('Core HR processing')).toBeInTheDocument()
    expect(screen.getByText('ACCEPTED')).toBeInTheDocument()

    await user.click(screen.getByTestId('withdraw-optional-consent'))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/privacy/consent/withdraw', {
        purpose: 'OPTIONAL_SENSITIVE_DATA',
      })
    })
  })

  it('lets a tenant admin publish a new notice version', async () => {
    const user = userEvent.setup()
    authState.permissions = ['TENANT_SETTINGS_MANAGE']
    authState.roles = ['TENANT_ADMIN']
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/privacy/notice') {
        return Promise.resolve({ data: baseNotice } as AxiosResponse)
      }
      if (url === '/privacy/consent/history') {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      if (url === '/privacy/notices') {
        return Promise.resolve({
          data: {
            platformDefaultVersion: '2026-01',
            effectiveVersion: '2026-01',
            tenantOverride: false,
            notices: [baseNotice],
          },
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    vi.mocked(api.post).mockResolvedValue({
      data: { ...baseNotice, noticeId: 'notice-2', version: '2026-02', tenantSpecific: true },
    } as AxiosResponse)

    renderPage()

    expect(await screen.findByText('Manage notice versions')).toBeInTheDocument()
    expect(await screen.findByText('Effective')).toBeInTheDocument()

    await user.type(screen.getByPlaceholderText('2026-02'), '2026-02')
    await user.type(screen.getByPlaceholderText('Tenant Privacy Notice'), 'Acme Notice')
    const textareas = screen.getAllByRole('textbox').filter((el) => el.tagName === 'TEXTAREA')
    expect(textareas.length).toBeGreaterThanOrEqual(2)
    await user.type(textareas[0]!, 'Acme privacy notice content')
    await user.type(textareas[1]!, 'Core HR processing')
    await user.click(screen.getByRole('button', { name: /Publish version/i }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/privacy/notices', {
        version: '2026-02',
        title: 'Acme Notice',
        content: 'Acme privacy notice content',
        purposeSummary: 'Core HR processing',
      })
    })
  })
})
