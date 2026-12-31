import { ArrowRight, CalendarCheck, Clock, Zap, type LucideIcon } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Card } from '../../../components/ui/Card'
import type { PendingTeamApprovals } from '../types'

interface ActionRow {
  key: string
  title: string
  description: string
  icon: LucideIcon
  iconClass: string
  to?: string
  linkLabel?: string
}

function countLabel(count: number, noun: string, pluralNoun: string): string {
  if (count === 0) {
    return `No pending ${pluralNoun}`
  }
  return `${count} pending ${count === 1 ? noun : pluralNoun}`
}

/**
 * Pending manager decisions. Counts come straight from the manager dashboard
 * payload; a null count means the caller may not read that section and renders
 * no row, no zero and no review button.
 */
export function ManagerActionPanel({
  pending,
  canApproveLeave,
  canReviewRegularizations,
}: {
  pending: PendingTeamApprovals | null
  canApproveLeave: boolean
  canReviewRegularizations: boolean
}) {
  if (!pending) {
    return null
  }

  const rows: ActionRow[] = []

  if (pending.leaveRequests !== null) {
    rows.push({
      key: 'leave',
      title: 'Leave approvals',
      description: countLabel(
        pending.leaveRequests,
        'leave request',
        'leave requests'
      ),
      icon: CalendarCheck,
      iconClass: 'bg-brand-navy/10 text-brand-navy',
      to:
        canApproveLeave && pending.leaveRequests > 0
          ? '/dashboard/leave/approvals'
          : undefined,
      linkLabel: 'Review team leave',
    })
  }

  if (pending.regularizations !== null) {
    rows.push({
      key: 'regularization',
      title: 'Attendance regularizations',
      description: countLabel(
        pending.regularizations,
        'regularization request',
        'regularization requests'
      ),
      icon: Clock,
      iconClass: 'bg-brand-orange/10 text-brand-orange-strong',
      to:
        canReviewRegularizations && pending.regularizations > 0
          ? '/dashboard/attendance/regularization/review'
          : undefined,
      linkLabel: 'Review regularizations',
    })
  }

  if (rows.length === 0) {
    return null
  }

  return (
    <Card className="flex h-full min-w-0 flex-col">
      <div className="flex items-center gap-2">
        <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-amber-50 text-amber-600">
          <Zap className="h-4 w-4" aria-hidden="true" />
        </span>
        <h2 className="text-base font-semibold text-text-primary">Action required</h2>
      </div>

      <ul className="mt-2 divide-y divide-border-subtle">
        {rows.map((row) => {
          const Icon = row.icon
          return (
            <li key={row.key} className="flex items-center gap-3 py-3 first:pt-2 last:pb-0">
              <span
                className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-full ${row.iconClass}`}
              >
                <Icon className="h-4 w-4" aria-hidden="true" />
              </span>
              <div className="min-w-0 flex-1">
                <p className="text-base font-semibold text-text-primary">{row.title}</p>
                <p className="mt-0.5 text-sm text-text-secondary">{row.description}</p>
              </div>
              {row.to && (
                <Link
                  to={row.to}
                  aria-label={row.linkLabel}
                  className="inline-flex shrink-0 items-center gap-1 rounded-lg bg-brand-navy px-2.5 py-1.5 text-xs font-medium text-white transition-colors hover:bg-brand-navy/90 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
                >
                  Review
                  <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
                </Link>
              )}
            </li>
          )
        })}
      </ul>
    </Card>
  )
}
