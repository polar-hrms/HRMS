import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LeaveTypesPage } from './LeaveTypesPage'
import { api } from '../../services/api'
import type { LeaveType } from './types'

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

const casualLeave: LeaveType = {
  leaveTypeId: 'type-1',
  leaveTypeCode: 'CL',
  leaveTypeName: 'Casual Leave',
  paid: true,
  description: 'Short personal leave',
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

const sickLeave: LeaveType = {
  leaveTypeId: 'type-2',
  leaveTypeCode: 'SL',
  leaveTypeName: 'Sick Leave',
  paid: true,
  description: null,
  active: false,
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
        <LeaveTypesPage />
      </MemoryRouter>
    </QueryClientProvider>
    </ToastProvider>
  )
}

describe('LeaveTypesPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['LEAVE_TYPE_READ', 'LEAVE_TYPE_WRITE']
    vi.mocked(api.get).mockResolvedValue({
      data: [casualLeave, sickLeave],
    } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({
      data: casualLeave,
    } as AxiosResponse)
    vi.mocked(api.put).mockResolvedValue({
      data: casualLeave,
    } as AxiosResponse)
    vi.mocked(api.delete).mockResolvedValue({ data: undefined } as AxiosResponse)
  })

  it('lists configured leave types with paid and status flags', async () => {
    renderPage()

    const casualRow = (await screen.findByText('Casual Leave')).closest('tr')
    const sickRow = screen.getByText('Sick Leave').closest('tr')
    expect(casualRow).not.toBeNull()
    expect(sickRow).not.toBeNull()
    expect(within(casualRow!).getByText('Paid')).toBeInTheDocument()
    expect(within(sickRow!).getByText('Paid')).toBeInTheDocument()
    expect(within(casualRow!).getByText('Active')).toBeInTheDocument()
    expect(within(sickRow!).getByText('Inactive')).toBeInTheDocument()
  })

  it('creates a new leave type', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Casual Leave')
    await user.type(screen.getByLabelText('Code'), 'EL')
    await user.type(screen.getByLabelText('Name'), 'Earned Leave')
    await user.click(screen.getByRole('button', { name: 'Create leave type' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/leave/types', {
        leaveTypeCode: 'EL',
        leaveTypeName: 'Earned Leave',
        paid: true,
        description: null,
        active: true,
      })
    )
    expect(await screen.findByText('Leave type created.')).toBeInTheDocument()
  })

  it('edits an existing leave type', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Casual Leave')
    await user.click(screen.getAllByRole('button', { name: 'Edit' })[0]!)
    const nameInput = screen.getByLabelText('Name')
    await user.clear(nameInput)
    await user.type(nameInput, 'Casual Leave Updated')
    await user.click(screen.getByRole('button', { name: 'Save changes' }))

    await waitFor(() =>
      expect(api.put).toHaveBeenCalledWith('/leave/types/type-1', {
        leaveTypeCode: 'CL',
        leaveTypeName: 'Casual Leave Updated',
        paid: true,
        description: 'Short personal leave',
        active: true,
      })
    )
    expect(await screen.findByText('Leave type updated.')).toBeInTheDocument()
  })

  it('deletes a leave type after confirmation', async () => {
    const user = userEvent.setup()
    renderPage()

    const row = (await screen.findByText('Casual Leave')).closest('tr')
    expect(row).not.toBeNull()
    await user.click(within(row!).getByRole('button', { name: 'Delete' }))
    await user.click(
      within(screen.getByRole('alertdialog')).getByRole('button', { name: 'Delete' })
    )

    await waitFor(() =>
      expect(api.delete).toHaveBeenCalledWith('/leave/types/type-1')
    )
    expect(await screen.findByText('Leave type deleted.')).toBeInTheDocument()
  })

  it('hides write controls for read-only users and denies users without read access', async () => {
    authState.permissions = ['LEAVE_TYPE_READ']
    const { unmount } = renderPage()

    await screen.findByText('Casual Leave')
    expect(screen.queryByText('New leave type')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
    unmount()

    authState.permissions = []
    renderPage()
    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
