import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { RegularizationReviewPage } from './RegularizationReviewPage'
import {
  approveRegularization,
  fetchRegularizations,
  rejectRegularization,
} from './api'
import type { RegularizationRequest } from './types'

vi.mock('./api', () => ({
  fetchRegularizations: vi.fn(),
  approveRegularization: vi.fn(),
  rejectRegularization: vi.fn(),
}))

const authState = vi.hoisted(() => ({
  permissions: [] as string[],
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'hr@example.com',
      fullName: 'Hana HR',
      roles: ['HR_ADMIN'],
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

const pendingRequest: RegularizationRequest = {
  regularizationRequestId: 'reg-1',
  employeeId: 'employee-1',
  employeeCode: 'EMP-001',
  employeeName: 'Eli Employee',
  attendanceDate: '2026-12-01',
  requestedCheckInAt: '2026-12-01T09:00:00Z',
  requestedCheckOutAt: '2026-12-01T18:00:00Z',
  status: 'PENDING',
  reason: 'Forgot to punch out',
  reviewedBy: null,
  reviewedAt: null,
  reviewRemarks: null,
  attendanceId: 'attendance-1',
  createdAt: '2026-12-02T09:00:00Z',
  updatedAt: '2026-12-02T09:00:00Z',
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={queryClient}>
        <MemoryRouter>
          <RegularizationReviewPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('RegularizationReviewPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ATTENDANCE_REGULARIZATION_REVIEW']
    vi.mocked(fetchRegularizations).mockResolvedValue({
      content: [pendingRequest],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    })
    vi.mocked(approveRegularization).mockResolvedValue({
      ...pendingRequest,
      status: 'APPROVED',
    })
    vi.mocked(rejectRegularization).mockResolvedValue({
      ...pendingRequest,
      status: 'REJECTED',
    })
  })

  it('refreshes sidebar approval counts after approve and reject', async () => {
    const invalidateSpy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee')
    await user.click(screen.getByRole('button', { name: 'Review' }))
    await user.click(screen.getByRole('button', { name: 'Approve' }))
    await waitFor(() =>
      expect(approveRegularization).toHaveBeenCalledWith('reg-1', { reviewRemarks: null }),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockClear()

    await user.click(await screen.findByRole('button', { name: 'Review' }))
    await user.click(screen.getByRole('button', { name: 'Reject' }))
    await waitFor(() =>
      expect(rejectRegularization).toHaveBeenCalledWith('reg-1', { reviewRemarks: null }),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockRestore()
  })
})
