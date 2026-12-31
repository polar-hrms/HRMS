import type { QueryClient } from '@tanstack/react-query'

/**
 * Keep the sidebar approval counts fresh after any approve, reject or override.
 * Both the tenant admin and team manager dashboard caches feed the badge.
 */
export function invalidateDashboardCounts(queryClient: QueryClient) {
  void queryClient.invalidateQueries({ queryKey: ['dashboard', 'admin'] })
  void queryClient.invalidateQueries({ queryKey: ['dashboard', 'manager'] })
}
