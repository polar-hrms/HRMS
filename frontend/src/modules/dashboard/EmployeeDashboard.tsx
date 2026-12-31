import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { RotateCw } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { EmptyState } from '../../components/ui/EmptyState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { StatCard } from '../../components/ui/StatCard'
import { StatusBadge } from '../../components/StatusBadge'
import { checkIn, checkOut } from '../attendance/api'
import { formatMinutes, formatTime, statusLabel } from '../attendance/format'
import { useCodeSetLabel } from '../platform/codeSetApi'
import {
  formatDays,
  formatLeaveDate,
  formatLeaveDateTime,
  LEAVE_STATUS_LABELS,
} from '../leave/format'
import type { LeaveRequestStatus } from '../leave/types'
import { fetchEmployeeDashboard } from './api'
import { DashboardError } from './components/DashboardError'
import type { TodayAttendance } from './types'

const MONTH_LABELS = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
]

function leaveStatusLabel(status: string): string {
  return LEAVE_STATUS_LABELS[status as LeaveRequestStatus] ?? status.replaceAll('_', ' ')
}

/**
 * DASH-008: when an action is unavailable, say why. The row is always
 * rendered; only its reason changes.
 */
function actionReason(
  attendance: TodayAttendance,
  canCheckIn: boolean,
  canCheckOut: boolean
): string | null {
  if (attendance.canCheckIn && !canCheckIn) {
    return 'Your role does not include attendance check-in permission.'
  }
  if (attendance.canCheckOut && !canCheckOut) {
    return 'Your role does not include attendance check-out permission.'
  }
  if (attendance.canCheckIn || attendance.canCheckOut) {
    return null
  }
  switch (attendance.status) {
    case 'ON_LEAVE':
      return 'You are on approved leave today, so there is nothing to check in.'
    case 'ABSENT':
      return 'You are marked absent today. Ask HR to regularize the day if you worked.'
    case 'HOLIDAY':
      return 'Today is a holiday, so no attendance is required.'
    case 'WEEKLY_OFF':
      return 'Today is a weekly off, so no attendance is required.'
    case 'HALF_DAY':
      return 'Your half day is already recorded for today.'
    case 'PRESENT':
    case 'WORK_FROM_HOME':
      return attendance.checkInAt && attendance.checkOutAt
        ? `Day complete — checked in ${formatLeaveDateTime(
            attendance.checkInAt
          )}, checked out ${formatLeaveDateTime(attendance.checkOutAt)}.`
        : 'Your attendance is already recorded for today.'
    default:
      return 'Attendance is not open for today yet. Refresh in a moment or contact HR.'
  }
}

export function EmployeeDashboard() {
  const resolveStatusLabel = useCodeSetLabel('ATTENDANCE_STATUS')
  const displayStatusLabel = (status: string) =>
    resolveStatusLabel(status, statusLabel(status))
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const query = useQuery({
    queryKey: ['dashboard', 'employee'],
    queryFn: fetchEmployeeDashboard,
    retry: false,
    staleTime: 0,
    refetchOnWindowFocus: true,
  })
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: ['dashboard', 'employee'] })

  const checkInMutation = useMutation({
    mutationFn: () => checkIn({}),
    onSuccess: refresh,
  })
  const checkOutMutation = useMutation({
    mutationFn: () => checkOut({}),
    onSuccess: refresh,
  })

  const lastUpdated = query.dataUpdatedAt
    ? new Date(query.dataUpdatedAt).toLocaleTimeString('en-IN', {
        hour: '2-digit',
        minute: '2-digit',
      })
    : null

  const header = (
    <PageHeader
      title={
        query.data?.profile ? `Welcome, ${query.data.profile.fullName}` : 'My dashboard'
      }
      description="Your shift, attendance, and leave at a glance."
      meta={
        <>
          {lastUpdated ? `As of ${lastUpdated}` : 'Loading…'}
          {query.data?.todayAttendance
            ? ` · ${formatLeaveDate(query.data.todayAttendance.attendanceDate)}`
            : ''}
        </>
      }
      actions={
        <Button
          variant="secondary"
          size="sm"
          onClick={() => query.refetch()}
          loading={query.isFetching}
        >
          <RotateCw className="h-4 w-4" aria-hidden="true" />
          Refresh
        </Button>
      }
    />
  )

  if (query.isLoading) {
    return (
      <div className="space-y-4">
        {header}
        <SkeletonCards count={6} />
      </div>
    )
  }

  if (query.isError) {
    return (
      <div className="space-y-4">
        {header}
        <DashboardError
          error={query.error}
          fallback="Unable to load your dashboard."
          onRetry={() => query.refetch()}
        />
      </div>
    )
  }

  const dashboard = query.data
  if (!dashboard) {
    return null
  }

  const canCheckInPermission = user?.permissions.includes('ATTENDANCE_CHECK_IN') ?? false
  const canCheckOutPermission = user?.permissions.includes('ATTENDANCE_CHECK_OUT') ?? false
  const actionError = checkInMutation.error ?? checkOutMutation.error
  const attendance = dashboard.todayAttendance
  const reason = attendance
    ? actionReason(attendance, canCheckInPermission, canCheckOutPermission)
    : null
  const month = dashboard.monthAttendance

  return (
    <div className="space-y-4">
      {header}

      <div className="grid grid-cols-1 gap-4 xl:grid-cols-2">
        {dashboard.todayShift && (
          <Card>
            <h2 className="text-base font-semibold text-text-primary">Today&apos;s shift</h2>
            <div className="mt-3 flex flex-wrap items-center gap-2">
              <span className="text-lg font-semibold text-text-primary">
                {dashboard.todayShift.shiftName}
              </span>
              <span className="rounded bg-surface-muted px-2 py-0.5 text-xs font-medium text-text-secondary">
                {dashboard.todayShift.shiftCode}
              </span>
              {dashboard.todayShift.isOvernight && (
                <span className="rounded bg-indigo-100 px-2 py-0.5 text-xs font-medium text-indigo-800">
                  Overnight · ends next day
                </span>
              )}
            </div>
            <p className="mt-2 text-sm text-text-secondary">
              {formatTime(dashboard.todayShift.startTime)} –{' '}
              {formatTime(dashboard.todayShift.endTime)}
            </p>
          </Card>
        )}

        {attendance && (
          <Card>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-base font-semibold text-text-primary">
                Today&apos;s attendance
              </h2>
              <StatusBadge status={attendance.status} label={displayStatusLabel(attendance.status)} />
            </div>
            <dl className="mt-3 grid grid-cols-1 gap-3 text-sm sm:grid-cols-3">
              <div>
                <dt className="text-text-muted">Check in</dt>
                <dd className="font-medium text-text-primary">
                  {attendance.checkInAt ? formatLeaveDateTime(attendance.checkInAt) : '-'}
                </dd>
              </div>
              <div>
                <dt className="text-text-muted">Check out</dt>
                <dd className="font-medium text-text-primary">
                  {attendance.checkOutAt ? formatLeaveDateTime(attendance.checkOutAt) : '-'}
                </dd>
              </div>
              <div>
                <dt className="text-text-muted">Worked</dt>
                <dd className="font-medium text-text-primary">
                  {formatMinutes(attendance.workedMinutes)}
                </dd>
              </div>
            </dl>
            {/* DASH-008: the row always exists; the reason explains a disabled action. */}
            <div className="mt-4 flex flex-wrap items-center gap-2">
              <Button
                onClick={() => checkInMutation.mutate()}
                disabled={!attendance.canCheckIn || !canCheckInPermission}
                loading={checkInMutation.isPending}
              >
                Check in
              </Button>
              <Button
                onClick={() => checkOutMutation.mutate()}
                disabled={!attendance.canCheckOut || !canCheckOutPermission}
                loading={checkOutMutation.isPending}
              >
                Check out
              </Button>
            </div>
            {reason && <p className="mt-2 text-sm text-text-secondary">{reason}</p>}
            {actionError && (
              <p className="mt-3 text-sm text-red-700">
                {apiErrorMessage(actionError, 'Unable to update attendance.')}
              </p>
            )}
          </Card>
        )}
      </div>

      {month && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">
            Month attendance · {MONTH_LABELS[month.month - 1] ?? month.month} {month.year}
          </h2>
          <div className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-5 xl:grid-cols-9">
            {[
              ['Present', month.presentDays],
              ['Half days', month.halfDays],
              ['Absent', month.absentDays],
              ['On leave', month.onLeaveDays],
              ['Weekly off', month.weeklyOffDays],
              ['Holiday', month.holidayDays],
              ['Not marked', month.notMarkedDays],
              // BE-005: late and early departures are already computed server-side.
              ['Late arrivals', month.lateDays],
              ['Early departures', month.earlyDepartures],
            ].map(([label, value]) => (
              <div key={label} className="rounded-lg border border-border-subtle p-2">
                <p className="text-xs text-text-muted">{label}</p>
                <p className="text-lg font-semibold text-text-primary">{value}</p>
              </div>
            ))}
          </div>
          <p className="mt-3 text-sm text-text-secondary">
            Worked: {formatMinutes(month.totalWorkedMinutes)}
          </p>
        </Card>
      )}

      {dashboard.profile && (
        <Card>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-base font-semibold text-text-primary">Profile</h2>
            <StatusBadge status={dashboard.profile.employmentStatus} />
          </div>
          <dl className="mt-4 grid grid-cols-1 gap-4 text-sm sm:grid-cols-2 lg:grid-cols-3">
            <div>
              <dt className="text-text-muted">Employee code</dt>
              <dd className="font-medium text-text-primary">
                {dashboard.profile.employeeCode}
              </dd>
            </div>
            <div>
              <dt className="text-text-muted">Designation</dt>
              <dd className="font-medium text-text-primary">
                {dashboard.profile.designationName ?? '-'}
              </dd>
            </div>
            <div>
              <dt className="text-text-muted">Department</dt>
              <dd className="font-medium text-text-primary">
                {dashboard.profile.departmentName ?? '-'}
              </dd>
            </div>
            <div>
              <dt className="text-text-muted">Work location</dt>
              <dd className="font-medium text-text-primary">
                {dashboard.profile.workLocationName ?? '-'}
              </dd>
            </div>
            <div>
              <dt className="text-text-muted">Date of joining</dt>
              <dd className="font-medium text-text-primary">
                {formatLeaveDate(dashboard.profile.dateOfJoining)}
              </dd>
            </div>
            <div>
              <dt className="text-text-muted">Reporting manager</dt>
              <dd className="font-medium text-text-primary">
                {dashboard.profile.reportingManagerName ?? '-'}
              </dd>
            </div>
          </dl>
        </Card>
      )}

      {dashboard.leaveBalances && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">
            Leave balances · current year
          </h2>
          <div className="mt-4">
            {dashboard.leaveBalances.length === 0 ? (
              <EmptyState title="No leave balances are configured for this year." />
            ) : (
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {dashboard.leaveBalances.map((balance) => (
                  <div
                    key={balance.leaveTypeId}
                    className="rounded-lg border border-border-default p-4"
                  >
                    <p className="text-sm font-medium text-text-primary">
                      {balance.leaveTypeName ?? balance.leaveTypeCode ?? 'Leave'}
                    </p>
                    <p className="mt-1 text-2xl font-semibold text-text-primary">
                      {formatDays(balance.balanceDays)}
                    </p>
                    <p className="text-xs text-text-muted">
                      Used {formatDays(balance.usedDays)}
                      {balance.annualEntitlementDays !== null
                        ? ` of ${formatDays(balance.annualEntitlementDays)}`
                        : ''}
                    </p>
                  </div>
                ))}
              </div>
            )}
          </div>
        </Card>
      )}

      {dashboard.pendingLeaveRequests !== null && (
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <StatCard
            label="Pending leave requests"
            value={dashboard.pendingLeaveRequests}
            tone="warning"
            to="/dashboard/leave/my"
          />
        </div>
      )}

      {dashboard.recentLeaveRequests && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">Recent leave requests</h2>
          <div className="mt-4">
            {dashboard.recentLeaveRequests.length === 0 ? (
              <EmptyState title="You have no leave requests yet." />
            ) : (
              <ul className="divide-y divide-border-subtle">
                {dashboard.recentLeaveRequests.map((request) => (
                  <li
                    key={request.leaveRequestId}
                    className="flex flex-wrap items-center justify-between gap-2 py-2"
                  >
                    <div>
                      <p className="text-sm font-medium text-text-primary">
                        {request.leaveTypeCode ?? 'Leave'} ·{' '}
                        {formatLeaveDate(request.startDate)} –{' '}
                        {formatLeaveDate(request.endDate)}
                      </p>
                      <p className="text-xs text-text-muted">
                        {formatDays(request.totalDays)} day(s) · applied{' '}
                        {formatLeaveDate(request.appliedAt)}
                      </p>
                    </div>
                    {/* DASH-013: a label, never a raw enum. */}
                    <StatusBadge
                      status={request.status}
                      label={leaveStatusLabel(request.status)}
                    />
                  </li>
                ))}
              </ul>
            )}
          </div>
        </Card>
      )}
    </div>
  )
}
