import { useId, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { ShieldCheck, X } from 'lucide-react'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Drawer } from '../../components/ui/Drawer'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonText } from '../../components/ui/Skeleton'
import {
  fetchTenantRolePermissions,
  fetchTenantRoles,
  type TenantRole,
  type TenantRolePermission,
} from './rolesApi'
import { CustomRolePanel } from './CustomRolePanel'

/** Permission prefix → the module the permission belongs to. */
const PERMISSION_GROUPS: { prefix: string; label: string }[] = [
  { prefix: 'EMPLOYEE', label: 'Employees' },
  { prefix: 'ATTENDANCE', label: 'Attendance' },
  { prefix: 'LEAVE', label: 'Leave' },
  { prefix: 'SHIFT', label: 'Shifts' },
  { prefix: 'ORG', label: 'Organization' },
  { prefix: 'TENANT', label: 'Tenant Administration' },
  { prefix: 'AUTH', label: 'Authentication' },
  { prefix: 'AUDIT', label: 'Audit' },
  { prefix: 'NOTIFICATION', label: 'Notifications' },
  { prefix: 'SCHEDULER', label: 'Scheduler' },
]

interface PermissionGroup {
  label: string
  permissions: TenantRolePermission[]
}

/**
 * Groups the flat catalogue by the module prefix of each code, so a role with
 * 85 permissions stays readable. Group order is fixed; unknown prefixes fall
 * into a trailing "Other" group.
 */
function groupPermissions(permissions: TenantRolePermission[]): PermissionGroup[] {
  const groups = new Map<string, TenantRolePermission[]>()
  for (const permission of permissions) {
    const matched = PERMISSION_GROUPS.find(
      (group) =>
        permission.code === group.prefix || permission.code.startsWith(`${group.prefix}_`),
    )
    const label = matched?.label ?? 'Other'
    const bucket = groups.get(label)
    if (bucket) {
      bucket.push(permission)
    } else {
      groups.set(label, [permission])
    }
  }
  const ordered: PermissionGroup[] = []
  for (const group of PERMISSION_GROUPS) {
    const bucket = groups.get(group.label)
    if (bucket) {
      ordered.push({ label: group.label, permissions: bucket })
      groups.delete(group.label)
    }
  }
  for (const label of [...groups.keys()].sort()) {
    ordered.push({ label, permissions: groups.get(label) ?? [] })
  }
  return ordered
}

function formatCreatedDate(value: string | null): string {
  if (!value) {
    return '—'
  }
  const datePart = value.slice(0, 10)
  const [year, month, day] = datePart.split('-')
  if (!year || !month || !day) {
    return value
  }
  return `${day}-${month}-${year}`
}

function RolePermissionsDrawer({
  role,
  onClose,
}: {
  role: TenantRole | null
  onClose: () => void
}) {
  const titleId = useId()
  const roleCode = role?.roleCode ?? ''
  const permissionsQuery = useQuery({
    queryKey: ['tenant-role-permissions', roleCode],
    queryFn: () => fetchTenantRolePermissions(roleCode),
    enabled: Boolean(role),
    retry: false,
  })

  const groups = groupPermissions(permissionsQuery.data?.permissions ?? [])

  return (
    <Drawer
      open={Boolean(role)}
      side="right"
      onClose={onClose}
      labelledBy={titleId}
      panelClassName="w-full max-w-md bg-white"
    >
      <div className="flex shrink-0 items-start justify-between gap-3 border-b border-border-default px-4 py-3">
        <div className="min-w-0">
          <h2 id={titleId} className="text-base font-semibold text-text-primary">
            {role ? `${role.roleName} permissions` : 'Role permissions'}
          </h2>
          {role && (
            <p className="mt-0.5 text-sm text-text-secondary">
              {role.permissionCount} permissions granted to the{' '}
              <span className="font-mono text-xs">{role.roleCode}</span> role.
            </p>
          )}
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close permissions"
          className="shrink-0 rounded-lg p-1.5 text-text-muted transition-colors hover:bg-surface-muted hover:text-text-primary focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      </div>

      <div className="flex-1 overflow-y-auto px-4 py-3">
        {permissionsQuery.isLoading && <SkeletonText lines={6} />}

        {permissionsQuery.isError && (
          <ErrorState
            error={permissionsQuery.error}
            onRetry={() => permissionsQuery.refetch()}
            fallback="Unable to load role permissions."
          />
        )}

        {permissionsQuery.data && permissionsQuery.data.permissions.length === 0 && (
          <p className="text-sm text-text-secondary">This role has no permissions.</p>
        )}

        {permissionsQuery.data && groups.length > 0 && (
          <div className="space-y-4">
            {groups.map((group) => (
              <section key={group.label} aria-label={group.label}>
                <div className="mb-1.5 flex items-center justify-between gap-2">
                  <h3 className="text-[11px] font-semibold uppercase tracking-wider text-text-muted">
                    {group.label}
                  </h3>
                  <Badge tone="neutral">{group.permissions.length}</Badge>
                </div>
                <ul className="divide-y divide-border-subtle overflow-hidden rounded-lg border border-border-default">
                  {group.permissions.map((permission) => (
                    <li key={permission.code} className="px-3 py-2">
                      <p className="break-words font-mono text-xs font-semibold text-text-primary">
                        {permission.code}
                      </p>
                      {permission.description && (
                        <p className="mt-0.5 text-sm text-text-secondary">
                          {permission.description}
                        </p>
                      )}
                    </li>
                  ))}
                </ul>
              </section>
            ))}
          </div>
        )}
      </div>

      <div className="shrink-0 border-t border-border-default px-4 py-3">
        <Button variant="secondary" onClick={onClose}>
          Close
        </Button>
      </div>
    </Drawer>
  )
}

export function RolesPage() {
  const [selectedRole, setSelectedRole] = useState<TenantRole | null>(null)
  const rolesQuery = useQuery({
    queryKey: ['tenant-roles'],
    queryFn: fetchTenantRoles,
    retry: false,
  })

  const columns: Column<TenantRole>[] = [
    {
      key: 'roleName',
      header: 'Role Name',
      render: (role) => (
        <div>
          <p className="font-medium text-text-primary">{role.roleName}</p>
          <p className="font-mono text-xs text-text-muted">{role.roleCode}</p>
        </div>
      ),
    },
    {
      key: 'type',
      header: 'Type',
      render: (role) => <Badge tone="neutral">{role.type === 'BUILT_IN' ? 'Built-in' : role.type}</Badge>,
    },
    {
      key: 'status',
      header: 'Status',
      render: (role) => (
        <Badge tone={role.status === 'ACTIVE' ? 'success' : 'neutral'}>
          {role.status === 'ACTIVE' ? 'Active' : 'Inactive'}
        </Badge>
      ),
    },
    {
      key: 'scope',
      header: 'Scope',
      render: (role) =>
        role.scope === 'ENTIRE_COMPANY' ? 'Entire company' : role.scope,
    },
    {
      key: 'permissionCount',
      header: 'Permissions',
      align: 'right',
      render: (role) => <span className="tabular-nums">{role.permissionCount}</span>,
    },
    {
      key: 'memberCount',
      header: 'Members',
      align: 'right',
      render: (role) => <span className="tabular-nums">{role.memberCount}</span>,
    },
    {
      key: 'createdAt',
      header: 'Date Created',
      render: (role) => formatCreatedDate(role.createdAt),
    },
    {
      key: 'actions',
      header: 'Actions',
      align: 'right',
      render: (role) => (
        <Button variant="secondary" size="sm" onClick={() => setSelectedRole(role)}>
          View permissions
        </Button>
      ),
    },
  ]

  return (
    <div className="space-y-4">
      <PageHeader
        title="Roles & Permissions"
        description="Built-in roles and custom tenant roles that control access to your organization's HR modules. Built-in roles cannot be edited or deleted."
      />

      <DataTable
        data={rolesQuery.data}
        columns={columns}
        rowKey={(role) => role.roleCode}
        loading={rolesQuery.isLoading}
        error={rolesQuery.error}
        onRetry={() => rolesQuery.refetch()}
        caption="Built-in tenant roles"
        empty={{
          icon: ShieldCheck,
          title: 'No roles available',
          description: 'The built-in tenant roles could not be found for this organization.',
        }}
      />

      <CustomRolePanel />

      <RolePermissionsDrawer role={selectedRole} onClose={() => setSelectedRole(null)} />
    </div>
  )
}
