import { useQuery } from '@tanstack/react-query'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { StatusBadge } from '../../components/StatusBadge'
import { fetchAttendanceRecords } from '../attendance/api'
import {
  currentMonthValue,
  formatDate,
  formatMinutes,
  formatTime,
  monthRange,
  statusLabel,
} from '../attendance/format'
import type { AttendanceRecord } from '../attendance/types'
import { fetchLeaveRequests } from '../leave/api'
import { formatDays, formatLeaveDate } from '../leave/format'
import type { LeaveRequest } from '../leave/types'

/** Read-only attendance tab on the employee profile (TA-14). */
export function EmployeeAttendancePanel({ employeeId }: { employeeId: string }) {
  const range = monthRange(currentMonthValue())
  const query = useQuery({
    queryKey: ['employee-attendance', employeeId, range],
    queryFn: () =>
      fetchAttendanceRecords({
        page: 0,
        size: 60,
        employeeId,
        from: range.from,
        to: range.to,
        sort: 'date',
        direction: 'desc',
      }),
    retry: false,
  })

  const columns: Column<AttendanceRecord>[] = [
    {
      key: 'date',
      header: 'Date',
      render: (record) => formatDate(record.attendanceDate),
    },
    {
      key: 'status',
      header: 'Status',
      render: (record) => (
        <StatusBadge status={record.status} label={statusLabel(record.status)} />
      ),
    },
    { key: 'checkIn', header: 'Check in', render: (record) => formatTime(record.checkInAt) },
    { key: 'checkOut', header: 'Check out', render: (record) => formatTime(record.checkOutAt) },
    {
      key: 'worked',
      header: 'Worked',
      render: (record) => formatMinutes(record.workedMinutes),
    },
    {
      key: 'shift',
      header: 'Shift',
      render: (record) => record.shiftCode ?? '—',
    },
  ]

  return (
    <Card className="p-4" padded={false}>
      <h2 className="mb-3 text-base font-semibold text-text-primary">
        Attendance · this month
      </h2>
      <DataTable
        data={query.data?.content}
        columns={columns}
        rowKey={(record) => record.attendanceId}
        loading={query.isLoading}
        error={query.isError ? query.error : undefined}
        onRetry={() => query.refetch()}
        caption="Employee attendance"
        empty={{ title: 'No attendance records this month.' }}
      />
    </Card>
  )
}

/** Read-only leave tab on the employee profile (TA-14). */
export function EmployeeLeavePanel({ employeeId }: { employeeId: string }) {
  const query = useQuery({
    queryKey: ['employee-leave', employeeId],
    queryFn: () =>
      fetchLeaveRequests({
        page: 0,
        size: 60,
        employeeId,
        sort: 'appliedAt',
        direction: 'desc',
      }),
    retry: false,
  })

  const columns: Column<LeaveRequest>[] = [
    {
      key: 'type',
      header: 'Leave type',
      render: (request) => request.leaveTypeName ?? request.leaveTypeCode ?? 'Leave',
    },
    {
      key: 'dates',
      header: 'Dates',
      render: (request) =>
        `${formatLeaveDate(request.startDate)} – ${formatLeaveDate(request.endDate)}`,
    },
    { key: 'days', header: 'Days', render: (request) => formatDays(request.totalDays) },
    {
      key: 'status',
      header: 'Status',
      render: (request) => (
        <StatusBadge status={request.status} label={request.status} />
      ),
    },
    { key: 'reason', header: 'Reason', render: (request) => request.reason },
    {
      key: 'remarks',
      header: 'Remarks',
      render: (request) => request.reviewRemarks ?? '—',
    },
  ]

  return (
    <Card className="p-4" padded={false}>
      <h2 className="mb-3 text-base font-semibold text-text-primary">Leave history</h2>
      <DataTable
        data={query.data?.content}
        columns={columns}
        rowKey={(request) => request.leaveRequestId}
        loading={query.isLoading}
        error={query.isError ? query.error : undefined}
        onRetry={() => query.refetch()}
        caption="Employee leave requests"
        empty={{ title: 'No leave requests for this employee.' }}
      />
    </Card>
  )
}
