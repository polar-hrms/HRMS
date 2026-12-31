import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { MusterRollPage } from './MusterRollPage'
import { api } from '../../services/api'
import type { AttendanceMusterResponse } from './types'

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

const muster: AttendanceMusterResponse = {
  from: '2026-12-01',
  to: '2026-12-02',
  dates: ['2026-12-01', '2026-12-02'],
  periodLocked: true,
  page: 0,
  size: 50,
  totalElements: 1,
  totalPages: 1,
  content: [
    {
      employeeId: 'emp-1',
      employeeCode: 'EMP-001',
      employeeName: 'Asha Rao',
      departmentId: null,
      departmentName: null,
      workLocationId: null,
      workLocationName: null,
      days: [
        {
          date: '2026-12-01',
          status: 'PRESENT',
          locked: true,
          marked: true,
          checkInAt: '2026-12-01T03:30:00Z',
          checkOutAt: '2026-12-01T12:30:00Z',
          workedMinutes: 480,
          lateMinutes: 0,
          earlyDepartureMinutes: 0,
        },
        {
          date: '2026-12-02',
          status: 'ABSENT',
          locked: true,
          marked: true,
          checkInAt: null,
          checkOutAt: null,
          workedMinutes: null,
          lateMinutes: 0,
          earlyDepartureMinutes: 0,
        },
      ],
      totals: {
        totalDays: 2,
        expectedWorkingDays: 2,
        presentDays: 1,
        workFromHomeDays: 0,
        halfDays: 0,
        absentDays: 1,
        onLeaveDays: 0,
        holidayDays: 0,
        weeklyOffDays: 0,
        notMarkedDays: 0,
        lateCount: 0,
        totalWorkedMinutes: 480,
      },
    },
  ],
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
          <MusterRollPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

describe('MusterRollPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ATTENDANCE_READ']
    vi.mocked(api.get).mockResolvedValue({ data: muster } as AxiosResponse)
    URL.createObjectURL = vi.fn(() => 'blob:mock')
    URL.revokeObjectURL = vi.fn()
  })

  it('renders the employee grid, lock notice and totals', async () => {
    renderPage()

    expect(await screen.findByText('Asha Rao')).toBeInTheDocument()
    expect(screen.getByText(/This period is locked/)).toBeInTheDocument()
    expect(screen.getByText(/EMP-001/)).toBeInTheDocument()
    expect(screen.getByTitle('2026-12-01: Present (locked)')).toBeInTheDocument()
    expect(screen.getByTitle('2026-12-02: Absent (locked)')).toBeInTheDocument()
    expect(api.get).toHaveBeenCalledWith('/attendance/muster', {
      params: expect.objectContaining({ page: 0, size: 50 }),
    })
  })

  it('downloads CSV and XLSX exports with the current filters', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/attendance/muster/export') {
        return Promise.resolve({
          data: new Blob(['employeeCode\nEMP-001\n'], { type: 'text/csv' }),
        } as AxiosResponse)
      }
      return Promise.resolve({ data: muster } as AxiosResponse)
    })
    renderPage()
    await screen.findByText('Asha Rao')

    await user.click(screen.getByRole('button', { name: 'Export CSV' }))
    await waitFor(() =>
      expect(api.get).toHaveBeenCalledWith('/attendance/muster/export', {
        params: expect.objectContaining({ format: 'csv' }),
        responseType: 'blob',
      })
    )

    await user.click(screen.getByRole('button', { name: 'Export XLSX' }))
    await waitFor(() =>
      expect(api.get).toHaveBeenCalledWith('/attendance/muster/export', {
        params: expect.objectContaining({ format: 'xlsx' }),
        responseType: 'blob',
      })
    )
  })

  it('denies access without attendance read permission', async () => {
    authState.permissions = []
    renderPage()
    expect(
      await screen.findByText('You do not have permission to view the muster roll.')
    ).toBeInTheDocument()
    expect(api.get).not.toHaveBeenCalled()
  })
})
