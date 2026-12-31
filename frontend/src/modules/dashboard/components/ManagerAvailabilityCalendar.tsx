import { CalendarRange } from 'lucide-react'
import { Card } from '../../../components/ui/Card'
import { EmptyState } from '../../../components/ui/EmptyState'
import type { TeamLeaveCalendarEntry } from '../types'

const CALENDAR_DAYS = 14

function isoDate(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(
    date.getDate()
  ).padStart(2, '0')}`
}

function buildDays(startIso: string): { iso: string; label: string }[] {
  const parts = startIso.split('-')
  const year = Number(parts[0] ?? 0)
  const month = Number(parts[1] ?? 1)
  const day = Number(parts[2] ?? 1)
  const start = new Date(year, month - 1, day)
  return Array.from({ length: CALENDAR_DAYS }).map((_, index) => {
    const date = new Date(start)
    date.setDate(start.getDate() + index)
    return {
      iso: isoDate(date),
      label: date.toLocaleDateString('en-IN', { day: '2-digit', month: 'short' }),
    }
  })
}

function groupByEmployee(entries: TeamLeaveCalendarEntry[]) {
  const groups = new Map<string, TeamLeaveCalendarEntry[]>()
  for (const entry of entries) {
    const current = groups.get(entry.employeeId) ?? []
    current.push(entry)
    groups.set(entry.employeeId, current)
  }
  return Array.from(groups.entries())
}

/**
 * Approved team leave for the next 14 days, anchored to the tenant-local date
 * supplied by the backend. The payload contains approved leave only; pending
 * requests are never drawn here.
 */
export function ManagerAvailabilityCalendar({
  today,
  entries,
}: {
  today: string
  entries: TeamLeaveCalendarEntry[] | null
}) {
  if (entries === null) {
    return null
  }

  const days = buildDays(today)

  return (
    <Card className="flex h-full min-w-0 flex-col">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-brand-navy/10 text-brand-navy">
            <CalendarRange className="h-4 w-4" aria-hidden="true" />
          </span>
          <h2 className="text-base font-semibold text-text-primary">
            Team availability · next 14 days
          </h2>
        </div>
        <span className="inline-flex items-center gap-1.5 text-xs text-text-secondary">
          <span className="h-2.5 w-2.5 rounded-full bg-brand-navy" aria-hidden="true" />
          Approved leave
        </span>
      </div>

      <div className="mt-3 min-w-0">
        {entries.length === 0 ? (
          <EmptyState title="No approved team leave in the next 14 days." />
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-xs">
              <caption className="sr-only">
                Approved team leave for the next 14 days
              </caption>
              <thead>
                <tr>
                  <th
                    scope="col"
                    className="sticky left-0 z-10 bg-surface-white px-2 py-2 text-left font-semibold text-text-secondary"
                  >
                    Employee
                  </th>
                  {days.map((day) => (
                    <th
                      key={day.iso}
                      scope="col"
                      className="whitespace-nowrap px-1 py-2 text-center font-medium text-text-muted"
                    >
                      {day.label}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {groupByEmployee(entries).map(([employeeId, employeeEntries]) => {
                  const first = employeeEntries[0]
                  const employeeLabel = first?.employeeName ?? first?.employeeCode ?? 'Employee'
                  return (
                    <tr key={employeeId} className="border-t border-border-subtle">
                      <th
                        scope="row"
                        className="sticky left-0 z-10 bg-surface-white px-2 py-2 text-left text-sm font-medium text-text-primary whitespace-nowrap"
                      >
                        {employeeLabel}
                        {first?.leaveTypeCode && (
                          <span className="ml-1 text-xs font-normal text-text-muted">
                            {first.leaveTypeCode}
                          </span>
                        )}
                      </th>
                      {days.map((day) => {
                        const covering = employeeEntries.find(
                          (entry) => entry.startDate <= day.iso && entry.endDate >= day.iso
                        )
                        const leaveType = covering?.leaveTypeName ?? 'Leave'
                        return (
                          <td
                            key={day.iso}
                            className="px-0.5 py-2"
                            aria-label={
                              covering
                                ? `${employeeLabel} on ${leaveType} from ${covering.startDate} to ${covering.endDate} (approved)`
                                : undefined
                            }
                          >
                            <div
                              title={
                                covering
                                  ? `${leaveType} · ${covering.startDate} to ${covering.endDate} (approved)`
                                  : undefined
                              }
                              className={`h-4 rounded-sm ${
                                covering ? 'bg-brand-navy' : 'bg-surface-muted'
                              }`}
                            />
                          </td>
                        )
                      })}
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </Card>
  )
}
