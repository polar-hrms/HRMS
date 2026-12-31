import { CalendarDays } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Avatar } from '../../../components/ui/Avatar'
import { Badge, type BadgeTone } from '../../../components/ui/Badge'
import { Card } from '../../../components/ui/Card'
import { EmptyState } from '../../../components/ui/EmptyState'
import { formatLeaveDate } from '../../leave/format'
import type { UpcomingLeave } from '../types'

function statusTone(status: string): BadgeTone {
  if (status === 'APPROVED') {
    return 'success'
  }
  if (status === 'PENDING') {
    return 'warning'
  }
  return 'neutral'
}

function statusLabel(status: string): string {
  return status.charAt(0) + status.slice(1).toLowerCase()
}

/**
 * Upcoming and ongoing leave requests from the dashboard payload. Rows link to
 * the leave management page when the caller can open it.
 */
export function UpcomingLeaves({
  items,
  viewAllTo,
}: {
  items: UpcomingLeave[] | null
  viewAllTo?: string
}) {
  return (
    <Card className="flex h-full min-w-0 flex-col">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-amber-50 text-amber-600">
            <CalendarDays className="h-4 w-4" aria-hidden="true" />
          </span>
          <h2 className="text-base font-semibold text-text-primary">Upcoming Leaves</h2>
        </div>
        {viewAllTo && (
          <Link
            to={viewAllTo}
            className="rounded-sm text-xs font-medium text-brand-blue hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-blue"
          >
            View All →
          </Link>
        )}
      </div>
      <p className="mt-1 text-xs text-text-muted">
        Pending and approved, including ongoing leave.
      </p>

      <div className="mt-3">
        {!items ? (
          <EmptyState title="Upcoming leave is not available for your role." />
        ) : items.length === 0 ? (
          <EmptyState title="No upcoming or ongoing leave requests." />
        ) : (
          <ul className="divide-y divide-border-subtle">
            {items.map((item) => {
              const row = (
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 py-2.5">
                  <Avatar name={item.employeeName} size="sm" variant="colorful" />
                  <div className="min-w-[8.5rem] flex-1">
                    <p className="truncate text-sm font-medium text-text-primary">
                      {item.employeeName}
                    </p>
                    <p className="text-xs text-text-muted">
                      {formatLeaveDate(item.startDate)} – {formatLeaveDate(item.endDate)}
                    </p>
                  </div>
                  <div className="flex shrink-0 flex-wrap items-center gap-1.5">
                    <Badge tone="info">{item.leaveTypeName}</Badge>
                    <Badge tone={statusTone(item.status)}>{statusLabel(item.status)}</Badge>
                  </div>
                </div>
              )
              return (
                <li key={item.leaveRequestId}>
                  {viewAllTo ? (
                    <Link
                      to={viewAllTo}
                      className="block rounded-lg transition-colors hover:bg-surface-hover focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-blue"
                    >
                      {row}
                    </Link>
                  ) : (
                    row
                  )}
                </li>
              )
            })}
          </ul>
        )}
      </div>
    </Card>
  )
}
