import { api } from '../../services/api'

export interface TenantRole {
  roleCode: string
  roleName: string
  type: 'BUILT_IN' | 'CUSTOM'
  status: 'ACTIVE' | 'INACTIVE'
  scope: 'ENTIRE_COMPANY'
  permissionCount: number
  memberCount: number
  createdAt: string | null
}

export interface TenantRolePermission {
  code: string
  description: string | null
}

export interface TenantRolePermissions {
  roleCode: string
  roleName: string
  permissionCount: number
  permissions: TenantRolePermission[]
}

export interface TenantUserRole {
  userId: string
  email: string
  displayName: string
  roles: string[]
}

export async function fetchTenantRoles(): Promise<TenantRole[]> {
  const response = await api.get<TenantRole[]>('/tenant/roles')
  return response.data
}

export async function fetchTenantRolePermissions(
  roleCode: string,
): Promise<TenantRolePermissions> {
  const response = await api.get<TenantRolePermissions>(
    `/tenant/roles/${encodeURIComponent(roleCode)}/permissions`,
  )
  return response.data
}

export async function fetchPermissionCatalog(): Promise<TenantRolePermission[]> {
  const response = await api.get<TenantRolePermission[]>('/tenant/roles/permission-catalog')
  return response.data
}

export async function createTenantRole(body: {
  code?: string
  name: string
  permissionCodes: string[]
}): Promise<TenantRolePermissions> {
  const response = await api.post<TenantRolePermissions>('/tenant/roles', body)
  return response.data
}

export async function updateTenantRolePermissions(
  roleCode: string,
  permissionCodes: string[],
): Promise<TenantRolePermissions> {
  const response = await api.put<TenantRolePermissions>(
    `/tenant/roles/${encodeURIComponent(roleCode)}/permissions`,
    { permissionCodes },
  )
  return response.data
}

export async function fetchTenantUsers(): Promise<TenantUserRole[]> {
  const response = await api.get<TenantUserRole[]>('/tenant/users')
  return response.data
}

export async function assignUserRole(userId: string, roleCode: string): Promise<TenantUserRole> {
  const response = await api.put<TenantUserRole>(`/tenant/users/${userId}/role`, { roleCode })
  return response.data
}
