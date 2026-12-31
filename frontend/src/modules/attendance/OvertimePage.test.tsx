import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { OvertimePage } from './OvertimePage'
import {
  approveOvertime,
  fetchOvertimeEntries,
  fetchOvertimePolicy,
  rejectOvertime,
} from './api'
import { fetchEmployees } from '../employees/api'
import type { OvertimeEntry } from './types'

vi.mock('./api', () => ({
  fetchOvertimePolicy: vi.fn(),
  fetchOvertimeEntries: vi.fn(),
  approveOvertime: vi.fn(),
  rejectOvertime: vi.fn(),
  updateOvertimePolicy: vi.fn(),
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

const pendingEntry: OvertimeEntry = {
  overtimeEntryId: 'ot-1',
  employeeId: 'employee-1',
  employeeCode: 'EMP-001',
  employeeName: 'Eli Employee',
  attendanceDate: '2026-12-01',
  otMinutes: 90,
  otType: 'WEEKDAY',
  multiplier: 1.5,
  approvalStatus: 'PENDING',
  approvedBy: null,
  approvedAt: null,
  rejectionReason: null,
  calculatedAt: '2026-12-02T00:00:00Z',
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
          <OvertimePage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('OvertimePage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ATTENDANCE_READ', 'ATTENDANCE_WRITE']
    vi.mocked(fetchOvertimePolicy).mockResolvedValue(null)
    vi.mocked(fetchOvertimeEntries).mockResolvedValue([pendingEntry])
    vi.mocked(fetchEmployees).mockResolvedValue({
      content: [],
      page: 0,
      size: 200,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(approveOvertime).mockResolvedValue({
      ...pendingEntry,
      approvalStatus: 'APPROVED',
    })
    vi.mocked(rejectOvertime).mockResolvedValue({
      ...pendingEntry,
      approvalStatus: 'REJECTED',
    })
  })

  it('refreshes sidebar approval counts after approve and reject', async () => {
    const invalidateSpy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee (EMP-001)')
    await user.click(screen.getByRole('button', { name: 'Approve' }))
    await waitFor(() => expect(approveOvertime).toHaveBeenCalledWith('ot-1', undefined))
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockClear()

    await user.click(screen.getByRole('button', { name: 'Reject' }))
    const dialog = await screen.findByRole('dialog')
    await user.type(within(dialog).getByLabelText('Reason'), 'Not approved')
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }))
    await waitFor(() => expect(rejectOvertime).toHaveBeenCalledWith('ot-1', 'Not approved'))
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockRestore()
  })
})
