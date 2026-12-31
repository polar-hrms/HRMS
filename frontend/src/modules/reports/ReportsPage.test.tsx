import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ReportsPage } from './ReportsPage'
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

const catalogue = [
  {
    code: 'HEADCOUNT',
    title: 'Headcount',
    description: 'Employee master list.',
    category: 'People',
  },
]

const report = {
  code: 'HEADCOUNT',
  title: 'Headcount',
  description: 'Employee master list.',
  from: '2026-11-24',
  to: '2026-12-24',
  columns: [
    { key: 'employeeCode', label: 'Employee code', type: 'string' },
    { key: 'employeeName', label: 'Employee', type: 'string' },
  ],
  content: [{ employeeCode: 'EMP-001', employeeName: 'Asha Rao' }],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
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
          <ReportsPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

describe('ReportsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['EMPLOYEE_READ']
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/reports') {
        return Promise.resolve({ data: catalogue } as AxiosResponse)
      }
      if (url === '/reports/HEADCOUNT') {
        return Promise.resolve({ data: report } as AxiosResponse)
      }
      if (url === '/reports/HEADCOUNT/export') {
        return Promise.resolve({
          data: new Blob(['employeeCode,employeeName\nEMP-001,Asha Rao\n']),
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected url ${url}`))
    })
  })

  it('shows the catalogue and renders the selected report rows', async () => {
    renderPage()
    expect(await screen.findByRole('button', { name: /Headcount/i })).toBeInTheDocument()
    expect(await screen.findByText('Asha Rao')).toBeInTheDocument()
    expect(screen.getByText('EMP-001')).toBeInTheDocument()
    expect(screen.getByText(/1 rows/)).toBeInTheDocument()
  })

  it('exports the selected report as CSV', async () => {
    const createObjectURL = vi.fn(() => 'blob:report')
    const revokeObjectURL = vi.fn()
    Object.assign(URL, { createObjectURL, revokeObjectURL })
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    const user = userEvent.setup()
    renderPage()
    await screen.findByText('Asha Rao')
    await user.click(screen.getByRole('button', { name: 'Export CSV' }))
    await waitFor(() => {
      expect(api.get).toHaveBeenCalledWith(
        '/reports/HEADCOUNT/export',
        expect.objectContaining({
          params: expect.objectContaining({ format: 'csv' }),
          responseType: 'blob',
        })
      )
    })
    expect(click).toHaveBeenCalled()
    click.mockRestore()
  })

  it('denies access when the user has no report permission', () => {
    authState.permissions = []
    renderPage()
    expect(screen.getByRole('alert')).toHaveTextContent(
      'You do not have permission to view reports.'
    )
  })
})
