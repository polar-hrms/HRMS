import { render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { DashboardRouter } from './DashboardRouter'
import { dashboardKindForRoles } from './dashboardRoles'

const authState = vi.hoisted(() => ({
  roles: ['EMPLOYEE'] as string[],
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'user@example.com',
      fullName: 'Test User',
      roles: authState.roles,
      permissions: [],
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

vi.mock('./AdminDashboard', () => ({
  AdminDashboard: () => <div>admin-view</div>,
}))
vi.mock('./ManagerDashboard', () => ({
  ManagerDashboard: () => <div>manager-view</div>,
}))
vi.mock('./EmployeeDashboard', () => ({
  EmployeeDashboard: () => <div>employee-view</div>,
}))
vi.mock('./PlatformDashboard', () => ({
  PlatformDashboard: () => <div>platform-view</div>,
}))

describe('DashboardRouter', () => {
  it('routes tenant admins and HR admins to the admin dashboard', () => {
    authState.roles = ['TENANT_ADMIN']
    const { rerender } = render(<DashboardRouter />)
    expect(screen.getByText('admin-view')).toBeInTheDocument()

    authState.roles = ['HR_ADMIN']
    rerender(<DashboardRouter />)
    expect(screen.getByText('admin-view')).toBeInTheDocument()
  })

  it('routes managers to the manager dashboard', () => {
    authState.roles = ['MANAGER']
    render(<DashboardRouter />)
    expect(screen.getByText('manager-view')).toBeInTheDocument()
  })

  it('routes plain employees and platform admins correctly', () => {
    authState.roles = ['EMPLOYEE']
    const { rerender } = render(<DashboardRouter />)
    expect(screen.getByText('employee-view')).toBeInTheDocument()

    authState.roles = ['PLATFORM_ADMIN']
    rerender(<DashboardRouter />)
    expect(screen.getByText('platform-view')).toBeInTheDocument()
  })

  it('prefers the highest privilege when several roles are held', () => {
    expect(dashboardKindForRoles(['MANAGER', 'HR_ADMIN'])).toBe('admin')
    expect(dashboardKindForRoles(['MANAGER', 'EMPLOYEE'])).toBe('manager')
    expect(dashboardKindForRoles(['EMPLOYEE'])).toBe('employee')
  })
})
