import { useEffect, useMemo, useState } from 'react'
import { CalendarDays, Clock, RotateCw, ShieldCheck } from 'lucide-react'
import { useAuth } from '../../../auth/AuthContext'
import { Button } from '../../../components/ui/Button'
import type { AdminDashboard } from '../types'
import {
  formatTenantClock,
  formatTenantDate,
  formatTenantDateTime,
  formatTenantGreeting,
} from './dashboardFormat'

/**
 * Personalised welcome header. The administrator and tenant names always come
 * from the authenticated session, and the clock uses the tenant timezone
 * returned by the dashboard API.
 */
export function WelcomeBanner({
  dashboard,
  lastUpdated,
  isFetching,
  onRefresh,
}: {
  dashboard: AdminDashboard
  lastUpdated: number | null
  isFetching: boolean
  onRefresh: () => void
}) {
  const { user } = useAuth()
  const [now, setNow] = useState(() => new Date())

  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 30_000)
    return () => window.clearInterval(timer)
  }, [])

  const tenantLabel = user?.tenantDisplayName ?? user?.tenantSlug ?? 'Your organisation'
  const displayName = user?.fullName || user?.email || 'there'
  const timezone = dashboard.timezone

  const overview = useMemo(() => {
    const parts: string[] = []
    if (dashboard.employees) {
      const total = dashboard.employees.totalEmployees
      parts.push(`${total} employee${total === 1 ? '' : 's'}`)
    }
    if (dashboard.departmentOverview && dashboard.departmentOverview.length > 0) {
      // The backend caps this list at six; avoid claiming an exact total when
      // the tenant may have more departments than the preview returns.
      const departments = dashboard.departmentOverview.length
      parts.push(
        departments === 6
          ? 'across multiple departments'
          : `across ${departments} department${departments === 1 ? '' : 's'}`
      )
    }
    if (dashboard.leave) {
      parts.push(`${dashboard.leave.employeesOnLeaveToday} on leave today`)
    }
    const pendingLeave = dashboard.leave?.pendingApprovals
    const pendingRegularizations = dashboard.pendingRegularizations
    if (pendingLeave !== null || pendingRegularizations !== null) {
      parts.push(`${(pendingLeave ?? 0) + (pendingRegularizations ?? 0)} pending approvals`)
    }
    return parts.length > 0 ? parts.join(' · ') : null
  }, [dashboard])

  const freshness = lastUpdated ? new Date(lastUpdated) : now

  return (
    <section
      aria-labelledby="dashboard-welcome-title"
      className="relative h-auto overflow-hidden rounded-xl border border-brand-navy/15 bg-brand-navy/5 px-4 py-3 shadow-sm"
    >
      <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
        <div className="min-w-0">
          <h1
            id="dashboard-welcome-title"
            className="text-2xl font-bold tracking-tight text-text-primary"
          >
            {formatTenantGreeting(now, timezone)},{' '}
            <span className="text-brand-navy">{displayName}</span>!
          </h1>
          <p className="mt-1 text-sm text-text-secondary">
            Here&apos;s what&apos;s happening in your organization today.
          </p>
          {overview && <p className="mt-2 text-sm font-medium text-text-primary">{overview}</p>}
          <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-text-secondary">
            <span className="inline-flex items-center gap-1.5">
              <CalendarDays className="h-3.5 w-3.5 text-brand-navy" aria-hidden="true" />
              {formatTenantDate(now, timezone)}
            </span>
            <span className="inline-flex items-center gap-1.5">
              <Clock className="h-3.5 w-3.5 text-brand-navy" aria-hidden="true" />
              {formatTenantClock(now, timezone)}
            </span>
          </div>
          <div className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-text-secondary">
            <span className="inline-flex items-center gap-1.5 font-medium text-text-secondary">
              <ShieldCheck className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />
              Tenant: {tenantLabel}
            </span>
            <span aria-hidden="true">|</span>
            <span>As of {formatTenantDateTime(freshness, timezone)}</span>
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
