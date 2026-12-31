import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../../components/ui/Toast'
import { ErasureRequestsPage } from './ErasureRequestsPage'
import { api } from '../../services/api'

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
  roles: [] as string[],
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'user@example.com',
      fullName: 'Test User',
      roles: authState.roles,
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    verifyMfaLogin: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

const baseRequest = {
  requestId: 'erasure-1',
  employeeId: 'employee-1',
  requestedBy: 'user-1',
  requestedForSelf: true,
  reason: 'Please erase my personal data',
  status: 'REQUESTED' as const,
  legalHold: false,
  legalHoldReason: null,
  reviewedBy: null,
  reviewedAt: null,
  decisionRemarks: null,
  executedBy: null,
  executedAt: null,
  completionReport: null,
  createdAt: '2026-01-02T10:00:00Z',
  decisions: [],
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
          <ErasureRequestsPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('ErasureRequestsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['EMPLOYEE_READ_SELF']
    authState.roles = ['EMPLOYEE']
  })

  it('lets a data principal submit a self erasure request', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockResolvedValue({ data: [] } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({ data: baseRequest } as AxiosResponse)

    renderPage()

    expect(await screen.findByText('No erasure requests yet.')).toBeInTheDocument()
    await user.type(
      screen.getByPlaceholderText('Describe the erasure request'),
      'Please erase my personal data',
    )
    await user.click(screen.getByRole('button', { name: 'Submit erasure request' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/privacy/erasure-requests', {
        reason: 'Please erase my personal data',
      })
    })
    expect(await screen.findByText('Erasure request submitted')).toBeInTheDocument()
  })

  it('refreshes sidebar approval counts after erasure approve, reject and execute', async () => {
    const invalidateSpy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    const user = userEvent.setup()
    authState.permissions = ['PRIVACY_ERASURE_MANAGE']
    authState.roles = ['TENANT_ADMIN']
    const approved = {
      ...baseRequest,
      requestId: 'erasure-3',
      status: 'APPROVED' as const,
    }
    vi.mocked(api.get).mockResolvedValue({
      data: [
        { ...baseRequest, requestId: 'erasure-approve' },
        { ...baseRequest, requestId: 'erasure-reject' },
        approved,
      ],
    } as AxiosResponse)
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url.endsWith('/approve')) {
        return Promise.resolve({
          data: { ...baseRequest, status: 'APPROVED' },
        } as AxiosResponse)
      }
      if (url.endsWith('/reject')) {
        return Promise.resolve({
          data: { ...baseRequest, status: 'REJECTED' },
        } as AxiosResponse)
      }
      return Promise.resolve({
        data: { ...baseRequest, status: 'COMPLETED' },
      } as AxiosResponse)
    })

    renderPage()
    await screen.findByText('Dry run')

    const approveButtons = screen.getAllByRole('button', { name: 'Approve' })
    await user.click(approveButtons[0]!)
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        '/privacy/erasure-requests/erasure-approve/approve',
        expect.objectContaining({ legalHold: false }),
      ),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockClear()

    const rejectButtons = screen.getAllByRole('button', { name: 'Reject' })
    await user.click(rejectButtons[1]!)
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        '/privacy/erasure-requests/erasure-reject/reject',
        expect.objectContaining({ remarks: undefined }),
      ),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockClear()

    await user.click(screen.getByRole('button', { name: /Execute erasure/ }))
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        '/privacy/erasure-requests/erasure-3/execute',
      ),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockRestore()
  })

  it('shows the privacy officer queue with approve, dry-run and execute actions', async () => {
    const user = userEvent.setup()
    authState.permissions = ['PRIVACY_ERASURE_MANAGE']
    authState.roles = ['TENANT_ADMIN']
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/privacy/erasure-requests') {
        return Promise.resolve({
          data: [
            baseRequest,
            {
              ...baseRequest,
              requestId: 'erasure-2',
              status: 'APPROVED',
              requestedBy: 'user-2',
              decisions: [
                {
                  decisionId: 'decision-1',
                  actorUserId: 'reviewer-1',
                  decision: 'APPROVED',
                  remarks: 'Verified',
                  legalHold: false,
                  legalHoldReason: null,
                  decidedAt: '2026-01-03T10:00:00Z',
                },
              ],
            },
          ],
        } as AxiosResponse)
      }
      if (url === '/privacy/erasure-requests/erasure-2/dry-run') {
        return Promise.resolve({
          data: {
            requestId: 'erasure-2',
            employeeId: 'employee-1',
            anonymisationPlan: { employeeProfiles: 1, addresses: 1 },
            retainedExceptions: ['statutoryIds: retained'],
          },
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    vi.mocked(api.post).mockResolvedValue({
      data: { ...baseRequest, status: 'APPROVED' },
    } as AxiosResponse)

    renderPage()

    expect(await screen.findByText('Dry run')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Approve' })).toBeInTheDocument()
    expect(screen.getByText(/reviewer-1/)).toBeInTheDocument()
    expect(screen.getByText(/Verified/)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Approve' }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/privacy/erasure-requests/erasure-1/approve',
        expect.objectContaining({ legalHold: false }),
      )
    })

    await user.click(screen.getByRole('button', { name: 'Dry run' }))
    expect(await screen.findByText(/Dry-run plan/)).toBeInTheDocument()
    expect(screen.getByText(/statutoryIds: retained/)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: /Execute erasure/ }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/privacy/erasure-requests/erasure-2/execute')
    })
  })
})
