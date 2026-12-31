import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import { RouterProvider, createMemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../components/ui/Toast'
import { api } from '../services/api'
import { routes } from './index'

vi.mock('../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const authState = vi.hoisted(() => ({
  user: null as null | Record<string, unknown>,
}))

vi.mock('../auth/AuthContext', () => ({
  useAuth: () => ({
    user: authState.user,
    status: 'authenticated',
    login: vi.fn(),
    verifyMfaLogin: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

const READ_ONLY_PERMISSIONS = [
  'EMPLOYEE_READ_SELF',
  'ATTENDANCE_POLICY_READ',
  'LEAVE_TYPE_READ',
  'LEAVE_POLICY_READ',
  'LEAVE_REQUEST_SELF_CREATE',
  'ORG_DEPARTMENT_READ',
  'ORG_DIVISION_READ',
  'ORG_TEAM_READ',
  'ORG_JOB_GRADE_READ',
  'ORG_COST_CENTER_READ',
  'ORG_POSITION_READ',
  'ORG_PROFILE_READ',
  'ORG_DESIGNATION_READ',
  'ORG_BRANCH_READ',
  'ORG_WORK_LOCATION_READ',
  'ORG_EMPLOYMENT_TYPE_READ',
]

function user(overrides: Record<string, unknown> = {}) {
  return {
    userId: 'u1',
    tenantId: 't1',
    tenantSlug: 'acme',
    tenantDisplayName: 'Acme Pvt Ltd',
    email: 'user@example.com',
    fullName: 'Test User',
    roles: ['EMPLOYEE'],
    permissions: [],
    emailVerified: true,
    ...overrides,
  }
}

function renderRoute(path: string) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  })
  const router = createMemoryRouter(routes, { initialEntries: [path] })
  const result = render(
    <ToastProvider>
      <QueryClientProvider client={queryClient}>
        <RouterProvider router={router} />
      </QueryClientProvider>
    </ToastProvider>
  )
  return { ...result, router }
}

const CHANGED_ROUTES: Array<[string, string]> = [
  ['/dashboard/attendance/policy', 'Attendance Policy'],
  ['/dashboard/attendance/holidays', 'Holidays'],
  ['/dashboard/leave/types', 'Leave Types'],
  ['/dashboard/leave/policies', 'Leave Policies'],
  ['/dashboard/leave/policies/maternity', 'Statutory Leave'],
  ['/dashboard/leave/policies/policy-1/workflow', 'Leave Policy Workflow'],
  ['/dashboard/leave/encashment', 'Leave Encashment'],
  ['/dashboard/organization/structure', 'Org Masters'],
  ['/dashboard/organization/profile', 'Organization Profile'],
  ['/dashboard/organization/departments', 'Departments'],
  ['/dashboard/organization/designations', 'Designations'],
  ['/dashboard/organization/branches', 'Branches'],
  ['/dashboard/organization/work-locations', 'Work Locations'],
  ['/dashboard/organization/employment-types', 'Employment Types'],
]

describe('sidebar RBAC route guards', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.user = user()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/notifications/unread-count') {
        return Promise.resolve({ data: { unreadCount: 0 } } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
  })

  it.each(CHANGED_ROUTES)(
    'refuses %s without the write permission even with read permissions',
    (path) => {
      authState.user = user({ roles: ['EMPLOYEE'], permissions: READ_ONLY_PERMISSIONS })
      renderRoute(path)

      expect(screen.getByText('Access denied')).toBeInTheDocument()
    }
  )

  it.each([
    '/dashboard/privacy',
    '/dashboard/privacy/erasure',
  ])('redirects %s for PLATFORM_ADMIN to the platform dashboard', async (path) => {
    authState.user = user({
      roles: ['PLATFORM_ADMIN'],
      permissions: [],
      tenantId: null,
      tenantSlug: null,
      tenantDisplayName: null,
    })
    const { router } = renderRoute(path)

    await waitFor(() => {
      expect(router.state.location.pathname).toBe('/dashboard')
    })
    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()
  })

  it('routes a pending platform operator from a deep link to MFA setup', async () => {
    authState.user = user({
      roles: ['PLATFORM_MFA_PENDING'],
      permissions: [],
      tenantId: null,
      tenantSlug: null,
      tenantDisplayName: null,
    })
    vi.mocked(api.post).mockRejectedValue(new Error('enrollment unavailable'))
    const { router } = renderRoute('/dashboard/platform/tenants')

    await waitFor(() => {
      expect(router.state.location.pathname).toBe('/mfa-setup')
    })
    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()
  })

  it('shows the platform account page at /dashboard/my-profile for a platform operator', async () => {
    authState.user = user({
      roles: ['PLATFORM_ADMIN', 'PLATFORM_OWNER'],
      permissions: [],
      tenantId: null,
      tenantSlug: null,
      tenantDisplayName: null,
      mfaEnabled: true,
    })
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/notifications/unread-count') {
        return Promise.resolve({ data: { unreadCount: 0 } } as AxiosResponse)
      }
      if (url === '/auth/mfa/status') {
        return Promise.resolve({
          data: { enabled: true, pendingEnrollment: false },
        } as AxiosResponse)
      }
      if (url === '/auth/sessions') {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    renderRoute('/dashboard/my-profile')

    expect(await screen.findByRole('heading', { name: 'My account' })).toBeInTheDocument()
    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()
  })

  it('refuses /dashboard/settings/security without MFA_MANAGE or PLATFORM_ADMIN', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: ['EMPLOYEE_READ_SELF'] })
    renderRoute('/dashboard/settings/security')

    expect(screen.getByText('Access denied')).toBeInTheDocument()
  })

  it('allows /dashboard/settings/security for a platform administrator', async () => {
    authState.user = user({
      roles: ['PLATFORM_ADMIN'],
      permissions: [],
      tenantId: null,
      tenantSlug: null,
      tenantDisplayName: null,
    })
    renderRoute('/dashboard/settings/security')

    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: /Security/i })).toBeInTheDocument()
  })

  it('lets an employee open Erasure Requests and hides approval controls', async () => {
    authState.user = user({
      roles: ['EMPLOYEE'],
      permissions: ['EMPLOYEE_READ_SELF'],
    })
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/privacy/erasure-requests') {
        return Promise.resolve({ data: [] } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    renderRoute('/dashboard/privacy/erasure')

    expect(await screen.findByText('Privacy Erasure Requests')).toBeInTheDocument()
    expect(screen.queryByText('Access denied')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Reject' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Dry run' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Execute erasure/ })).not.toBeInTheDocument()
  })
})
