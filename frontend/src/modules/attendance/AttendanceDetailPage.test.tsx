import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AttendanceDetailPage } from './AttendanceDetailPage'
import {
  correctAttendanceRecord,
  fetchAttendanceHistory,
  fetchAttendanceRecord,
} from './api'
import type { AttendanceRecord } from './types'

vi.mock('./api', () => ({
  fetchAttendanceRecord: vi.fn(),
  fetchAttendanceHistory: vi.fn(),
  correctAttendanceRecord: vi.fn(),
}))

vi.mock('../platform/codeSetApi', () => ({
  useCodeSetLabel: () => (_set: string, fallback: string) => fallback,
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

const record: AttendanceRecord = {
  attendanceId: 'attendance-1',
  employeeId: 'employee-1',
  employeeCode: 'EMP-001',
  employeeName: 'Eli Employee',
  attendanceDate: '2026-12-01',
  status: 'PRESENT',
  shiftId: null,
  shiftCode: null,
  shiftName: null,
  shiftStartTime: null,
  shiftEndTime: null,
  shiftOvernight: false,
  expectedStartAt: null,
  expectedEndAt: null,
  checkInAt: '2026-12-01T09:00:00Z',
  checkOutAt: '2026-12-01T18:00:00Z',
  checkInSource: 'HR_MANUAL',
  checkOutSource: 'HR_MANUAL',
  breakMinutes: 60,
  workedMinutes: 480,
  lateMinutes: 0,
  earlyDepartureMinutes: 0,
  remarks: null,
  createdAt: '2026-12-01T09:00:00Z',
  updatedAt: '2026-12-01T18:00:00Z',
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
        <MemoryRouter initialEntries={['/dashboard/attendance/records/attendance-1']}>
          <Routes>
            <Route
              path="/dashboard/attendance/records/:attendanceId"
              element={<AttendanceDetailPage />}
            />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('AttendanceDetailPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ATTENDANCE_READ', 'ATTENDANCE_WRITE']
    vi.mocked(fetchAttendanceRecord).mockResolvedValue(record)
    vi.mocked(fetchAttendanceHistory).mockResolvedValue([])
    vi.mocked(correctAttendanceRecord).mockResolvedValue(record)
  })

  it('refreshes sidebar approval counts after saving a correction', async () => {
    const invalidateSpy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    const user = userEvent.setup()
    renderPage()

    await screen.findByRole('heading', { name: 'Eli Employee' })
    await waitFor(() =>
      expect((screen.getByLabelText('Check in') as HTMLInputElement).value).not.toBe(''),
    )
    await user.type(screen.getByLabelText('Change reason'), 'Correcting missing punch')
    await user.click(screen.getByRole('button', { name: 'Save correction' }))

    await waitFor(() =>
      expect(correctAttendanceRecord).toHaveBeenCalledWith(
        'attendance-1',
        expect.objectContaining({ changeReason: 'Correcting missing punch' }),
      ),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockRestore()
  })
})
