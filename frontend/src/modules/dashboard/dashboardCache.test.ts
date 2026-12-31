import { QueryClient } from '@tanstack/react-query'
import { describe, expect, it, vi } from 'vitest'
import { invalidateDashboardCounts } from './dashboardCache'

describe('invalidateDashboardCounts', () => {
  it('invalidates both admin and manager dashboard count caches', () => {
    const queryClient = new QueryClient()
    const spy = vi.spyOn(queryClient, 'invalidateQueries').mockResolvedValue()

    invalidateDashboardCounts(queryClient)

    expect(spy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(spy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
  })

  it('marks cached admin dashboard data stale and refetches it after approval', async () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { staleTime: 60_000 } },
    })
    const queryFn = vi
      .fn()
      .mockResolvedValueOnce({ leaveByType: [] })
      .mockResolvedValueOnce({
        leaveByType: [
          {
            leaveTypeId: 'type-1',
            leaveTypeCode: 'CL',
            leaveTypeName: 'Casual Leave',
            requests: 1,
            days: 2,
          },
        ],
      })

    await queryClient.fetchQuery({ queryKey: ['dashboard', 'admin'], queryFn })
    expect(queryClient.getQueryState(['dashboard', 'admin'])?.isInvalidated).toBe(false)

    invalidateDashboardCounts(queryClient)
    expect(queryClient.getQueryState(['dashboard', 'admin'])?.isInvalidated).toBe(true)

    const refreshed = await queryClient.fetchQuery({
      queryKey: ['dashboard', 'admin'],
      queryFn,
    })
    expect(queryFn).toHaveBeenCalledTimes(2)
    expect(refreshed.leaveByType).toHaveLength(1)
  })
})
