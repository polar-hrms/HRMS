import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react'
import api from '../services/api'
import { clearAccessToken, setAccessToken } from './tokenStore'
import type { AuthUser, LoginResponse, MfaChallenge } from '../types/auth'

type AuthStatus = 'loading' | 'authenticated' | 'anonymous'

export interface MfaEnrollmentChallenge {
  mfaEnrollmentRequired: true
}

interface AuthContextValue {
  user: AuthUser | null
  status: AuthStatus
  login: (email: string, password: string) => Promise<
    AuthUser | MfaChallenge | MfaEnrollmentChallenge
  >
  verifyMfaLogin: (challengeToken: string, code: string) => Promise<AuthUser>
  completeMfaEnrollment: (accessToken: string) => Promise<AuthUser>
  logout: () => Promise<void>
  refreshUser: () => Promise<void>
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined)

let bootstrapPromise: Promise<AuthUser | null> | null = null

async function bootstrapSession(): Promise<AuthUser | null> {
  if (!bootstrapPromise) {
    // Try the refresh cookie first. This avoids the expected 401 on /auth/me
    // on every hard page load when only the refresh token survives.
    bootstrapPromise = api
      .post<{ accessToken: string }>('/auth/refresh', {})
      .then((response) => {
        setAccessToken(response.data.accessToken)
        return api.get<AuthUser>('/auth/me')
      })
      .then((response) => response.data)
      .catch(() => {
        clearAccessToken()
        return null
      })
  }
  return bootstrapPromise
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<AuthUser | null>(null)
  const [status, setStatus] = useState<AuthStatus>('loading')

  useEffect(() => {
    let active = true
    bootstrapSession().then((restored) => {
      if (!active) {
        return
      }
      setUser(restored)
      setStatus(restored ? 'authenticated' : 'anonymous')
    })

    const handleExpired = () => {
      clearAccessToken()
      setUser(null)
      setStatus('anonymous')
    }
    window.addEventListener('auth:session-expired', handleExpired)
    return () => {
      active = false
      window.removeEventListener('auth:session-expired', handleExpired)
    }
  }, [])

  const establishSession = useCallback(async (accessToken: string) => {
    setAccessToken(accessToken)
    const me = await api.get<AuthUser>('/auth/me')
    bootstrapPromise = Promise.resolve(me.data)
    setUser(me.data)
    setStatus('authenticated')
    return me.data
  }, [])

  const login = useCallback(async (email: string, password: string) => {
    const response = await api.post<LoginResponse>('/auth/login', { email, password })
    if (response.data.mfaRequired) {
      return {
        mfaRequired: true as const,
        challengeToken: response.data.mfaChallengeToken ?? '',
      }
    }
    if (response.data.mfaEnrollmentRequired && response.data.accessToken) {
      // PADM-005: a pending platform session can only reach MFA enrolment.
      setAccessToken(response.data.accessToken)
      const me = await api.get<AuthUser>('/auth/me')
      bootstrapPromise = Promise.resolve(me.data)
      setUser(me.data)
      setStatus('authenticated')
      return { mfaEnrollmentRequired: true as const }
    }
    return establishSession(response.data.accessToken ?? '')
  }, [establishSession])

  const verifyMfaLogin = useCallback(
    async (challengeToken: string, code: string) => {
      const response = await api.post<LoginResponse>('/auth/mfa/challenge', {
        challengeToken,
        code,
      })
      return establishSession(response.data.accessToken ?? '')
    },
    [establishSession],
  )

  const completeMfaEnrollment = useCallback(
    async (accessToken: string) => establishSession(accessToken),
    [establishSession],
  )

  const logout = useCallback(async () => {
    try {
      await api.post('/auth/logout')
    } catch {
      // A failed logout must still clear local state.
    } finally {
      clearAccessToken()
      bootstrapPromise = null
      setUser(null)
      setStatus('anonymous')
    }
  }, [])

  const refreshUser = useCallback(async () => {
    const me = await api.get<AuthUser>('/auth/me')
    bootstrapPromise = Promise.resolve(me.data)
    setUser(me.data)
    setStatus('authenticated')
  }, [])

  const value = useMemo<AuthContextValue>(
    () => ({ user, status, login, verifyMfaLogin, completeMfaEnrollment, logout, refreshUser }),
    [user, status, login, verifyMfaLogin, completeMfaEnrollment, logout, refreshUser]
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// oxlint-disable-next-line react/only-export-components -- the hook and provider share one module by design
export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext)
  if (!context) {
    throw new Error('useAuth must be used inside an AuthProvider')
  }
  return context
}
