import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ChangeRequestDialog } from './ChangeRequestDialog'
import { EmployeeChangeRequestsPage } from './EmployeeChangeRequestsPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}))

function renderWithProviders(ui: React.ReactElement) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={queryClient}>{ui}</QueryClientProvider>
    </ToastProvider>
  )
}

const pendingRequest = {
  changeRequestId: 'cr-1',
  employeeId: 'emp-1',
  employeeCode: 'E001',
  employeeName: 'Cara Change',
  requestedBy: 'user-1',
  fieldName: 'personalEmail',
  oldValue: 'old@example.com',
  newValue: 'new@example.com',
  reason: 'Typo',
  supportingDocumentId: null,
  status: 'PENDING',
  reviewedBy: null,
  reviewedAt: null,
  reviewRemarks: null,
  createdAt: '2026-12-01T00:00:00Z',
  updatedAt: '2026-12-01T00:00:00Z',
}

describe('Employee change requests UI', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('submits a profile change request', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockResolvedValue({ data: pendingRequest } as AxiosResponse)
    const onClose = vi.fn()
    renderWithProviders(<ChangeRequestDialog employeeId="emp-1" open onClose={onClose} />)
    await user.type(screen.getByLabelText('New value *'), 'new@example.com')
    await user.type(screen.getByLabelText('Reason'), 'Typo')
    await user.click(screen.getByRole('button', { name: 'Submit request' }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/employees/emp-1/change-requests', {
        fieldName: 'personalEmail',
        newValue: 'new@example.com',
        reason: 'Typo',
      })
    })
    expect(onClose).toHaveBeenCalled()
  })

  it('approves a pending change request from the queue', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockResolvedValue({ data: [pendingRequest] } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({
      data: { ...pendingRequest, status: 'APPROVED' },
    } as AxiosResponse)
    renderWithProviders(<EmployeeChangeRequestsPage />)
    expect(await screen.findByText('new@example.com')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Approve' }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/employee-change-requests/cr-1/approve', {
        remarks: 'Approved in change request queue',
      })
    })
  })
})
