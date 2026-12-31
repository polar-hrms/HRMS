import { render, screen } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { RequireAnyPermission, RequirePermission } from './RequirePermission'

const authState = vi.hoisted(() => ({
  permissions: [] as string[],
}))

vi.mock('../auth/AuthContext', () => ({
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

describe('permission guards', () => {
  beforeEach(() => {
    authState.permissions = []
  })

  it('shows access denied when the permission is missing', () => {
    render(
      <RequirePermission permission="ORG_DEPARTMENT_READ">
        <div>Department content</div>
      </RequirePermission>
    )
    expect(screen.getByText('Access denied')).toBeInTheDocument()
    expect(screen.queryByText('Department content')).not.toBeInTheDocument()
  })

  it('renders children when the permission is present', () => {
    authState.permissions = ['ORG_DEPARTMENT_READ']
    render(
      <RequirePermission permission="ORG_DEPARTMENT_READ">
        <div>Department content</div>
      </RequirePermission>
    )
    expect(screen.getByText('Department content')).toBeInTheDocument()
  })

  it('supports any-of permission checks', () => {
    authState.permissions = ['EMPLOYEE_READ_TEAM']
    render(
      <RequireAnyPermission permissions={['EMPLOYEE_READ', 'EMPLOYEE_READ_TEAM']}>
        <div>Employee content</div>
      </RequireAnyPermission>
    )
    expect(screen.getByText('Employee content')).toBeInTheDocument()
  })

  it('hides content when none of the any-of permissions are present', () => {
    authState.permissions = ['EMPLOYEE_READ_SELF']
    render(
      <RequireAnyPermission permissions={['EMPLOYEE_READ', 'EMPLOYEE_READ_TEAM']}>
        <div>Employee content</div>
      </RequireAnyPermission>
    )
    expect(screen.getByText('Access denied')).toBeInTheDocument()
  })
})
