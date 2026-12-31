import { isPlatformOperator, isPlatformPendingMfa } from '../auth/platformRoles'

/**
 * Pure permission checks for sidebar navigation. Kept outside
 * DashboardLayout so the memoized filtering can be tested in isolation.
 */
export interface SidebarAccessUser {
  roles: string[]
  permissions: string[]
}

export interface SidebarAccessItem {
  roles?: string[]
  permission?: string
  anyPermissions?: string[]
  excludePermissions?: string[]
  tenantOnly?: boolean
}

export function isTenantUser(user: SidebarAccessUser | null): boolean {
  return !!user && !isPlatformOperator(user) && !isPlatformPendingMfa(user)
}

/** Every constraint on an item must pass; an item with no gate is for all signed-in users. */
export function canAccessItem(
  item: SidebarAccessItem,
  user: SidebarAccessUser | null,
): boolean {
  if (!user) {
    return false
  }
  const checks: boolean[] = []
  if (item.roles) {
    checks.push(item.roles.some((role) => user.roles.includes(role)))
  }
  if (item.permission) {
    checks.push(user.permissions.includes(item.permission))
  }
  if (item.anyPermissions) {
    checks.push(item.anyPermissions.some((permission) => user.permissions.includes(permission)))
  }
  if (item.tenantOnly) {
    checks.push(isTenantUser(user))
  }
  if (item.excludePermissions) {
    checks.push(!item.excludePermissions.some((permission) => user.permissions.includes(permission)))
  }
  if (checks.length === 0) {
    return true
  }
  return checks.every(Boolean)
}
