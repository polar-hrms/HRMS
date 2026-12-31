import { useAuth } from '../../auth/AuthContext'
import { AdminDashboard } from './AdminDashboard'
import { dashboardKindForRoles } from './dashboardRoles'
import { EmployeeDashboard } from './EmployeeDashboard'
import { ManagerDashboard } from './ManagerDashboard'
import { PlatformDashboard } from './PlatformDashboard'

export function DashboardRouter() {
  const { user } = useAuth()
  if (!user) {
    return null
  }

  switch (dashboardKindForRoles(user.roles)) {
    case 'platform':
      return <PlatformDashboard />
    case 'admin':
      return <AdminDashboard />
    case 'manager':
      return <ManagerDashboard />
    default:
      return <EmployeeDashboard />
  }
}
