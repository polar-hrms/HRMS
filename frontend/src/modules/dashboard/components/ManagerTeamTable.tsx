import { useQuery } from '@tanstack/react-query'
import { ArrowRight, Users } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Avatar } from '../../../components/ui/Avatar'
import { Badge, type BadgeTone } from '../../../components/ui/Badge'
import { Card } from '../../../components/ui/Card'
import { DataTable, type Column } from '../../../components/ui/DataTable'
import { Skeleton } from '../../../components/ui/Skeleton'
import { fetchMyTeam } from '../../employees/api'
import { fetchAttendanceRecords } from '../../attendance/api'
import type { AttendanceStatus } from '../../attendance/types'
import type { EmployeeSummary } from '../../../types/employee'

const STATUS_META: Record<AttendanceStatus, { label: string; tone: BadgeTone }> = {
  PRESENT: { label: 'Present', tone: 'success' },
  WORK_FROM_HOME: { label: 'Work from home', tone: 'info' },
  HALF_DAY: { label: 'Half day', tone: 'warning' },
  ABSENT: { label: 'Absent', tone: 'error' },
  ON_LEAVE: { label: 'On leave', tone: 'info' },
  WEEKLY_OFF: { label: 'Weekly off', tone: 'neutral' },
  HOLIDAY: { label: 'Holiday', tone: 'info' },
  NOT_MARKED: { label: 'Not marked', tone: 'neutral' },
}

function fullName(employee: EmployeeSummary): string {
  const name = [employee.firstName, employee.middleName, employee.lastName]
    .filter(Boolean)
    .join(' ')
  return name || employee.employeeCode || 'Employee'
}

/**
 * Direct reports with their designation and today's attendance status. The
 * roster comes from the existing /employees/me/team endpoint and today's
 * records from the team-scoped attendance list; when the record list is
 * incomplete, uncovered employees show a dash instead of a guessed status.
 */
export function ManagerTeamTable({
  today,
  canReadTeam,
  canReadAttendance,
}: {
  today: string
  canReadTeam: boolean
  canReadAttendance: boolean
}) {
  const teamQuery = useQuery({
    queryKey: ['employees', 'me', 'team'],
    queryFn: fetchMyTeam,
    enabled: canReadTeam,
    retry: false,
  })

  const attendanceQuery = useQuery({
    queryKey: ['dashboard', 'manager', 'team-attendance', today],
    queryFn: () =>
      fetchAttendanceRecords({ from: today, to: today, page: 0, size: 100 }),
    enabled: canReadAttendance,
    retry: false,
  })

  if (!canReadTeam) {
    return null
  }

  const records = attendanceQuery.data?.content
  const completeRoster =
    attendanceQuery.data !== undefined &&
    attendanceQuery.data.totalElements <= attendanceQuery.data.content.length
  const recordByEmployee = new Map(
    (records ?? []).map((record) => [record.employeeId, record])
  )

  const renderStatus = (employeeId: string) => {
    if (!canReadAttendance) {
      return <span className="text-xs text-text-muted">—</span>
    }
    if (attendanceQuery.isLoading) {
      return <Skeleton className="h-4 w-16" />
    }
    if (attendanceQuery.isError) {
      return <span className="text-xs text-text-muted">—</span>
    }
    const record = recordByEmployee.get(employeeId)
    if (!record) {
      return completeRoster ? (
        <Badge tone={STATUS_META.NOT_MARKED.tone}>{STATUS_META.NOT_MARKED.label}</Badge>
      ) : (
        <span className="text-xs text-text-muted">—</span>
      )
    }
    const meta = STATUS_META[record.status]
    return <Badge tone={meta.tone}>{meta.label}</Badge>
  }

  const columns: Column<EmployeeSummary>[] = [
    {
      key: 'employee',
      header: 'Employee',
      render: (employee) => (
        <div className="flex min-w-0 items-center gap-2">
          <Avatar name={fullName(employee)} size="sm" variant="colorful" />
          <div className="min-w-0">
            <p className="truncate text-sm font-medium text-text-primary">
              {fullName(employee)}
            </p>
            <p className="font-mono text-xs text-text-muted">
              {employee.employeeCode || '—'}
            </p>
          </div>
        </div>
      ),
    },
    {
      key: 'designation',
      header: 'Designation',
      render: (employee) => (
        <span className="text-sm text-text-secondary">
          {employee.designationName || '—'}
        </span>
      ),
    },
    {
      key: 'attendance',
      header: 'Attendance status',
      render: (employee) => renderStatus(employee.employeeId),
    },
    {
      key: 'action',
      header: 'Action',
      align: 'right',
      render: (employee) => (
        <Link
          to={`/dashboard/employees/${employee.employeeId}`}
          className="inline-flex items-center gap-1 rounded-sm text-sm font-medium text-brand-navy hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
        >
          View
          <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
        </Link>
      ),
    },
  ]

  return (
    <Card className="flex h-full min-w-0 flex-col">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-brand-navy/10 text-brand-navy">
            <Users className="h-4 w-4" aria-hidden="true" />
          </span>
          <h2 className="text-base font-semibold text-text-primary">My team</h2>
        </div>
        <Link
          to="/dashboard/my-team"
          className="inline-flex items-center gap-1 rounded-sm text-xs font-medium text-brand-navy hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy"
        >
          View all team members
          <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
        </Link>
      </div>
      <div className="mt-3 min-w-0">
        <DataTable
          data={teamQuery.data}
          columns={columns}
          rowKey={(employee) => employee.employeeId}
          loading={teamQuery.isLoading}
          error={teamQuery.isError ? teamQuery.error : undefined}
          onRetry={() => teamQuery.refetch()}
          caption="My team members"
          empty={{ title: 'No team members found.' }}
        />
      </div>
    </Card>
  )
}
