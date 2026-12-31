import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { EmployeeDetailPage } from './EmployeeDetailPage'
import { api } from '../../services/api'
import type { EmployeeDetail, EmployeeHistoryEntry } from '../../types/employee'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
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

const employee: EmployeeDetail = {
  employeeId: 'employee-1',
  employeeCode: 'VRE-0001',
  firstName: 'Asha',
  middleName: null,
  lastName: 'Rao',
  dateOfBirth: '1998-04-12',
  gender: 'FEMALE',
  genderId: null,
  genderCode: null,
  genderName: null,
  maritalStatusId: null,
  maritalStatusCode: null,
  maritalStatusName: null,
  personalEmail: 'asha.personal@example.com',
  officialEmail: 'asha@acme.example',
  tenantUserId: null,
  provisioned: false,
  contactNumber: '+91 90000 11111',
  dateOfJoining: '2026-01-05',
  departmentId: 'department-1',
  departmentName: 'Engineering',
  designationId: 'designation-1',
  designationName: 'Software Engineer',
  reportingManagerId: null,
  reportingManagerName: null,
  employmentTypeId: null,
  employmentTypeName: null,
  workLocationId: null,
  workLocationName: null,
  branchId: null,
  branchName: null,
  employmentStatus: 'ACTIVE',
  qualification: 'B.E. Computer Science',
  workExperienceYears: 4.5,
  profilePhotoUrl: null,
  active: true,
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
      <MemoryRouter initialEntries={['/dashboard/employees/employee-1']}>
        <Routes>
          <Route path="/dashboard/employees/:employeeId" element={<EmployeeDetailPage />} />
          <Route path="/dashboard/employees" element={<div>Employee list</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
    </ToastProvider>
  )
}

describe('EmployeeDetailPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = [
      'EMPLOYEE_READ',
      'EMPLOYEE_WRITE',
      'EMPLOYEE_STATUS_WRITE',
    ]
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/employees/employee-1') {
        return Promise.resolve({ data: employee } as AxiosResponse)
      }
      if (url.endsWith('/data-export')) {
        return Promise.resolve({ data: { exports: [] } } as AxiosResponse)
      }
      if (
        url.endsWith('/addresses') ||
        url.endsWith('/contacts') ||
        url.endsWith('/documents') ||
        url.endsWith('/history')
      ) {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })
  })

  it('renders detail fields and management actions', async () => {
    renderPage()

    expect(await screen.findByRole('heading', { level: 1, name: 'Asha Rao' })).toBeInTheDocument()
    expect(screen.getByText('asha.personal@example.com')).toBeInTheDocument()
    expect(screen.getByText('B.E. Computer Science')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Edit employee' })).toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Delete employee' })
    ).not.toBeInTheDocument()
    expect(screen.getByLabelText('Change employment status')).toBeInTheDocument()
    expect(await screen.findByText('No addresses recorded.')).toBeInTheDocument()
    expect(await screen.findByText('No contacts recorded.')).toBeInTheDocument()
    expect(await screen.findByText('No documents recorded.')).toBeInTheDocument()
  })

  it('shows Delete employee only for inactive or terminated employees', async () => {
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/employees/employee-1') {
        return Promise.resolve({
          data: { ...employee, employmentStatus: 'INACTIVE' },
        } as AxiosResponse)
      }
      if (url.endsWith('/data-export')) {
        return Promise.resolve({ data: { exports: [] } } as AxiosResponse)
      }
      if (
        url.endsWith('/addresses') ||
        url.endsWith('/contacts') ||
        url.endsWith('/documents') ||
        url.endsWith('/history')
      ) {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })
    renderPage()

    expect(await screen.findByRole('heading', { level: 1, name: 'Asha Rao' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Delete employee' })).toBeInTheDocument()
  })

  it('changes the employment status through the allowed transition', async () => {
    const user = userEvent.setup()
    vi.mocked(api.patch).mockResolvedValue({
      data: { ...employee, employmentStatus: 'INACTIVE' },
    } as AxiosResponse)
    renderPage()

    const select = await screen.findByLabelText('Change employment status')
    await user.selectOptions(select, 'INACTIVE')
    await user.click(screen.getByRole('button', { name: 'Update status' }))

    await waitFor(() => {
      expect(api.patch).toHaveBeenCalledWith('/employees/employee-1/status', {
        employmentStatus: 'INACTIVE',
      })
    })
    expect(
      await screen.findByText('Employment status updated to INACTIVE.')
    ).toBeInTheDocument()
  })

  it('shows a read-only history timeline', async () => {
    const user = userEvent.setup()
    const history: EmployeeHistoryEntry[] = [
      {
        employeeHistoryId: 'history-1',
        employeeId: 'employee-1',
        changeType: 'DEPARTMENT',
        oldValue: {
          departmentId: 'department-1',
          departmentName: 'Engineering',
        },
        newValue: {
          departmentId: 'department-2',
          departmentName: 'Product',
        },
        effectiveFrom: '2026-02-01T10:00:00Z',
        changedBy: 'user-12345678',
        changeReason: null,
      },
    ]
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/employees/employee-1') {
        return Promise.resolve({ data: employee } as AxiosResponse)
      }
      if (url === '/employees/employee-1/history') {
        return Promise.resolve({ data: history } as AxiosResponse)
      }
      if (url.endsWith('/addresses') || url.endsWith('/contacts') || url.endsWith('/documents')) {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })
    renderPage()

    expect(await screen.findByRole('heading', { level: 1, name: 'Asha Rao' })).toBeInTheDocument()
    await user.click(screen.getByRole('tab', { name: 'History' }))

    expect(await screen.findByText('Department')).toBeInTheDocument()
    expect(screen.getByText('Engineering')).toBeInTheDocument()
    expect(screen.getByText('Product')).toBeInTheDocument()
    expect(screen.getByText(/Changed by/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Add' })).not.toBeInTheDocument()
  })

  it('does not render management actions for read-only users', async () => {
    authState.permissions = ['EMPLOYEE_READ']
    renderPage()

    expect(await screen.findByRole('heading', { level: 1, name: 'Asha Rao' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Edit employee' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Delete employee' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Change employment status')).not.toBeInTheDocument()
  })
})
