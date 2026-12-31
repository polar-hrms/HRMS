import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PlatformMfaSetupPage } from './PlatformMfaSetupPage'
import { api } from '../../services/api'
import { useAuth } from '../../auth/AuthContext'

vi.mock('qrcode', () => ({
  default: {
    toDataURL: vi.fn().mockResolvedValue('data:image/png;base64,qr-code'),
  },
}))

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
  },
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: vi.fn(),
}))

const mockedUseAuth = vi.mocked(useAuth)
const completeMfaEnrollment = vi.fn()

const pendingUser = {
  userId: 'platform-1',
  tenantId: null,
  tenantSlug: null,
  email: 'ops@example.com',
  fullName: 'Ops User',
  roles: ['PLATFORM_MFA_PENDING'],
  permissions: [],
  emailVerified: true,
  mfaEnabled: false,
}

const fullUser = {
  ...pendingUser,
  roles: ['PLATFORM_BILLING'],
  mfaEnabled: true,
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/mfa-setup']}>
        <Routes>
          <Route path="/mfa-setup" element={<PlatformMfaSetupPage />} />
          <Route path="/dashboard" element={<div>Platform dashboard page</div>} />
          <Route path="/login" element={<div>Login page</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('PlatformMfaSetupPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    completeMfaEnrollment.mockReset()
    mockedUseAuth.mockReturnValue({
      user: pendingUser as never,
      status: 'authenticated',
      login: vi.fn(),
      verifyMfaLogin: vi.fn(),
      completeMfaEnrollment,
      logout: vi.fn(),
      refreshUser: vi.fn(),
    })
  })

  it('shows QR code, manual key, verifies the code and reveals recovery codes', async () => {
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url === '/auth/mfa/enroll') {
        return Promise.resolve({
          data: {
            secret: 'JBSWY3DPEHPK3PXP',
            otpauthUri:
              'otpauth://totp/Polar%20HRMS:ops%40example.com?secret=JBSWY3DPEHPK3PXP',
            issuer: 'Polar HRMS',
            account: 'ops@example.com',
          },
        } as AxiosResponse)
      }
      if (url === '/auth/mfa/verify') {
        return Promise.resolve({
          data: {
            enabled: true,
            recoveryCodes: ['ABCDE-FGHIJ', 'KLMNO-PQRST'],
            accessToken: 'full-platform-token',
            roles: ['PLATFORM_BILLING'],
          },
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })
    completeMfaEnrollment.mockResolvedValue(fullUser)

    const actor = userEvent.setup()
    renderPage()

    expect(
      await screen.findByRole('heading', { name: 'Set up two-factor authentication' }),
    ).toBeInTheDocument()
    expect(await screen.findByAltText('QR code for your authenticator app')).toHaveAttribute(
      'src',
      'data:image/png;base64,qr-code',
    )
    expect(screen.getByLabelText('Manual setup key')).toHaveTextContent('JBSWY3DPEHPK3PXP')

    await actor.type(screen.getByLabelText('Authenticator code'), '123456')
    await actor.click(screen.getByRole('button', { name: 'Verify and enable' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/mfa/verify', { code: '123456' })
      expect(completeMfaEnrollment).toHaveBeenCalledWith('full-platform-token')
    })
    expect(await screen.findByText('ABCDE-FGHIJ')).toBeInTheDocument()
    expect(screen.getByText('KLMNO-PQRST')).toBeInTheDocument()
    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()

    await actor.click(screen.getByRole('button', { name: 'Continue to platform dashboard' }))
    expect(await screen.findByText('Platform dashboard page')).toBeInTheDocument()
  })

  it('shows an error when the authenticator code is rejected', async () => {
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url === '/auth/mfa/enroll') {
        return Promise.resolve({
          data: {
            secret: 'JBSWY3DPEHPK3PXP',
            otpauthUri:
              'otpauth://totp/Polar%20HRMS:ops%40example.com?secret=JBSWY3DPEHPK3PXP',
            issuer: 'Polar HRMS',
            account: 'ops@example.com',
          },
        } as AxiosResponse)
      }
      return Promise.reject(new Error('Authenticator code is invalid'))
    })

    const actor = userEvent.setup()
    renderPage()
    await screen.findByLabelText('Authenticator code')
    await actor.type(screen.getByLabelText('Authenticator code'), '000000')
    await actor.click(screen.getByRole('button', { name: 'Verify and enable' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Authenticator code is invalid')
  })

  it('redirects an unauthenticated visitor to login', () => {
    mockedUseAuth.mockReturnValue({
      user: null,
      status: 'anonymous',
      login: vi.fn(),
      verifyMfaLogin: vi.fn(),
      completeMfaEnrollment,
      logout: vi.fn(),
      refreshUser: vi.fn(),
    })
    renderPage()
    expect(screen.getByText('Login page')).toBeInTheDocument()
  })

  it('redirects an already enrolled platform operator to the platform dashboard', () => {
    mockedUseAuth.mockReturnValue({
      user: fullUser as never,
      status: 'authenticated',
      login: vi.fn(),
      verifyMfaLogin: vi.fn(),
      completeMfaEnrollment,
      logout: vi.fn(),
      refreshUser: vi.fn(),
    })
    renderPage()
    expect(screen.getByText('Platform dashboard page')).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()
  })
})
