import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ShiftDetailPage } from './ShiftDetailPage'
import { api } from '../../services/api'
import type { Shift, ShiftAssignment } from './types'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    patch: vi.fn(),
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
  workingDays: [1, 2, 3, 4, 5, 6],
  workingDaysSummary: 'Mon, Tue, Wed, Thu, Fri, Sat',
  weeklyOffSummary: 'Sun',
  applicableWorkLocationId: null,
  applicableWorkLocationName: null,
  description: 'Covers the overnight operations window',
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

const assignment: ShiftAssignment = {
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

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/dashboard/shifts/shift-1']}>
        <Routes>
          <Route path="/dashboard/shifts/:shiftId" element={<ShiftDetailPage />} />
          <Route path="/dashboard/shifts" element={<div>Shift list</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('ShiftDetailPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = [
      'SHIFT_READ',
      'SHIFT_WRITE',
      'SHIFT_ASSIGNMENT_READ',
    ]
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/shifts/shift-1') {
        return Promise.resolve({ data: nightShift } as AxiosResponse)
      }
      if (url === '/shifts/shift-1/assignments') {
        return Promise.resolve({ data: [assignment] } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })
  })

  it('renders shift details, overnight timing and assignments', async () => {
    const user = userEvent.setup()
    renderPage()

    expect(await screen.findByText('Night Shift')).toBeInTheDocument()
    expect(screen.getByText('10:00 PM - 06:00 AM (next day)')).toBeInTheDocument()
    expect(
      screen.getByText('Monday, Tuesday, Wednesday, Thursday, Friday, Saturday')
    ).toBeInTheDocument()
    expect(screen.getByText('45 min break, 15 min grace')).toBeInTheDocument()
    expect(screen.getByText('All work locations')).toBeInTheDocument()
    await user.click(screen.getByRole('tab', { name: 'Assignments' }))
    expect(await screen.findByText('Asha Rao')).toBeInTheDocument()
    expect(screen.getByText('POL-0001')).toBeInTheDocument()
    expect(screen.getByText('Night rotation')).toBeInTheDocument()
  })

  it('reports a blocked delete when the shift has assignment history', async () => {
    const user = userEvent.setup()
    vi.mocked(api.delete).mockRejectedValue(
      Object.assign(new Error('Conflict'), {
        isAxiosError: true,
        response: {
          status: 409,
          data: {
            code: 'SHIFT_IN_USE',
            message:
              'Shift has assignment history and cannot be deleted; deactivate it instead',
          },
        },
      })
    )
    renderPage()

    await screen.findByText('Night Shift')
    await user.click(screen.getByRole('button', { name: 'Delete shift' }))
    await user.click(
      within(screen.getByRole('alertdialog')).getByRole('button', { name: 'Delete shift' })
    )

    expect(
      await screen.findByText(
        'Shift has assignment history and cannot be deleted; deactivate it instead'
      )
    ).toBeInTheDocument()
  })

  it('deactivates the shift through the status action', async () => {
    const user = userEvent.setup()
    vi.mocked(api.patch).mockResolvedValue({
      data: { ...nightShift, active: false },
    } as AxiosResponse)
    renderPage()

    await screen.findByText('Night Shift')
    await user.click(screen.getByRole('button', { name: 'Deactivate' }))

    await waitFor(() => {
      expect(api.patch).toHaveBeenCalledWith('/shifts/shift-1/status', {
        status: 'INACTIVE',
      })
    })
    expect(await screen.findByText('Inactive')).toBeInTheDocument()
  })

  it('hides write actions for read-only users', async () => {
    authState.permissions = ['SHIFT_READ']
    renderPage()

    expect(await screen.findByText('Night Shift')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Edit shift' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Delete shift' })).not.toBeInTheDocument()
    expect(screen.queryByText('Assignments')).not.toBeInTheDocument()
  })

  it('shows the applicable work location and its assignment warning', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/shifts/shift-1') {
        return Promise.resolve({
          data: {
            ...nightShift,
            applicableWorkLocationId: 'location-1',
            applicableWorkLocationName: 'Hyderabad HQ',
          },
        } as AxiosResponse)
      }
      if (url === '/shifts/shift-1/assignments') {
        return Promise.resolve({ data: [assignment] } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })
    renderPage()

    expect(await screen.findByText('Hyderabad HQ')).toBeInTheDocument()
    await user.click(screen.getByRole('tab', { name: 'Assignments' }))
    expect(
      screen.getByText(/This shift applies only to Hyderabad HQ/)
    ).toBeInTheDocument()
  })
})
