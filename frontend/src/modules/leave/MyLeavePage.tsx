import { useState } from 'react'
import { useToast } from '../../components/ui/toastContext'
import { PageHeader } from '../../components/ui/PageHeader'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequireAnyPermission } from '../../components/RequirePermission'
import { useConfirm } from '../../components/ui/useConfirm'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import {
  applyLeave,
  cancelApprovedLeave,
  cancelLeave,
  fetchLeaveRequest,
  fetchLeaveRequests,
  fetchLeaveTypes,
  fetchMyLeaveBalances,
  previewLeave,
} from './api'
import { ApprovalTimeline } from './ApprovalTimeline'
import {
  currentYear,
  formatDays,
  formatLeaveDate,
  formatLeaveDateTime,
  LEAVE_STATUS_CLASSES,
  LEAVE_STATUS_LABELS,
} from './format'
import {
  HALF_DAY_SIDES,
  LEAVE_STATUSES,
  type LeaveBalance,
  type LeaveRequest,
  type LeaveRequestStatus,
} from './types'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { LeaveDatePicker } from './LeaveDatePicker'

const applySchema = z
  .object({
    leaveTypeId: z.string().min(1, 'Leave type is required'),
    startDate: z.string().min(1, 'Start date is required'),
    endDate: z.string().min(1, 'End date is required'),
    halfDay: z.boolean(),
    halfDaySide: z.string(),
    reason: z
      .string()
      .trim()
      .min(5, 'Reason must be at least 5 characters')
      .max(2000, 'Reason supports up to 2000 characters'),
  })
  .refine(
    (values) => !values.startDate || !values.endDate || values.startDate <= values.endDate,
    {
      message: 'End date must be on or after the start date',
      path: ['endDate'],
    }
  )

type ApplyFormValues = z.infer<typeof applySchema>

const emptyForm: ApplyFormValues = {
  leaveTypeId: '',
  startDate: '',
  endDate: '',
  halfDay: false,
  halfDaySide: 'MORNING',
  reason: '',
}

export function MyLeavePage() {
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
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const { confirm, dialog } = useConfirm()
  const [year, setYear] = useState(currentYear)
  const [status, setStatus] = useState('')
  const [previewEnabled, setPreviewEnabled] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const [, setSuccessMessage] = useState<string | null>(null)
  const [historyRequest, setHistoryRequest] = useState<LeaveRequest | null>(null)
  const [cancelApprovedTarget, setCancelApprovedTarget] = useState<LeaveRequest | null>(null)
  const [cancelApprovedReason, setCancelApprovedReason] = useState('')

  const canCreate = user?.permissions.includes('LEAVE_REQUEST_SELF_CREATE') ?? false

  const typesQuery = useQuery({
    queryKey: ['leave-types', 'active'],
    queryFn: () => fetchLeaveTypes(true),
    retry: false,
  })

  const balancesQuery = useQuery({
    queryKey: ['leave-balances', 'me', year],
    queryFn: () => fetchMyLeaveBalances(year),
    retry: false,
  })

  const requestsQuery = useQuery({
    queryKey: ['leave-requests', 'me', status],
    queryFn: () =>
      fetchLeaveRequests({
        page: 0,
        size: 20,
        status: status || undefined,
      }),
    retry: false,
  })

  const historyQuery = useQuery({
    queryKey: ['leave-request', 'history', historyRequest?.leaveRequestId],
    queryFn: () => fetchLeaveRequest(historyRequest!.leaveRequestId),
    enabled: historyRequest !== null,
    retry: false,
  })

  const {
    register,
    control,
    handleSubmit,
    reset,
    setValue,
    formState: { errors, isSubmitting },
  } = useForm<ApplyFormValues>({
    resolver: zodResolver(applySchema),
    defaultValues: emptyForm,
  })

  const watched = useWatch({ control })
  const previewReady =
    previewEnabled &&
    Boolean(watched.leaveTypeId) &&
    Boolean(watched.startDate) &&
    Boolean(watched.endDate) &&
    Boolean(watched.startDate && watched.endDate && watched.startDate <= watched.endDate)

  const previewQuery = useQuery({
    queryKey: [
      'leave-preview',
      watched.leaveTypeId,
      watched.startDate,
      watched.endDate,
      watched.halfDay,
      watched.halfDaySide,
    ],
    queryFn: () =>
      previewLeave({
        leaveTypeId: watched.leaveTypeId ?? '',
        startDate: watched.startDate ?? '',
        endDate: watched.endDate ?? '',
        halfDay: Boolean(watched.halfDay),
        halfDaySide: watched.halfDay ? watched.halfDaySide : undefined,
      }),
    enabled: previewReady,
    retry: false,
  })

  const applyMutation = useMutation({
    mutationFn: (values: ApplyFormValues) =>
      applyLeave({
        leaveTypeId: values.leaveTypeId,
        startDate: values.startDate,
        endDate: values.endDate,
        halfDay: values.halfDay,
        halfDaySide: values.halfDay ? (values.halfDaySide as 'MORNING' | 'AFTERNOON') : null,
        reason: values.reason.trim(),
      }),
    onSuccess: () => {
      setFormError(null)
      notifySuccess('Leave request submitted for approval.')
      setPreviewEnabled(false)
      reset(emptyForm)
      queryClient.invalidateQueries({ queryKey: ['leave-requests'] })
      queryClient.invalidateQueries({ queryKey: ['leave-balances'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to submit the leave request.', setFormError)
    },
  })

  const cancelMutation = useMutation({
    mutationFn: (requestId: string) =>
      cancelLeave(requestId, { cancellationReason: 'Cancelled from self-service' }),
    onSuccess: () => {
      setFormError(null)
      notifySuccess('Leave request cancelled.')
      queryClient.invalidateQueries({ queryKey: ['leave-requests'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to cancel the leave request.', setFormError)
    },
  })

  const cancelApprovedMutation = useMutation({
    mutationFn: ({
      requestId,
      reason,
    }: {
      requestId: string
      reason: string
    }) => cancelApprovedLeave(requestId, { cancellationReason: reason.trim() }),
    onSuccess: () => {
      setFormError(null)
      setCancelApprovedTarget(null)
      setCancelApprovedReason('')
      notifySuccess('Approved leave cancelled.')
      queryClient.invalidateQueries({ queryKey: ['leave-requests'] })
      queryClient.invalidateQueries({ queryKey: ['leave-balances'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to cancel the approved leave.', setFormError)
    },
  })

  const typeOptions =
    typesQuery.data?.map((type) => ({
      value: type.leaveTypeId,
      label: `${type.leaveTypeCode} · ${type.leaveTypeName}${type.paid ? '' : ' (unpaid)'}`,
    })) ?? []


  const balanceColumns: Column<LeaveBalance>[] = [
    {
      key: 'type',
      header: 'Leave type',
      render: (balance) => (
        <span className="font-medium text-text-primary">
          {balance.leaveTypeName ?? balance.leaveTypeCode ?? 'Leave'}
        </span>
      ),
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
  ]

  const requestColumns: Column<LeaveRequest>[] = [
    {
      key: 'type',
      header: 'Type',
      render: (request) => (
        <span className="font-medium text-text-primary">
          {request.leaveTypeName ?? request.leaveTypeCode ?? 'Leave'}
        </span>
      ),
    },
    {
      key: 'dates',
      header: 'Dates',
      render: (request) =>
        `${formatLeaveDate(request.startDate)} – ${formatLeaveDate(request.endDate)}${
          request.halfDay ? ` (${request.halfDaySide?.toLowerCase()})` : ''
        }`,
    },
    { key: 'days', header: 'Days', render: (request) => formatDays(request.totalDays) },
    {
      key: 'status',
      header: 'Status',
      render: (request) => (
        <span
          className={`inline-flex rounded-full px-2 py-1 text-xs font-medium ${
            LEAVE_STATUS_CLASSES[request.status as LeaveRequestStatus] ??
            'bg-surface-muted text-text-secondary'
          }`}
        >
          {LEAVE_STATUS_LABELS[request.status as LeaveRequestStatus] ?? request.status}
        </span>
      ),
    },
    { key: 'reason', header: 'Reason', render: (request) => request.reason },
    {
      key: 'applied',
      header: 'Applied',
      // appliedAt is an instant, not a date-only value. Format it with the
      // browser timezone so a request made after 05:30 IST does not render
      // with the previous UTC day.
      render: (request) => formatLeaveDateTime(request.appliedAt),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (request) => (
        <div className="flex justify-end gap-3">
          <button
            type="button"
            onClick={() => setHistoryRequest(request)}
            className="text-brand-navy hover:underline"
          >
            History
          </button>
          {request.status === 'PENDING' ? (
            <button
              type="button"
              onClick={async () => {
                const confirmed = await confirm({
                  title: 'Cancel leave request?',
                  description: 'The request is withdrawn and the reserved days are released.',
                  confirmLabel: 'Cancel request',
                  tone: 'destructive',
                })
                if (confirmed) {
                  cancelMutation.mutate(request.leaveRequestId)
                }
              }}
              className="text-red-700 hover:underline"
            >
              Cancel
            </button>
          ) : null}
          {request.status === 'APPROVED' && canCreate ? (
            <button
              type="button"
              onClick={() => {
                setCancelApprovedTarget(request)
                setCancelApprovedReason('')
                setFormError(null)
              }}
              className="text-red-700 hover:underline"
            >
              Cancel approved
            </button>
          ) : null}
        </div>
      ),
    },
  ]

  return (
    <RequireAnyPermission
      permissions={['LEAVE_REQUEST_SELF_READ', 'LEAVE_REQUEST_SELF_CREATE']}
    >
      <div className="max-w-6xl mx-auto space-y-4">
        {dialog}
        <PageHeader title="My Leave" description="Apply for leave, track approvals, and review your balances and ledger-backed entitlement." />

        <Card className="p-4" padded={false}>
          <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
            <div>
              <h2 className="text-lg font-semibold text-text-primary">Balances</h2>
              <p className="text-sm text-text-secondary">
                Available days are derived from transactional ledger entries.
              </p>
            </div>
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

          <DataTable
            data={balancesQuery.data}
            columns={balanceColumns}
            rowKey={(balance) => balance.leaveBalanceId}
            loading={balancesQuery.isLoading}
            error={balancesQuery.isError ? balancesQuery.error : undefined}
            onRetry={() => balancesQuery.refetch()}
            caption={"My leave balances"}
            empty={{ title: "No leave balances are configured for " + year + "." }}
          />
        </Card>

        {canCreate && (
          <Card as="form"
            onSubmit={handleSubmit((values) => {
              setFormError(null)
              setSuccessMessage(null)
              applyMutation.mutate(values)
            })}
            className="p-4 space-y-4" padded={false}
            noValidate
          >
            <h2 className="text-lg font-semibold text-text-primary">Apply for leave</h2>
            <div className="grid gap-4 sm:grid-cols-2">
              <Controller
                control={control}
                name="leaveTypeId"
                render={({ field }) => (
                  <SelectField
                    label="Leave type"
                    name="leaveTypeId"
                    value={field.value}
                    onChange={(value) => {
                      setPreviewEnabled(false)
                      field.onChange(value)
                    }}
                    options={typeOptions}
                    placeholder="Select a leave type"
                    error={errors.leaveTypeId?.message}
                    disabled={typesQuery.isLoading}
                  />
                )}
              />
              <TextField
                label="Start date"
                type="date"
                error={errors.startDate?.message}
                {...register('startDate', {
                  onChange: () => setPreviewEnabled(false),
                })}
              />
              <TextField
                label="End date"
                type="date"
                error={errors.endDate?.message}
                {...register('endDate', {
                  onChange: () => setPreviewEnabled(false),
                })}
              />
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-navy"
                  {...register('halfDay', {
                    onChange: () => setPreviewEnabled(false),
                  })}
                />
                Half day
              </label>
              {watched.halfDay && (
                <Controller
                  control={control}
                  name="halfDaySide"
                  render={({ field }) => (
                    <SelectField
                      label="Half-day side"
                      name="halfDaySide"
                      value={field.value}
                      onChange={(value) => {
                        setPreviewEnabled(false)
                        field.onChange(value)
                      }}
                      options={HALF_DAY_SIDES}
                      error={errors.halfDaySide?.message}
                    />
                  )}
                />
              )}
              <LeaveDatePicker
                startDate={watched.startDate}
                endDate={watched.endDate}
                onPickStart={(date) => {
                  setValue('startDate', date, { shouldDirty: true })
                  setPreviewEnabled(false)
                }}
                onPickEnd={(date) => {
                  setValue('endDate', date, { shouldDirty: true })
                  setPreviewEnabled(false)
                }}
              />
              <div className="sm:col-span-2">
                <Controller
                  control={control}
                  name="reason"
                  render={({ field }) => (
                    <TextAreaField
                      label="Reason"
                      name="reason"
                      rows={3}
                      maxLength={2000}
                      value={field.value}
                      onChange={field.onChange}
                      error={errors.reason?.message}
                    />
                  )}
                />
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-3">
              <button
                type="button"
                onClick={() => setPreviewEnabled(true)}
                className="px-4 py-2 text-sm font-medium text-brand-navy bg-brand-navy/5 rounded-lg hover:bg-brand-navy/10"
              >
                Calculate working days
              </button>
              <button
                type="submit"
                disabled={isSubmitting}
                className="px-4 py-2 text-sm font-medium text-white bg-brand-navy rounded-lg hover:bg-brand-navy/90 disabled:opacity-60"
              >
                Submit leave request
              </button>
              {previewQuery.isFetching && (
                <span className="text-sm text-text-secondary">Calculating...</span>
              )}
              {previewQuery.isSuccess && (
                <span className="text-sm text-text-secondary">
                  {formatDays(previewQuery.data.totalDays)} working day(s):{' '}
                  {previewQuery.data.workingDates.map(formatLeaveDate).join(', ')}
                </span>
              )}
              {previewQuery.isError && (
                <span className="text-sm text-red-700">
                  Unable to calculate working days for the selected dates.
                </span>
              )}
            </div>

            {formError && (
              <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
                {formError}
              </div>
            )}
          </Card>
        )}

        {cancelApprovedTarget && (
          <Card className="p-4 space-y-3" padded={false}>
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 className="text-lg font-semibold text-text-primary">
                  Cancel approved leave
                </h2>
                <p className="text-sm text-text-secondary">
                  The deducted days are refunded to your balance and the attendance
                  marked as on leave is reversed. Approved leave that has already
                  started can only be cancelled before it begins; locked attendance
                  periods cannot be changed, and HR can cancel with an override.
                </p>
              </div>
              <button
                type="button"
                onClick={() => {
                  setCancelApprovedTarget(null)
                  setCancelApprovedReason('')
                }}
                className="text-sm text-text-secondary hover:underline"
              >
                Close
              </button>
            </div>
            <TextAreaField
              label="Cancellation reason"
              name="cancelApprovedReason"
              rows={2}
              maxLength={500}
              value={cancelApprovedReason}
              onChange={setCancelApprovedReason}
            />
            <button
              type="button"
              disabled={
                cancelApprovedMutation.isPending || cancelApprovedReason.trim().length < 3
              }
              onClick={() =>
                cancelApprovedMutation.mutate({
                  requestId: cancelApprovedTarget.leaveRequestId,
                  reason: cancelApprovedReason,
                })
              }
              className="px-4 py-2 text-sm font-medium text-white bg-red-600 rounded-lg hover:bg-red-700 disabled:opacity-60"
            >
              Confirm cancellation
            </button>
          </Card>
        )}

        {historyRequest && (
          <Card className="p-4 space-y-3" padded={false}>
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 className="text-lg font-semibold text-text-primary">
                  Approval history
                </h2>
                <p className="text-sm text-text-secondary">
                  {historyRequest.leaveTypeName ?? historyRequest.leaveTypeCode} ·{' '}
                  {formatLeaveDate(historyRequest.startDate)} –{' '}
                  {formatLeaveDate(historyRequest.endDate)}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setHistoryRequest(null)}
                className="text-sm text-text-secondary hover:underline"
              >
                Close
              </button>
            </div>
            {historyQuery.isLoading ? (
              <p className="text-sm text-text-secondary">Loading history...</p>
            ) : (
              <ApprovalTimeline approvals={historyQuery.data?.approvals} />
            )}
          </Card>
        )}

        <Card className="p-4" padded={false}>
          <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
            <div>
              <h2 className="text-lg font-semibold text-text-primary">My requests</h2>
              <p className="text-sm text-text-secondary">
                Pending requests can be cancelled before approval.
              </p>
            </div>
            <label className="block text-sm font-medium text-text-secondary">
              Status
              <select
                value={status}
                onChange={(event) => setStatus(event.target.value)}
                className="mt-1 block w-40 rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
              >
                <option value="">All statuses</option>
                {LEAVE_STATUSES.map((value) => (
                  <option key={value} value={value}>
                    {LEAVE_STATUS_LABELS[value]}
                  </option>
                ))}
              </select>
            </label>
          </div>

          <DataTable
            data={requestsQuery.data?.content}
            columns={requestColumns}
            rowKey={(request) => request.leaveRequestId}
            loading={requestsQuery.isLoading}
            error={requestsQuery.isError ? requestsQuery.error : undefined}
            onRetry={() => requestsQuery.refetch()}
            caption="My leave requests"
            empty={{ title: "You have no leave requests yet." }}
          />
        </Card>
      </div>
    </RequireAnyPermission>
  )
}
