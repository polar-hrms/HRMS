import { useState } from 'react'
import { useToast } from '../../components/ui/toastContext'
import { PageHeader } from '../../components/ui/PageHeader'
import { useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { RequirePermission } from '../../components/RequirePermission'
import { SelectField, TextField } from '../../components/FormFields'
import { fetchPeriodLocks, lockPeriod, reopenPeriod } from './api'
import { MONTH_OPTIONS, formatDateTime } from './format'
import type { AttendancePeriodLock } from './types'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'

const lockSchema = z.object({
  year: z
    .string()
    .min(4, 'Year is required')
    .refine((value) => Number(value) >= 2000 && Number(value) <= 2100, {
      message: 'Year must be between 2000 and 2100',
    }),
  month: z.string().min(1, 'Month is required'),
})

type LockFormValues = z.infer<typeof lockSchema>

export function PeriodLocksPage() {
  const { push } = useToast()
  const notifySuccess = (message: string) => {
    setSuccessMessage(message)
    push({ tone: 'success', title: message })
  }
  const notifyFailure = (
    error: unknown,
    fallback: string,
    setInline: (message: string | null) => void
  ) => {
    const description = apiErrorMessage(error, fallback)
    setInline(description)
    push({ tone: 'error', title: fallback, description })
  }
  const queryClient = useQueryClient()
  const [defaults] = useState(() => {
    const now = new Date()
    return { year: now.getFullYear(), month: now.getMonth() + 1 }
  })
  const [year, setYear] = useState(defaults.year)
  const [actionError, setActionError] = useState<string | null>(null)
  const [, setSuccessMessage] = useState<string | null>(null)

  const locksQuery = useQuery({
    queryKey: ['attendance-period-locks', year],
    queryFn: () => fetchPeriodLocks(year),
    retry: false,
  })

  const {
    register,
    handleSubmit,
    setValue,
    control,
    formState: { errors },
  } = useForm<LockFormValues>({
    resolver: zodResolver(lockSchema),
    defaultValues: {
      year: String(defaults.year),
      month: String(defaults.month),
    },
  })

  const selectedMonth = useWatch({ control, name: 'month' })

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['attendance-period-locks'] })
  }

  const lockMutation = useMutation({
    mutationFn: (values: LockFormValues) =>
      lockPeriod({ year: Number(values.year), month: Number(values.month) }),
    onSuccess: () => {
      setActionError(null)
      notifySuccess('Attendance period locked.')
      refresh()
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to lock the attendance period.', setActionError)
    },
  })

  const reopenMutation = useMutation({
    mutationFn: reopenPeriod,
    onSuccess: () => {
      setActionError(null)
      notifySuccess('Attendance period reopened.')
      refresh()
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to reopen the attendance period.', setActionError)
    },
  })

  const columns: Column<AttendancePeriodLock>[] = [
    {
      key: 'period',
      header: 'Period',
      render: (lock) =>
        `${MONTH_OPTIONS.find((month) => month.value === lock.month)?.label ?? lock.month} ${lock.year}`,
    },
    {
      key: 'state',
      header: 'State',
      render: (lock) => (
        <span
          className={`inline-flex items-center rounded-full px-2 py-0.5 text-xs font-medium ${
            lock.locked ? 'bg-red-100 text-red-800' : 'bg-green-100 text-green-800'
          }`}
        >
          {lock.locked ? 'Locked' : 'Reopened'}
        </span>
      ),
    },
    { key: 'lockedAt', header: 'Locked at', render: (lock) => formatDateTime(lock.lockedAt) },
    {
      key: 'reopenedAt',
      header: 'Reopened at',
      render: (lock) => formatDateTime(lock.reopenedAt),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (lock) =>
        lock.locked ? (
          <button
            type="button"
            disabled={reopenMutation.isPending}
            onClick={() => {
              setActionError(null)
              setSuccessMessage(null)
              reopenMutation.mutate(lock.periodLockId)
            }}
            className="text-brand-navy hover:underline disabled:opacity-60"
          >
            Reopen
          </button>
        ) : null,
    },
  ]

  return (
    <RequirePermission permission="ATTENDANCE_PERIOD_LOCK_WRITE">
      <div className="max-w-4xl mx-auto space-y-4">
        <PageHeader title="Attendance Period Locks" description="Locking a month blocks employee self check-in, check-out, and regularization submissions. HR corrections remain audited until the period is reopened." />

        {actionError && (
          <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            {actionError}
          </div>
        )}

        <Card as="form"
          onSubmit={handleSubmit((values) => {
            setActionError(null)
            setSuccessMessage(null)
            lockMutation.mutate(values)
          })}
          className="p-4 space-y-4" padded={false}
          noValidate
        >
          <h2 className="text-lg font-semibold text-text-primary">Lock a period</h2>
          <div className="grid gap-4 sm:grid-cols-2">
            <TextField
              label="Year"
              type="number"
              min={2000}
              max={2100}
              error={errors.year?.message}
              {...register('year')}
            />
            <SelectField
              label="Month"
              name="month"
              value={selectedMonth}
              onChange={(value) => setValue('month', value)}
              options={MONTH_OPTIONS.map((month) => ({
                value: String(month.value),
                label: month.label,
              }))}
              error={errors.month?.message}
            />
          </div>
          <button
            type="submit"
            disabled={lockMutation.isPending}
            className="px-4 py-2 text-sm font-medium text-white bg-brand-navy rounded-lg hover:bg-brand-navy/90 disabled:opacity-60"
          >
            Lock period
          </button>
        </Card>

        <Card className="p-4" padded={false}>
          <div className="flex items-end justify-between gap-3">
            <div>
              <h2 className="text-lg font-semibold text-text-primary">Locked periods</h2>
              <p className="text-sm text-text-secondary">
                Active and reopened records for the selected year.
              </p>
            </div>
            <label className="block text-sm font-medium text-text-secondary">
              Year
              <input
                type="number"
                value={year}
                min={2000}
                max={2100}
                onChange={(event) => setYear(Number(event.target.value))}
                className="mt-1 block w-28 rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
              />
            </label>
          </div>

          <DataTable
            data={locksQuery.data}
            columns={columns}
            rowKey={(lock) => lock.periodLockId}
            loading={locksQuery.isLoading}
            error={locksQuery.isError ? locksQuery.error : undefined}
            onRetry={() => locksQuery.refetch()}
            caption={"Attendance period locks for " + year}
            empty={{ title: "No period locks recorded for " + year + "." }}
          />
        </Card>
      </div>
    </RequirePermission>
  )
}
