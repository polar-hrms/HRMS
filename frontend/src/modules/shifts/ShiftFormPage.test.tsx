import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ShiftFormPage } from './ShiftFormPage'
import { api } from '../../services/api'
import type { Shift } from './types'
import type { WorkLocation } from '../../types/org'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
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

const createdShift: Shift = {
  shiftId: 'shift-9',
  shiftCode: 'OPS',
  shiftName: 'Operations',
  startTime: '09:00:00',
  endTime: '18:00:00',
  isOvernight: false,
  breakDurationMinutes: 60,
  gracePeriodMinutes: 10,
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

const hyderabadHq: WorkLocation = {
  workLocationId: 'location-1',
  branchId: 'branch-1',
  branchName: 'Hyderabad Branch',
  workLocationCode: 'HYD-HQ',
  workLocationName: 'Hyderabad HQ',
  addressLine1: null,
  addressLine2: null,
  city: null,
  state: null,
  pinCode: null,
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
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
      <MemoryRouter initialEntries={['/dashboard/shifts/new']}>
        <Routes>
          <Route path="/dashboard/shifts/new" element={<ShiftFormPage />} />
          <Route path="/dashboard/shifts/:shiftId" element={<div>Shift detail</div>} />
          <Route path="/dashboard/shifts" element={<div>Shift list</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('ShiftFormPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['SHIFT_READ', 'SHIFT_WRITE']
    vi.mocked(api.post).mockResolvedValue({ data: createdShift } as AxiosResponse)
  })

  it('creates a shift from the default working-week form', async () => {
    const user = userEvent.setup()
    renderPage()

    await user.type(screen.getByLabelText('Shift code'), 'ops')
    await user.type(screen.getByLabelText('Shift name'), 'Operations')
    await user.click(screen.getByRole('button', { name: 'Create shift' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/shifts', {
        shiftCode: 'OPS',
        shiftName: 'Operations',
        startTime: '09:00',
        endTime: '18:00',
        breakDurationMinutes: 60,
        gracePeriodMinutes: 10,
        workingDays: [1, 2, 3, 4, 5],
        applicableWorkLocationId: null,
        description: null,
        active: true,
      })
    })
    expect(await screen.findByText('Shift detail')).toBeInTheDocument()
  })

  it('requires at least one working day', async () => {
    const user = userEvent.setup()
    renderPage()

    await user.type(screen.getByLabelText('Shift code'), 'OPS')
    await user.type(screen.getByLabelText('Shift name'), 'Operations')
    for (const day of ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday']) {
      await user.click(screen.getByRole('button', { name: day }))
    }
    await user.click(screen.getByRole('button', { name: 'Create shift' }))

    expect(await screen.findByText('Select at least one working day')).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()
  })

  it('rejects an end time equal to the start time', async () => {
    const user = userEvent.setup()
    renderPage()

    await user.type(screen.getByLabelText('Shift code'), 'OPS')
    await user.type(screen.getByLabelText('Shift name'), 'Operations')
    fireEvent.change(screen.getByLabelText('End time'), { target: { value: '09:00' } })
    await user.click(screen.getByRole('button', { name: 'Create shift' }))

    expect(
      await screen.findByText('Start time and end time must be different')
    ).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()
  })

  it('creates a shift scoped to a work location', async () => {
    const user = userEvent.setup()
    authState.permissions = ['SHIFT_READ', 'SHIFT_WRITE', 'ORG_WORK_LOCATION_READ']
    vi.mocked(api.get).mockResolvedValue({
      data: {
        content: [hyderabadHq],
        page: 0,
        size: 1,
        totalElements: 1,
        totalPages: 1,
      },
    } as AxiosResponse)
    renderPage()

    await user.type(screen.getByLabelText('Shift code'), 'OPS')
    await user.type(screen.getByLabelText('Shift name'), 'Operations')
    await screen.findByRole('option', { name: 'Hyderabad HQ · Hyderabad Branch' })
    await user.selectOptions(
      screen.getByLabelText('Applicable work location'),
      'location-1'
    )
    await user.click(screen.getByRole('button', { name: 'Create shift' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/shifts', {
        shiftCode: 'OPS',
        shiftName: 'Operations',
        startTime: '09:00',
        endTime: '18:00',
        breakDurationMinutes: 60,
        gracePeriodMinutes: 10,
        workingDays: [1, 2, 3, 4, 5],
        applicableWorkLocationId: 'location-1',
        description: null,
        active: true,
      })
    })
  })
})
