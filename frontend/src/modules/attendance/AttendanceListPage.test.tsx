import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosRequestConfig, AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AttendanceListPage } from './AttendanceListPage'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { EmployeeSummary } from '../../types/employee'
import type { AttendanceRecord } from './types'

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
      email: 'admin@example.com',
      fullName: 'Admin User',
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

const employee: EmployeeSummary = {
  employeeId: 'employee-1',
  employeeCode: 'POL-0001',
  firstName: 'Asha',
  middleName: null,
  lastName: 'Rao',
  officialEmail: 'asha@example.com',
  dateOfJoining: '2026-01-01',
  departmentId: null,
  departmentName: null,
  designationId: null,
  designationName: null,
  workLocationId: null,
  workLocationName: null,
  branchId: null,
  branchName: null,
  reportingManagerId: null,
  reportingManagerName: null,
  employmentStatus: 'ACTIVE',
  profilePhotoUrl: null,
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

const record: AttendanceRecord = {
  attendanceId: 'attendance-1',
  employeeId: 'employee-1',
  employeeCode: 'POL-0001',
  employeeName: 'Asha Rao',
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

function recordsPage(content: AttendanceRecord[]): PageResponse<AttendanceRecord> {
  return {
    content,
    page: 0,
    size: 20,
    totalElements: content.length,
    totalPages: content.length === 0 ? 0 : 1,
  }
}

function employeesPage(content: EmployeeSummary[]): PageResponse<EmployeeSummary> {
  return {
    content,
    page: 0,
    size: 100,
    totalElements: content.length,
    totalPages: 1,
  }
}

function mockApi(records: AttendanceRecord[]) {
  vi.mocked(api.get).mockImplementation(
    async (url: string, config?: AxiosRequestConfig) => {
      if (url === '/employees') {
        return { data: employeesPage([employee]) } as AxiosResponse
      }
      const status = config?.params?.status
      return {
        data: recordsPage(status ? records.filter((item) => item.status === status) : records),
      } as AxiosResponse
    }
  )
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
        <AttendanceListPage />
      </MemoryRouter>
    </QueryClientProvider>
    </ToastProvider>
  )
}

describe('AttendanceListPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = [
      'ATTENDANCE_READ',
      'ATTENDANCE_WRITE',
      'EMPLOYEE_READ',
    ]
    mockApi([record])
    vi.mocked(api.post).mockResolvedValue({ data: record } as AxiosResponse)
  })

  it('lists attendance records with employee and status details', async () => {
    renderPage()

    expect(await screen.findByText('Asha Rao')).toBeInTheDocument()
    expect(screen.getByText('POL-0001')).toBeInTheDocument()
    expect(screen.getAllByText('Present').length).toBeGreaterThan(0)
    expect(screen.getByText('HR manual')).toBeInTheDocument()
  })

  it('shows an empty state when no records match', async () => {
    mockApi([])
    renderPage()

    expect(
      await screen.findByText('No attendance records match these filters.')
    ).toBeInTheDocument()
  })

  it('validates the manual entry form', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Asha Rao')
    await user.click(screen.getByRole('button', { name: 'Manual entry' }))
    await user.click(screen.getByRole('button', { name: 'Save record' }))

    expect(await screen.findByText('Employee is required')).toBeInTheDocument()
    expect(
      screen.getByText('A check-in time is required for this status')
    ).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()
  })

  it('creates a manual attendance entry', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Asha Rao')
    await user.click(screen.getByRole('button', { name: 'Manual entry' }))
    const employeePicker = screen.getAllByLabelText('Employee')[0]!
    await user.click(employeePicker)
    await user.type(employeePicker, 'Asha')
    await user.click(await screen.findByRole('option', { name: /Asha Rao/ }))
    fireEvent.change(screen.getByLabelText('Check in'), {
      target: { value: '2026-12-01T09:00' },
    })
    fireEvent.change(screen.getByLabelText('Check out'), {
      target: { value: '2026-12-01T18:00' },
    })
    await user.click(screen.getByRole('button', { name: 'Save record' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/attendance', {
        employeeId: 'employee-1',
        attendanceDate: expect.any(String),
        status: 'PRESENT',
        checkInAt: '2026-12-01T09:00',
        checkOutAt: '2026-12-01T18:00',
        remarks: null,
      })
    )
    expect(await screen.findByText('Attendance record saved.')).toBeInTheDocument()
  })

  it('requests records filtered by status', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Asha Rao')
    const statusFilter = screen.getByLabelText('Status')
    await user.selectOptions(statusFilter, 'ABSENT')

    await waitFor(() =>
      expect(api.get).toHaveBeenCalledWith('/attendance', {
        params: expect.objectContaining({ status: 'ABSENT' }),
      })
    )
    expect(
      await screen.findByText('No attendance records match these filters.')
    ).toBeInTheDocument()
  })

  it('denies access without attendance read permissions', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
