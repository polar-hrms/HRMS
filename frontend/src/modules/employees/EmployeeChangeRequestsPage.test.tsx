import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { EmployeeChangeRequestsPage } from './EmployeeChangeRequestsPage'
import {
  approveChangeRequest,
  fetchChangeRequestQueue,
  rejectChangeRequest,
} from './changeRequestsApi'
import type { EmployeeChangeRequest } from './changeRequestsApi'

vi.mock('./changeRequestsApi', () => ({
  fetchChangeRequestQueue: vi.fn(),
  approveChangeRequest: vi.fn(),
  rejectChangeRequest: vi.fn(),
}))

const pendingRequest: EmployeeChangeRequest = {
  changeRequestId: 'change-1',
  employeeId: 'employee-1',
  employeeCode: 'EMP-001',
  employeeName: 'Eli Employee',
  requestedBy: 'employee-1',
  fieldName: 'phone',
  oldValue: '9999999999',
  newValue: '8888888888',
  reason: 'New number',
  supportingDocumentId: null,
  status: 'PENDING',
  reviewedBy: null,
  reviewedAt: null,
  reviewRemarks: null,
  createdAt: '2026-12-01T09:00:00Z',
  updatedAt: '2026-12-01T09:00:00Z',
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
          <EmployeeChangeRequestsPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('EmployeeChangeRequestsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(fetchChangeRequestQueue).mockResolvedValue([pendingRequest])
    vi.mocked(approveChangeRequest).mockResolvedValue({
      ...pendingRequest,
      status: 'APPROVED',
    })
    vi.mocked(rejectChangeRequest).mockResolvedValue({
      ...pendingRequest,
      status: 'REJECTED',
    })
  })

  it('refreshes sidebar approval counts after approve and reject', async () => {
    const invalidateSpy = vi.spyOn(QueryClient.prototype, 'invalidateQueries')
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Eli Employee')
    await user.click(screen.getByRole('button', { name: 'Approve' }))
    await waitFor(() =>
      expect(approveChangeRequest).toHaveBeenCalledWith(
        'change-1',
        'Approved in change request queue',
      ),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockClear()

    await user.click(screen.getByRole('button', { name: 'Reject' }))
    await waitFor(() =>
      expect(rejectChangeRequest).toHaveBeenCalledWith(
        'change-1',
        'Rejected in change request queue',
      ),
    )
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'admin'] })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['dashboard', 'manager'] })
    invalidateSpy.mockRestore()
  })
})
