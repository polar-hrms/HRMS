import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AuditLogPage, PlatformAuditPage } from './AuditLogPage'
import { api } from '../../services/api'
import type { AuditEventPage } from './types'

const authState = {
  permissions: ['AUDIT_LOG_READ'] as string[],
  roles: ['HR_ADMIN'] as string[],
}

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'hr@example.com',
      fullName: 'Hana Hr',
      roles: authState.roles,
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const page: AuditEventPage = {
  content: [
    {
      auditId: 'audit-1',
      tenantId: 'tenant-1',
      actorUserId: 'user-1',
      actorType: 'USER',
      action: 'LEAVE_APPROVED',
      entityType: 'LEAVE_REQUEST',
      entityId: 'request-1',
      requestId: 'req-1',
      ipAddress: '203.0.113.5',
      userAgent: 'vitest',
      safeMetadata: { employeeId: 'employee-1' },
      occurredAt: '2026-12-06T09:00:00Z',
    },
  ],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
}

function renderPage(platform = false) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        {platform ? <PlatformAuditPage /> : <AuditLogPage />}
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('AuditLogPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['AUDIT_LOG_READ']
    authState.roles = ['HR_ADMIN']
  })

  it('renders audit events', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: page } as AxiosResponse)
    renderPage()

    expect(await screen.findByText('LEAVE_APPROVED')).toBeInTheDocument()
    expect(screen.getByText('LEAVE_REQUEST')).toBeInTheDocument()
    expect(screen.getByText('req-1')).toBeInTheDocument()
  })

  it('sends the action filter to the API', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: page } as AxiosResponse)
    renderPage()

    await screen.findByText('LEAVE_APPROVED')
    fireEvent.change(screen.getByLabelText('Action'), {
      target: { value: 'LEAVE_APPROVED' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Apply filters' }))

    await waitFor(() => {
      expect(vi.mocked(api.get)).toHaveBeenLastCalledWith('/audit/events', {
        params: expect.objectContaining({ action: 'LEAVE_APPROVED', page: 0, size: 20 }),
      })
    })
  })

  it('renders the empty state', async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: { ...page, content: [], totalElements: 0, totalPages: 0 },
    } as AxiosResponse)
    renderPage()

    expect(
      await screen.findByText('No audit events match these filters.')
    ).toBeInTheDocument()
  })

  it('downloads the filtered audit log as CSV', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:audit')
    URL.revokeObjectURL = vi.fn()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/audit/events/export') {
        return Promise.resolve({
          data: new Blob(['auditId,action\n'], { type: 'text/csv' }),
        } as AxiosResponse)
      }
      return Promise.resolve({ data: page } as AxiosResponse)
    })
    renderPage()
    await screen.findByText('LEAVE_APPROVED')
    fireEvent.change(screen.getByLabelText('Action'), {
      target: { value: 'LEAVE_APPROVED' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Apply filters' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Export CSV' }))

    await waitFor(() =>
      expect(api.get).toHaveBeenCalledWith('/audit/events/export', {
        params: expect.objectContaining({ action: 'LEAVE_APPROVED' }),
        responseType: 'blob',
      })
    )
  })

  it('downloads the filtered platform audit log as CSV', async () => {
    authState.permissions = []
    authState.roles = ['PLATFORM_ADMIN']
    URL.createObjectURL = vi.fn(() => 'blob:platform-audit')
    URL.revokeObjectURL = vi.fn()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/platform/audit/events/export') {
        return Promise.resolve({
          data: new Blob(['auditId,action\n'], { type: 'text/csv' }),
        } as AxiosResponse)
      }
      return Promise.resolve({ data: page } as AxiosResponse)
    })
    renderPage(true)
    await screen.findByText('LEAVE_APPROVED')
    fireEvent.click(await screen.findByRole('button', { name: 'Export CSV' }))

    await waitFor(() =>
      expect(api.get).toHaveBeenCalledWith('/platform/audit/events/export', {
        params: expect.objectContaining({}),
        responseType: 'blob',
      })
    )
  })

  it('renders a permission-denied state', async () => {
    authState.permissions = []
    renderPage()

    expect(
      await screen.findByText('You do not have permission to view the audit log.')
    ).toBeInTheDocument()
    expect(api.get).not.toHaveBeenCalled()
  })
})
