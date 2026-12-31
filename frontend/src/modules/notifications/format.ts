import { formatTenantTimestamp } from '../dashboard/components/dashboardFormat'

export function formatNotificationTime(value: string | null | undefined): string {
  return formatTenantTimestamp(value)
}

/** Human-readable category label for a notification template code. */
export function notificationCategory(templateCode: string): string {
  const code = (templateCode ?? '').toUpperCase()
  if (code.startsWith('OVERTIME_')) {
    return 'Overtime'
  }
  if (code.startsWith('MISSING_PUNCH_')) {
    return 'Missing punch'
  }
  if (code.startsWith('SHIFT_ROTATION_')) {
    return 'Shift rotation'
  }
  if (code.startsWith('SHIFT_')) {
    return 'Shift'
  }
  if (code.startsWith('LEAVE_ENCASHMENT_')) {
    return 'Leave encashment'
  }
  if (code.startsWith('LEAVE_')) {
    return 'Leave'
  }
  if (code.startsWith('ATTENDANCE_')) {
    return 'Attendance'
  }
  if (code.startsWith('EMPLOYEE_')) {
    return 'Employee'
  }
  if (code.startsWith('TENANT_')) {
    return 'Workspace'
  }
  return 'Workflow'
}

/** Notification action URLs are stored relative to the dashboard shell. */
export function notificationHref(actionUrl: string | null | undefined): string | null {
  if (!actionUrl) {
    return null
  }
  if (actionUrl.startsWith('/dashboard')) {
    return actionUrl
  }
  return `/dashboard${actionUrl.startsWith('/') ? '' : '/'}${actionUrl}`
}
