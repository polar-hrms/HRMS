import { useState } from 'react'
import { useToast } from '../../components/ui/toastContext'
import { PageHeader } from '../../components/ui/PageHeader'
import { Controller, useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { EmployeePicker } from '../../components/EmployeePicker'
import { RequirePermission } from '../../components/RequirePermission'
import { SelectField, TextAreaField } from '../../components/FormFields'
import {
  approveRegularization,
  fetchRegularizations,
  rejectRegularization,
} from './api'
import { REGULARIZATION_STATUS_CLASSES, formatDate, formatDateTime } from './format'
import type { RegularizationRequest, RegularizationStatus } from './types'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { invalidateDashboardCounts } from '../dashboard/dashboardCache'

const reviewSchema = z.object({
  reviewRemarks: z.string().max(1000, 'Remarks support up to 1000 characters'),
})

type ReviewFormValues = z.infer<typeof reviewSchema>

export function RegularizationReviewPage() {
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

  const [status, setStatus] = useState<RegularizationStatus | ''>('PENDING')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [employeeId, setEmployeeId] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<RegularizationRequest | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [, setSuccessMessage] = useState<string | null>(null)

  const requestsQuery = useQuery({
    queryKey: ['regularizations', { status, from, to, employeeId, page }],
    queryFn: () =>
      fetchRegularizations({
        page,
        size: 20,
        status: status || undefined,
        from: from || undefined,
        to: to || undefined,
        employeeId: employeeId || undefined,
      }),
    retry: false,
  })

  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<ReviewFormValues>({
    resolver: zodResolver(reviewSchema),
    defaultValues: { reviewRemarks: '' },
  })

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['regularizations'] })
    // Keep the shared dashboard KPI and sidebar approval counts fresh.
    invalidateDashboardCounts(queryClient)
    setSelected(null)
    reset({ reviewRemarks: '' })
  }

  const approveMutation = useMutation({
    mutationFn: (values: ReviewFormValues) =>
      approveRegularization(selected?.regularizationRequestId as string, {
        reviewRemarks: values.reviewRemarks.trim() || null,
      }),
    onSuccess: () => {
      setActionError(null)
      notifySuccess('Regularization request approved.')
      refresh()
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to approve the request.', setActionError)
    },
  })

  const rejectMutation = useMutation({
    mutationFn: (values: ReviewFormValues) =>
      rejectRegularization(selected?.regularizationRequestId as string, {
        reviewRemarks: values.reviewRemarks.trim() || null,
      }),
    onSuccess: () => {
      setActionError(null)
      notifySuccess('Regularization request rejected.')
      refresh()
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to reject the request.', setActionError)
    },
  })


  const columns: Column<RegularizationRequest>[] = [
    { key: 'date', header: 'Date', render: (request) => formatDate(request.attendanceDate) },
    {
      key: 'employee',
      header: 'Employee',
      render: (request) => (
        <span className="text-text-primary">
          {request.employeeName ?? '-'}
          <span className="ml-2 font-mono text-xs text-text-muted">{request.employeeCode}</span>
        </span>
      ),
    },
    {
      key: 'in',
      header: 'Requested in',
      render: (request) => formatDateTime(request.requestedCheckInAt),
    },
    {
      key: 'out',
      header: 'Requested out',
      render: (request) => formatDateTime(request.requestedCheckOutAt),
    },
    { key: 'reason', header: 'Reason', render: (request) => request.reason },
    {
      key: 'status',
      header: 'Status',
      render: (request) => (
        <span
          className={`inline-flex items-center rounded-full px-2 py-0.5 text-xs font-medium ${
            REGULARIZATION_STATUS_CLASSES[request.status]
          }`}
        >
          {request.status}
        </span>
      ),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (request) => (
        <button
          type="button"
          onClick={() => {
            setSelected(request)
            setActionError(null)
            setSuccessMessage(null)
            reset({ reviewRemarks: request.reviewRemarks ?? '' })
          }}
          className="text-brand-blue hover:underline"
        >
          {request.status === 'PENDING' ? 'Review' : 'View'}
        </button>
      ),
    },
  ]
  const totalPages = requestsQuery.data?.totalPages ?? 0
  const pending = approveMutation.isPending || rejectMutation.isPending

  return (
    <RequirePermission permission="ATTENDANCE_REGULARIZATION_REVIEW">
      <div className="max-w-6xl mx-auto space-y-4">
        <PageHeader title="Regularization Requests" description="Review missed or incorrect punches submitted by employees." />

        <Card as="form"
          className="p-4" padded={false}
          onSubmit={(event) => {
            event.preventDefault()
            setPage(0)
            requestsQuery.refetch()
          }}
        >
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
            <SelectField
              label="Status"
              name="statusFilter"
              value={status}
              onChange={(value) => {
                setStatus(value as RegularizationStatus | '')
                setPage(0)
              }}
              options={[
                { value: 'PENDING', label: 'Pending' },
                { value: 'APPROVED', label: 'Approved' },
                { value: 'REJECTED', label: 'Rejected' },
                { value: 'CANCELLED', label: 'Cancelled' },
              ]}
              placeholder="All statuses"
            />
            <label className="block text-sm font-medium text-text-secondary">
              From
              <input
                type="date"
                value={from}
                onChange={(event) => {
                  setFrom(event.target.value)
                  setPage(0)
                }}
                className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
              />
            </label>
            <label className="block text-sm font-medium text-text-secondary">
              To
              <input
                type="date"
                value={to}
                onChange={(event) => {
                  setTo(event.target.value)
                  setPage(0)
                }}
                className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
              />
            </label>
            <EmployeePicker
              label="Employee"
              value={employeeId}
              onChange={(next) => {
                setEmployeeId(next)
                setPage(0)
              }}
              placeholder="All employees"
            />
            <div className="flex items-end">
              <button
                type="submit"
                className="w-full px-4 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90"
              >
                Apply filters
              </button>
            </div>
          </div>
        </Card>

        <DataTable
          data={requestsQuery.data?.content}
          columns={columns}
          rowKey={(request) => request.regularizationRequestId}
          loading={requestsQuery.isLoading}
          error={requestsQuery.isError ? requestsQuery.error : undefined}
          onRetry={() => requestsQuery.refetch()}
          caption="Regularization requests"
          empty={{ title: "No regularization requests match these filters." }}
          pagination={{ page, totalPages, totalElements: requestsQuery.data?.totalElements ?? 0, onPageChange: setPage }}
        />
        {selected && (
          <Card as="form"
            onSubmit={handleSubmit((values) =>
              selected.status === 'PENDING'
                ? approveMutation.mutate(values)
                : rejectMutation.mutate(values)
            )}
            className="p-4 space-y-4" padded={false}
          >
            <div>
              <h2 className="text-lg font-semibold text-text-primary">
                Review request · {formatDate(selected.attendanceDate)}
              </h2>
              <p className="text-sm text-text-secondary mt-1">
                {selected.employeeName} ({selected.employeeCode}) requested{' '}
                {formatDateTime(selected.requestedCheckInAt)} to{' '}
                {formatDateTime(selected.requestedCheckOutAt)}.
              </p>
              <p className="text-sm text-text-secondary mt-2">{selected.reason}</p>
            </div>

            {selected.status !== 'PENDING' ? (
              <div className="rounded-lg border border-border-default bg-surface-bg px-4 py-3 text-sm text-text-secondary">
                This request is already {selected.status.toLowerCase()}.
                {selected.reviewRemarks ? ` Remarks: ${selected.reviewRemarks}` : ''}
              </div>
            ) : (
              <>
                <Controller
                  control={control}
                  name="reviewRemarks"
                  render={({ field }) => (
                    <TextAreaField
                      label="Review remarks"
                      name="reviewRemarks"
                      rows={3}
                      maxLength={1000}
                      value={field.value}
                      onChange={field.onChange}
                      error={errors.reviewRemarks?.message}
                    />
                  )}
                />
                {actionError && (
                  <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
                    {actionError}
                  </div>
                )}
                <div className="flex flex-wrap gap-2">
                  <button
                    type="submit"
                    disabled={pending}
                    className="px-4 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90 disabled:opacity-60"
                  >
                    Approve
                  </button>
                  <button
                    type="button"
                    disabled={pending}
                    onClick={handleSubmit((values) => rejectMutation.mutate(values))}
                    className="px-4 py-2 text-sm font-medium text-red-700 bg-white border border-red-300 rounded-lg hover:bg-red-50 disabled:opacity-60"
                  >
                    Reject
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setSelected(null)
                      setActionError(null)
                    }}
                    className="px-4 py-2 text-sm font-medium text-text-secondary bg-white border border-border-default rounded-lg hover:bg-surface-hover"
                  >
                    Close
                  </button>
                </div>
              </>
            )}
          </Card>
        )}
      </div>
    </RequirePermission>
  )
}
