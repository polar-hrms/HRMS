import { useQuery } from '@tanstack/react-query'
import {
  CalendarClock,
  ClipboardCheck,
  UserCheck,
  Users,
} from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { PageHeader } from '../../components/ui/PageHeader'
import { Skeleton } from '../../components/ui/Skeleton'
import { fetchMyProfile } from '../employees/api'
import { fetchManagerDashboard } from './api'
import { DashboardError } from './components/DashboardError'
import { KpiCard } from './components/KpiCard'
import { ManagerActionPanel } from './components/ManagerActionPanel'
import { ManagerAttendancePanel } from './components/ManagerAttendancePanel'
import { ManagerAvailabilityCalendar } from './components/ManagerAvailabilityCalendar'
import { ManagerTeamTable } from './components/ManagerTeamTable'
import { ManagerWelcome } from './components/ManagerWelcome'

function sharePercent(count: number | null, teamSize: number | null): number | null {
  if (count === null || teamSize === null || teamSize <= 0) {
    return null
  }
  return Math.round((count / teamSize) * 100)
}

function ManagerDashboardSkeleton({ name }: { name: string }) {
  const card = 'rounded-xl border border-border-default bg-surface-white p-4 shadow-sm'
  return (
    <div className="space-y-4" aria-busy="true" role="status">
      <div className="rounded-xl border border-brand-navy/15 bg-brand-navy/5 p-4">
        <Skeleton className="h-7 w-56" />
        <Skeleton className="mt-2 h-4 w-72" />
        <Skeleton className="mt-2 h-3 w-64" />
      </div>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
        {Array.from({ length: 4 }).map((_, index) => (
          <div key={index} className={card}>
            <div className="flex items-start justify-between gap-2">
              <Skeleton className="h-4 w-24" />
              <Skeleton className="h-7 w-7 rounded-full" />
            </div>
            <Skeleton className="mt-3 h-7 w-16" />
            <Skeleton className="mt-3 h-3 w-28" />
          </div>
        ))}
      </div>
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div className={`${card} h-56 lg:col-span-7`}>
          <Skeleton className="h-5 w-36" />
          <div className="mt-4 flex flex-col items-center gap-4 sm:flex-row">
            <Skeleton className="h-32 w-32 rounded-full" />
            <div className="w-full space-y-2">
              {Array.from({ length: 5 }).map((_, index) => (
                <Skeleton key={index} className="h-4 w-full" />
              ))}
            </div>
          </div>
        </div>
        <div className={`${card} h-56 lg:col-span-5`}>
          <Skeleton className="h-5 w-32" />
          <Skeleton className="mt-4 h-12 w-full" />
          <Skeleton className="mt-3 h-12 w-full" />
        </div>
      </div>
      <div className="grid grid-cols-1 gap-4 xl:grid-cols-12">
        <div className={`${card} h-64 xl:col-span-6`}>
          <Skeleton className="h-5 w-28" />
          <Skeleton className="mt-4 h-48 w-full" />
        </div>
        <div className={`${card} h-64 xl:col-span-6`}>
          <Skeleton className="h-5 w-44" />
          <Skeleton className="mt-4 h-48 w-full" />
        </div>
      </div>
      <p className="sr-only">Loading the team dashboard for {name}…</p>
    </div>
  )
}

export function ManagerDashboard() {
  const { user } = useAuth()
  const permissions = user?.permissions ?? []
  const can = (permission: string) => permissions.includes(permission)
  const canApproveLeave = can('LEAVE_REQUEST_APPROVE')
  const canReviewRegularizations = can('ATTENDANCE_REGULARIZATION_REVIEW')
  const canReadTeam = can('EMPLOYEE_READ_TEAM')
  const canReadAttendance = can('ATTENDANCE_TEAM_READ') || can('ATTENDANCE_READ')
  const canReadSelf = can('EMPLOYEE_READ_SELF')

  const query = useQuery({
    queryKey: ['dashboard', 'manager'],
    queryFn: fetchManagerDashboard,
    retry: false,
    staleTime: 0,
    refetchOnWindowFocus: true,
  })

  // Optional context for the welcome line. A failure here never blocks the
  // dashboard; the greeting simply omits the department.
  const profileQuery = useQuery({
    queryKey: ['employees', 'me'],
    queryFn: fetchMyProfile,
    enabled: canReadSelf,
    retry: false,
    staleTime: 60_000,
  })

  if (query.isLoading) {
    return (
      <div className="space-y-4">
        <PageHeader
          title="Team dashboard"
          description={`Loading the team overview for ${user?.fullName ?? 'your team'}…`}
        />
        <ManagerDashboardSkeleton name={user?.fullName ?? 'your team'} />
      </div>
    )
  }

  if (query.isError) {
    return (
      <div className="space-y-4">
        <PageHeader
          title="Team dashboard"
          description="Your reporting chain at a glance."
        />
        <DashboardError
          error={query.error}
          fallback="Unable to load the team dashboard."
          onRetry={() => query.refetch()}
        />
      </div>
    )
  }

  const dashboard = query.data
  if (!dashboard) {
    return null
  }

  const team = dashboard.team
  const attendance = dashboard.teamAttendanceToday
  const pending = dashboard.pendingTeamApprovals
  const teamSize = team?.teamSize ?? null

  const presentCount = attendance?.present ?? null
  const onLeaveCount = attendance?.onLeave ?? null
  const presentShare = sharePercent(presentCount, teamSize)
  const onLeaveShare = sharePercent(onLeaveCount, teamSize)

  const pendingLeave = pending?.leaveRequests ?? null
  const pendingRegularizations = pending?.regularizations ?? null
  const pendingTotal =
    pendingLeave === null && pendingRegularizations === null
      ? null
      : (pendingLeave ?? 0) + (pendingRegularizations ?? 0)
  const pendingParts: string[] = []
  if (pendingLeave !== null) {
    pendingParts.push(`${pendingLeave} leave`)
  }
  if (pendingRegularizations !== null) {
    pendingParts.push(`${pendingRegularizations} regularization`)
  }

  const teamHint = team
    ? `${team.directReports} direct ${team.directReports === 1 ? 'report' : 'reports'}`
    : 'Not available for your role'

  const presentHint = attendance
    ? [
        presentShare !== null ? `${presentShare}% of team` : 'Marked present today',
        attendance.workFromHome > 0 ? `${attendance.workFromHome} WFH` : null,
      ]
        .filter(Boolean)
        .join(' · ')
    : 'Not available for your role'

  const onLeaveHint = attendance
    ? onLeaveShare !== null
      ? `${onLeaveShare}% of team`
      : 'Approved leave today'
    : 'Not available for your role'

  const pendingHint =
    pendingTotal === null
      ? 'Not available for your role'
      : pendingParts.length > 0
        ? pendingParts.join(' · ')
        : 'Nothing waiting'

  const pendingTo = canApproveLeave
    ? '/dashboard/leave/approvals'
    : canReviewRegularizations
      ? '/dashboard/attendance/regularization/review'
      : undefined

  const showActionPanel =
    pending !== null &&
    (pending.leaveRequests !== null || pending.regularizations !== null)
  const showAttendance = attendance !== null
  const showCalendar = dashboard.teamLeaveCalendar !== null

  return (
    <div className="space-y-4">
      <ManagerWelcome
        dashboard={dashboard}
        user={user}
        profile={profileQuery.data ?? null}
        lastUpdated={query.dataUpdatedAt || null}
        isFetching={query.isFetching}
        onRefresh={() => query.refetch()}
      />

      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <KpiCard
          label="Team members"
          value={teamSize}
          icon={Users}
          tone="navy"
          hint={teamHint}
          to={canReadTeam ? '/dashboard/my-team' : undefined}
        />
        <KpiCard
          label="Present today"
          value={presentCount}
          icon={UserCheck}
          tone="green"
          hint={presentHint}
          to={canReadAttendance ? '/dashboard/attendance/records' : undefined}
        />
        <KpiCard
          label="On leave today"
          value={onLeaveCount}
          icon={CalendarClock}
          tone="amber"
          hint={onLeaveHint}
          to={canApproveLeave ? '/dashboard/leave/approvals' : undefined}
        />
        <KpiCard
          label="Pending actions"
          value={pendingTotal}
          icon={ClipboardCheck}
          tone="violet"
          hint={pendingHint}
          to={pendingTo}
        />
      </div>

      {(showAttendance || showActionPanel) && (
        <div className="grid grid-cols-1 items-stretch gap-4 lg:grid-cols-12">
          {showAttendance && (
            <div
              className={`min-w-0 ${showActionPanel ? 'lg:col-span-7' : 'lg:col-span-12'}`}
            >
              <ManagerAttendancePanel counts={attendance} />
            </div>
          )}
          {showActionPanel && (
            <div
              className={`min-w-0 ${showAttendance ? 'lg:col-span-5' : 'lg:col-span-12'}`}
            >
              <ManagerActionPanel
                pending={pending}
                canApproveLeave={canApproveLeave}
                canReviewRegularizations={canReviewRegularizations}
              />
            </div>
          )}
        </div>
      )}

      {(canReadTeam || showCalendar) && (
        <div className="grid grid-cols-1 gap-4 xl:grid-cols-12">
          {canReadTeam && (
            <div className={`min-w-0 ${showCalendar ? 'xl:col-span-6' : 'xl:col-span-12'}`}>
              <ManagerTeamTable
                today={dashboard.today}
                canReadTeam={canReadTeam}
                canReadAttendance={canReadAttendance}
              />
            </div>
          )}
          {showCalendar && (
            <div className={`min-w-0 ${canReadTeam ? 'xl:col-span-6' : 'xl:col-span-12'}`}>
              <ManagerAvailabilityCalendar
                today={dashboard.today}
                entries={dashboard.teamLeaveCalendar}
              />
            </div>
          )}
        </div>
      )}
    </div>
  )
}
