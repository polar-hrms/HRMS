import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { MyRegularizationPage } from './MyRegularizationPage'
import { api } from '../../services/api'
import type { RegularizationRequest } from './types'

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

const pendingRequest: RegularizationRequest = {
  regularizationRequestId: 'request-1',
  employeeId: 'employee-1',
  employeeCode: 'POL-0001',
  employeeName: 'Asha Rao',
  attendanceDate: '2026-12-01',
  requestedCheckInAt: '2026-12-01T09:00:00Z',
  requestedCheckOutAt: '2026-12-01T18:00:00Z',
  status: 'PENDING',
  reason: 'Forgot to punch out',
  reviewedBy: null,
  reviewedAt: null,
  reviewRemarks: null,
  attendanceId: null,
  createdAt: '2026-12-02T00:00:00Z',
  updatedAt: '2026-12-02T00:00:00Z',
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
        <MyRegularizationPage />
      </MemoryRouter>
    </QueryClientProvider>
    </ToastProvider>
  )
}

describe('MyRegularizationPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ATTENDANCE_REGULARIZATION_SELF_CREATE']
    vi.mocked(api.get).mockResolvedValue({ data: [pendingRequest] } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({ data: pendingRequest } as AxiosResponse)
  })

  it('lists the employee regularization requests', async () => {
    renderPage()

    expect(await screen.findByText('Forgot to punch out')).toBeInTheDocument()
    expect(screen.getByText('PENDING')).toBeInTheDocument()
    expect(screen.getByText('01-12-2026')).toBeInTheDocument()
  })

  it('shows an empty state when no requests exist', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [] } as AxiosResponse)
    renderPage()

    expect(
      await screen.findByText('You have not submitted any regularization requests.')
    ).toBeInTheDocument()
  })

  it('validates that a time and reason are provided', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockResolvedValue({ data: [] } as AxiosResponse)
    renderPage()

    await screen.findByText('My requests')
    await user.click(screen.getByRole('button', { name: 'Submit request' }))

    expect(
      await screen.findByText('Provide a requested check-in, check-out, or both')
    ).toBeInTheDocument()
    expect(
      screen.getByText('Reason must be at least 5 characters')
    ).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()
  })

  it('submits a valid request and refreshes the list', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockResolvedValue({ data: [] } as AxiosResponse)
    renderPage()

    await screen.findByText('My requests')
    fireEvent.change(screen.getByLabelText('Requested check-in'), {
      target: { value: '2026-12-01T09:00' },
    })
    await user.type(
      screen.getByLabelText('Reason'),
      'Biometric device was offline'
    )
    await user.click(screen.getByRole('button', { name: 'Submit request' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/attendance/regularization', {
        attendanceDate: expect.any(String),
        requestedCheckIn: '2026-12-01T09:00',
        requestedCheckOut: null,
        reason: 'Biometric device was offline',
      })
    )
    expect(
      await screen.findByText('Regularization request submitted for review.')
    ).toBeInTheDocument()
  })

  it('cancels a pending request after confirmation', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockResolvedValue({
      data: { ...pendingRequest, status: 'CANCELLED' },
    } as AxiosResponse)
    renderPage()

    expect(await screen.findByText('Forgot to punch out')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Cancel' }))
    await user.click(
      within(screen.getByRole('alertdialog')).getByRole('button', { name: 'Cancel request' })
    )

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        '/attendance/regularization/request-1/cancel'
      )
    )
    expect(
      await screen.findByText('Regularization request cancelled.')
    ).toBeInTheDocument()
  })

  it('shows an error state when the list cannot be loaded', async () => {
    vi.mocked(api.get).mockRejectedValue(new Error('boom'))
    renderPage()

    expect(await screen.findByText('boom')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument()
  })

  it('denies access without the self-create permission', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
