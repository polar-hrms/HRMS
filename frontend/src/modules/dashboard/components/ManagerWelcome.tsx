import { useEffect, useState } from 'react'
import { Briefcase, CalendarDays, Clock, RotateCw } from 'lucide-react'
import { Button } from '../../../components/ui/Button'
import type { EmployeeDetail } from '../../../types/employee'
import type { AuthUser } from '../../../types/auth'
import type { ManagerDashboard } from '../types'
import { formatDayMonthYear } from './dashboardFormat'
import { formatLeaveDate } from '../../leave/format'

function greetingFor(date: Date): string {
  const hour = date.getHours()
  if (hour < 12) {
    return 'Good morning'
  }
  if (hour < 17) {
    return 'Good afternoon'
  }
  return 'Good evening'
}

function firstNameFor(user: AuthUser | null): string {
  const fullName = user?.fullName?.trim()
  if (fullName) {
    return fullName.split(/\s+/)[0] ?? fullName
  }
  return user?.email ?? 'there'
}

/**
 * Compact personal welcome for the Department Manager. The name comes from the
 * authenticated session, the department from the linked employee profile when
 * readable, and the business date from the manager dashboard payload.
 */
export function ManagerWelcome({
  dashboard,
  user,
  profile,
  lastUpdated,
  isFetching,
  onRefresh,
}: {
  dashboard: ManagerDashboard
  user: AuthUser | null
  profile?: EmployeeDetail | null
  lastUpdated: number | null
  isFetching: boolean
  onRefresh: () => void
}) {
  const [now, setNow] = useState(() => new Date())

  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 30_000)
    return () => window.clearInterval(timer)
  }, [])

  const department = profile?.departmentName ?? null
  const designation = 'Department Manager'
  const dateLabel = formatDayMonthYear(dashboard.today) || formatLeaveDate(dashboard.today)
  const refreshTime = lastUpdated
    ? new Date(lastUpdated).toLocaleTimeString('en-IN', {
        hour: '2-digit',
        minute: '2-digit',
        hour12: true,
      })
    : null

  return (
    <section
      aria-labelledby="manager-dashboard-title"
      className="relative overflow-hidden rounded-xl border border-brand-navy/15 bg-brand-navy/5 px-4 py-3 shadow-sm"
    >
      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="min-w-0">
          <h1
            id="manager-dashboard-title"
            className="text-2xl font-semibold tracking-tight text-text-primary"
          >
            {greetingFor(now)},{' '}
            <span className="text-brand-navy">{firstNameFor(user)}</span>.
          </h1>
          <p className="mt-1 text-sm text-text-secondary">
            Here&apos;s what&apos;s happening across your department today.
          </p>
          <div className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-text-secondary">
            {department && (
              <span className="inline-flex items-center gap-1.5 font-medium text-text-primary">
                <Briefcase className="h-3.5 w-3.5 text-brand-navy" aria-hidden="true" />
                {department}
              </span>
            )}
            {department && <span aria-hidden="true">·</span>}
            <span className="inline-flex items-center gap-1.5">{designation}</span>
            <span aria-hidden="true">·</span>
            <span className="inline-flex items-center gap-1.5">
              <CalendarDays className="h-3.5 w-3.5 text-brand-navy" aria-hidden="true" />
              {dateLabel}
            </span>
            {refreshTime && (
              <>
                <span aria-hidden="true">·</span>
                <span className="inline-flex items-center gap-1.5">
                  <Clock className="h-3.5 w-3.5 text-brand-navy" aria-hidden="true" />
                  As of {refreshTime}
                </span>
              </>
            )}
          </div>
        </div>
        <Button
          variant="secondary"
          size="sm"
          onClick={onRefresh}
          loading={isFetching}
          className="shrink-0 self-start bg-white/80"
        >
          <RotateCw className="h-4 w-4" aria-hidden="true" />
          Refresh
        </Button>
      </div>
    </section>
  )
}
