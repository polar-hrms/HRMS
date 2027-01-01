import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { MyLeavePage } from './MyLeavePage'
import { api } from '../../services/api'
import type {
  LeaveBalance,
  LeaveRequest,
  LeaveRequestPreview,
  LeaveType,
} from './types'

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
      email: 'employee@example.com',
      fullName: 'Eli Employee',
      roles: ['EMPLOYEE'],
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

const leaveType: LeaveType = {
  leaveTypeId: 'type-1',
  leaveTypeCode: 'CL',
  leaveTypeName: 'Casual Leave',
  paid: true,
  description: null,
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

const balance: LeaveBalance = {
  leaveBalanceId: 'balance-1',
  employeeId: 'employee-1',
  employeeCode: 'EMP-001',
  employeeName: 'Eli Employee',
  leaveTypeId: 'type-1',
  leaveTypeCode: 'CL',
  leaveTypeName: 'Casual Leave',
  balanceYear: 2026,
  openingDays: 12,
  accruedDays: 0,
  usedDays: 2,
  adjustedDays: 0,
  carriedForwardDays: 0,
  balanceDays: 10,
  updatedAt: '2026-01-01T00:00:00Z',
}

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
  canReview: false,
}

const approvedRequest: LeaveRequest = {
  ...pendingRequest,
  leaveRequestId: 'req-approved',
  status: 'APPROVED',
  reason: 'Approved vacation',
}

const preview: LeaveRequestPreview = {
  leaveTypeId: 'type-1',
  startDate: '2026-01-05',
  endDate: '2026-01-06',
  halfDay: false,
  halfDaySide: null,
  totalDays: 2,
  workingDates: ['2026-01-05', '2026-01-06'],
}

function pageResponse<T>(content: T[]) {
  return {
    content,
    page: 0,
    size: 20,
    totalElements: content.length,
    totalPages: 1,
  }
}

function mockReads(requests: LeaveRequest[] = [pendingRequest]) {
  vi.mocked(api.get).mockImplementation((url) => {
    if (url === '/leave/types') {
      return Promise.resolve({ data: [leaveType] } as AxiosResponse)
    }
    if (url === '/leave/balances/me') {
      return Promise.resolve({ data: [balance] } as AxiosResponse)
    }
    if (url === '/leave/requests/preview') {
      return Promise.resolve({ data: preview } as AxiosResponse)
    }
    if (url === '/leave/requests') {
      return Promise.resolve({ data: pageResponse(requests) } as AxiosResponse)
    }
    return Promise.resolve({ data: [] } as AxiosResponse)
  })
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
        <MyLeavePage />
      </MemoryRouter>
    </QueryClientProvider>
    </ToastProvider>
  )
}

async function fillApplyForm(user: ReturnType<typeof userEvent.setup>) {
  await screen.findByRole('option', { name: /Casual Leave/ })
  await user.selectOptions(screen.getByLabelText('Leave type'), 'type-1')
  await user.type(screen.getByLabelText('Start date'), '2026-01-05')
  await user.type(screen.getByLabelText('End date'), '2026-01-06')
  await user.type(screen.getByLabelText('Reason'), 'Family function')
}

describe('MyLeavePage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = [
      'LEAVE_REQUEST_SELF_READ',
      'LEAVE_REQUEST_SELF_CREATE',
    ]
    mockReads()
    vi.mocked(api.post).mockResolvedValue({
      data: { request: pendingRequest, approvals: [] },
    } as AxiosResponse)
  })

  it('shows balances and own requests', async () => {
    renderPage()

    expect((await screen.findAllByText('Casual Leave')).length).toBeGreaterThan(0)
    expect(
      within(screen.getByRole('table', { name: 'My leave balances' })).getByText('10')
    ).toBeInTheDocument()
    expect(await screen.findByText('Family function')).toBeInTheDocument()
    const requestRow = screen.getByText('Family function').closest('tr')
    expect(requestRow).not.toBeNull()
    expect(within(requestRow!).getByText('Pending')).toBeInTheDocument()
  })

  it('calculates working days from the preview endpoint', async () => {
    const user = userEvent.setup()
    renderPage()

    await fillApplyForm(user)
    await user.click(screen.getByRole('button', { name: 'Calculate working days' }))

    expect(
      await screen.findByText(/2 working day\(s\)/)
    ).toBeInTheDocument()
    expect(api.get).toHaveBeenCalledWith('/leave/requests/preview', {
      params: {
        leaveTypeId: 'type-1',
        startDate: '2026-01-05',
        endDate: '2026-01-06',
        halfDay: false,
        halfDaySide: undefined,
      },
    })
  })

  it('submits a leave request', async () => {
    const user = userEvent.setup()
    renderPage()

    await fillApplyForm(user)
    await user.click(screen.getByRole('button', { name: 'Submit leave request' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/leave/requests', {
        leaveTypeId: 'type-1',
        startDate: '2026-01-05',
        endDate: '2026-01-06',
        halfDay: false,
        halfDaySide: null,
        reason: 'Family function',
      })
    )
    expect(
      await screen.findByText('Leave request submitted for approval.')
    ).toBeInTheDocument()
  })

  it('cancels a pending request', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Family function')
    await user.click(screen.getByRole('button', { name: 'Cancel' }))
    await user.click(
      within(screen.getByRole('alertdialog')).getByRole('button', { name: 'Cancel request' })
    )

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/leave/requests/req-1/cancel', {
        cancellationReason: 'Cancelled from self-service',
      })
    )
    expect(await screen.findByText('Leave request cancelled.')).toBeInTheDocument()
  })

  it('cancels an approved request with a reason', async () => {
    const user = userEvent.setup()
    mockReads([approvedRequest])
    vi.mocked(api.post).mockResolvedValue({
      data: { request: approvedRequest, approvals: [] },
    } as AxiosResponse)
    renderPage()

    await screen.findByText('Approved vacation')
    await user.click(screen.getByRole('button', { name: 'Cancel approved' }))
    await user.type(
      screen.getByLabelText('Cancellation reason'),
      'Plans changed'
    )
    await user.click(screen.getByRole('button', { name: 'Confirm cancellation' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        '/leave/requests/req-approved/cancel-approved',
        { cancellationReason: 'Plans changed' }
      )
    )
    expect(
      await screen.findByText('Approved leave cancelled.')
    ).toBeInTheDocument()
  })

  it('shows empty states for balances and requests', async () => {
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/leave/types') {
        return Promise.resolve({ data: [leaveType] } as AxiosResponse)
      }
      if (url === '/leave/requests') {
        return Promise.resolve({ data: pageResponse([]) } as AxiosResponse)
      }
      if (url === '/leave/balances/me') {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.resolve({ data: [] } as AxiosResponse)
    })
    renderPage()

    expect(
      await screen.findByText(
        `No leave balances are configured for ${new Date().getFullYear()}.`
      )
    ).toBeInTheDocument()
    expect(await screen.findByText('You have no leave requests yet.')).toBeInTheDocument()
  })

  it('denies access without self-service permissions', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
