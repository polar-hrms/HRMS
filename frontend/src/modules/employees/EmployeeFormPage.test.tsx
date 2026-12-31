import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { EmployeeFormPage } from './EmployeeFormPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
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
      permissions: ['EMPLOYEE_READ', 'EMPLOYEE_WRITE'],
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/dashboard/employees/new']}>
        <Routes>
          <Route path="/dashboard/employees/new" element={<EmployeeFormPage />} />
          <Route path="/dashboard/employees/:employeeId" element={<div>Employee saved</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('EmployeeFormPage labour-code category', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/org/employee-categories') {
        return Promise.resolve({
          data: [
            {
              employeeCategoryId: 'cat-2',
              categoryCode: 'APPRENTICE',
              categoryName: 'Apprentice',
              description: null,
              isDefault: false,
              active: true,
              createdAt: '2026-01-01T00:00:00Z',
              updatedAt: '2026-01-01T00:00:00Z',
            },
          ],
        } as AxiosResponse)
      }
      if (url === '/org/custom-fields') {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      if (url.startsWith('/platform/')) {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.resolve({
        data: { content: [], totalElements: 0, totalPages: 0, page: 0, size: 100 },
      } as AxiosResponse)
    })
    vi.mocked(api.post).mockResolvedValue({
      data: { employeeId: 'emp-1' },
    } as AxiosResponse)
  })

  it('sends the selected employee category with the create request', async () => {
    const user = userEvent.setup()
    renderPage()

    expect(await screen.findByText('Create employee')).toBeInTheDocument()
    await user.type(screen.getByLabelText(/First name/), 'Asha')
    await user.type(screen.getByLabelText(/Last name/), 'Rao')
    await user.type(screen.getByLabelText(/Official email/), 'asha@example.com')
    await waitFor(() => {
      expect(
        screen.getByRole('option', { name: 'APPRENTICE · Apprentice' }),
      ).toBeInTheDocument()
    })
    await user.selectOptions(screen.getByLabelText('Employee category'), 'cat-2')
    await user.click(screen.getByRole('button', { name: 'Create employee' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/employees',
        expect.objectContaining({
          firstName: 'Asha',
          lastName: 'Rao',
          officialEmail: 'asha@example.com',
          employeeCategoryId: 'cat-2',
        }),
      )
    })
  })
})
