import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApprovalInboxPage } from './ApprovalInboxPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ApprovalInboxPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('ApprovalInboxPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockResolvedValue({
      data: {
        items: [
          {
            type: 'LEAVE',
            recordId: 'leave-1',
            employeeId: 'emp-1',
            employeeCode: 'POL-0002',
            employeeName: 'Eli Employee',
            title: 'Leave request',
            summary: 'Casual Leave - 1 day(s)',
            fromDate: '2026-12-28',
            toDate: '2026-12-28',
            status: 'PENDING',
            submittedAt: '2026-12-24T09:00:00Z',
            deepLink: '/dashboard/leave/approvals',
          },
        ],
        total: 1,
        page: 0,
        size: 20,
        totalPages: 1,
        counts: { leave: 1, regularization: 0, overtime: 0, shiftSwap: 0, total: 1 },
      },
    } as AxiosResponse)
  })

  it('lists pending approvals and exposes review links', async () => {
    renderPage()
    expect(await screen.findByText('Eli Employee')).toBeInTheDocument()
    expect(screen.getByText('Leave request')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Review' })).toHaveAttribute(
      'href',
      '/dashboard/leave/approvals',
    )
    expect(api.get).toHaveBeenCalledWith('/approvals/pending', {
      params: { type: undefined, page: 0, size: 20, sort: 'submittedAt', direction: 'desc' },
    })
  })
})
