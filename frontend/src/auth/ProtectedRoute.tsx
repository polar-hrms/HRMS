import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from './AuthContext'
import { isPlatformOperator, isPlatformPendingMfa } from './platformRoles'

export function ProtectedRoute() {
  const { status, user } = useAuth()
  const location = useLocation()

  if (status === 'loading') {
    return (
      <div className="min-h-screen flex items-center justify-center bg-surface-bg">
        <div className="flex items-center gap-3 text-text-secondary">
          <svg className="animate-spin h-6 w-6 text-brand-navy" fill="none" viewBox="0 0 24 24">
            <circle
              className="opacity-25"
              cx="12"
              cy="12"
              r="10"
              stroke="currentColor"
              strokeWidth="4"
            />
            <path
              className="opacity-75"
              fill="currentColor"
              d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4zm2 5.291A7.962 7.962 0 014 12H0c0 3.042 1.135 5.824 3 7.938l3-2.647z"
            />
          </svg>
          <span>Restoring session...</span>
        </div>
      </div>
    )
  }

  if (status !== 'authenticated') {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />
  }

  // Task 1: a pending platform operator can only open the MFA setup screen.
  if (isPlatformPendingMfa(user)) {
    return <Navigate to="/mfa-setup" replace />
  }

  // Task 1: tenant routes redirect platform operators to the platform
  // dashboard. Platform console routes and My account stay reachable.
  if (isPlatformOperator(user)) {
    const path = location.pathname
    const platformAllowed =
      path === '/dashboard' ||
      path === '/dashboard/my-profile' ||
      path === '/dashboard/settings/security' ||
      path.startsWith('/dashboard/platform')
    if (!platformAllowed) {
      return <Navigate to="/dashboard" replace />
    }
  }

  return <Outlet />
}
