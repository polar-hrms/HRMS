import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LeavePoliciesPage } from './LeavePoliciesPage'
import { api } from '../../services/api'
import type { LeavePolicy, LeaveType } from './types'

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

const leaveType: LeaveType = {
  leaveTypeId: 'type-1',
  leaveTypeCode: 'CL',
  leaveTypeName: 'Casual Leave',
  paid: true,
  description: null,
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

const policy: LeavePolicy = {
  leavePolicyId: 'policy-1',
  leaveTypeId: 'type-1',
  leaveTypeCode: 'CL',
  leaveTypeName: 'Casual Leave',
  leaveCategoryId: null,
  leaveCategoryCode: null,
  leaveCategoryName: null,
  annualEntitlementDays: 12,
  accrualFrequency: 'MONTHLY',
  carryForwardEnabled: true,
  maxCarryForwardDays: 5,
  maxConsecutiveDays: 10,
  halfDayAllowed: true,
  allowsNegativeBalance: false,
  requiresManagerApproval: true,
  requiresHrFinalApproval: false,
  sandwichRuleEnabled: false,
  applicableWorkLocationId: null,
  effectiveFrom: '2026-01-01',
  effectiveTo: null,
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
        <LeavePoliciesPage />
      </MemoryRouter>
    </QueryClientProvider>
    </ToastProvider>
  )
}

describe('LeavePoliciesPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['LEAVE_POLICY_READ', 'LEAVE_POLICY_WRITE']
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/leave/policies') {
        return Promise.resolve({ data: [policy] } as AxiosResponse)
      }
      if (url === '/leave/types') {
        return Promise.resolve({ data: [leaveType] } as AxiosResponse)
      }
      return Promise.resolve({ data: [] } as AxiosResponse)
    })
    vi.mocked(api.post).mockResolvedValue({ data: policy } as AxiosResponse)
    vi.mocked(api.put).mockResolvedValue({ data: policy } as AxiosResponse)
    vi.mocked(api.delete).mockResolvedValue({ data: undefined } as AxiosResponse)
  })

  it('lists policies with entitlement, accrual and carry-forward details', async () => {
    renderPage()

    expect(await screen.findByText('Casual Leave')).toBeInTheDocument()
    expect(screen.getByText('12 days')).toBeInTheDocument()
    expect(screen.getByText('MONTHLY')).toBeInTheDocument()
    expect(screen.getByText('5 days')).toBeInTheDocument()
    expect(screen.getByText('10')).toBeInTheDocument()
    const policyRow = screen.getByText('Casual Leave').closest('tr')
    expect(policyRow).not.toBeNull()
    expect(within(policyRow!).getByText('Active')).toBeInTheDocument()
  })

  it('creates a policy from the form', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Casual Leave')
    await user.selectOptions(screen.getByLabelText('Leave type'), 'type-1')
    await user.type(screen.getByLabelText('Annual entitlement (days)'), '12')
    await user.type(screen.getByLabelText('Effective from'), '2026-01-01')
    await user.click(screen.getByRole('button', { name: 'Create leave policy' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/leave/policies', {
        leaveTypeId: 'type-1',
        leaveCategoryId: null,
        annualEntitlementDays: 12,
        accrualFrequency: 'NONE',
        carryForwardEnabled: false,
        maxCarryForwardDays: null,
        maxConsecutiveDays: null,
        halfDayAllowed: true,
        allowsNegativeBalance: false,
        requiresManagerApproval: true,
        requiresHrFinalApproval: false,
        sandwichRuleEnabled: false,
        applicableWorkLocationId: null,
        applicableEmployeeCategoryId: null,
        applicableEstablishmentTypeId: null,
        applicableState: null,
        effectiveFrom: '2026-01-01',
        effectiveTo: null,
        active: true,
      })
    )
    expect(await screen.findByText('Leave policy created.')).toBeInTheDocument()
  })

  it('submits the sandwich rule flag when enabled', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Casual Leave')
    await user.selectOptions(screen.getByLabelText('Leave type'), 'type-1')
    await user.type(screen.getByLabelText('Annual entitlement (days)'), '12')
    await user.type(screen.getByLabelText('Effective from'), '2026-01-01')
    await user.click(screen.getByLabelText(/Apply sandwich rule/))
    await user.click(screen.getByRole('button', { name: 'Create leave policy' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        '/leave/policies',
        expect.objectContaining({ sandwichRuleEnabled: true })
      )
    )
  })

  it('requires a maximum carry-forward when carry-forward is enabled', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Casual Leave')
    await user.click(screen.getByLabelText('Carry forward enabled'))
    await user.click(screen.getByRole('button', { name: 'Create leave policy' }))

    expect(
      await screen.findByText(
        'Maximum carry-forward is required when carry-forward is enabled'
      )
    ).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()
  })

  it('denies users without policy read permission', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
