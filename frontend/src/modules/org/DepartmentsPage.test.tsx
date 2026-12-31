import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { DepartmentsPage } from './DepartmentsPage'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { Department } from '../../types/org'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    patch: vi.fn(),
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
      roles: ['TENANT_ADMIN'],
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

const engineering: Department = {
  departmentId: 'department-1',
  departmentCode: 'ENG',
  departmentName: 'Engineering',
  parentDepartmentId: null,
  parentDepartmentName: null,
  description: 'Product engineering',
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

function page(content: Department[]): PageResponse<Department> {
  return {
    content,
    page: 0,
    size: content.length,
    totalElements: content.length,
    totalPages: content.length === 0 ? 0 : 1,
  }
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
      <DepartmentsPage />
    </QueryClientProvider>
    </ToastProvider>
  )
}

describe('DepartmentsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ORG_DEPARTMENT_READ', 'ORG_DEPARTMENT_WRITE']
    vi.mocked(api.get).mockResolvedValue({ data: page([engineering]) } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({ data: engineering } as AxiosResponse)
    vi.mocked(api.patch).mockResolvedValue({ data: engineering } as AxiosResponse)
  })

  it('lists departments and shows write actions for writers', async () => {
    renderPage()

    expect(await screen.findByText('Engineering')).toBeInTheDocument()
    expect(screen.getByText('ENG')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'New department' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Deactivate' })).toBeInTheDocument()
  })

  it('hides write actions for read-only users', async () => {
    authState.permissions = ['ORG_DEPARTMENT_READ']
    renderPage()

    expect(await screen.findByText('Engineering')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'New department' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument()
  })

  it('creates a department through the inline form', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Engineering')
    await user.click(screen.getByRole('button', { name: 'New department' }))
    await user.type(screen.getByLabelText('Department code *'), 'OPS')
    await user.type(screen.getByLabelText('Department name *'), 'Operations')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/org/departments', {
        departmentCode: 'OPS',
        departmentName: 'Operations',
        parentDepartmentId: null,
        description: null,
      })
    })
  })

  it('deactivates a department', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByText('Engineering')
    await user.click(screen.getByRole('button', { name: 'Deactivate' }))

    await waitFor(() => {
      expect(api.patch).toHaveBeenCalledWith('/org/departments/department-1/status', {
        status: 'INACTIVE',
      })
    })
  })

  it('shows an empty state when no departments exist', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: page([]) } as AxiosResponse)
    renderPage()

    expect(await screen.findByText('No departments found.')).toBeInTheDocument()
  })
})
