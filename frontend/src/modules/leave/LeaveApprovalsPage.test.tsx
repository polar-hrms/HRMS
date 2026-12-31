import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LeaveApprovalsPage } from './LeaveApprovalsPage'
import { api } from '../../services/api'
import type { LeaveRequest } from './types'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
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
      email: 'manager@example.com',
      fullName: 'Mira Manager',
      roles: ['MANAGER'],
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

const pendingRequest: LeaveRequest = {
  leaveRequestId: 'req-1',
  employeeId: 'employee-1',
  employeeCode: 'EMP-001',
  employeeName: 'Eli Employee',
  leaveTypeId: 'type-1',
  leaveTypeCode: 'CL',
  leaveTypeName: 'Casual Leave',
  paid: true,
  startDate: '2026-01-05',
  endDate: '2026-01-06',
  halfDay: false,
  halfDaySide: null,
  totalDays: 2,
  status: 'PENDING',
  reason: 'Family function',
  appliedAt: '2026-01-02T09:00:00Z',
  reviewedBy: null,
  reviewedAt: null,
  reviewRemarks: null,
  cancelledAt: null,
  cancelledBy: null,
  cancellationReason: null,
  createdAt: '2026-01-02T09:00:00Z',
  updatedAt: '2026-01-02T09:00:00Z',
  currentStageOrder: 1,
  currentStageName: 'Reporting manager approval',
  currentApproverName: 'Mira Manager',
  canReview: true,
}

function pageResponse<T>(content: T[]) {
  return {
    content,
    page: 0,
    size: 50,
    totalElements: content.length,
    totalPages: 1,
  }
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
        <LeaveApprovalsPage />
      </MemoryRouter>
    </QueryClientProvider>
    </ToastProvider>
  )
}

describe('LeaveApprovalsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['LEAVE_REQUEST_APPROVE']
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/leave/delegations') {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.resolve({
        data: pageResponse([pendingRequest]),
      } as AxiosResponse)
    })
    vi.mocked(api.post).mockResolvedValue({
      data: { request: pendingRequest, approvals: [] },
    } as AxiosResponse)
    vi.mocked(api.delete).mockResolvedValue({ data: undefined } as AxiosResponse)
  })

  it('lists pending requests for review', async () => {
    renderPage()

    expect(await screen.findByText('Eli Employee')).toBeInTheDocument()
    expect(screen.getByText('Casual Leave')).toBeInTheDocument()
    expect(screen.getByText('Family function')).toBeInTheDocument()
    expect(screen.getByText('2')).toBeInTheDocument()
  })

  it('approves a request with review remarks', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee')
    await user.click(screen.getByRole('button', { name: 'Review' }))
    await user.type(screen.getByLabelText('Review remarks'), 'Approved')
    await user.click(screen.getByRole('button', { name: 'Approve' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/leave/requests/req-1/approve', {
        reviewRemarks: 'Approved',
      })
    )
    expect(
      await screen.findByText('Leave request approved.')
    ).toBeInTheDocument()
  })

  it('rejects a request with review remarks', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee')
    await user.click(screen.getByRole('button', { name: 'Review' }))
    await user.type(screen.getByLabelText('Review remarks'), 'Team is at capacity')
    await user.click(screen.getByRole('button', { name: 'Reject' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/leave/requests/req-1/reject', {
        reviewRemarks: 'Team is at capacity',
      })
    )
    expect(
      await screen.findByText('Leave request rejected.')
    ).toBeInTheDocument()
  })

  it('refreshes sidebar approval counts after approve and reject', async () => {
    const invalidateSpy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee')
    await user.click(screen.getByRole('button', { name: 'Review' }))
    await user.click(screen.getByRole('button', { name: 'Approve' }))
    await waitFor(() =>
      expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockClear()

    await user.click(await screen.findByRole('button', { name: 'Review' }))
    await user.click(screen.getByRole('button', { name: 'Reject' }))
    await waitFor(() =>
      expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockRestore()
  })

  it('shows the API error when approval fails', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockRejectedValue({
      isAxiosError: true,
      response: { data: { message: 'Attendance period is locked.' } },
    })
    renderPage()

    await screen.findByText('Eli Employee')
    await user.click(screen.getByRole('button', { name: 'Review' }))
    await user.click(screen.getByRole('button', { name: 'Approve' }))

    expect(
      await screen.findByText('Attendance period is locked.')
    ).toBeInTheDocument()
  })

  it('creates and lists an approval delegation', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/employees/search') {
        return Promise.resolve({
          data: [{ employeeId: 'employee-2', employeeCode: 'EMP-002', firstName: 'Dana', lastName: 'Delegate' }],
        } as AxiosResponse)
      }
      if (url === '/leave/delegations') {
        return Promise.resolve({
          data: [
            {
              delegationId: 'del-1',
              delegatorEmployeeId: 'employee-1',
              delegatorName: 'Mira Manager',
              delegateEmployeeId: 'employee-2',
              delegateName: 'Dana Delegate',
              permission: 'LEAVE_REQUEST_APPROVE',
              startDate: '2026-02-01',
              endDate: '2026-02-05',
              reason: 'Vacation',
              active: true,
              createdAt: '2026-01-30T09:00:00Z',
            },
          ],
        } as AxiosResponse)
      }
      return Promise.resolve({
        data: pageResponse([pendingRequest]),
      } as AxiosResponse)
    })
    renderPage()

    expect(await screen.findByText('Dana Delegate')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Revoke' }))
    await waitFor(() =>
      expect(api.delete).toHaveBeenCalledWith('/leave/delegations/del-1')
    )
  })

  it('denies users without approval permission', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
