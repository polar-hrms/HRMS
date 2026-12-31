import { Umbrella } from 'lucide-react'
import { formatDays } from '../../leave/format'
import { ChartCard } from '../../../components/ui/ChartCard'
import type { LeaveByType } from '../types'

// Semantic-first categorical palette; shared colours stay within the token
// families used by the rest of the dashboard.
const COLORS = [
  '#3B82F6',
  '#10B981',
  '#F59E0B',
  '#8B5CF6',
  '#EF4444',
  '#06B6D4',
  '#EC4899',
  '#64748B',
]

const RADIUS = 38
const STROKE = 14
const VIEW_SIZE = 100
const CENTER = VIEW_SIZE / 2
const CIRCUMFERENCE = 2 * Math.PI * RADIUS

/**
 * DASH-006: donut chart for leave requests approved by type this month (by
 * approval date). The total equals `leave.approvedThisMonth` because both use
 * the same window.
 */
export function LeaveByTypeChart({ items }: { items: LeaveByType[] }) {
  const totalDays = items.reduce((sum, item) => sum + item.days, 0)
  const segments = items.map((item, index) => ({
    ...item,
    name: item.leaveTypeName ?? item.leaveTypeCode ?? 'Leave',
    color: COLORS[index % COLORS.length],
    percent: totalDays > 0 ? (item.days / totalDays) * 100 : 0,
  }))
  const summary =
    items.length === 0
      ? 'No approved leave this month.'
      : `Approved leave by type this month: ${items
          .map(
            (item) =>
              `${item.leaveTypeName ?? item.leaveTypeCode ?? 'Leave'} ${formatDays(item.days)} days`
          )
          .join('; ')}.`

  const donutSegments = segments.map((segment, index) => {
    const length =
      totalDays > 0 && segment.days > 0
        ? (segment.days / totalDays) * CIRCUMFERENCE
        : 0
    const start = segments
      .slice(0, index)
      .reduce(
        (sum, prior) =>
          sum +
          (totalDays > 0 && prior.days > 0
            ? (prior.days / totalDays) * CIRCUMFERENCE
            : 0),
        0
      )
    return {
      ...segment,
      length,
      dash: `${length} ${CIRCUMFERENCE - length}`,
      dashOffset: -start,
    }
  })

  return (
    <ChartCard
      title="Leave by Type – This Month"
      description="Leave requests approved this month, by leave type; percentage is the share of approved leave days."
      height={180}
      className="h-full"
      icon={
        <span
          className="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-brand-navy/10 text-brand-navy"
          aria-hidden="true"
        >
          <Umbrella className="h-4 w-4" />
        </span>
      }
      empty={items.length === 0}
      emptyMessage="No approved leave this month."
      summary={summary}
    >
      <div className="flex w-full min-w-0 flex-col items-center gap-3 sm:flex-row sm:items-center sm:gap-4">
        <div className="relative h-[104px] w-[104px] shrink-0">
          <svg
            viewBox={`0 0 ${VIEW_SIZE} ${VIEW_SIZE}`}
            className="h-full w-full -rotate-90"
            role="img"
            aria-label={summary}
          >
            <circle
              cx={CENTER}
              cy={CENTER}
              r={RADIUS}
              fill="none"
              stroke="#F1F5F9"
              strokeWidth={STROKE}
            />
            {donutSegments.map((segment) => {
              if (segment.length <= 0) {
                return null
              }
              return (
                <circle
                  key={segment.leaveTypeId}
                  cx={CENTER}
                  cy={CENTER}
                  r={RADIUS}
                  fill="none"
                  stroke={segment.color}
                  strokeWidth={STROKE}
                  strokeDasharray={segment.dash}
                  strokeDashoffset={segment.dashOffset}
                  strokeLinecap="butt"
                >
                  <title>{`${segment.name}: ${formatDays(segment.days)} days (${segment.percent.toFixed(1)}%)`}</title>
                </circle>
              )
            })}
          </svg>
          <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
            <span className="text-[18px] font-bold leading-none text-text-primary">
              {formatDays(totalDays)}
            </span>
            <span className="mt-0.5 text-[10px] leading-none text-text-muted">Total</span>
          </div>
        </div>
        <ul className="w-full min-w-0 flex-1 space-y-2">
          {segments.map((segment) => (
            <li
              key={segment.leaveTypeId}
              className="grid grid-cols-[minmax(0,1fr)_auto] items-baseline gap-x-2"
            >
              <span className="flex min-w-0 items-center gap-1.5">
                <span
                  className="h-2.5 w-2.5 shrink-0 rounded-full"
                  style={{ backgroundColor: segment.color }}
                  aria-hidden="true"
                />
                <span className="truncate text-xs font-medium text-text-primary">
                  {segment.name}
                </span>
              </span>
              <span className="shrink-0 text-right text-xs font-semibold text-text-primary">
                {`${formatDays(segment.days)} (${segment.percent.toFixed(1)}%)`}
              </span>
              <span className="col-start-2 text-right text-[10px] leading-tight text-text-muted">
                {`${segment.requests} request${segment.requests === 1 ? '' : 's'}`}
              </span>
            </li>
          ))}
        </ul>
      </div>
    </ChartCard>
  )
}
