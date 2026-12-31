import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const { getMock, postMock } = vi.hoisted(() => ({
  getMock: vi.fn(),
  postMock: vi.fn(),
}))

vi.mock('../services/api', () => ({
  default: { get: getMock, post: postMock },
}))

const AUTH_USER = {
  userId: 'user-1',
  tenantId: 'tenant-1',
  tenantSlug: 'acme',
  email: 'asha@acme.example',
  fullName: 'Asha Rao',
  roles: ['TENANT_ADMIN'],
  permissions: ['AUTH_LOGIN'],
  emailVerified: true,
}

interface AuthApi {
  status: string
  user: { email: string } | null
  login: (email: string, password: string) => Promise<unknown>
  logout: () => Promise<void>
}

function Probe({ useAuthHook }: { useAuthHook: () => AuthApi }) {
  const { status, user, login, logout } = useAuthHook()
  return (
    <div>
      <span data-testid="status">{status}</span>
      <span data-testid="email">{user?.email ?? 'none'}</span>
      <button onClick={() => login('asha@acme.example', 'StrongPass#2026')}>Login</button>
      <button onClick={() => logout()}>Logout</button>
    </div>
  )
}

async function loadAuthModules() {
  const auth = await import('./AuthContext')
  const token = await import('./tokenStore')
  return { auth, token }
}

describe('AuthContext', () => {
  beforeEach(() => {
    getMock.mockReset()
    postMock.mockReset()
    vi.resetModules()
  })

  // Session bootstrap calls POST /auth/refresh first, then GET /auth/me with
  // the new access token. Login calls POST /auth/login, then GET /auth/me.

  it('restores an authenticated session from the refresh cookie', async () => {
    postMock.mockResolvedValueOnce({ data: { accessToken: 'access-123' } })
    getMock.mockResolvedValue({ data: AUTH_USER })
    const { auth } = await loadAuthModules()

    render(
      <auth.AuthProvider>
        <Probe useAuthHook={auth.useAuth as () => AuthApi} />
      </auth.AuthProvider>
    )

    await waitFor(() => {
      expect(screen.getByTestId('status')).toHaveTextContent('authenticated')
    })
    expect(screen.getByTestId('email')).toHaveTextContent('asha@acme.example')
    expect(postMock).toHaveBeenCalledWith('/auth/refresh', {})
    expect(getMock).toHaveBeenCalledWith('/auth/me')
  })

  it('treats a failed bootstrap as anonymous', async () => {
    postMock.mockRejectedValue(new Error('401'))
    const { auth } = await loadAuthModules()

    render(
      <auth.AuthProvider>
        <Probe useAuthHook={auth.useAuth as () => AuthApi} />
      </auth.AuthProvider>
    )

    await waitFor(() => {
      expect(screen.getByTestId('status')).toHaveTextContent('anonymous')
    })
    expect(screen.getByTestId('email')).toHaveTextContent('none')
    expect(getMock).not.toHaveBeenCalledWith('/auth/me')
  })

  it('stores the access token in memory on login and clears it on logout', async () => {
    postMock.mockRejectedValueOnce(new Error('401'))
    postMock.mockResolvedValueOnce({ data: { accessToken: 'access-123' } })
    getMock.mockResolvedValueOnce({ data: AUTH_USER })
    const { auth, token } = await loadAuthModules()

    render(
      <auth.AuthProvider>
        <Probe useAuthHook={auth.useAuth as () => AuthApi} />
      </auth.AuthProvider>
    )

    await waitFor(() => {
      expect(screen.getByTestId('status')).toHaveTextContent('anonymous')
    })

    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: 'Login' }))

    await waitFor(() => {
      expect(screen.getByTestId('status')).toHaveTextContent('authenticated')
    })
    expect(token.getAccessToken()).toBe('access-123')
    expect(postMock).toHaveBeenCalledWith('/auth/login', {
      email: 'asha@acme.example',
      password: 'StrongPass#2026',
    })

    postMock.mockResolvedValueOnce({})
    await user.click(screen.getByRole('button', { name: 'Logout' }))

    await waitFor(() => {
      expect(screen.getByTestId('status')).toHaveTextContent('anonymous')
    })
    expect(token.getAccessToken()).toBeNull()
    expect(postMock).toHaveBeenCalledWith('/auth/logout')
  })
})
