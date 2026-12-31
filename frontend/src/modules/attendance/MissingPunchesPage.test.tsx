import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { MissingPunchesPage } from './MissingPunchesPage'
import {
  createRegularization,
  fetchMissingPunches,
  regularizeMissingPunch,
} from './api'
import type { MissingPunch } from './types'

vi.mock('./api', () => ({
  fetchMissingPunches: vi.fn(),
  createRegularization: vi.fn(),
  regularizeMissingPunch: vi.fn(),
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

const missingPunch: MissingPunch = {
  missingPunchId: 'mp-1',
  employeeId: 'employee-1',
  employeeCode: 'EMP-001',
  employeeName: 'Eli Employee',
  attendanceDate: '2026-12-01',
  expectedCheckInAt: '2026-12-01T09:00:00Z',
  expectedCheckOutAt: '2026-12-01T18:00:00Z',
  actualCheckInAt: '2026-12-01T09:00:00Z',
  actualCheckOutAt: null,
  gapInMinutes: null,
  gapOutMinutes: 540,
  punchStatus: 'AUTO_DETECTED',
  detectedAt: '2026-12-02T01:00:00Z',
  regularizationRequestId: null,
  resolvedBy: null,
  resolvedAt: null,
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
          <MissingPunchesPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('MissingPunchesPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ATTENDANCE_READ', 'ATTENDANCE_WRITE']
    vi.mocked(fetchMissingPunches).mockResolvedValue([missingPunch])
    vi.mocked(createRegularization).mockResolvedValue({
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
      attendanceId: null,
      createdAt: '2026-12-02T09:00:00Z',
      updatedAt: '2026-12-02T09:00:00Z',
    })
    vi.mocked(regularizeMissingPunch).mockResolvedValue({
      ...missingPunch,
      punchStatus: 'REGULARIZED',
      regularizationRequestId: 'reg-1',
    })
  })

  it('refreshes sidebar approval counts after regularizing a missing punch', async () => {
    const invalidateSpy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee (EMP-001)')
    await user.click(screen.getByRole('button', { name: 'Regularize' }))
    const dialog = await screen.findByRole('dialog')
    await user.type(within(dialog).getByLabelText('Reason'), 'Forgot to punch out')
    await user.click(within(dialog).getByRole('button', { name: 'Create regularization' }))

    await waitFor(() =>
      expect(regularizeMissingPunch).toHaveBeenCalledWith(
        'mp-1',
        'reg-1',
        'Forgot to punch out',
      ),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockRestore()
  })
})
