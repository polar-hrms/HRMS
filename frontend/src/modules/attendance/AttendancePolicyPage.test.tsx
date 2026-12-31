import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AttendancePolicyPage } from './AttendancePolicyPage'
import { api } from '../../services/api'
import type { AttendancePolicy } from './types'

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

const policy: AttendancePolicy = {
  attendancePolicyId: 'policy-1',
  policyName: 'Standard Policy',
  standardStartTime: '09:00:00',
  standardEndTime: '18:00:00',
  gracePeriodMinutes: 10,
  earlyDepartureGraceMinutes: 5,
  halfDayMinimumMinutes: 240,
  fullDayMinimumMinutes: 480,
  weeklyOffDays: [6, 7],
  maxRegularizationDaysBack: 7,
  compOffEnabled: false,
  compOffExpiryDays: 90,
  compOffRequiresApproval: false,
  compOffMinWorkedMinutes: 480,
  swapMaxPerMonth: 4,
  swapMinNoticeHours: 24,
  description: 'Default organization attendance policy',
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
    <ToastProvider>
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AttendancePolicyPage />
      </MemoryRouter>
    </QueryClientProvider>
    </ToastProvider>
  )
}

describe('AttendancePolicyPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ATTENDANCE_POLICY_READ', 'ATTENDANCE_POLICY_WRITE']
    vi.mocked(api.get).mockResolvedValue({ data: policy } as AxiosResponse)
    vi.mocked(api.put).mockResolvedValue({ data: policy } as AxiosResponse)
  })

  it('renders the current policy values', async () => {
    renderPage()

    await waitFor(() =>
      expect(screen.getByLabelText('Policy name')).toHaveValue('Standard Policy')
    )
    expect(screen.getByLabelText('Standard start time')).toHaveValue('09:00')
    expect(screen.getByLabelText('Late grace (minutes)')).toHaveValue(10)
    expect(screen.getByRole('button', { name: 'Saturday' })).toHaveAttribute(
      'aria-pressed',
      'true'
    )
    expect(screen.getByRole('button', { name: 'Monday' })).toHaveAttribute(
      'aria-pressed',
      'false'
    )
  })

  it('validates the policy name', async () => {
    const user = userEvent.setup()
    renderPage()

    const nameField = await screen.findByLabelText('Policy name')
    await user.clear(nameField)
    await user.click(screen.getByRole('button', { name: 'Save policy' }))

    expect(
      await screen.findByText('Policy name must be at least 2 characters')
    ).toBeInTheDocument()
    expect(api.put).not.toHaveBeenCalled()
  })

  it('saves the updated policy', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByDisplayValue('Standard Policy')
    await user.click(screen.getByRole('button', { name: 'Monday' }))
    await user.clear(screen.getByLabelText('Late grace (minutes)'))
    await user.type(screen.getByLabelText('Late grace (minutes)'), '15')
    await user.click(screen.getByRole('button', { name: 'Save policy' }))

    await waitFor(() =>
      expect(api.put).toHaveBeenCalledWith('/attendance/policies/current', {
        policyName: 'Standard Policy',
        standardStartTime: '09:00',
        standardEndTime: '18:00',
        gracePeriodMinutes: 15,
        earlyDepartureGraceMinutes: 5,
        halfDayMinimumMinutes: 240,
        fullDayMinimumMinutes: 480,
        weeklyOffDays: [1, 6, 7],
        maxRegularizationDaysBack: 7,
        compOffEnabled: false,
        compOffExpiryDays: 90,
        compOffRequiresApproval: false,
        compOffMinWorkedMinutes: 480,
        swapMaxPerMonth: 4,
        swapMinNoticeHours: 24,
        description: 'Default organization attendance policy',
      })
    )
  })

  it('renders read-only access without a save action', async () => {
    authState.permissions = ['ATTENDANCE_POLICY_READ']
    renderPage()

    expect(
      await screen.findByText('You have read-only access to the attendance policy.')
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Save policy' })
    ).not.toBeInTheDocument()
    expect(screen.getByLabelText('Policy name')).toBeDisabled()
  })

  it('denies access without the policy read permission', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
