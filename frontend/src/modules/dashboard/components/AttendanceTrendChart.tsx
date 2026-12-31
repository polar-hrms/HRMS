import { ChartCard } from '../../../components/ui/ChartCard'
import type { AttendanceTrendPoint } from '../types'

// The backend trend DTO returns present, absent, onLeave and notMarked only,
// so the legend and bars show only those supported categories.
const SERIES = [
  { key: 'present', label: 'Present', className: 'bg-emerald-500' },
  { key: 'absent', label: 'Absent', className: 'bg-red-500' },
  { key: 'onLeave', label: 'On Leave', className: 'bg-brand-navy' },
  { key: 'notMarked', label: 'Not Marked', className: 'bg-slate-300' },
] as const

const PLOT_HEIGHT = 112
const TICK_INTERVALS = 4

function dayLabel(iso: string): string {
  const [year, month, day] = iso.split('-').map(Number)
  if (!year || !month || !day) {
    return iso
  }
  return new Date(year, month - 1, day).toLocaleDateString('en-IN', {
    weekday: 'short',
    day: '2-digit',
    month: 'short',
  })
}

function total(point: AttendanceTrendPoint): number {
  return point.present + point.absent + point.onLeave + point.notMarked
}

/** Integer y-axis ceiling with four equal tick intervals. */
function axisTop(maxValue: number): number {
  return Math.max(1, Math.ceil(maxValue / TICK_INTERVALS) * TICK_INTERVALS)
}

/**
 * DASH-006: seven stacked CSS bars, no chart dependency. The last bar is today
 * and reconciles with the attendance breakdown above it.
 */
export function AttendanceTrendChart({ points }: { points: AttendanceTrendPoint[] }) {
  const max = Math.max(1, ...points.map(total))
  const top = axisTop(max)
  const ticks = Array.from(
    { length: TICK_INTERVALS + 1 },
    (_, index) => (top / TICK_INTERVALS) * (TICK_INTERVALS - index)
  )
  const empty = points.length === 0 || points.every((point) => total(point) === 0)
  const summary =
    points.length === 0
      ? 'No attendance recorded in the last seven days.'
      : `Seven-day attendance trend: ${points
          .map(
            (point) =>
              `${point.date} ${point.present} present, ${point.absent} absent, ${point.onLeave} on leave, ${point.notMarked} not marked`
          )
          .join('; ')}.`

  return (
    <ChartCard
      title="Attendance Trend – Last 7 Days"
      description="Stacked daily totals: present, absent, on leave, not marked."
      height={180}
      className="h-full"
      empty={empty}
      emptyMessage="No attendance recorded in the last seven days."
      summary={summary}
    >
      <div className="flex w-full min-w-0 flex-col gap-3 sm:flex-row sm:items-stretch">
        <div className="flex min-w-0 flex-1 flex-col">
          <div className="flex" style={{ height: PLOT_HEIGHT }}>
            <div className="relative w-5 shrink-0 text-right text-[10px] leading-none text-text-muted">
              {ticks.map((tick, index) => (
                <span
                  key={tick}
                  className="absolute right-1 -translate-y-1/2"
                  style={{ top: `${(index / TICK_INTERVALS) * 100}%` }}
                >
                  {tick}
                </span>
              ))}
            </div>
            <div className="relative min-w-0 flex-1">
              {ticks.map((tick, index) => (
                <div
                  key={tick}
                  className="absolute inset-x-0 border-t border-border-subtle"
                  style={{ top: `${(index / TICK_INTERVALS) * 100}%` }}
                  aria-hidden="true"
                />
              ))}
              <div className="absolute inset-0 flex items-end gap-1 pl-1 sm:gap-2">
                {points.map((point) => {
                  const barHeight = (total(point) / top) * PLOT_HEIGHT
                  const barLabel = `${dayLabel(point.date)}: ${point.present} present, ${point.absent} absent, ${point.onLeave} on leave, ${point.notMarked} not marked`
                  return (
                    <div
                      key={point.date}
                      className="flex h-full min-w-0 flex-1 items-end justify-center"
                    >
                      <div
                        className="flex w-full max-w-10 flex-col justify-end overflow-hidden rounded-t"
                        style={{ height: barHeight }}
                        title={barLabel}
                        role="img"
                        aria-label={barLabel}
                      >
                        {SERIES.map((series) => {
                          const value = point[series.key]
                          return value > 0 ? (
                            <div
                              key={series.key}
                              className={`w-full ${series.className}`}
                              style={{ height: (value / top) * PLOT_HEIGHT }}
                            />
                          ) : null
                        })}
                      </div>
                    </div>
                  )
                })}
              </div>
            </div>
          </div>
          <div className="ml-5 mt-1 flex gap-1 pl-1 sm:gap-2">
            {points.map((point) => (
              <span
                key={point.date}
                className="min-w-0 flex-1 truncate text-center text-[10px] leading-tight text-text-muted"
              >
                {dayLabel(point.date)}
              </span>
            ))}
          </div>
        </div>
        <ul
          aria-label="Attendance trend legend"
          className="flex flex-wrap gap-x-3 gap-y-1 border-t border-border-subtle pt-2 sm:flex-col sm:justify-center sm:gap-y-1.5 sm:border-l sm:border-t-0 sm:pl-2 sm:pt-0"
        >
          {SERIES.map((series) => (
            <li
              key={series.key}
              className="flex items-center gap-1.5 whitespace-nowrap text-[11px] leading-tight text-text-secondary"
            >
              <span
                className={`h-2.5 w-2.5 shrink-0 rounded-sm ${series.className}`}
                aria-hidden="true"
              />
              {series.label}
            </li>
          ))}
        </ul>
      </div>
    </ChartCard>
  )
}
