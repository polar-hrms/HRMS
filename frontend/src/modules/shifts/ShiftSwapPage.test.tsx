import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ShiftSwapPage } from './ShiftSwapPage'
import {
  cancelShiftSwap,
  createShiftSwap,
  fetchMyShift,
  fetchShiftSwaps,
  recordShiftSwapConsent,
  reviewShiftSwap,
} from './api'
import { fetchEmployees } from '../employees/api'
import type { ShiftSwap } from './types'

vi.mock('./api', () => ({
  fetchShiftSwaps: vi.fn(),
  createShiftSwap: vi.fn(),
  cancelShiftSwap: vi.fn(),
  fetchMyShift: vi.fn(),
  recordShiftSwapConsent: vi.fn(),
  reviewShiftSwap: vi.fn(),
}))

vi.mock('../employees/api', () => ({
  fetchEmployees: vi.fn(),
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
      email: 'manager@example.com',
      fullName: 'Mira Manager',
      roles: ['MANAGER'],
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

function swap(overrides: Partial<ShiftSwap>): ShiftSwap {
  return {
    swapRequestId: 'swap-1',
    requesterId: 'emp-1',
    requesterCode: 'EMP-001',
    requesterName: 'Rae Requester',
    targetEmployeeId: 'emp-2',
    targetCode: 'EMP-002',
    targetName: 'Tara Target',
    requesterAssignmentId: null,
    targetAssignmentId: null,
    swapDate: '2026-12-10',
    reason: 'Family event',
    status: 'PENDING',
    requestedAt: '2026-12-01T09:00:00Z',
    reviewedBy: null,
    reviewedAt: null,
    reviewRemarks: null,
    consentStatus: 'ACCEPTED',
    consentRecordedBy: null,
    consentRecordedAt: null,
    consentRemarks: null,
    ...overrides,
  }
}

const swaps: ShiftSwap[] = [
  swap({ swapRequestId: 'swap-review' }),
  swap({
    swapRequestId: 'swap-consent',
    targetEmployeeId: 'emp-me',
    targetName: 'Mira Manager',
    targetCode: 'EMP-ME',
    status: 'AWAITING_TARGET_CONSENT',
    consentStatus: 'PENDING',
  }),
  swap({
    swapRequestId: 'swap-cancel',
    requesterId: 'emp-me',
    requesterName: 'Mira Manager',
    requesterCode: 'EMP-ME',
    status: 'PENDING',
    consentStatus: 'PENDING',
  }),
]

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
          <ShiftSwapPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('ShiftSwapPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['SHIFT_SWAP_CREATE', 'SHIFT_SWAP_REVIEW']
    vi.mocked(fetchShiftSwaps).mockResolvedValue(swaps)
    vi.mocked(fetchEmployees).mockResolvedValue({
      content: [],
      page: 0,
      size: 200,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(fetchMyShift).mockResolvedValue({
      employeeId: 'emp-me',
      employeeCode: 'EMP-ME',
      employeeName: 'Mira Manager',
      current: null,
      history: [],
    })
    vi.mocked(reviewShiftSwap).mockResolvedValue(swaps[0]!)
    vi.mocked(recordShiftSwapConsent).mockResolvedValue(swaps[1]!)
    vi.mocked(cancelShiftSwap).mockResolvedValue(swaps[2]!)
    vi.mocked(createShiftSwap).mockResolvedValue(swaps[0]!)
  })

  it('refreshes sidebar approval counts after approve, reject, accept, decline and cancel', async () => {
    const invalidateSpy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    const user = userEvent.setup()
    renderPage()

    await screen.findAllByText('Rae Requester (EMP-001)')

    const expectRefresh = () => {
      expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
      expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    }

    await user.click(screen.getByRole('button', { name: 'Approve' }))
    await waitFor(() =>
      expect(reviewShiftSwap).toHaveBeenCalledWith('swap-review', 'approve'),
    )
    expectRefresh()
    invalidateSpy.mockClear()

    await user.click(screen.getByRole('button', { name: 'Reject' }))
    await waitFor(() =>
      expect(reviewShiftSwap).toHaveBeenCalledWith('swap-review', 'reject'),
    )
    expectRefresh()
    invalidateSpy.mockClear()

    await user.click(screen.getByRole('button', { name: 'Accept' }))
    await waitFor(() =>
      expect(recordShiftSwapConsent).toHaveBeenCalledWith('swap-consent', 'accept'),
    )
    expectRefresh()
    invalidateSpy.mockClear()

    await user.click(screen.getByRole('button', { name: 'Decline' }))
    await waitFor(() =>
      expect(recordShiftSwapConsent).toHaveBeenCalledWith('swap-consent', 'decline'),
    )
    expectRefresh()
    invalidateSpy.mockClear()

    await user.click(screen.getByRole('button', { name: 'Cancel' }))
    await waitFor(() => expect(cancelShiftSwap).toHaveBeenCalledWith('swap-cancel'))
    expectRefresh()
    invalidateSpy.mockRestore()
  })
})
