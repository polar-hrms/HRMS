import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LeaveEncashmentPage } from './LeaveEncashmentPage'
import {
  approveEncashment,
  createEncashmentRequest,
  fetchEncashmentPolicies,
  fetchEncashmentRequests,
  fetchLeaveTypes,
  rejectEncashment,
  saveEncashmentPolicy,
} from './api'
import { fetchEmployees } from '../employees/api'
import type { LeaveEncashmentRequest } from './types'

vi.mock('./api', () => ({
  fetchEncashmentPolicies: vi.fn(),
  fetchEncashmentRequests: vi.fn(),
  fetchLeaveTypes: vi.fn(),
  approveEncashment: vi.fn(),
  rejectEncashment: vi.fn(),
  createEncashmentRequest: vi.fn(),
  saveEncashmentPolicy: vi.fn(),
}))

vi.mock('../employees/api', () => ({
  fetchEmployees: vi.fn(),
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

const pendingRequest: LeaveEncashmentRequest = {
  encashmentRequestId: 'encash-1',
  employeeId: 'employee-1',
  employeeCode: 'EMP-001',
  employeeName: 'Eli Employee',
  leaveTypeId: 'type-1',
  leaveTypeCode: 'EL',
  leaveTypeName: 'Earned Leave',
  balanceYear: 2026,
  daysRequested: 2,
  encashmentValue: 2000,
  status: 'PENDING',
  requestedAt: '2026-12-01T09:00:00Z',
  approvedBy: null,
  approvedAt: null,
  reviewRemarks: null,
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
          <LeaveEncashmentPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('LeaveEncashmentPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['LEAVE_BALANCE_ADJUST']
    vi.mocked(fetchEncashmentPolicies).mockResolvedValue([])
    vi.mocked(fetchEncashmentRequests).mockResolvedValue([pendingRequest])
    vi.mocked(fetchLeaveTypes).mockResolvedValue([])
    vi.mocked(fetchEmployees).mockResolvedValue({
      content: [],
      page: 0,
      size: 200,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(approveEncashment).mockResolvedValue({
      ...pendingRequest,
      status: 'APPROVED',
    })
    vi.mocked(rejectEncashment).mockResolvedValue({
      ...pendingRequest,
      status: 'REJECTED',
    })
    vi.mocked(createEncashmentRequest).mockResolvedValue(pendingRequest)
    vi.mocked(saveEncashmentPolicy).mockResolvedValue({
      encashmentPolicyId: 'policy-1',
      leaveTypeId: 'type-1',
      leaveTypeCode: 'EL',
      leaveTypeName: 'Earned Leave',
      maxEncashmentPercent: 50,
      eligibilityMonths: 12,
      encashmentRate: 'BASIC',
      customRateAmount: null,
      financialYearApplicability: null,
      active: true,
    })
  })

  it('refreshes sidebar approval counts after approve and reject', async () => {
    const invalidateSpy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee (EMP-001)')
    await user.click(screen.getByRole('button', { name: 'Approve' }))
    await waitFor(() => expect(approveEncashment).toHaveBeenCalledWith('encash-1'))
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockClear()

    await user.click(screen.getByRole('button', { name: 'Reject' }))
    await waitFor(() =>
      expect(rejectEncashment).toHaveBeenCalledWith('encash-1', 'Rejected by reviewer'),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockRestore()
  })
})
