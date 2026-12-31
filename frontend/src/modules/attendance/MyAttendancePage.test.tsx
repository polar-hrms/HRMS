import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { MyAttendancePage } from './MyAttendancePage'
import { api } from '../../services/api'
import type { AttendanceRecord, MyAttendance } from './types'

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
      fullName: 'Asha Rao',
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

const baseRecord: AttendanceRecord = {
  attendanceId: 'attendance-1',
  employeeId: 'employee-1',
  employeeCode: 'VRE-0001',
  employeeName: 'Asha Rao',
  attendanceDate: '2026-12-01',
  status: 'PRESENT',
  shiftId: 'shift-1',
  shiftCode: 'GEN',
  shiftName: 'General Shift',
  shiftStartTime: '09:00:00',
  shiftEndTime: '18:00:00',
  shiftOvernight: false,
  expectedStartAt: '2026-12-01T09:00:00Z',
  expectedEndAt: '2026-12-01T18:00:00Z',
  checkInAt: '2026-12-01T09:05:00Z',
  checkOutAt: '2026-12-01T18:10:00Z',
  checkInSource: 'SELF_WEB',
  checkOutSource: 'SELF_WEB',
  breakMinutes: 60,
  workedMinutes: 485,
  lateMinutes: 5,
  earlyDepartureMinutes: 0,
  remarks: null,
  createdAt: '2026-12-01T09:05:00Z',
  updatedAt: '2026-12-01T18:10:00Z',
}

function myAttendance(records: AttendanceRecord[]): MyAttendance {
  return {
    employeeId: 'employee-1',
    employeeCode: 'VRE-0001',
    employeeName: 'Asha Rao',
    from: '2026-12-01',
    to: '2026-12-31',
    records,
    summary: {
      employeeId: 'employee-1',
      employeeCode: 'VRE-0001',
      employeeName: 'Asha Rao',
      from: '2026-12-01',
      to: '2026-12-31',
      totalDays: 31,
      expectedWorkingDays: 22,
      presentDays: records.filter((record) => record.status === 'PRESENT').length,
      workFromHomeDays: 0,
      halfDays: 0,
      absentDays: 0,
      weeklyOffDays: 8,
      holidayDays: 1,
      onLeaveDays: 0,
      upcomingLeaveDays: 0,
      notMarkedDays: 0,
      totalWorkedMinutes: 485,
      lateCount: 1,
      earlyDepartureCount: 0,
    },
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
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <MyAttendancePage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('MyAttendancePage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = [
      'ATTENDANCE_SELF_READ',
      'ATTENDANCE_CHECK_IN',
      'ATTENDANCE_CHECK_OUT',
    ]
    vi.mocked(api.get).mockResolvedValue({
      data: myAttendance([baseRecord]),
    } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({ data: baseRecord } as AxiosResponse)
  })

  it('shows the monthly summary and attendance records', async () => {
    renderPage()

    expect(await screen.findByText('Attendance records')).toBeInTheDocument()
    expect(screen.getByText('VRE-0001')).toBeInTheDocument()
    expect(screen.getAllByText('Present').length).toBeGreaterThan(0)
    expect(screen.getAllByText('8h 05m').length).toBeGreaterThan(0)
  })

  it('checks in when there is no open record', async () => {
    const user = userEvent.setup()
    renderPage()

    const button = await screen.findByRole('button', { name: 'Check in' })
    await user.click(button)

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/attendance/check-in', {})
    )
  })

  it('offers check-out for an open record', async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: myAttendance([{ ...baseRecord, checkOutAt: null, workedMinutes: null }]),
    } as AxiosResponse)
    const user = userEvent.setup()
    renderPage()

    const button = await screen.findByRole('button', { name: 'Check out' })
    await user.click(button)

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/attendance/check-out', {})
    )
  })

  it('shows an empty state when the month has no records', async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: myAttendance([]),
    } as AxiosResponse)
    renderPage()

    expect(
      await screen.findByText('No attendance records for this month yet.')
    ).toBeInTheDocument()
  })

  it('shows an error state with a retry action', async () => {
    vi.mocked(api.get).mockRejectedValue(new Error('boom'))
    renderPage()

    expect(await screen.findByText('Unable to load your attendance.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument()
  })

  it('denies access without the self-read permission', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
