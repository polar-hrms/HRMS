import { AxiosError, AxiosHeaders } from 'axios'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LoginPage } from './LoginPage'
import { useAuth } from '../../auth/AuthContext'

vi.mock('../../auth/AuthContext', () => ({
  useAuth: vi.fn(),
}))

const mockedUseAuth = vi.mocked(useAuth)

function renderLogin() {
  return render(
    <MemoryRouter initialEntries={['/login']}>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/dashboard" element={<div>Dashboard page</div>} />
        <Route path="/mfa-setup" element={<div>MFA setup page</div>} />
      </Routes>
    </MemoryRouter>
  )
}

describe('LoginPage', () => {
  const login = vi.fn()
  const verifyMfaLogin = vi.fn()

  beforeEach(() => {
    login.mockReset()
    verifyMfaLogin.mockReset()
    mockedUseAuth.mockReturnValue({
      user: null,
      status: 'anonymous',
      login,
      verifyMfaLogin,
      completeMfaEnrollment: vi.fn(),
      logout: vi.fn(),
      refreshUser: vi.fn(),
    })
  })

  it('renders email, password, and sign in controls', () => {
    renderLogin()

    expect(screen.getByLabelText('Email Address')).toBeInTheDocument()
    expect(screen.getByLabelText('Password')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Sign In' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Forgot password?' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Register your organization' })).toBeInTheDocument()
  })

  it('shows validation errors when submitted empty', async () => {
    const user = userEvent.setup()
    renderLogin()

    await user.click(screen.getByRole('button', { name: 'Sign In' }))

    await waitFor(() => {
      expect(screen.getByText('Email is required')).toBeInTheDocument()
      expect(screen.getByText('Password is required')).toBeInTheDocument()
    })
    expect(login).not.toHaveBeenCalled()
  })

  it('signs in and navigates to the dashboard', async () => {
    const user = userEvent.setup()
    login.mockResolvedValue({
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'asha@acme.example',
      fullName: 'Asha Rao',
      roles: ['TENANT_ADMIN'],
      permissions: [],
      emailVerified: true,
    })
    renderLogin()

    await user.type(screen.getByLabelText('Email Address'), 'asha@acme.example')
    await user.type(screen.getByLabelText('Password'), 'StrongPass#2026')
    await user.click(screen.getByRole('button', { name: 'Sign In' }))

    await waitFor(() => {
      expect(login).toHaveBeenCalledWith('asha@acme.example', 'StrongPass#2026')
      expect(screen.getByText('Dashboard page')).toBeInTheDocument()
    })
  })

  it('shows the MFA challenge step and completes sign in', async () => {
    const user = userEvent.setup()
    login.mockResolvedValue({ mfaRequired: true, challengeToken: 'challenge-1' })
    verifyMfaLogin.mockResolvedValue({
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'asha@acme.example',
      fullName: 'Asha Rao',
      roles: ['TENANT_ADMIN'],
      permissions: [],
      emailVerified: true,
    })
    renderLogin()

    await user.type(screen.getByLabelText('Email Address'), 'asha@acme.example')
    await user.type(screen.getByLabelText('Password'), 'StrongPass#2026')
    await user.click(screen.getByRole('button', { name: 'Sign In' }))

    expect(
      await screen.findByRole('heading', { name: 'Two-factor authentication' })
    ).toBeInTheDocument()
    await user.type(screen.getByLabelText('Authenticator or recovery code'), '123456')
    await user.click(screen.getByRole('button', { name: 'Verify' }))

    await waitFor(() => {
      expect(verifyMfaLogin).toHaveBeenCalledWith('challenge-1', '123456')
      expect(screen.getByText('Dashboard page')).toBeInTheDocument()
    })
  })

  it('sends a pending platform operator to MFA setup after password login', async () => {
    const user = userEvent.setup()
    login.mockResolvedValue({ mfaEnrollmentRequired: true })
    renderLogin()

    await user.type(screen.getByLabelText('Email Address'), 'ops@example.com')
    await user.type(screen.getByLabelText('Password'), 'StrongPass#2026')
    await user.click(screen.getByRole('button', { name: 'Sign In' }))

    await waitFor(() => {
      expect(screen.getByText('MFA setup page')).toBeInTheDocument()
    })
    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()
  })

  it('shows a retry hint when login is rate limited', async () => {
    const user = userEvent.setup()
    login.mockRejectedValue(
      new AxiosError('Request failed', 'ERR_BAD_REQUEST', undefined, undefined, {
        data: { code: 'RATE_LIMITED', message: 'Too many requests. Retry later.' },
        status: 429,
        statusText: 'Too Many Requests',
        headers: { 'retry-after': '30' },
        config: { headers: new AxiosHeaders() },
      })
    )
    renderLogin()

    await user.type(screen.getByLabelText('Email Address'), 'asha@acme.example')
    await user.type(screen.getByLabelText('Password'), 'StrongPass#2026')
    await user.click(screen.getByRole('button', { name: 'Sign In' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Too many requests. Try again in 30 seconds.'
    )
  })

  it('shows the backend error message when login fails', async () => {
    const user = userEvent.setup()
    login.mockRejectedValue(new Error('Invalid email or password'))
    renderLogin()

    await user.type(screen.getByLabelText('Email Address'), 'asha@acme.example')
    await user.type(screen.getByLabelText('Password'), 'WrongPass#2026')
    await user.click(screen.getByRole('button', { name: 'Sign In' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password')
  })
})
