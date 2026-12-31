import { useEffect, useState } from 'react'
import { PageHeader } from '../../components/ui/PageHeader'
import { Controller, useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequireAnyPermission } from '../../components/RequirePermission'
import { TextAreaField, TextField } from '../../components/FormFields'
import {
  adjustCompOff,
  adjustLeaveBalance,
  fetchLeaveBalances,
  fetchLeaveLedger,
  initializeLeaveBalances,
} from './api'
import { fetchEmployees } from '../employees/api'
import {
  currentYear,
  formatDays,
  formatLeaveDate,
  formatLeaveDateTime,
  todayIsoDate,
} from './format'
import type { LeaveBalance, LeaveLedgerEntry } from './types'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'

const adjustSchema = z.object({
  days: z
    .string()
    .trim()
    .min(1, 'Adjustment amount is required')
    .refine((value) => {
      const parsed = Number(value)
      return Number.isFinite(parsed) && parsed !== 0
    }, 'Adjustment amount must be a non-zero number'),
  reason: z
    .string()
    .trim()
    .min(5, 'Reason must be at least 5 characters')
    .max(2000, 'Reason supports up to 2000 characters'),
  effectiveDate: z.string().min(1, 'Effective date is required'),
})

type AdjustFormValues = z.infer<typeof adjustSchema>

export function LeaveBalancesPage() {
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const [year, setYear] = useState(currentYear)
  const [adjusting, setAdjusting] = useState<LeaveBalance | null>(null)
  const [ledgerBalance, setLedgerBalance] = useState<LeaveBalance | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [compOffEmployeeId, setCompOffEmployeeId] = useState('')
  const [compOffDays, setCompOffDays] = useState('1')
  const [compOffReason, setCompOffReason] = useState('')
  const [compOffExpiry, setCompOffExpiry] = useState('')

  const canAdjust = user?.permissions.includes('LEAVE_BALANCE_ADJUST') ?? false
  const canInitialize =
    user?.permissions.includes('LEAVE_BALANCE_INITIALIZE') ?? false

  const balancesQuery = useQuery({
    queryKey: ['leave-balances', 'tenant', year],
    queryFn: () => fetchLeaveBalances({ year }),
    retry: false,
  })

  const employeesQuery = useQuery({
    queryKey: ['employees', 'comp-off-adjust'],
    queryFn: () => fetchEmployees({ page: 0, size: 200, employmentStatus: 'ACTIVE' }),
    enabled: canAdjust,
    retry: false,
  })

  const compOffMutation = useMutation({
    mutationFn: () =>
      adjustCompOff(compOffEmployeeId, {
        days: Number(compOffDays),
        reason: compOffReason.trim(),
        effectiveDate: todayIsoDate(),
        expiryDate: compOffExpiry || null,
      }),
    onSuccess: (updated) => {
      setActionError(null)
      setMessage(
        `Comp-off added. New balance: ${formatDays(updated.balanceDays)} day(s).`
      )
      setCompOffReason('')
      setCompOffExpiry('')
      queryClient.invalidateQueries({ queryKey: ['leave-balances'] })
    },
    onError: (error) => {
      setMessage(null)
      setActionError(apiErrorMessage(error, 'Unable to grant comp-off.'))
    },
  })

  const ledgerQuery = useQuery({
    queryKey: ['leave-ledger', ledgerBalance?.leaveBalanceId],
    queryFn: () => fetchLeaveLedger(ledgerBalance!.leaveBalanceId),
    enabled: Boolean(ledgerBalance),
    retry: false,
  })

  const {
    register,
    control,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<AdjustFormValues>({
    resolver: zodResolver(adjustSchema),
    defaultValues: {
      days: '',
      reason: '',
      effectiveDate: `${year}-01-01`,
    },
  })

  useEffect(() => {
    reset({
      days: '',
      reason: '',
      effectiveDate:
        year === currentYear() ? todayIsoDate() : `${year}-01-01`,
    })
  }, [year, reset])

  const initializeMutation = useMutation({
    mutationFn: () => initializeLeaveBalances(year),
    onSuccess: (result) => {
      setActionError(null)
      setMessage(
        `Leave balances initialized for ${result.year}: ${result.created} created, ${result.skipped} skipped.`
      )
      queryClient.invalidateQueries({ queryKey: ['leave-balances'] })
    },
    onError: (error) => {
      setMessage(null)
      setActionError(apiErrorMessage(error, 'Unable to initialize leave balances.'))
    },
  })

  const adjustMutation = useMutation({
    mutationFn: (values: AdjustFormValues) =>
      adjustLeaveBalance(adjusting!.leaveBalanceId, {
        days: Number(values.days),
        reason: values.reason.trim(),
        effectiveDate: values.effectiveDate,
      }),
    onSuccess: (updated) => {
      setActionError(null)
      setMessage(
        `Balance updated to ${formatDays(updated.balanceDays)} day(s) for ${
          updated.leaveTypeName ?? updated.leaveTypeCode ?? 'leave'
        }.`
      )
      setAdjusting(null)
      reset({ days: '', reason: '', effectiveDate: `${year}-01-01` })
      queryClient.invalidateQueries({ queryKey: ['leave-balances'] })
    },
    onError: (error) => {
      setMessage(null)
      setActionError(apiErrorMessage(error, 'Unable to adjust the leave balance.'))
    },
  })


  const balanceColumns: Column<LeaveBalance>[] = [
    {
      key: 'employee',
      header: 'Employee',
      render: (balance) => (
        <span className="font-medium text-text-primary">
          {balance.employeeName ?? balance.employeeCode ?? 'Employee'}
        </span>
      ),
    },
    {
      key: 'type',
      header: 'Leave type',
      render: (balance) => balance.leaveTypeName ?? balance.leaveTypeCode ?? 'Leave',
    },
    { key: 'opening', header: 'Opening', render: (balance) => formatDays(balance.openingDays) },
    { key: 'used', header: 'Used', render: (balance) => formatDays(balance.usedDays) },
    {
      key: 'adjusted',
      header: 'Adjusted',
      render: (balance) => formatDays(balance.adjustedDays),
    },
    {
      key: 'available',
      header: 'Available',
      render: (balance) => (
        <span className="font-semibold text-text-primary">
          {formatDays(balance.balanceDays)}
        </span>
      ),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (balance) => (
        <div className="flex justify-end gap-3">
          <button
            type="button"
            onClick={() => {
              setLedgerBalance(balance)
              setMessage(null)
              setActionError(null)
            }}
            className="text-brand-blue hover:underline"
          >
            Ledger
          </button>
          {canAdjust && (
            <button
              type="button"
              onClick={() => {
                setAdjusting(balance)
                setMessage(null)
                setActionError(null)
              }}
              className="text-brand-blue hover:underline"
            >
              Adjust
            </button>
          )}
        </div>
      ),
    },
  ]

  const ledgerColumns: Column<LeaveLedgerEntry>[] = [
    {
      key: 'entry',
      header: 'Entry',
      render: (entry) => (
        <span className="font-medium text-text-primary">{entry.entryType}</span>
      ),
    },
    { key: 'amount', header: 'Amount', render: (entry) => formatDays(entry.amountDays) },
    {
      key: 'effective',
      header: 'Effective',
      render: (entry) => formatLeaveDate(entry.effectiveDate),
    },
    { key: 'reference', header: 'Reference', render: (entry) => entry.referenceType },
    { key: 'notes', header: 'Notes', render: (entry) => entry.notes || '-' },
    {
      key: 'created',
      header: 'Created',
      render: (entry) => formatLeaveDateTime(entry.createdAt),
    },
  ]

  return (
    <RequireAnyPermission
      permissions={[
        'LEAVE_BALANCE_READ',
        'LEAVE_BALANCE_READ_TEAM',
        'LEAVE_BALANCE_ADJUST',
        'LEAVE_BALANCE_INITIALIZE',
      ]}
    >
      <div className="max-w-6xl mx-auto space-y-4">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
          <PageHeader title="Leave Balances" description="Review ledger-backed balances, initialize a year, and record auditable adjustments." />
          <label className="block text-sm font-medium text-text-secondary">
            Balance year
            <input
              type="number"
              value={year}
              min={2000}
              max={2100}
              onChange={(event) => setYear(Number(event.target.value))}
              className="mt-1 block w-32 rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
            />
          </label>
        </div>

        {canInitialize && (
          <Card className="p-4" padded={false}>
            <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
              <div>
                <h2 className="text-lg font-semibold text-text-primary">Initialize year</h2>
                <p className="text-sm text-text-secondary">
                  Creates opening balances from the applicable policy for every active
                  employee. Existing balances are skipped.
                </p>
              </div>
              <button
                type="button"
                disabled={initializeMutation.isPending}
                onClick={() => {
                  setMessage(null)
                  setActionError(null)
                  initializeMutation.mutate()
                }}
                className="px-4 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90 disabled:opacity-60"
              >
                Initialize {year}
              </button>
            </div>
          </Card>
        )}

        {canAdjust && (
          <Card className="p-4 space-y-3" padded={false}>
            <div>
              <h2 className="text-lg font-semibold text-text-primary">Grant comp-off</h2>
              <p className="text-sm text-text-secondary">
                Adds comp-off days to the employee's ledger with a reason and optional expiry date.
              </p>
            </div>
            <div className="grid gap-4 sm:grid-cols-2">
              <label className="block text-sm font-medium text-text-secondary">
                Employee
                <select
                  aria-label="Comp-off employee"
                  value={compOffEmployeeId}
                  onChange={(event) => setCompOffEmployeeId(event.target.value)}
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
                >
                  <option value="">Select employee</option>
                  {employeesQuery.data?.content?.map((employee) => (
                    <option key={employee.employeeId} value={employee.employeeId}>
                      {employee.firstName} {employee.lastName} ({employee.employeeCode})
                    </option>
                  ))}
                </select>
              </label>
              <label className="block text-sm font-medium text-text-secondary">
                Amount
                <input
                  type="number"
                  step="0.5"
                  min="0.5"
                  aria-label="Comp-off amount"
                  value={compOffDays}
                  onChange={(event) => setCompOffDays(event.target.value)}
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
                />
              </label>
              <label className="block text-sm font-medium text-text-secondary sm:col-span-2">
                Note
                <input
                  type="text"
                  aria-label="Comp-off note"
                  maxLength={500}
                  value={compOffReason}
                  onChange={(event) => setCompOffReason(event.target.value)}
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
                />
              </label>
              <label className="block text-sm font-medium text-text-secondary">
                Expiry date (optional)
                <input
                  type="date"
                  aria-label="Comp-off expiry date"
                  value={compOffExpiry}
                  onChange={(event) => setCompOffExpiry(event.target.value)}
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
                />
              </label>
            </div>
            <button
              type="button"
              disabled={
                compOffMutation.isPending ||
                !compOffEmployeeId ||
                !compOffDays ||
                compOffReason.trim().length < 3
              }
              onClick={() => compOffMutation.mutate()}
              className="px-4 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90 disabled:opacity-60"
            >
              Grant comp-off
            </button>
          </Card>
        )}

        {message && (
          <div className="rounded-lg border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">
            {message}
          </div>
        )}
        {actionError && (
          <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            {actionError}
          </div>
        )}

        {balancesQuery.isLoading && (
          <Card className="p-4 text-sm text-text-secondary" padded={false}>
            Loading leave balances...
          </Card>
        )}

        {balancesQuery.isError && (
          <Card className="p-4" padded={false}>
            <p className="text-sm text-red-700">Unable to load leave balances.</p>
            <button
              type="button"
              onClick={() => balancesQuery.refetch()}
              className="mt-3 px-3 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90"
            >
              Retry
            </button>
          </Card>
        )}

        <DataTable
          data={balancesQuery.data}
          columns={balanceColumns}
          rowKey={(balance) => balance.leaveBalanceId}
          loading={balancesQuery.isLoading}
          error={balancesQuery.isError ? balancesQuery.error : undefined}
          onRetry={() => balancesQuery.refetch()}
          caption={"Leave balances"}
          empty={{ title: "No leave balances recorded for " + year + "." }}
        />
        {adjusting && (
          <Card as="form"
            onSubmit={handleSubmit((values) => {
              setMessage(null)
              setActionError(null)
              adjustMutation.mutate(values)
            })}
            className="p-4 space-y-4" padded={false}
            noValidate
          >
            <div className="flex items-start justify-between">
              <div>
                <h2 className="text-lg font-semibold text-text-primary">
                  Adjust balance ·{' '}
                  {adjusting.employeeName ?? adjusting.employeeCode ?? 'Employee'}
                </h2>
                <p className="text-sm text-text-secondary">
                  {adjusting.leaveTypeName ?? adjusting.leaveTypeCode} · {adjusting.balanceYear}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setAdjusting(null)}
                className="text-sm text-text-secondary hover:underline"
              >
                Close
              </button>
            </div>
            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                label="Days"
                type="number"
                step="0.25"
                error={errors.days?.message}
                {...register('days')}
              />
              <TextField
                label="Effective date"
                type="date"
                error={errors.effectiveDate?.message}
                {...register('effectiveDate')}
              />
              <div className="sm:col-span-2">
                <Controller
                  control={control}
                  name="reason"
                  render={({ field }) => (
                    <TextAreaField
                      label="Reason"
                      name="reason"
                      rows={2}
                      maxLength={2000}
                      value={field.value}
                      onChange={field.onChange}
                      error={errors.reason?.message}
                    />
                  )}
                />
              </div>
            </div>
            <button
              type="submit"
              disabled={isSubmitting || adjustMutation.isPending}
              className="px-4 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90 disabled:opacity-60"
            >
              Save adjustment
            </button>
          </Card>
        )}

        {ledgerBalance && (
          <Card className="p-4 space-y-3" padded={false}>
            <div className="flex items-start justify-between">
              <div>
                <h2 className="text-lg font-semibold text-text-primary">
                  Ledger ·{' '}
                  {ledgerBalance.employeeName ?? ledgerBalance.employeeCode ?? 'Employee'}
                </h2>
                <p className="text-sm text-text-secondary">
                  {ledgerBalance.leaveTypeName ?? ledgerBalance.leaveTypeCode} ·{' '}
                  {ledgerBalance.balanceYear}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setLedgerBalance(null)}
                className="text-sm text-text-secondary hover:underline"
              >
                Close
              </button>
            </div>

            <DataTable
              data={ledgerQuery.data}
              columns={ledgerColumns}
              rowKey={(entry) => entry.leaveLedgerId}
              loading={ledgerQuery.isLoading}
              error={ledgerQuery.isError ? ledgerQuery.error : undefined}
              onRetry={() => ledgerQuery.refetch()}
              caption="Leave ledger"
              empty={{ title: "No ledger entries recorded yet." }}
            />
          </Card>
        )}
      </div>
    </RequireAnyPermission>
  )
}
