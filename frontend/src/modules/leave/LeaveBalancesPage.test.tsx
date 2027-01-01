import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LeaveBalancesPage } from './LeaveBalancesPage'
import { api } from '../../services/api'
import { todayIsoDate } from './format'
import type { LeaveBalance, LeaveLedgerEntry } from './types'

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

const balance: LeaveBalance = {
  leaveBalanceId: 'balance-1',
  employeeId: 'employee-1',
  employeeCode: 'EMP-001',
  employeeName: 'Eli Employee',
  leaveTypeId: 'type-1',
  leaveTypeCode: 'CL',
  leaveTypeName: 'Casual Leave',
  balanceYear: 2026,
  openingDays: 12,
  accruedDays: 0,
  usedDays: 2,
  adjustedDays: 0,
  carriedForwardDays: 0,
  balanceDays: 10,
  updatedAt: '2026-01-01T00:00:00Z',
}

const ledgerEntry: LeaveLedgerEntry = {
  leaveLedgerId: 'ledger-1',
  employeeId: 'employee-1',
  leaveTypeId: 'type-1',
  balanceYear: 2026,
  entryType: 'OPENING',
  amountDays: 12,
  referenceType: 'SYSTEM',
  referenceId: null,
  effectiveDate: '2026-01-01',
  notes: 'Opening balance',
  createdAt: '2026-01-01T00:00:00Z',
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
        <LeaveBalancesPage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('LeaveBalancesPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = [
      'LEAVE_BALANCE_READ',
      'LEAVE_BALANCE_ADJUST',
      'LEAVE_BALANCE_INITIALIZE',
    ]
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/leave/balances/balance-1/ledger') {
        return Promise.resolve({ data: [ledgerEntry] } as AxiosResponse)
      }
      return Promise.resolve({ data: [balance] } as AxiosResponse)
    })
    vi.mocked(api.post).mockImplementation((url) => {
      if (url === '/leave/balances/initialize') {
        return Promise.resolve({
          data: { year: new Date().getFullYear(), created: 3, skipped: 1 },
        } as AxiosResponse)
      }
      return Promise.resolve({ data: balance } as AxiosResponse)
    })
  })

  it('lists tenant leave balances', async () => {
    renderPage()

    expect(await screen.findByText('Eli Employee')).toBeInTheDocument()
    expect(screen.getByText('Casual Leave')).toBeInTheDocument()
    expect(screen.getByText('12')).toBeInTheDocument()
    expect(screen.getByText('10')).toBeInTheDocument()
  })

  it('initializes balances for the selected year', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee')
    await user.click(screen.getByRole('button', { name: /Initialize \d{4}/ }))

    const currentYear = new Date().getFullYear()
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/leave/balances/initialize', {
        year: currentYear,
      })
    )
    expect(
      await screen.findByText(
        `Leave balances initialized for ${currentYear}: 3 created, 1 skipped.`
      )
    ).toBeInTheDocument()
  })

  it('records a balance adjustment with a reason', async () => {
    const user = userEvent.setup()
    renderPage()

    const row = (await screen.findByText('Eli Employee')).closest('tr')
    expect(row).not.toBeNull()
    await user.click(screen.getByRole('button', { name: 'Adjust' }))
    await user.type(screen.getByLabelText('Days'), '1.5')
    await user.type(screen.getByLabelText('Reason'), 'Compensatory credit')
    await user.click(screen.getByRole('button', { name: 'Save adjustment' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/leave/balances/balance-1/adjust', {
        days: 1.5,
        reason: 'Compensatory credit',
        effectiveDate: todayIsoDate(),
      })
    )
    expect(
      await screen.findByText('Balance updated to 10 day(s) for Casual Leave.')
    ).toBeInTheDocument()
  })

  it('opens the ledger for a balance', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee')
    await user.click(screen.getByRole('button', { name: 'Ledger' }))

    expect(await screen.findByText('OPENING')).toBeInTheDocument()
    expect(screen.getByText('Opening balance')).toBeInTheDocument()
    expect(api.get).toHaveBeenCalledWith('/leave/balances/balance-1/ledger')
  })

  it('denies users without balance permissions', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
