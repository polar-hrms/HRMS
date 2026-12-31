import { formatLeaveDateTime } from './format'
import type { LeaveApproval } from './types'

const ACTION_LABELS: Record<LeaveApproval['action'], string> = {
  APPROVED: 'Approved',
  OVERRIDE: 'Override approved',
  REJECTED: 'Rejected',
  CANCELLED: 'Cancelled',
  ESCALATED: 'Escalated',
}

/** WF-SHELL-002: shows each recorded approval action, actor, time, and remark. */
export function ApprovalTimeline({
  approvals,
}: {
  approvals: LeaveApproval[] | null | undefined
}) {
  const items = Array.isArray(approvals) ? approvals : []
  if (items.length === 0) {
    return <p className="text-sm text-text-secondary">No approval actions yet.</p>
  }
  return (
    <ol className="space-y-2">
      {items.map((approval) => (
        <li
          key={approval.leaveApprovalId}
          className="rounded-lg border border-border-subtle px-3 py-2 text-sm"
        >
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <span className="font-medium text-text-primary">
              {ACTION_LABELS[approval.action] ?? approval.action}
            </span>
            <span className="text-xs text-text-muted">
              {formatLeaveDateTime(approval.actedAt)}
            </span>
          </div>
          {approval.remarks ? (
            <p className="mt-1 text-text-secondary">{approval.remarks}</p>
          ) : null}
        </li>
      ))}
    </ol>
  )
}
