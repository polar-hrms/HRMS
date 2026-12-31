import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { SecuritySettingsPage } from './SecuritySettingsPage'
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
      email: 'admin@example.com',
      fullName: 'Admin User',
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
          <SecuritySettingsPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('SecuritySettingsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['MFA_MANAGE']
    authState.roles = ['TENANT_ADMIN']
  })

  it('enrols MFA, shows the secret and recovery codes', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockResolvedValue({
      data: { enabled: false, pendingEnrollment: false },
    } as AxiosResponse)
    vi.mocked(api.post).mockImplementation((url) => {
      if (url === '/auth/mfa/enroll') {
        return Promise.resolve({
          data: {
            secret: 'JBSWY3DPEHPK3PXP',
            otpauthUri:
              'otpauth://totp/Polar%20HRMS:admin%40example.com?secret=JBSWY3DPEHPK3PXP',
            issuer: 'Polar HRMS',
            account: 'admin@example.com',
          },
        } as AxiosResponse)
      }
      if (url === '/auth/mfa/verify') {
        return Promise.resolve({
          data: { enabled: true, recoveryCodes: ['ABCDE-FGHIJ', 'KLMNO-PQRST'] },
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })

    renderPage()
    await user.click(
      await screen.findByRole('button', { name: 'Set up two-factor authentication' }),
    )

    expect(await screen.findByText('JBSWY3DPEHPK3PXP')).toBeInTheDocument()
    await user.type(screen.getByLabelText('Authenticator code'), '123456')
    await user.click(screen.getByRole('button', { name: 'Verify and enable' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/mfa/verify', { code: '123456' })
    })
    expect(await screen.findByText('ABCDE-FGHIJ')).toBeInTheDocument()
    expect(screen.getByText('KLMNO-PQRST')).toBeInTheDocument()
  })

  it('disables MFA with a valid code', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get)
      .mockResolvedValueOnce({
        data: { enabled: true, pendingEnrollment: false },
      } as AxiosResponse)
      .mockResolvedValue({
        data: { enabled: false, pendingEnrollment: false },
      } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({ data: null } as AxiosResponse)

    renderPage()
    expect(await screen.findByText('Enabled')).toBeInTheDocument()
    await user.type(
      screen.getByLabelText('Authenticator or recovery code'),
      '654321',
    )
    await user.click(
      screen.getByRole('button', { name: 'Disable two-factor authentication' }),
    )

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/mfa/disable', { code: '654321' })
    })
    expect(
      await screen.findByRole('button', { name: 'Set up two-factor authentication' }),
    ).toBeInTheDocument()
  })

  it('denies users without MFA_MANAGE', () => {
    authState.permissions = []
    authState.roles = ['EMPLOYEE']
    renderPage()

    expect(screen.getByText('Access denied')).toBeInTheDocument()
    expect(api.get).not.toHaveBeenCalled()
  })
})
