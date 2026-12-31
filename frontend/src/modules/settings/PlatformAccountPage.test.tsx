import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PlatformAccountPage } from './PlatformAccountPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    delete: vi.fn(),
  },
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'platform-1',
      tenantId: null,
      tenantSlug: null,
      email: 'owner@polar.local',
      fullName: 'Platform Owner',
      roles: ['PLATFORM_ADMIN', 'PLATFORM_OWNER'],
      permissions: [],
      emailVerified: true,
      mfaEnabled: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    verifyMfaLogin: vi.fn(),
    completeMfaEnrollment: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <PlatformAccountPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('PlatformAccountPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/auth/mfa/status') {
        return Promise.resolve({
          data: { enabled: true, pendingEnrollment: false },
        } as AxiosResponse)
      }
      if (url === '/auth/sessions') {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected GET ${url}`))
    })
  })

  it('shows name, email, password, MFA and sessions for a platform operator', async () => {
    renderPage()

    expect(screen.getByRole('heading', { name: 'My account' })).toBeInTheDocument()
    expect(screen.getByText('Platform Owner')).toBeInTheDocument()
    expect(screen.getByText('owner@polar.local')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Password' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Change password' })).toBeInTheDocument()
    expect(
      screen.getByRole('heading', { name: 'Multi-factor authentication' }),
    ).toBeInTheDocument()
    expect(await screen.findByText('Enabled')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Manage multi-factor authentication' })).toHaveAttribute(
      'href',
      '/dashboard/platform/security',
    )
    expect(await screen.findByRole('heading', { name: 'Active sessions' })).toBeInTheDocument()
    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()
  })
})
