import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { EmployeesPage } from './EmployeesPage'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { EmployeeSummary } from '../../types/employee'
import type { Department } from '../../types/org'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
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

const employee: EmployeeSummary = {
  employeeId: 'employee-1',
  employeeCode: 'VRE-0001',
  firstName: 'Asha',
  middleName: null,
  lastName: 'Rao',
  officialEmail: 'asha@acme.example',
  dateOfJoining: '2026-01-05',
  departmentId: 'department-1',
  departmentName: 'Engineering',
  designationId: 'designation-1',
  designationName: 'Software Engineer',
  workLocationId: null,
  workLocationName: null,
  branchId: null,
  branchName: null,
  reportingManagerId: null,
  reportingManagerName: null,
  employmentStatus: 'ACTIVE',
  profilePhotoUrl: null,
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

const department: Department = {
  departmentId: 'department-1',
  departmentCode: 'ENG',
  departmentName: 'Engineering',
  parentDepartmentId: null,
  parentDepartmentName: null,
  description: null,
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

function employeesPage(content: EmployeeSummary[]): PageResponse<EmployeeSummary> {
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
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <EmployeesPage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('EmployeesPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['EMPLOYEE_READ', 'EMPLOYEE_WRITE']
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/employees') {
        return Promise.resolve({ data: employeesPage([employee]) } as AxiosResponse)
      }
      if (url === '/org/departments') {
        return Promise.resolve({
          data: {
            content: [department],
            page: 0,
            size: 1,
            totalElements: 1,
            totalPages: 1,
          },
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`Unexpected request: ${url}`))
    })
  })

  it('lists employees without exposing private summary fields', async () => {
    renderPage()

    expect(await screen.findByText('Asha Rao')).toBeInTheDocument()
    expect(screen.getByText(/VRE-0001/)).toBeInTheDocument()
    expect(screen.getByText('Software Engineer')).toBeInTheDocument()
    expect(screen.getByText('Active')).toBeInTheDocument()
    expect(screen.queryByText('asha.personal@example.com')).not.toBeInTheDocument()
    expect(screen.queryByText('Date of birth')).not.toBeInTheDocument()
  })

  it('shows the create action for writers', async () => {
    renderPage()

    expect(await screen.findByRole('link', { name: 'New employee' })).toBeInTheDocument()
  })

  it('hides the create action for read-only users', async () => {
    authState.permissions = ['EMPLOYEE_READ']
    renderPage()

    expect(await screen.findByText('Asha Rao')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'New employee' })).not.toBeInTheDocument()
  })

  it('shows an empty state', async () => {
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/employees') {
        return Promise.resolve({ data: employeesPage([]) } as AxiosResponse)
      }
      return Promise.resolve({
        data: { content: [], page: 0, size: 0, totalElements: 0, totalPages: 0 },
      } as AxiosResponse)
    })
    renderPage()

    expect(await screen.findByText('No employees found.')).toBeInTheDocument()
  })
})
