import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  assignUserRole,
  createTenantRole,
  fetchPermissionCatalog,
  fetchTenantRoles,
  fetchTenantUsers,
  updateTenantRolePermissions,
  type TenantRole,
} from './rolesApi'

export function CustomRolePanel() {
  const queryClient = useQueryClient()
  const [name, setName] = useState('')
  const [code, setCode] = useState('')
  const [selected, setSelected] = useState<string[]>([])
  const [editing, setEditing] = useState<TenantRole | null>(null)
  const [editSelected, setEditSelected] = useState<string[]>([])
  const rolesQuery = useQuery({ queryKey: ['tenant-roles'], queryFn: fetchTenantRoles, retry: false })
  const catalogQuery = useQuery({
    queryKey: ['tenant-role-catalog'],
    queryFn: fetchPermissionCatalog,
    retry: false,
  })
  const usersQuery = useQuery({ queryKey: ['tenant-users'], queryFn: fetchTenantUsers, retry: false })
  const [userRoles, setUserRoles] = useState<Record<string, string>>({})

  const create = useMutation({
    mutationFn: () => createTenantRole({ code: code.trim() || undefined, name, permissionCodes: selected }),
    onSuccess: () => {
      setName('')
      setCode('')
      setSelected([])
      queryClient.invalidateQueries({ queryKey: ['tenant-roles'] })
    },
  })
  const savePermissions = useMutation({
    mutationFn: () => updateTenantRolePermissions(editing!.roleCode, editSelected),
    onSuccess: () => {
      setEditing(null)
      queryClient.invalidateQueries({ queryKey: ['tenant-roles'] })
      queryClient.invalidateQueries({ queryKey: ['tenant-role-permissions'] })
    },
  })
  const editPermissions = async (role: TenantRole) => {
    setEditing(role)
    const response = await fetchTenantRolePermissionsForEdit(role.roleCode)
    setEditSelected(response)
  }
  const assign = useMutation({
    mutationFn: ({ userId, roleCode }: { userId: string; roleCode: string }) =>
      assignUserRole(userId, roleCode),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['tenant-roles'] })
      queryClient.invalidateQueries({ queryKey: ['tenant-users'] })
    },
  })

  const toggle = (list: string[], setList: (value: string[]) => void, value: string) =>
    setList(list.includes(value) ? list.filter((item) => item !== value) : [...list, value])

  const customRoles = (rolesQuery.data ?? []).filter((role) => role.type === 'CUSTOM')
  const allRoles = rolesQuery.data ?? []

  return (
    <div className="space-y-4">
      <section className="rounded-lg border border-border-default bg-white p-4">
        <h2 className="text-base font-semibold text-text-primary">Custom roles</h2>
        {customRoles.length > 0 && (
          <ul className="mt-3 divide-y divide-border-default">
            {customRoles.map((role) => (
              <li key={role.roleCode} className="flex items-center justify-between gap-3 py-2">
                <span className="text-sm text-text-primary">
                  {role.roleName} <span className="font-mono text-xs text-text-muted">{role.roleCode}</span>
                </span>
                <button
                  type="button"
                  onClick={() => editPermissions(role)}
                  className="text-sm font-medium text-brand-navy hover:underline"
                >
                  Edit permissions
                </button>
              </li>
            ))}
          </ul>
        )}
        <form
          className="mt-4 space-y-3 border-t border-border-default pt-4"
          onSubmit={(event) => {
            event.preventDefault()
            create.mutate()
          }}
        >
          <h3 className="text-sm font-semibold text-text-primary">Create custom role</h3>
          <div className="flex flex-wrap gap-3">
            <label className="text-sm text-text-secondary">
              Role name
              <input
                value={name}
                onChange={(event) => setName(event.target.value)}
                required
                className="mt-1 block w-56 rounded-lg border border-border-default px-3 py-2 text-sm"
              />
            </label>
            <label className="text-sm text-text-secondary">
              Role code (optional)
              <input
                value={code}
                onChange={(event) => setCode(event.target.value)}
                placeholder="AUDITOR"
                className="mt-1 block w-44 rounded-lg border border-border-default px-3 py-2 text-sm"
              />
            </label>
          </div>
          {catalogQuery.data && (
            <fieldset>
              <legend className="text-sm font-medium text-text-secondary">Permissions</legend>
              <div className="mt-1 max-h-48 overflow-y-auto rounded-lg border border-border-default p-2 text-xs">
                {catalogQuery.data.map((permission) => (
                  <label key={permission.code} className="flex items-center gap-2 py-0.5">
                    <input
                      type="checkbox"
                      checked={selected.includes(permission.code)}
                      onChange={() => toggle(selected, setSelected, permission.code)}
                    />
                    <span className="font-mono">{permission.code}</span>
                  </label>
                ))}
              </div>
            </fieldset>
          )}
          <button
            type="submit"
            disabled={create.isPending}
            className="rounded-lg bg-brand-navy px-3 py-2 text-sm font-medium text-white hover:bg-brand-navy/90 disabled:opacity-60"
          >
            {create.isPending ? 'Creating...' : 'Create role'}
          </button>
          {create.isSuccess && <p role="status" className="text-sm text-green-700">Custom role created.</p>}
          {create.isError && <p role="alert" className="text-sm text-red-800">Unable to create the role.</p>}
        </form>
        {editing && catalogQuery.data && (
          <div className="mt-4 space-y-2 border-t border-border-default pt-4">
            <h3 className="text-sm font-semibold text-text-primary">
              Permissions for {editing.roleName}
            </h3>
            <div className="max-h-48 overflow-y-auto rounded-lg border border-border-default p-2 text-xs">
              {catalogQuery.data.map((permission) => (
                <label key={permission.code} className="flex items-center gap-2 py-0.5">
                  <input
                    type="checkbox"
                    checked={editSelected.includes(permission.code)}
                    onChange={() => toggle(editSelected, setEditSelected, permission.code)}
                  />
                  <span className="font-mono">{permission.code}</span>
                </label>
              ))}
            </div>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => savePermissions.mutate()}
                disabled={savePermissions.isPending}
                className="rounded-lg bg-brand-navy px-3 py-2 text-sm font-medium text-white"
              >
                Save permissions
              </button>
              <button
                type="button"
                onClick={() => setEditing(null)}
                className="rounded-lg border border-border-default px-3 py-2 text-sm"
              >
                Cancel
              </button>
            </div>
          </div>
        )}
      </section>

      <section className="rounded-lg border border-border-default bg-white p-4">
        <h2 className="text-base font-semibold text-text-primary">Assign user roles</h2>
        {usersQuery.data && (
          <ul className="mt-3 divide-y divide-border-default">
            {usersQuery.data.map((user) => {
              const value = userRoles[user.userId] ?? user.roles[0] ?? 'EMPLOYEE'
              return (
                <li key={user.userId} className="flex flex-wrap items-center justify-between gap-2 py-2">
                  <span className="text-sm text-text-primary">
                    {user.displayName} <span className="text-xs text-text-muted">{user.email}</span>
                  </span>
                  <div className="flex items-center gap-2">
                    <select
                      aria-label={`Role for ${user.email}`}
                      value={value}
                      onChange={(event) =>
                        setUserRoles((current) => ({ ...current, [user.userId]: event.target.value }))
                      }
                      className="rounded-lg border border-border-default px-2 py-1 text-sm"
                    >
                      {allRoles.map((role) => (
                        <option key={role.roleCode} value={role.roleCode}>
                          {role.roleName}
                        </option>
                      ))}
                    </select>
                    <button
                      type="button"
                      onClick={() => assign.mutate({ userId: user.userId, roleCode: value })}
                      disabled={assign.isPending}
                      className="text-sm font-medium text-brand-navy hover:underline"
                    >
                      Save role
                    </button>
                  </div>
                </li>
              )
            })}
          </ul>
        )}
        {assign.isError && <p role="alert" className="mt-2 text-sm text-red-800">Unable to assign the role.</p>}
      </section>
    </div>
  )
}

async function fetchTenantRolePermissionsForEdit(roleCode: string): Promise<string[]> {
  const { fetchTenantRolePermissions } = await import('./rolesApi')
  const data = await fetchTenantRolePermissions(roleCode)
  return data.permissions.map((permission) => permission.code)
}
