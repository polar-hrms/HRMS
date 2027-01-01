import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { EmployeeShiftPanel } from './EmployeeShiftPanel'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { CurrentShift, Shift, ShiftAssignment } from './types'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    patch: vi.fn(),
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
      roles: ['TENANT_ADMIN'],
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

const nightShift: Shift = {
  shiftId: 'shift-1',
  shiftCode: 'NIGHT',
  shiftName: 'Night Shift',
  startTime: '22:00:00',
  endTime: '06:00:00',
  isOvernight: true,
  breakDurationMinutes: 45,
  gracePeriodMinutes: 15,
  workingDays: [1, 2, 3, 4, 5],
  workingDaysSummary: 'Mon, Tue, Wed, Thu, Fri',
  weeklyOffSummary: 'Sat, Sun',
  applicableWorkLocationId: null,
  applicableWorkLocationName: null,
  description: null,
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

const currentShift: CurrentShift = {
  shiftAssignmentId: 'assignment-1',
  employeeId: 'employee-1',
  employeeCode: 'POL-0001',
  employeeName: 'Asha Rao',
  shiftId: 'shift-1',
  shiftCode: 'NIGHT',
  shiftName: 'Night Shift',
  startTime: '22:00:00',
  endTime: '06:00:00',
  isOvernight: true,
  effectiveFrom: '2026-02-01',
  effectiveTo: null,
  assignedBy: 'user-1',
  changeReason: 'Night rotation',
  asOfDate: '2026-03-10',
  endsAtLocal: '2026-03-11T06:00:00',
  endsAtNextDay: true,
}

const historyRow: ShiftAssignment = {
  shiftAssignmentId: 'assignment-1',
  employeeId: 'employee-1',
  employeeCode: 'POL-0001',
  employeeName: 'Asha Rao',
  shiftId: 'shift-1',
  shiftCode: 'NIGHT',
  shiftName: 'Night Shift',
  startTime: '22:00:00',
  endTime: '06:00:00',
  isOvernight: true,
  effectiveFrom: '2026-02-01',
  effectiveTo: null,
  assignedBy: 'user-1',
  changeReason: 'Night rotation',
  active: true,
  createdAt: '2026-02-01T00:00:00Z',
  updatedAt: '2026-02-01T00:00:00Z',
}

function page(content: Shift[]): PageResponse<Shift> {
  return {
    content,
    page: 0,
    size: content.length,
    totalElements: content.length,
    totalPages: 1,
  }
}

function renderPanel(
  props: {
    employeeWorkLocationId?: string | null
    employeeWorkLocationName?: string | null
  } = {}
) {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <EmployeeShiftPanel employeeId="employee-1" {...props} />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('EmployeeShiftPanel', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['SHIFT_ASSIGNMENT_READ', 'SHIFT_ASSIGNMENT_WRITE']
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/employees/employee-1/shift-assignments/current') {
        return Promise.resolve({ data: currentShift } as AxiosResponse)
      }
      if (url === '/employees/employee-1/shift-assignments') {
        return Promise.resolve({ data: [historyRow] } as AxiosResponse)
      }
      if (url === '/shifts') {
        return Promise.resolve({ data: page([nightShift]) } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })
  })

  it('renders the current overnight shift and assignment history', async () => {
    renderPanel()

    expect(await screen.findByText('10:00 PM - 06:00 AM (next day)')).toBeInTheDocument()
    expect(screen.getAllByText('Night Shift').length).toBeGreaterThan(0)
    expect(screen.getByText(/Ends next day at 06:00/)).toBeInTheDocument()
    expect(screen.getByText('Night rotation')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'End assignment' })).toBeInTheDocument()
  })

  it('assigns a shift through the panel form', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockResolvedValue({ data: historyRow } as AxiosResponse)
    renderPanel()

    await screen.findByText('Assign a shift')
    await screen.findByRole('option', { name: 'NIGHT - Night Shift' })
    await user.selectOptions(screen.getByLabelText('Shift'), 'shift-1')
    await user.click(screen.getByRole('button', { name: 'Assign shift' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/employees/employee-1/shift-assignments', {
        shiftId: 'shift-1',
        effectiveFrom: expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/),
        effectiveTo: null,
        changeReason: null,
      })
    })
  })

  it('ends the current assignment', async () => {
    const user = userEvent.setup()
    vi.mocked(api.patch).mockResolvedValue({
      data: { ...historyRow, effectiveTo: '2026-03-10' },
    } as AxiosResponse)
    renderPanel()

    await screen.findByRole('button', { name: 'End assignment' })
    await user.click(screen.getByRole('button', { name: 'End assignment' }))

    await waitFor(() => {
      expect(api.patch).toHaveBeenCalledWith(
        '/employees/employee-1/shift-assignments/assignment-1/end',
        { effectiveTo: expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/) }
      )
    })
  })

  it('warns when the selected shift targets another work location', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/employees/employee-1/shift-assignments/current') {
        return Promise.resolve({ data: currentShift } as AxiosResponse)
      }
      if (url === '/employees/employee-1/shift-assignments') {
        return Promise.resolve({ data: [historyRow] } as AxiosResponse)
      }
      if (url === '/shifts') {
        return Promise.resolve({
          data: page([
            {
              ...nightShift,
              applicableWorkLocationId: 'location-1',
              applicableWorkLocationName: 'Hyderabad HQ',
            },
          ]),
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })
    renderPanel({
      employeeWorkLocationId: 'location-2',
      employeeWorkLocationName: 'Hyderabad Plant',
    })

    await screen.findByRole('option', { name: 'NIGHT - Night Shift' })
    await user.selectOptions(screen.getByLabelText('Shift'), 'shift-1')

    expect(
      await screen.findByText(/This shift applies to Hyderabad HQ/)
    ).toBeInTheDocument()
    expect(screen.getByText(/This employee is at Hyderabad Plant/)).toBeInTheDocument()
  })
})
