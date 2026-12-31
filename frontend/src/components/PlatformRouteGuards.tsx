import type { ReactNode } from 'react'
import { Navigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { isPlatformOperator, isPlatformPendingMfa } from '../auth/platformRoles'

/**
 * PADM-022: legacy platform security URL redirects to the platform route.
 * Task 1: a pending platform operator goes to MFA setup instead.
 */
export function PlatformSecurityGateway({ children }: { children: ReactNode }) {
  const { user } = useAuth()
  if (isPlatformPendingMfa(user)) {
    return <Navigate to="/mfa-setup" replace />
  }
  const isPlatformUser = user?.roles.some((role) => role.startsWith('PLATFORM_')) ?? false
  if (isPlatformUser) {
    return <Navigate to="/dashboard/platform/security" replace />
  }
  return <>{children}</>
}

/**
 * Task 1: platform operators get the platform account page at my-profile;
 * tenant users keep the employee profile page behind its permission guard.
 */
export function PlatformProfileGateway({
  platform,
  tenant,
}: {
  platform: ReactNode
  tenant: ReactNode
}) {
  const { user } = useAuth()
  if (isPlatformPendingMfa(user)) {
    return <Navigate to="/mfa-setup" replace />
  }
  if (isPlatformOperator(user)) {
    return <>{platform}</>
  }
  return <>{tenant}</>
}
