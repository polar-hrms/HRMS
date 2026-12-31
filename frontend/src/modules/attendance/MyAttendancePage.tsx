import { useState } from 'react'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { StatusBadge } from '../../components/StatusBadge'
import { useCodeSetLabel } from '../platform/codeSetApi'
import type { AttendanceRecord } from './types'
import {
  checkIn,
  checkOut,
  deselectOptionalHoliday,
  fetchMyAttendance,
  fetchOptionalHolidays,
  selectOptionalHoliday,
} from './api'
import {
  currentMonthValue,
  formatDate,
  formatMinutes,
  formatTime,
  monthRange,
  statusLabel,
} from './format'

const FALLBACK_OPTIONAL_HOLIDAY_YEAR = new Date().getFullYear()

export function MyAttendancePage() {
  const resolveStatusLabel = useCodeSetLabel('ATTENDANCE_STATUS')
  const displayStatusLabel = (status: string) =>
    resolveStatusLabel(status, statusLabel(status))
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const [month, setMonth] = useState(currentMonthValue)
  const [actionError, setActionError] = useState<string | null>(null)
  const range = monthRange(month)

  const canCheckIn = user?.permissions.includes('ATTENDANCE_CHECK_IN') ?? false
  const canCheckOut = user?.permissions.includes('ATTENDANCE_CHECK_OUT') ?? false

  const attendanceQuery = useQuery({
    queryKey: ['my-attendance', range.from, range.to],
    queryFn: () => fetchMyAttendance(range),
    retry: false,
  })

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['my-attendance'] })
  }

  const checkInMutation = useMutation({
    mutationFn: () => checkIn({}),
    onSuccess: () => {
      setActionError(null)
      invalidate()
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to check in.'))
    },
  })

  const checkOutMutation = useMutation({
    mutationFn: () => checkOut({}),
    onSuccess: () => {
      setActionError(null)
      invalidate()
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to check out.'))
    },
  })

  const optionalYear = Number(month.slice(0, 4)) || FALLBACK_OPTIONAL_HOLIDAY_YEAR
  const optionalQuery = useQuery({
    queryKey: ['optional-holidays', optionalYear],
    queryFn: () => fetchOptionalHolidays(optionalYear),
    retry: false,
  })
  const optionalMutation = useMutation({
    mutationFn: (input: { holidayId: string; selected: boolean }) =>
      input.selected
        ? selectOptionalHoliday(input.holidayId)
        : deselectOptionalHoliday(input.holidayId),
    onSuccess: (data) => {
      setActionError(null)
      queryClient.setQueryData(['optional-holidays', optionalYear], data)
    },
    onError: (error) => {
      setActionError(apiErrorMessage(error, 'Unable to update the optional holiday selection.'))
    },
  })

  const records = attendanceQuery.data?.records ?? []
  const summary = attendanceQuery.data?.summary

  const columns: Column<AttendanceRecord>[] = [
    { key: 'date', header: 'Date', render: (record) => formatDate(record.attendanceDate) },
    {
      key: 'status',
      header: 'Status',
      render: (record) => (
        <StatusBadge status={record.status} label={displayStatusLabel(record.status)} />
      ),
    },
    { key: 'checkIn', header: 'Check in', render: (record) => formatTime(record.checkInAt) },
    { key: 'checkOut', header: 'Check out', render: (record) => formatTime(record.checkOutAt) },
    { key: 'worked', header: 'Worked', render: (record) => formatMinutes(record.workedMinutes) },
    {
      key: 'lateEarly',
      header: 'Late / early',
      render: (record) => `${record.lateMinutes}m / ${record.earlyDepartureMinutes}m`,
    },
    { key: 'remarks', header: 'Remarks', render: (record) => record.remarks || '-' },
  ]
  const openRecord = records.find((record) => record.checkInAt && !record.checkOutAt)

  return (
    <RequirePermission permission="ATTENDANCE_SELF_READ">
      <div className="max-w-6xl mx-auto space-y-4">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
          <PageHeader title="My Attendance" description="Check in, check out, and review your monthly attendance." />
          <div className="flex flex-col gap-2 sm:flex-row sm:items-end">
            <label className="block text-sm font-medium text-text-secondary">
              Month
              <input
                type="month"
                value={month}
                onChange={(event) => setMonth(event.target.value)}
                className="mt-1 block rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
              />
            </label>
            {canCheckIn && !openRecord && (
              <button
                type="button"
                disabled={checkInMutation.isPending}
                onClick={() => checkInMutation.mutate()}
                className="px-4 py-2 text-sm font-medium text-white bg-brand-navy rounded-lg hover:bg-brand-navy/90 disabled:opacity-60"
              >
                Check in
              </button>
            )}
            {canCheckOut && openRecord && (
              <button
                type="button"
                disabled={checkOutMutation.isPending}
                onClick={() => checkOutMutation.mutate()}
                className="px-4 py-2 text-sm font-medium text-white bg-brand-navy rounded-lg hover:bg-brand-navy/90 disabled:opacity-60"
              >
                Check out
              </button>
            )}
          </div>
        </div>

        {actionError && (
          <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            {actionError}
          </div>
        )}

        {attendanceQuery.isLoading && (
          <Card className="p-4 text-text-secondary" padded={false}>
            Loading your attendance...
          </Card>
        )}

        {attendanceQuery.isError && (
          <Card className="p-4" padded={false}>
            <p className="text-red-700 text-sm">Unable to load your attendance.</p>
            <button
              type="button"
              onClick={() => attendanceQuery.refetch()}
              className="mt-3 px-3 py-2 text-sm font-medium text-white bg-brand-navy rounded-lg hover:bg-brand-navy/90"
            >
              Retry
            </button>
          </Card>
        )}

        {attendanceQuery.data && summary && (
          <>
            <Card className="p-4" padded={false}>
              <p className="text-sm text-text-secondary">
                <span className="font-medium text-text-primary">
                  {attendanceQuery.data.employeeName}
                </span>{' '}
                <span className="font-mono text-xs">{attendanceQuery.data.employeeCode}</span>
              </p>
              <p className="text-xs text-text-muted mt-1">
                {formatDate(attendanceQuery.data.from)} to{' '}
                {formatDate(attendanceQuery.data.to)}
              </p>
            </Card>

            <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
              {[
                { label: 'Present', value: summary.presentDays },
                { label: 'Work from home', value: summary.workFromHomeDays },
                { label: 'Half days', value: summary.halfDays },
                { label: 'Absent', value: summary.absentDays },
                { label: 'On leave', value: summary.onLeaveDays },
                { label: 'Upcoming leave', value: summary.upcomingLeaveDays },
                { label: 'Worked', value: formatMinutes(summary.totalWorkedMinutes) },
              ].map((card) => (
                <Card
                  key={card.label}
                  className="p-4" padded={false}
                >
                  <p className="text-xs uppercase tracking-wider text-text-muted">
                    {card.label}
                  </p>
                  <p className="mt-1 text-xl font-semibold text-text-primary">{card.value}</p>
                </Card>
              ))}
            </div>

            <Card className="overflow-hidden">
              <div className="px-4 py-3 border-b border-border-default flex items-center justify-between">
                <h2 className="text-lg font-semibold text-text-primary">Attendance records</h2>
                <Link
                  to="/dashboard/attendance/regularization"
                  className="text-sm text-brand-navy hover:underline"
                >
                  Request regularization
                </Link>
              </div>
              <DataTable
                data={records}
                columns={columns}
                rowKey={(record) => record.attendanceId}
                caption="My attendance records"
                empty={{ title: "No attendance records for this month yet." }}
              />
            </Card>

            {(optionalQuery.data?.holidays?.length ?? 0) > 0 && (
              <Card className="p-4 space-y-3" padded={false}>
                <div>
                  <h2 className="text-lg font-semibold text-text-primary">
                    Optional holidays
                  </h2>
                  <p className="text-sm text-text-secondary">
                    Selected {optionalQuery.data?.used ?? 0} of {optionalQuery.data?.limit ?? 0}.
                    Unselected optional holidays are working days for you.
                  </p>
                </div>
                <ul className="divide-y divide-border-default">
                  {optionalQuery.data?.holidays.map((holiday) => (
                    <li
                      key={holiday.holidayId}
                      className="flex items-center justify-between gap-3 py-2"
                    >
                      <span className="text-sm text-text-primary">
                        {formatDate(holiday.holidayDate)} · {holiday.holidayName}
                      </span>
                      <button
                        type="button"
                        className="rounded-md border border-border-default px-3 py-1 text-sm font-medium text-text-primary hover:bg-surface-muted disabled:opacity-50"
                        disabled={optionalMutation.isPending}
                        onClick={() =>
                          optionalMutation.mutate({
                            holidayId: holiday.holidayId,
                            selected: !holiday.selected,
                          })
                        }
                      >
                        {holiday.selected ? 'Remove selection' : 'Select'}
                      </button>
                    </li>
                  ))}
                </ul>
              </Card>
            )}
          </>
        )}
      </div>
    </RequirePermission>
  )
}
