import { CalendarCheck } from 'lucide-react'
import { Card } from '../../../components/ui/Card'
import { EmptyState } from '../../../components/ui/EmptyState'
import { formatLeaveDate } from '../../leave/format'
import type { AttendanceCounts } from '../types'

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
 * Team attendance distribution for the manager dashboard. The segments are
 * disjoint: present already includes work-from-home, so WFH is shown as a
 * subset note and is not drawn as a second segment. Not marked stays a separate
 * neutral segment and is never folded into absent.
 */
export function ManagerAttendancePanel({ counts }: { counts: AttendanceCounts }) {
  const marked =
    counts.present +
    counts.halfDays +
    counts.absent +
    counts.onLeave +
    counts.weeklyOff +
    counts.holiday
  const total = marked + counts.notMarked

  const segments: Segment[] = [
    { key: 'present', label: 'Present', count: counts.present, color: '#10B981' },
    { key: 'halfDays', label: 'Half day', count: counts.halfDays, color: '#F59E0B' },
    { key: 'absent', label: 'Absent', count: counts.absent, color: '#EF4444' },
    { key: 'onLeave', label: 'On leave', count: counts.onLeave, color: '#3B82F6' },
    { key: 'weeklyOff', label: 'Weekly off', count: counts.weeklyOff, color: '#64748B' },
    { key: 'holiday', label: 'Holiday', count: counts.holiday, color: '#0EA5E9' },
    { key: 'notMarked', label: 'Not marked', count: counts.notMarked, color: '#CBD5E1' },
  ]

  const summary = `Team attendance: ${segments
    .map((segment) => `${segment.label} ${segment.count}`)
    .join(', ')}. Total ${total}.`

  let offset = 0

  return (
    <Card className="flex h-full min-w-0 flex-col">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-emerald-50 text-emerald-600">
            <CalendarCheck className="h-4 w-4" aria-hidden="true" />
          </span>
          <h2 className="text-base font-semibold text-text-primary">Team attendance</h2>
        </div>
        <span className="text-sm text-text-secondary">{formatLeaveDate(counts.date)}</span>
      </div>

      {total === 0 ? (
        <div className="mt-3">
          <EmptyState
            title="No attendance data for today."
            description="Team attendance will appear here after the first record is marked."
          />
        </div>
      ) : (
        <>
          <div className="mt-3 grid grid-cols-1 items-center gap-4 sm:grid-cols-[132px_minmax(0,1fr)]">
            <div className="relative mx-auto h-32 w-32 shrink-0">
              <svg
                viewBox="0 0 140 140"
                className="h-full w-full -rotate-90"
                role="img"
                aria-label={summary}
              >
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
                <span className="text-[18px] font-bold leading-none text-text-primary">
                  {total}
                </span>
                <span className="mt-1 text-xs text-text-muted">Total</span>
              </div>
            </div>

            <ul className="min-w-0 space-y-1.5">
              {segments.map((segment) => (
                <li key={segment.key} className="flex items-center gap-2 text-sm">
                  <span
                    className="h-2.5 w-2.5 shrink-0 rounded-full"
                    style={{ backgroundColor: segment.color }}
                    aria-hidden="true"
                  />
                  <span className="min-w-0 flex-1 truncate text-text-secondary">
                    {segment.label}
                  </span>
                  <span className="shrink-0 font-semibold tabular-nums text-text-primary">
                    {segment.count}
                  </span>
                </li>
              ))}
              <li className="flex items-center gap-2 pl-4 text-xs">
                <span
                  className="h-2 w-2 shrink-0 rounded-full border border-emerald-400 bg-emerald-50"
                  aria-hidden="true"
                />
                <span className="min-w-0 flex-1 truncate text-text-muted">
                  Work from home (included in Present)
                </span>
                <span className="shrink-0 font-medium tabular-nums text-text-secondary">
                  {counts.workFromHome}
                </span>
              </li>
            </ul>
          </div>

          <p className="mt-3 text-sm text-text-secondary">
            {marked} of {total} accounted for · {counts.notMarked} not marked yet
          </p>
        </>
      )}
    </Card>
  )
}
