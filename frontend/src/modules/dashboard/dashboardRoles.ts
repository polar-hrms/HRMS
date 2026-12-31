export type DashboardKind = 'admin' | 'manager' | 'employee' | 'platform'

/**
 * Highest privilege wins when a user holds several roles: platform, then
 * tenant admin/HR, then manager, then employee.
 */
export function dashboardKindForRoles(roles: string[]): DashboardKind {
  if (roles.some((role) => role.startsWith('PLATFORM_') && role !== 'PLATFORM_MFA_PENDING')) {
    return 'platform'
  }
  if (roles.includes('TENANT_ADMIN') || roles.includes('HR_ADMIN')) {
    return 'admin'
  }
  if (roles.includes('MANAGER')) {
    return 'manager'
  }
  return 'employee'
}
