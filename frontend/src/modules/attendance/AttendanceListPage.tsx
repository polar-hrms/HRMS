import { useState } from 'react'
import { Card } from '../../components/ui/Card'
import { Link } from 'react-router-dom'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequireAnyPermission } from '../../components/RequirePermission'
import { EmployeePicker } from '../../components/EmployeePicker'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import { StatusBadge } from '../../components/StatusBadge'
import { Button } from '../../components/ui/Button'
import { useCodeSetLabel } from '../platform/codeSetApi'
import { DataTable, type Column, type DataTableSort } from '../../components/ui/DataTable'
import { PageHeader } from '../../components/ui/PageHeader'
import { useToast } from '../../components/ui/toastContext'
import { fetchMasterRows } from '../platform/api'
import {
  createAttendanceRecord,
  fetchAttendanceRecords,
  fetchCompanyAttendanceSummary,
} from './api'
import {
  ATTENDANCE_STATUSES,
  PRESENCE_STATUSES,
  type AttendanceRecord,
} from './types'
import {
  currentMonthValue,
  formatDate,
  formatMinutes,
  formatTime,
  monthRange,
  statusLabel,
  todayIsoDate,
} from './format'

const CHECK_IN_SOURCE_LABELS: Record<string, string> = {
  SELF_WEB: 'Self service (web)',
  SELF_MOBILE: 'Self service (mobile)',
  HR_MANUAL: 'HR manual',
  BIOMETRIC: 'Biometric',
  KIOSK: 'Kiosk',
  API: 'API',
}

const entrySchema = z
  .object({
    employeeId: z.string().min(1, 'Employee is required'),
    attendanceDate: z.string().min(1, 'Attendance date is required'),
    status: z.enum([
      'PRESENT',
      'ABSENT',
      'HALF_DAY',
      'WEEKLY_OFF',
      'HOLIDAY',
      'ON_LEAVE',
      'WORK_FROM_HOME',
    ]),
    checkInAt: z.string(),
    checkOutAt: z.string(),
    remarks: z.string().max(2000, 'Remarks support up to 2000 characters'),
  })
  .superRefine((values, context) => {
    const presence = PRESENCE_STATUSES.includes(values.status)
    if (presence && !values.checkInAt) {
      context.addIssue({
        code: 'custom',
        message: 'A check-in time is required for this status',
        path: ['checkInAt'],
      })
    }
    if (!presence && (values.checkInAt || values.checkOutAt)) {
      context.addIssue({
        code: 'custom',
        message: 'This status cannot carry check-in or check-out times',
        path: ['checkInAt'],
      })
    }
    if (values.checkInAt && values.checkOutAt && values.checkOutAt <= values.checkInAt) {
      context.addIssue({
        code: 'custom',
        message: 'Check-out must be after check-in',
        path: ['checkOutAt'],
      })
    }
  })

type EntryFormValues = z.infer<typeof entrySchema>

const emptyEntry: EntryFormValues = {
  employeeId: '',
  attendanceDate: todayIsoDate(),
  status: 'PRESENT',
  checkInAt: '',
  checkOutAt: '',
  remarks: '',
}

export function AttendanceListPage() {
  const resolveStatusLabel = useCodeSetLabel('ATTENDANCE_STATUS')
  const displayStatusLabel = (status: string) =>
    resolveStatusLabel(status, statusLabel(status))
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const { push } = useToast()
  const canWrite = user?.permissions.includes('ATTENDANCE_WRITE') ?? false
  const canReadEmployees = user?.permissions.includes('EMPLOYEE_READ') ?? false

  const initialRange = monthRange(currentMonthValue())
  const [from, setFrom] = useState(initialRange.from)
  const [to, setTo] = useState(initialRange.to)
  const [employeeFilter, setEmployeeFilter] = useState('')
  const [statusFilter, setStatusFilter] = useState('')
  const [page, setPage] = useState(0)
  const [showEntry, setShowEntry] = useState(false)
  const [sort, setSort] = useState<{ field: string; direction: 'asc' | 'desc' }>({
    field: 'date',
    direction: 'desc',
  })

  const punchTypesQuery = useQuery({
    queryKey: ['platform-punch-types'],
    queryFn: () => fetchMasterRows('punch-types'),
  })
  const punchTypes = Array.isArray(punchTypesQuery.data) ? punchTypesQuery.data : []
  const checkInSourceLabels: Record<string, string> = {
    ...CHECK_IN_SOURCE_LABELS,
    ...Object.fromEntries(
      punchTypes
        .filter((type) => type.active)
        .map((type) => [type.code, type.name])
    ),
  }

  const companySummaryQuery = useQuery({
    queryKey: ['attendance-company-summary', { from, to }],
    queryFn: () => fetchCompanyAttendanceSummary({ from, to }),
    retry: false,
  })

  const recordsQuery = useQuery({
    queryKey: ['attendance-records', { from, to, employeeFilter, statusFilter, page, sort }],
    queryFn: () =>
      fetchAttendanceRecords({
        page,
        size: 20,
        from: from || undefined,
        to: to || undefined,
        employeeId: employeeFilter || undefined,
        status: statusFilter || undefined,
        sort: sort.field,
        direction: sort.direction,
      }),
    retry: false,
  })

  const {
    register,
    control,
    handleSubmit,
    reset,
    setValue,
    formState: { errors, isSubmitting },
  } = useForm<EntryFormValues>({
    resolver: zodResolver(entrySchema),
    defaultValues: emptyEntry,
  })
  const selectedStatus = useWatch({ control, name: 'status' })
  const selectedEmployee = useWatch({ control, name: 'employeeId' })

  const mutation = useMutation({
    mutationFn: createAttendanceRecord,
    onSuccess: () => {
      push({ tone: 'success', title: 'Attendance record saved.' })
      reset({ ...emptyEntry, attendanceDate: todayIsoDate() })
      queryClient.invalidateQueries({ queryKey: ['attendance-records'] })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to save attendance',
        description: apiErrorMessage(error, 'Unable to save the attendance record.'),
      })
    },
  })

  const onSubmit = (values: EntryFormValues) => {
    mutation.mutate({
      employeeId: values.employeeId,
      attendanceDate: values.attendanceDate,
      status: values.status,
      checkInAt: values.checkInAt || null,
      checkOutAt: values.checkOutAt || null,
      remarks: values.remarks.trim() || null,
    })
  }

  const sortProps: DataTableSort = {
    field: sort.field,
    direction: sort.direction,
    onChange: (field) => {
      setSort((current) =>
        current.field === field
          ? { field, direction: current.direction === 'asc' ? 'desc' : 'asc' }
          : { field, direction: 'asc' }
      )
      setPage(0)
    },
  }

  const columns: Column<AttendanceRecord>[] = [
    {
      key: 'date',
      header: 'Date',
      sortable: true,
      render: (record) => (
        <span className="whitespace-nowrap text-text-primary">
          {formatDate(record.attendanceDate)}
        </span>
      ),
    },
    {
      key: 'employee',
      header: 'Employee',
      sortable: true,
      render: (record) => (
        <span className="text-text-primary">
          {record.employeeName ?? '-'}
          <span className="ml-2 font-mono text-xs text-text-muted">{record.employeeCode}</span>
        </span>
      ),
    },
    {
      key: 'status',
      header: 'Status',
      sortable: true,
      render: (record) => (
        <StatusBadge status={record.status} label={displayStatusLabel(record.status)} />
      ),
    },
    {
      key: 'checkIn',
      header: 'Check in',
      sortable: true,
      render: (record) => formatTime(record.checkInAt),
    },
    {
      key: 'checkOut',
      header: 'Check out',
      sortable: true,
      render: (record) => formatTime(record.checkOutAt),
    },
    {
      key: 'worked',
      header: 'Worked',
      render: (record) => formatMinutes(record.workedMinutes),
    },
    {
      key: 'source',
      header: 'Source',
      render: (record) =>
        record.checkInSource
          ? checkInSourceLabels[record.checkInSource] ?? record.checkInSource
          : '-',
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (record) => (
        <Link
          to={`/dashboard/attendance/records/${record.attendanceId}`}
          className="text-brand-navy hover:underline"
        >
          View
        </Link>
      ),
    },
  ]

  return (
    <RequireAnyPermission permissions={['ATTENDANCE_READ', 'ATTENDANCE_TEAM_READ']}>
      <div className="space-y-4">
        <PageHeader
          title="Attendance Records"
          description="Review attendance and record manual entries or corrections."
          actions={
            canWrite ? (
              <Button
                type="button"
                variant={showEntry ? 'secondary' : 'primary'}
                onClick={() => setShowEntry((current) => !current)}
              >
                {showEntry ? 'Hide manual entry' : 'Manual entry'}
              </Button>
            ) : undefined
          }
        />

        {companySummaryQuery.data && (
          <div className="grid grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-6">
            {[
              { label: 'Present', value: companySummaryQuery.data.present },
              { label: 'Work from home', value: companySummaryQuery.data.workFromHome },
              { label: 'Half day', value: companySummaryQuery.data.halfDay },
              { label: 'Absent', value: companySummaryQuery.data.absent },
              { label: 'On leave', value: companySummaryQuery.data.onLeave },
              { label: 'Not marked', value: companySummaryQuery.data.notMarked },
            ].map((item) => (
              <Card key={item.label} className="p-3" padded={false}>
                <p className="text-xs font-medium uppercase tracking-wide text-text-muted">
                  {item.label}
                </p>
                <p className="mt-1 text-xl font-semibold text-text-primary tabular-nums">
                  {item.value}
                </p>
              </Card>
            ))}
          </div>
        )}

        {showEntry && canWrite && (
          <Card as="form"
            onSubmit={handleSubmit(onSubmit)}
            className="p-4 space-y-4" padded={false}
          >
            <h2 className="text-lg font-semibold text-text-primary">Manual attendance entry</h2>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              <EmployeePicker
                label="Employee"
                value={selectedEmployee}
                onChange={(employeeId) => setValue('employeeId', employeeId, { shouldValidate: true })}
                error={errors.employeeId?.message}
                disabled={!canReadEmployees}
              />
              <TextField
                label="Attendance date"
                type="date"
                max={todayIsoDate()}
                error={errors.attendanceDate?.message}
                {...register('attendanceDate')}
              />
              <SelectField
                label="Status"
                name="status"
                value={selectedStatus}
                onChange={(value) => setValue('status', value as EntryFormValues['status'])}
                options={ATTENDANCE_STATUSES.filter((status) => status !== 'NOT_MARKED').map(
                  (status) => ({ value: status, label: displayStatusLabel(status) })
                )}
                error={errors.status?.message}
              />
              <TextField
                label="Check in"
                type="datetime-local"
                error={errors.checkInAt?.message}
                {...register('checkInAt')}
              />
              <TextField
                label="Check out"
                type="datetime-local"
                error={errors.checkOutAt?.message}
                {...register('checkOutAt')}
              />
              <div className="sm:col-span-2 lg:col-span-3">
                <Controller
                  control={control}
                  name="remarks"
                  render={({ field }) => (
                    <TextAreaField
                      label="Remarks"
                      name="remarks"
                      rows={2}
                      maxLength={2000}
                      value={field.value}
                      onChange={field.onChange}
                      error={errors.remarks?.message}
                    />
                  )}
                />
              </div>
            </div>
            <Button type="submit" loading={isSubmitting}>
              Save record
            </Button>
          </Card>
        )}

        <Card as="form"
          className="p-4" padded={false}
          onSubmit={(event) => {
            event.preventDefault()
            setPage(0)
          }}
        >
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
            <TextField
              label="From"
              name="attendance-from"
              type="date"
              value={from}
              onChange={(event) => {
                setFrom(event.target.value)
                setPage(0)
              }}
            />
            <TextField
              label="To"
              name="attendance-to"
              type="date"
              value={to}
              onChange={(event) => {
                setTo(event.target.value)
                setPage(0)
              }}
            />
            <div>
              <EmployeePicker
                label="Employee"
                value={employeeFilter}
                onChange={(employeeId) => {
                  setEmployeeFilter(employeeId)
                  setPage(0)
                }}
                disabled={!canReadEmployees}
                placeholder="All employees"
              />
            </div>
            <SelectField
              label="Status"
              name="attendance-status"
              value={statusFilter}
              placeholder="All statuses"
              options={ATTENDANCE_STATUSES.map((status) => ({
                value: status,
                label: displayStatusLabel(status),
              }))}
              onChange={(value) => {
                setStatusFilter(value)
                setPage(0)
              }}
            />
            <div className="flex items-end">
              <Button type="submit" variant="secondary" fullWidth>
                Apply filters
              </Button>
            </div>
          </div>
        </Card>

        <DataTable
          data={recordsQuery.data?.content}
          columns={columns}
          rowKey={(record) => record.attendanceId}
          loading={recordsQuery.isLoading}
          error={recordsQuery.isError ? recordsQuery.error : undefined}
          onRetry={() => recordsQuery.refetch()}
          sort={sortProps}
          caption="Attendance records"
          empty={{
            title: 'No attendance records match these filters.',
            description: 'Change the date range, employee or status.',
          }}
          pagination={
            recordsQuery.data
              ? {
                  page: recordsQuery.data.page,
                  totalPages: recordsQuery.data.totalPages,
                  totalElements: recordsQuery.data.totalElements,
                  onPageChange: setPage,
                }
              : undefined
          }
        />
      </div>
    </RequireAnyPermission>
  )
}
