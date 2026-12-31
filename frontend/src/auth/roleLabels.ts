/**
 * Backend role codes rendered as human-readable UI labels (README §5.2).
 * Unknown codes fall back to a title-cased version of the raw string so a new
 * backend role never leaks `SOME_ROLE` into the interface.
 */
const ROLE_LABELS: Record<string, string> = {
  PLATFORM_ADMIN: 'Platform Admin',
  TENANT_ADMIN: 'Tenant Admin',
  HR_ADMIN: 'HR Admin',
  MANAGER: 'Manager',
  EMPLOYEE: 'Employee',
}

/** Highest privilege first, so an account shows its strongest role. */
const ROLE_PRIORITY = ['PLATFORM_ADMIN', 'TENANT_ADMIN', 'HR_ADMIN', 'MANAGER', 'EMPLOYEE']

export function getRoleLabel(role: string): string {
  return (
    ROLE_LABELS[role] ??
    role
      .replace(/_/g, ' ')
      .toLowerCase()
      .replace(/\b\w/g, (letter) => letter.toUpperCase())
  )
}

/** The label for the most privileged role in `roles`, or `null` when empty. */
export function primaryRoleLabel(roles: string[]): string | null {
  const role = ROLE_PRIORITY.find((candidate) => roles.includes(candidate)) ?? roles[0]
  return role ? getRoleLabel(role) : null
}
