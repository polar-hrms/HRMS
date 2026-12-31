import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { render, screen } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ProtectedRoute } from './ProtectedRoute'
import { useAuth } from './AuthContext'

vi.mock('./AuthContext', () => ({
  useAuth: vi.fn(),
}))

const mockedUseAuth = vi.mocked(useAuth)

function renderRoute() {
  return render(
    <MemoryRouter initialEntries={['/private']}>
      <Routes>
        <Route element={<ProtectedRoute />}>
          <Route path="/private" element={<div>Private content</div>} />
        </Route>
        <Route path="/login" element={<div>Login page</div>} />
        <Route path="/mfa-setup" element={<div>MFA setup page</div>} />
        <Route path="/dashboard" element={<div>Platform dashboard</div>} />
      </Routes>
    </MemoryRouter>
  )
}

describe('ProtectedRoute', () => {
  const baseAuth = {
    user: null,
    login: vi.fn(),
    verifyMfaLogin: vi.fn(),
    completeMfaEnrollment: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }

  beforeEach(() => {
    mockedUseAuth.mockReset()
  })

  it('shows a restoring state while the session is loading', () => {
    mockedUseAuth.mockReturnValue({ ...baseAuth, status: 'loading' })
    renderRoute()

    expect(screen.getByText('Restoring session...')).toBeInTheDocument()
  })

  it('redirects anonymous visitors to login', () => {
    mockedUseAuth.mockReturnValue({ ...baseAuth, status: 'anonymous' })
    renderRoute()

    expect(screen.getByText('Login page')).toBeInTheDocument()
  })

  it('renders the protected content for authenticated users', () => {
    mockedUseAuth.mockReturnValue({ ...baseAuth, status: 'authenticated' })
    renderRoute()

    expect(screen.getByText('Private content')).toBeInTheDocument()
  })

  it('sends a pending platform operator to MFA setup, not access denied', () => {
    mockedUseAuth.mockReturnValue({
      ...baseAuth,
      status: 'authenticated',
      user: {
        userId: 'u1',
        tenantId: null,
        tenantSlug: null,
        email: 'ops@example.com',
        fullName: 'Ops',
        roles: ['PLATFORM_MFA_PENDING'],
        permissions: [],
        emailVerified: true,
      },
    })
    renderRoute()

    expect(screen.getByText('MFA setup page')).toBeInTheDocument()
    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()
  })

  it('redirects a platform operator from tenant routes to the platform dashboard', () => {
    mockedUseAuth.mockReturnValue({
      ...baseAuth,
      status: 'authenticated',
      user: {
        userId: 'u1',
        tenantId: null,
        tenantSlug: null,
        email: 'ops@example.com',
        fullName: 'Ops',
        roles: ['PLATFORM_ADMIN', 'PLATFORM_OWNER'],
        permissions: [],
        emailVerified: true,
      },
    })
    renderRoute()

    expect(screen.getByText('Platform dashboard')).toBeInTheDocument()
    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()
  })
})
