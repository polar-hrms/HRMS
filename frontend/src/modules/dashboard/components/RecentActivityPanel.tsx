import { Activity } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Card } from '../../../components/ui/Card'
import { EmptyState } from '../../../components/ui/EmptyState'
import { formatTenantTimestamp } from './dashboardFormat'
import type { RecentActivity } from '../types'

const ACTIVITY_VERBS: Record<string, string> = {
  EMPLOYEE_CREATED: 'created an employee record',
  EMPLOYEE_UPDATED: 'updated an employee record',
  EMPLOYEE_DEACTIVATED: 'deactivated an employee record',
  EMPLOYEE_ACTIVATED: 'reactivated an employee record',
  EMPLOYEE_DELETED: 'deleted an employee record',
  LEAVE_APPLIED: 'submitted a leave request',
  LEAVE_APPROVED: 'approved a leave request',
  LEAVE_REJECTED: 'rejected a leave request',
  LEAVE_CANCELLED: 'cancelled a leave request',
  TENANT_CREATED: 'created the workspace',
}

const DOT_CLASSES: Record<string, string> = {
  EMPLOYEE_CREATED: 'bg-emerald-500',
  EMPLOYEE_UPDATED: 'bg-blue-500',
  EMPLOYEE_DEACTIVATED: 'bg-red-500',
  EMPLOYEE_ACTIVATED: 'bg-emerald-500',
  EMPLOYEE_DELETED: 'bg-red-500',
  LEAVE_APPLIED: 'bg-blue-500',
  LEAVE_APPROVED: 'bg-emerald-500',
  LEAVE_REJECTED: 'bg-red-500',
  LEAVE_CANCELLED: 'bg-slate-400',
  TENANT_CREATED: 'bg-violet-500',
}

function activityText(activity: RecentActivity): string {
  const verb = ACTIVITY_VERBS[activity.eventType]
  if (!verb) {
    return activity.summary
  }
  return activity.actorName ? `${activity.actorName} ${verb}` : `A user ${verb}`
}

function activityLink(activity: RecentActivity, permissions: string[]): string | null {
  if (!activity.referenceId) {
    return null
  }
  const can = (permission: string) => permissions.includes(permission)
  switch (activity.referenceType) {
    case 'EMPLOYEE':
      return can('EMPLOYEE_READ') ? `/dashboard/employees/${activity.referenceId}` : null
    case 'ATTENDANCE':
      return can('ATTENDANCE_READ') || can('ATTENDANCE_TEAM_READ')
        ? `/dashboard/attendance/records/${activity.referenceId}`
        : null
    case 'LEAVE_REQUEST':
      return can('LEAVE_REQUEST_APPROVE') ? '/dashboard/leave/approvals' : null
    default:
      return null
  }
}

/**
 * Recent audit events for the tenant. The backend caps the feed at 20 events;
 * the panel shows the newest eight to keep the dashboard column compact.
 */
export function RecentActivityPanel({
  activities,
  canReadAuditLog,
  permissions = [],
  timezone,
}: {
  activities: RecentActivity[] | null
  canReadAuditLog: boolean
  /** Caller permissions; a record link renders only when the caller can open it. */
  permissions?: string[]
  timezone?: string | null
}) {
  const visible = activities?.slice(0, 8) ?? []

  return (
    <Card className="flex min-h-0 min-w-0 flex-1 flex-col overflow-hidden">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-brand-orange/10 text-brand-orange-strong">
            <Activity className="h-4 w-4" aria-hidden="true" />
          </span>
          <h2 className="text-base font-semibold text-text-primary">Recent Activity</h2>
        </div>
        {canReadAuditLog && (
          <Link
            to="/dashboard/audit-log"
            className="rounded-sm text-xs font-medium text-brand-navy hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
          >
            View all activity
          </Link>
        )}
      </div>

      <div className="mt-3 min-h-0 flex-1 overflow-y-auto xl:pr-1">
        {!activities ? (
          <EmptyState title="Recent activity is not available for your role." />
        ) : visible.length === 0 ? (
          <EmptyState title="No recent activity yet." />
        ) : (
          <ol className="space-y-3">
            {visible.map((activity) => {
              const link = activityLink(activity, permissions)
              return (
                <li
                  key={`${activity.eventType}-${activity.referenceId}-${activity.occurredAt}`}
                  className="flex gap-2.5"
                >
                  <span
                    className={`mt-1.5 h-2 w-2 shrink-0 rounded-full ${
                      DOT_CLASSES[activity.eventType] ?? 'bg-brand-orange'
                    }`}
                    aria-hidden="true"
                  />
                  <div className="min-w-0">
                    <p className="text-sm leading-snug text-text-primary">
                      {activityText(activity)}
                    </p>
                    <p className="mt-0.5 text-xs text-text-muted">
                      {formatTenantTimestamp(activity.occurredAt, timezone)}
                      {link && (
                        <>
                          {' · '}
                          <Link
                            to={link}
                            className="rounded-sm font-medium text-brand-navy hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
                          >
                            View record
                          </Link>
                        </>
                      )}
                    </p>
                  </div>
                </li>
              )
            })}
          </ol>
        )}
      </div>
    </Card>
  )
}
