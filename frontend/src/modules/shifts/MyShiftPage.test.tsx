import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { MyShiftPage } from './MyShiftPage'
import { api } from '../../services/api'
import type { MyShift } from './types'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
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

const myShift: MyShift = {
  employeeId: 'employee-1',
  employeeCode: 'POL-0001',
  employeeName: 'Asha Rao',
  current: {
    shiftAssignmentId: 'assignment-1',
    employeeId: 'employee-1',
    employeeCode: 'POL-0001',
    employeeName: 'Asha Rao',
    shiftId: 'shift-1',
    shiftCode: 'GEN',
    shiftName: 'General Shift',
    startTime: '09:00:00',
    endTime: '18:00:00',
    isOvernight: false,
    effectiveFrom: '2026-02-01',
    effectiveTo: null,
    assignedBy: 'user-2',
    changeReason: 'Onboarding',
    asOfDate: '2026-03-10',
    endsAtLocal: '2026-03-10T18:00:00',
    endsAtNextDay: false,
  },
  history: [
    {
      shiftAssignmentId: 'assignment-1',
      employeeId: 'employee-1',
      employeeCode: 'POL-0001',
      employeeName: 'Asha Rao',
      shiftId: 'shift-1',
      shiftCode: 'GEN',
      shiftName: 'General Shift',
      startTime: '09:00:00',
      endTime: '18:00:00',
      isOvernight: false,
      effectiveFrom: '2026-02-01',
      effectiveTo: null,
      assignedBy: 'user-2',
      changeReason: 'Onboarding',
      active: true,
      createdAt: '2026-02-01T00:00:00Z',
      updatedAt: '2026-02-01T00:00:00Z',
    },
  ],
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
    },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <MyShiftPage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('MyShiftPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['SHIFT_SELF_READ']
    vi.mocked(api.get).mockResolvedValue({ data: myShift } as AxiosResponse)
  })

  it('shows the current shift and assignment history', async () => {
    renderPage()

    expect((await screen.findAllByText('General Shift')).length).toBeGreaterThan(0)
    expect(screen.getByText('09:00 AM - 06:00 PM')).toBeInTheDocument()
    expect(screen.getByText('As of 10-03-2026')).toBeInTheDocument()
    expect(screen.getAllByText('Onboarding').length).toBeGreaterThan(0)
    expect(screen.getByText('POL-0001')).toBeInTheDocument()
  })

  it('shows an empty state when no shift is currently effective', async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: { ...myShift, current: null, history: [] },
    } as AxiosResponse)
    renderPage()

    expect(
      await screen.findByText('No shift is currently effective for you.')
    ).toBeInTheDocument()
    expect(screen.getByText('No shift assignments recorded.')).toBeInTheDocument()
  })

  it('explains when the account is not linked to an employee profile', async () => {
    vi.mocked(api.get).mockRejectedValue(
      Object.assign(new Error('Not found'), {
        isAxiosError: true,
        response: { status: 404, data: { code: 'NOT_FOUND' } },
      })
    )
    renderPage()

    expect(
      await screen.findByText(/not linked to an employee profile/)
    ).toBeInTheDocument()
  })
})
