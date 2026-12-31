import { PieChart } from 'lucide-react'
import { Card } from '../../../components/ui/Card'
import { EmptyState } from '../../../components/ui/EmptyState'
import type { EmployeeTotals } from '../types'

interface Segment {
  key: string
  label: string
  count: number
  color: string
}

const RADIUS = 54
const STROKE = 18
const CIRCUMFERENCE = 2 * Math.PI * RADIUS

/**
 * Employee status distribution. "On leave today" is a subset of active
 * employees, so it is subtracted from Active to keep the segments disjoint and
 * summing to the headline total.
 */
export function EmployeeStatusDonut({
  employees,
  onLeaveToday,
}: {
  employees: EmployeeTotals | null
  onLeaveToday: number | null
}) {
  if (!employees) {
    return (
      <Card className="flex h-full min-w-0 flex-col">
        <StatusHeader />
        <div className="mt-4">
          <EmptyState title="Employee status is not available for your role." />
        </div>
      </Card>
    )
  }

  const total = employees.totalEmployees
  if (total === 0) {
    return (
      <Card className="flex h-full min-w-0 flex-col">
        <StatusHeader />
        <div className="mt-4">
          <EmptyState title="No employees yet." />
        </div>
      </Card>
    )
  }

  const onLeave =
    onLeaveToday === null ? 0 : Math.min(Math.max(onLeaveToday, 0), employees.activeEmployees)
  const active = Math.max(0, employees.activeEmployees - onLeave)
  // Semantic status colors: success, information, neutral, warning, error.
  // On leave is informational and On notice uses the warning amber, matching
  // the status badge tokens in docs/DESIGN_SYSTEM.md.
  const segments: Segment[] = [
    { key: 'active', label: 'Active', count: active, color: '#10B981' },
    ...(onLeaveToday !== null
      ? [{ key: 'onLeave', label: 'On leave', count: onLeave, color: '#3B82F6' }]
      : []),
    { key: 'inactive', label: 'Inactive', count: employees.inactiveEmployees, color: '#94A3B8' },
    { key: 'onNotice', label: 'On notice', count: employees.onNoticeEmployees, color: '#F59E0B' },
    {
      key: 'former',
      label: 'Former employees',
      count: employees.terminatedEmployees,
      color: '#EF4444',
    },
  ]

  let offset = 0
  const summary = `Employee status: ${segments
    .map((segment) => `${segment.label} ${segment.count}`)
    .join(', ')}. Total ${total}.`

  return (
    <Card className="flex h-full min-w-0 flex-col">
      <StatusHeader />
      <div className="mt-4 flex flex-col items-center gap-4">
        <div className="relative h-36 w-36 shrink-0">
          <svg viewBox="0 0 140 140" className="h-full w-full -rotate-90" role="img" aria-label={summary}>
            <circle
              cx="70"
              cy="70"
              r={RADIUS}
              fill="none"
              stroke="#F1F5F9"
              strokeWidth={STROKE}
            />
            {segments.map((segment) => {
              if (segment.count <= 0) {
                return null
              }
              const length = (segment.count / total) * CIRCUMFERENCE
              const dash = `${length} ${CIRCUMFERENCE - length}`
              const dashOffset = -offset
              offset += length
              return (
                <circle
                  key={segment.key}
                  cx="70"
                  cy="70"
                  r={RADIUS}
                  fill="none"
                  stroke={segment.color}
                  strokeWidth={STROKE}
                  strokeDasharray={dash}
                  strokeDashoffset={dashOffset}
                  strokeLinecap="butt"
                />
              )
            })}
          </svg>
          <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
            <span className="text-[18px] font-bold leading-none text-text-primary">{total}</span>
            <span className="mt-1 text-xs text-text-muted">Total</span>
          </div>
        </div>
        <ul className="w-full min-w-0 space-y-2">
          {segments.map((segment) => {
            const percent = total > 0 ? (segment.count / total) * 100 : 0
            return (
              <li key={segment.key} className="flex items-center gap-2 text-sm">
                <span
                  className="h-2.5 w-2.5 shrink-0 rounded-full"
                  style={{ backgroundColor: segment.color }}
                  aria-hidden="true"
                />
                <span className="min-w-0 flex-1 truncate text-text-secondary">{segment.label}</span>
                <span className="shrink-0 font-semibold text-text-primary">{segment.count}</span>
                <span className="w-14 shrink-0 text-right text-xs text-text-muted">
                  ({percent.toFixed(1)}%)
                </span>
              </li>
            )
          })}
        </ul>
      </div>
    </Card>
  )
}

function StatusHeader() {
  return (
    <div className="flex items-center gap-2">
      <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-violet-50 text-violet-600">
        <PieChart className="h-4 w-4" aria-hidden="true" />
      </span>
      <h2 className="text-base font-semibold text-text-primary">Employee Status</h2>
    </div>
  )
}
