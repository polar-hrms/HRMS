import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PeriodLocksPage } from './PeriodLocksPage'
import { api } from '../../services/api'
import type { AttendancePeriodLock } from './types'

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

const activeLock: AttendancePeriodLock = {
  periodLockId: 'lock-1',
  year: 2026,
  month: 1,
  locked: true,
  lockedAt: '2026-02-01T00:00:00Z',
  lockedBy: 'user-2',
  reopenedAt: null,
  reopenedBy: null,
  createdAt: '2026-02-01T00:00:00Z',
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
        <PeriodLocksPage />
      </MemoryRouter>
    </QueryClientProvider>
    </ToastProvider>
  )
}

describe('PeriodLocksPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ATTENDANCE_PERIOD_LOCK_WRITE']
    vi.mocked(api.get).mockResolvedValue({ data: [activeLock] } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({ data: activeLock } as AxiosResponse)
  })

  it('lists active and reopened period locks', async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: [activeLock, { ...activeLock, periodLockId: 'lock-2', month: 2, locked: false }],
    } as AxiosResponse)
    renderPage()

    expect(await screen.findByText('January 2026')).toBeInTheDocument()
    expect(screen.getByText('February 2026')).toBeInTheDocument()
    expect(screen.getByText('Locked')).toBeInTheDocument()
    expect(screen.getByText('Reopened')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Reopen' })).toBeInTheDocument()
  })

  it('locks a selected period', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('January 2026')
    const year = new Date().getFullYear()
    await user.selectOptions(screen.getByLabelText('Month'), '11')
    await user.click(screen.getByRole('button', { name: 'Lock period' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/attendance/period-locks', {
        year,
        month: 11,
      })
    )
    expect(await screen.findByText('Attendance period locked.')).toBeInTheDocument()
  })

  it('reopens an active lock', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('January 2026')
    await user.click(screen.getByRole('button', { name: 'Reopen' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/attendance/period-locks/lock-1/reopen')
    )
  })

  it('shows an empty state when no locks exist', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [] } as AxiosResponse)
    renderPage()

    expect(
      await screen.findByText(`No period locks recorded for ${new Date().getFullYear()}.`)
    ).toBeInTheDocument()
  })

  it('denies access without the period lock permission', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
