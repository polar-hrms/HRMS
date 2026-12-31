import { api } from '../../services/api'
import type {
  AdminDashboard,
  EmployeeDashboard,
  ManagerDashboard,
  PlatformDashboard,
} from './types'

export async function fetchAdminDashboard(): Promise<AdminDashboard> {
  const response = await api.get<AdminDashboard>('/dashboard/admin')
  return response.data
}

export async function fetchManagerDashboard(): Promise<ManagerDashboard> {
  const response = await api.get<ManagerDashboard>('/dashboard/manager')
  return response.data
}

export async function fetchEmployeeDashboard(): Promise<EmployeeDashboard> {
  const response = await api.get<EmployeeDashboard>('/dashboard/employee')
  return response.data
}

export async function fetchPlatformDashboard(): Promise<PlatformDashboard> {
  const response = await api.get<PlatformDashboard>('/dashboard/platform')
  return response.data
}
