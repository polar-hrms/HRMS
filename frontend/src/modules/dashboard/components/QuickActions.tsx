import {
  CalendarDays,
  CheckCheck,
  ChevronRight,
  ClipboardList,
  ScrollText,
  Settings2,
  UserPlus,
  Zap,
  type LucideIcon,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../../auth/AuthContext'
import { Card } from '../../../components/ui/Card'
import { EmptyState } from '../../../components/ui/EmptyState'

interface QuickAction {
  label: string
  description: string
  to: string
  icon: LucideIcon
  iconClassName: string
}

/**
 * Dashboard shortcuts. Every entry points at an existing route and is hidden
 * when the caller lacks the permission that route requires.
 */
export function QuickActions() {
  const { user } = useAuth()
  const permissions = user?.permissions ?? []
  const has = (permission: string) => permissions.includes(permission)
  const hasAny = (list: string[]) => list.some(has)

  const manageLeave = has('LEAVE_REQUEST_APPROVE')
    ? {
        label: 'Manage Leave',
        description: 'Review and act on leave',
        to: '/dashboard/leave/approvals',
      }
    : hasAny(['LEAVE_REQUEST_SELF_READ', 'LEAVE_REQUEST_SELF_CREATE'])
      ? {
          label: 'My Leave',
          description: 'View and apply for leave',
          to: '/dashboard/leave/my',
        }
      : has('LEAVE_TYPE_READ')
        ? {
            label: 'Leave Types',
            description: 'Configure leave types',
            to: '/dashboard/leave/types',
          }
        : null

  // Only offer "View Approvals" to callers who can actually review an
  // approval queue; attendance readers use the honest "Attendance Records" row.
  const approvalsTo = has('LEAVE_REQUEST_APPROVE')
    ? '/dashboard/leave/approvals'
    : has('ATTENDANCE_REGULARIZATION_REVIEW')
      ? '/dashboard/attendance/regularization/review'
      : null

  // There is no dedicated reports module yet. Label the action after the
  // destination it actually opens instead of presenting a report generator.
  const auditLogTo = has('AUDIT_LOG_READ') ? '/dashboard/audit-log' : null
  const attendanceRecordsTo = has('ATTENDANCE_READ')
    ? '/dashboard/attendance/records'
    : null

  const organizationTo = has('ORG_PROFILE_READ')
    ? '/dashboard/organization/profile'
    : hasAny([
          'ORG_DEPARTMENT_READ',
          'ORG_DIVISION_READ',
          'ORG_TEAM_READ',
          'ORG_JOB_GRADE_READ',
          'ORG_COST_CENTER_READ',
          'ORG_POSITION_READ',
        ])
      ? '/dashboard/organization/structure'
      : null

  const actions: QuickAction[] = [
    ...(has('EMPLOYEE_WRITE')
      ? [
          {
            label: 'Add Employee',
            description: 'Create a new employee record',
            to: '/dashboard/employees/new',
            icon: UserPlus,
            iconClassName: 'bg-brand-navy/10 text-brand-navy',
          },
        ]
      : []),
    ...(manageLeave
      ? [
          {
            label: manageLeave.label,
            description: manageLeave.description,
            to: manageLeave.to,
            icon: CalendarDays,
            iconClassName: 'bg-brand-orange/10 text-brand-orange-strong',
          },
        ]
      : []),
    ...(approvalsTo
      ? [
          {
            label: 'View Approvals',
            description: 'Open pending approval queues',
            to: approvalsTo,
            icon: CheckCheck,
            iconClassName: 'bg-amber-50 text-amber-600',
          },
        ]
      : []),
    ...(auditLogTo
      ? [
          {
            label: 'Audit Log',
            description: 'Open the audit log',
            to: auditLogTo,
            icon: ScrollText,
            iconClassName: 'bg-violet-50 text-violet-600',
          },
        ]
      : attendanceRecordsTo
        ? [
            {
              label: 'Attendance Records',
              description: 'Open attendance records',
              to: attendanceRecordsTo,
              icon: ClipboardList,
              iconClassName: 'bg-violet-50 text-violet-600',
            },
          ]
        : []),
    ...(organizationTo
      ? [
          {
            label: 'Organization Setup',
            description: 'Maintain organisation data',
            to: organizationTo,
            icon: Settings2,
            iconClassName: 'bg-brand-orange/10 text-brand-orange-strong',
          },
        ]
      : []),
  ]

  return (
    <Card padded={false} className="flex min-w-0 flex-col overflow-hidden">
      <div className="flex items-center gap-2 bg-brand-navy px-4 py-3 text-white">
        <Zap className="h-4 w-4" aria-hidden="true" />
        <h2 className="text-sm font-semibold">Quick Actions</h2>
      </div>
      {actions.length === 0 ? (
        <div className="p-4">
          <EmptyState title="No quick actions are available for your role." />
        </div>
      ) : (
        <ul className="flex-1 divide-y divide-border-subtle">
          {actions.map((action) => {
            const Icon = action.icon
            return (
              <li key={action.label}>
                <Link
                  to={action.to}
                  className="group flex items-center gap-3 px-4 py-2.5 transition-colors hover:bg-surface-hover focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-brand-navy"
                >
                  <span
                    className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-lg ${action.iconClassName}`}
                  >
                    <Icon className="h-4 w-4" aria-hidden="true" />
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-sm font-medium text-text-primary">
                      {action.label}
                    </span>
                    <span className="block truncate text-[10px] text-text-muted">
                      {action.description}
                    </span>
                  </span>
                  <ChevronRight
                    className="h-4 w-4 shrink-0 text-text-muted transition-transform group-hover:translate-x-0.5"
                    aria-hidden="true"
                  />
                </Link>
              </li>
            )
          })}
        </ul>
      )}
    </Card>
  )
}
