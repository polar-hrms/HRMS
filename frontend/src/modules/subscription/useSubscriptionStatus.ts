import { useQuery } from '@tanstack/react-query'
import { useAuth } from '../../auth/AuthContext'
import { isPlatformOperator, isPlatformPendingMfa } from '../../auth/platformRoles'
import { fetchSubscriptionStatus, type SubscriptionStatus } from '../platform/api'

/**
 * Reads the server-side subscription status for a tenant user. Platform
 * operators are excluded because they have no tenant subscription.
 */
export function useSubscriptionStatus() {
  const { user } = useAuth()
  const enabled =
    !!user &&
    !!user.tenantId &&
    !isPlatformOperator(user) &&
    !isPlatformPendingMfa(user)
  const query = useQuery<SubscriptionStatus>({
    queryKey: ['tenant-subscription-status'],
    queryFn: fetchSubscriptionStatus,
    enabled,
    retry: false,
    staleTime: 30_000,
  })
  return { ...query, enabled }
}
