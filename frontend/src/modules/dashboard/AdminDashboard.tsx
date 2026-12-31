import { useQuery } from '@tanstack/react-query'
import {
  CalendarCheck,
  CalendarClock,
  CalendarDays,
  ClipboardCheck,
  FileClock,
  LogOut,
  Timer,
  UserCheck,
  UserPlus,
  Users,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext'
import { Card } from '../../components/ui/Card'
import { EmptyState } from '../../components/ui/EmptyState'
import { PageHeader } from '../../components/ui/PageHeader'
import { Skeleton } from '../../components/ui/Skeleton'
import { formatLeaveDate } from '../leave/format'
import { fetchAdminDashboard } from './api'
import { AttendanceBreakdown } from './components/AttendanceBreakdown'
import { AttendanceTrendChart } from './components/AttendanceTrendChart'
import { DashboardError } from './components/DashboardError'
import { DepartmentOverview } from './components/DepartmentOverview'
import { EmployeeStatusDonut } from './components/EmployeeStatusDonut'
import { EmployeeTrendChart } from './components/EmployeeTrendChart'
import { HrAlertsPanel, type HrAlert } from './components/HrAlertsPanel'
import { KpiCard } from './components/KpiCard'
import { LeaveByTypeChart } from './components/LeaveByTypeChart'
import { OperationalMetrics, type OperationalMetric } from './components/OperationalMetrics'
import { QuickActions } from './components/QuickActions'
import { RecentActivityPanel } from './components/RecentActivityPanel'
import { SetupChecklist } from './components/SetupChecklist'
import { UpcomingLeaves } from './components/UpcomingLeaves'
import { WelcomeBanner } from './components/WelcomeBanner'

function plural(count: number, singular: string, pluralForm = `${singular}s`): string {
  return `${count} ${count === 1 ? singular : pluralForm}`
}

function DashboardSkeleton({ name }: { name: string }) {
  const card = 'rounded-xl border border-border-default bg-surface-white p-4 shadow-sm'
  return (
    <div className="space-y-4" aria-busy="true" role="status">
      <div className="grid grid-cols-1 gap-4 xl:relative xl:grid-cols-[minmax(0,1fr)_288px]">
        <div className="min-w-0 space-y-4 xl:col-start-1 xl:row-start-1">
          <div className="rounded-xl border border-brand-navy/15 bg-brand-navy/5 p-4">
            <Skeleton className="h-7 w-64" />
            <Skeleton className="mt-3 h-4 w-80" />
            <Skeleton className="mt-3 h-3 w-56" />
          </div>
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-5">
            {Array.from({ length: 5 }).map((_, index) => (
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
          <div className={card}>
            <Skeleton className="h-12 w-full" />
          </div>
        </div>
        <div className="flex min-w-0 flex-col gap-4 xl:absolute xl:inset-y-0 xl:right-0 xl:w-[288px]">
          <div className={card}>
            <Skeleton className="h-5 w-28" />
            <Skeleton className="mt-3 h-40 w-full" />
          </div>
          <div className={`${card} min-h-0 flex-1`}>
            <Skeleton className="h-5 w-32" />
            <Skeleton className="mt-3 h-48 w-full" />
          </div>
        </div>
        <div className="min-w-0 xl:col-start-1 xl:row-start-2">
          <div className="grid grid-cols-1 gap-4 md:grid-cols-12">
            <div className={`${card} h-64 md:col-span-12 xl:col-span-7`}>
              <Skeleton className="h-5 w-40" />
              <Skeleton className="mt-4 h-44 w-full" />
            </div>
            <div className={`${card} h-64 md:col-span-12 xl:col-span-5`}>
              <Skeleton className="h-5 w-36" />
              <Skeleton className="mt-4 h-44 w-full" />
            </div>
          </div>
        </div>
      </div>
      <div className="min-w-0 space-y-4">
        <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
          <div className={`${card} h-64`}>
            <Skeleton className="h-5 w-40" />
            <Skeleton className="mt-4 h-44 w-full" />
          </div>
          <div className={`${card} h-64`}>
            <Skeleton className="h-5 w-36" />
            <Skeleton className="mt-4 h-44 w-full" />
          </div>
          <div className={`${card} h-64`}>
            <Skeleton className="h-5 w-24" />
            <Skeleton className="mt-4 h-44 w-full" />
          </div>
        </div>
        <div className={`${card} h-36`}>
          <Skeleton className="h-5 w-36" />
          <Skeleton className="mt-4 h-20 w-full" />
        </div>
        <div className="grid grid-cols-1 gap-4 md:grid-cols-12">
          <div className={`${card} h-64 md:col-span-12 xl:col-span-7`}>
            <Skeleton className="h-5 w-40" />
            <Skeleton className="mt-4 h-44 w-full" />
          </div>
          <div className={`${card} h-64 md:col-span-12 xl:col-span-5`}>
            <Skeleton className="h-5 w-36" />
            <Skeleton className="mt-4 h-44 w-full" />
          </div>
        </div>
        <div className={`${card} h-28`}>
          <Skeleton className="h-5 w-48" />
          <Skeleton className="mt-4 h-10 w-full" />
        </div>
      </div>
      <p className="sr-only">Loading the dashboard for {name}…</p>
    </div>
  )
}

export function AdminDashboard() {
  const { user } = useAuth()
  const query = useQuery({
    queryKey: ['dashboard', 'admin'],
    queryFn: fetchAdminDashboard,
    retry: false,
    staleTime: 0,
    refetchOnWindowFocus: true,
  })

  const permissions = user?.permissions ?? []
  const can = (permission: string) => permissions.includes(permission)
  const canEmployeeRead = can('EMPLOYEE_READ')
  const canApproveLeave = can('LEAVE_REQUEST_APPROVE')
  const canReviewRegularizations = can('ATTENDANCE_REGULARIZATION_REVIEW')
  const canReadAttendance = can('ATTENDANCE_READ') || can('ATTENDANCE_TEAM_READ')
  const canReadAuditLog = can('AUDIT_LOG_READ')
  const canViewDepartments = can('ORG_DEPARTMENT_READ')
  const canSelfLeave =
    can('LEAVE_REQUEST_SELF_READ') || can('LEAVE_REQUEST_SELF_CREATE')

  const leaveManagementTo = canApproveLeave
    ? '/dashboard/leave/approvals'
    : canSelfLeave
      ? '/dashboard/leave/my'
      : undefined

  if (query.isLoading) {
    return (
      <div className="space-y-4">
        <PageHeader
          title={`Welcome, ${user?.fullName ?? 'there'}`}
          description="Loading your organization overview…"
        />
        <DashboardSkeleton name={user?.fullName ?? 'your organization'} />
      </div>
    )
  }

  if (query.isError) {
    return (
      <div className="space-y-4">
        <PageHeader
          title={`Welcome, ${user?.fullName ?? 'there'}`}
          description="Today at a glance across your organisation."
        />
        <DashboardError
          error={query.error}
          fallback="Unable to load the dashboard."
          onRetry={() => query.refetch()}
        />
      </div>
    )
  }

  const dashboard = query.data
  if (!dashboard) {
    return null
  }

  const employees = dashboard.employees
  const onLeaveToday = dashboard.leave?.employeesOnLeaveToday ?? null
  const pendingLeave = dashboard.leave?.pendingApprovals ?? null
  const pendingRegularizations = dashboard.pendingRegularizations
  const pendingTotal =
    pendingLeave === null && pendingRegularizations === null
      ? null
      : (pendingLeave ?? 0) + (pendingRegularizations ?? 0)
  const pendingHintParts: string[] = []
  if (pendingLeave !== null) {
    pendingHintParts.push(`${pendingLeave} leave`)
  }
  if (pendingRegularizations !== null) {
    pendingHintParts.push(`${pendingRegularizations} regularization`)
  }
  const pendingTo = canApproveLeave
    ? '/dashboard/leave/approvals'
    : canReviewRegularizations
      ? '/dashboard/attendance/regularization/review'
      : undefined

  const operationalMetrics: OperationalMetric[] = [
    {
      key: 'pendingOvertime',
      label: 'Pending overtime',
      value: dashboard.pendingOvertime,
      hint:
        dashboard.pendingOvertime === null ? 'Not available for your role' : 'Awaiting review',
      icon: Timer,
      tone: 'amber',
      to: canReadAttendance ? '/dashboard/attendance/overtime' : undefined,
    },
    {
      key: 'missingPunches',
      label: 'Missing punches',
      value: dashboard.openMissingPunches,
      hint:
        dashboard.openMissingPunches === null
          ? 'Not available for your role'
          : 'Open detections',
      icon: FileClock,
      tone: 'amber',
      to: canReadAttendance ? '/dashboard/attendance/missing-punches' : undefined,
    },
    {
      key: 'probationDue',
      label: 'Probation due',
      value: dashboard.probationDue,
      hint: dashboard.probationDue === null ? 'Not available for your role' : 'Within 30 days',
      icon: UserCheck,
      tone: 'navy',
      to: canEmployeeRead ? '/dashboard/employees' : undefined,
    },
    {
      key: 'openExits',
      label: 'Open exits',
      value: dashboard.openExits,
      hint: dashboard.openExits === null ? 'Not available for your role' : 'Clearance not complete',
      icon: LogOut,
      tone: 'violet',
      to: canEmployeeRead ? '/dashboard/employees' : undefined,
    },
  ]

  const alertsAvailable =
    dashboard.leave !== null ||
    dashboard.pendingRegularizations !== null ||
    dashboard.pendingOvertime !== null ||
    dashboard.openMissingPunches !== null ||
    dashboard.probationDue !== null ||
    dashboard.openExits !== null

  const alerts: HrAlert[] | null = !alertsAvailable
    ? null
    : [
        ...(pendingLeave !== null && pendingLeave > 0
          ? [
              {
                id: 'leave-approvals',
                severity: 'warning' as const,
                message: `${plural(pendingLeave, 'leave request')} pending approval`,
                to: canApproveLeave ? '/dashboard/leave/approvals' : undefined,
              },
            ]
          : []),
        ...(pendingRegularizations !== null && pendingRegularizations > 0
          ? [
              {
                id: 'regularizations',
                severity: 'warning' as const,
                message: `${plural(pendingRegularizations, 'attendance regularization')} pending review`,
                to: canReviewRegularizations
                  ? '/dashboard/attendance/regularization/review'
                  : undefined,
              },
            ]
          : []),
        ...(dashboard.pendingOvertime !== null && dashboard.pendingOvertime > 0
          ? [
              {
                id: 'overtime',
                severity: 'warning' as const,
                message: `${plural(dashboard.pendingOvertime, 'overtime entry', 'overtime entries')} pending review`,
                to: canReadAttendance ? '/dashboard/attendance/overtime' : undefined,
              },
            ]
          : []),
        ...(dashboard.openMissingPunches !== null && dashboard.openMissingPunches > 0
          ? [
              {
                id: 'missing-punches',
                severity: 'info' as const,
                message: `${plural(dashboard.openMissingPunches, 'missing punch', 'missing punches')} to review`,
                to: canReadAttendance
                  ? '/dashboard/attendance/missing-punches'
                  : undefined,
              },
            ]
          : []),
        ...(dashboard.probationDue !== null && dashboard.probationDue > 0
          ? [
              {
                id: 'probation',
                severity: 'info' as const,
                message: `${plural(dashboard.probationDue, 'probation deadline')} due within 30 days`,
                to: canEmployeeRead ? '/dashboard/employees' : undefined,
              },
            ]
          : []),
        ...(dashboard.openExits !== null && dashboard.openExits > 0
          ? [
              {
                id: 'exits',
                severity: 'info' as const,
                message: `${plural(dashboard.openExits, 'open exit case')} awaiting clearance`,
                to: canEmployeeRead ? '/dashboard/employees' : undefined,
              },
            ]
          : []),
      ]

  return (
    <div className="space-y-4">
      <div className="grid grid-cols-1 gap-4 xl:relative xl:grid-cols-[minmax(0,1fr)_288px]">
      <div className="min-w-0 space-y-4 xl:col-start-1 xl:row-start-1">
        <WelcomeBanner
          dashboard={dashboard}
          lastUpdated={query.dataUpdatedAt || null}
          isFetching={query.isFetching}
          onRefresh={() => query.refetch()}
        />

        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-5">
          <KpiCard
            label="Total employees"
            value={employees?.totalEmployees ?? null}
            icon={Users}
            tone="navy"
            hint={canEmployeeRead ? 'All employee records' : 'Not available for your role'}
            to={canEmployeeRead ? '/dashboard/employees' : undefined}
          />
          <KpiCard
            label="Active employees"
            value={employees?.activeEmployees ?? null}
            icon={UserCheck}
            tone="green"
            hint={canEmployeeRead ? 'Currently active' : 'Not available for your role'}
            to={canEmployeeRead ? '/dashboard/employees' : undefined}
          />
          <KpiCard
            label="On leave today"
            value={onLeaveToday}
            icon={CalendarClock}
            tone="amber"
            hint={onLeaveToday === null ? 'Not available for your role' : 'Approved leave today'}
            to={leaveManagementTo}
          />
          <KpiCard
            label="Pending requests"
            value={pendingTotal}
            icon={ClipboardCheck}
            tone="violet"
            hint={
              pendingTotal === null
                ? 'Not available for your role'
                : pendingHintParts.length > 0
                  ? pendingHintParts.join(' · ')
                  : 'Nothing waiting'
            }
            to={pendingTo}
          />
          <KpiCard
            label="New joiners this month"
            value={dashboard.newJoinersThisMonth}
            icon={UserPlus}
            tone="orange"
            hint={
              dashboard.newJoinersThisMonth === null
                ? 'Not available for your role'
                : 'Joined this month'
            }
            to={canEmployeeRead ? '/dashboard/employees' : undefined}
          />
        </div>

        <OperationalMetrics items={operationalMetrics} />
      </div>

      <aside
        aria-label="Dashboard shortcuts and activity"
        className="flex min-w-0 flex-col gap-4 xl:absolute xl:inset-y-0 xl:right-0 xl:w-[288px]"
      >
        <QuickActions />
        <RecentActivityPanel
          activities={dashboard.recentActivity}
          canReadAuditLog={canReadAuditLog}
          permissions={permissions}
          timezone={dashboard.timezone}
        />
      </aside>

      <div className="min-w-0 xl:col-start-1 xl:row-start-2">
        <div className="grid grid-cols-1 gap-4 md:grid-cols-12">
          <div className="h-full min-w-0 md:col-span-12 xl:col-span-7">
            <EmployeeTrendChart points={dashboard.employeeTrend} />
          </div>

          <div className="h-full min-w-0 md:col-span-12 xl:col-span-5">
            <EmployeeStatusDonut employees={employees} onLeaveToday={onLeaveToday} />
          </div>
        </div>
      </div>
      </div>

      <div className="min-w-0 space-y-4">
        {dashboard.setupProgress && (
          <SetupChecklist setup={dashboard.setupProgress} tenantSlug={user?.tenantSlug} />
        )}

        <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
          <div className="h-full min-w-0">
            <DepartmentOverview
              items={dashboard.departmentOverview}
              canViewDetails={canViewDepartments}
            />
          </div>

          <div className="h-full min-w-0">
            <UpcomingLeaves items={dashboard.upcomingLeaves} viewAllTo={leaveManagementTo} />
          </div>

          <div className="h-full min-w-0">
            <HrAlertsPanel alerts={alerts} />
          </div>
        </div>

        {dashboard.attendanceToday && (
          <Card className="flex h-full w-full min-w-0 flex-col">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-brand-navy/10 text-brand-navy">
                  <CalendarCheck className="h-4 w-4" aria-hidden="true" />
                </span>
                <h2 className="text-base font-semibold text-text-primary">Attendance Today</h2>
              </div>
              <span className="text-sm text-text-secondary">
                {formatLeaveDate(dashboard.attendanceToday.date)}
              </span>
            </div>
            <div className="mt-3 w-full min-w-0">
              <AttendanceBreakdown counts={dashboard.attendanceToday} />
            </div>
          </Card>
        )}

        {(dashboard.attendanceTrend || dashboard.leaveByType) && (
          <div className="grid grid-cols-1 gap-4 md:grid-cols-12">
            {dashboard.attendanceTrend && (
              <div className="h-full min-w-0 md:col-span-12 xl:col-span-7">
                <AttendanceTrendChart points={dashboard.attendanceTrend} />
              </div>
            )}
            {dashboard.leaveByType && (
              <div className="h-full min-w-0 md:col-span-12 xl:col-span-5">
                <LeaveByTypeChart items={dashboard.leaveByType} />
              </div>
            )}
          </div>
        )}

        {(dashboard.leave || dashboard.pendingRegularizations !== null) && (
          <div className="flex min-w-0 flex-wrap gap-4">
            {dashboard.leave && canApproveLeave && (
              <Link
                to="/dashboard/leave/approvals"
                className="text-sm font-medium text-brand-navy hover:underline"
              >
                Review leave approvals
              </Link>
            )}
            {dashboard.pendingRegularizations !== null && canReviewRegularizations && (
              <Link
                to="/dashboard/attendance/regularization/review"
                className="text-sm font-medium text-brand-navy hover:underline"
              >
                Review regularizations
              </Link>
            )}
          </div>
        )}

        {dashboard.upcomingHolidays && (
          <Card className="w-full min-w-0">
            <div className="flex items-center gap-2">
              <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-brand-orange/10 text-brand-orange-strong">
                <CalendarDays className="h-4 w-4" aria-hidden="true" />
              </span>
              <h2 className="text-base font-semibold text-text-primary">
                Upcoming Holidays · Next 30 Days
              </h2>
            </div>
            <div className="mt-3">
              {dashboard.upcomingHolidays.length === 0 ? (
                <EmptyState title="No holidays scheduled in the next 30 days." />
              ) : (
                <ul className="divide-y divide-border-subtle">
                  {dashboard.upcomingHolidays.map((holiday) => (
                    <li
                      key={`${holiday.holidayDate}-${holiday.holidayName}`}
                      className="flex flex-wrap items-center justify-between gap-2 py-2"
                    >
                      <span className="text-sm font-medium text-text-primary">
                        {holiday.holidayName}
                      </span>
                      <span className="text-sm text-text-secondary">
                        {formatLeaveDate(holiday.holidayDate)}
                        {holiday.applicableWorkLocationName
                          ? ` · ${holiday.applicableWorkLocationName}`
                          : ''}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </Card>
        )}
      </div>
    </div>
  )
}
