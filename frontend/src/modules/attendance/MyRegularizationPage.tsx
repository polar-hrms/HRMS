import { useState } from 'react'
import { useToast } from '../../components/ui/toastContext'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Controller, useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { RequirePermission } from '../../components/RequirePermission'
import { useConfirm } from '../../components/ui/useConfirm'
import { TextAreaField, TextField } from '../../components/FormFields'
import type { RegularizationRequest } from './types'
import {
  cancelRegularization,
  createRegularization,
  fetchMyRegularizations,
} from './api'
import {
  REGULARIZATION_STATUS_CLASSES,
  formatDate,
  formatDateTime,
  todayIsoDate,
} from './format'

const regularizationSchema = z
  .object({
    attendanceDate: z.string().min(1, 'Attendance date is required'),
    requestedCheckIn: z.string(),
    requestedCheckOut: z.string(),
    reason: z
      .string()
      .trim()
      .min(5, 'Reason must be at least 5 characters')
      .max(2000, 'Reason supports up to 2000 characters'),
  })
  .refine(
    (values) => Boolean(values.requestedCheckIn || values.requestedCheckOut),
    {
      message: 'Provide a requested check-in, check-out, or both',
      path: ['requestedCheckIn'],
    }
  )
  .refine(
    (values) =>
      !values.requestedCheckIn ||
      !values.requestedCheckOut ||
      new Date(values.requestedCheckOut) > new Date(values.requestedCheckIn),
    {
      message: 'Requested check-out must be after check-in',
      path: ['requestedCheckOut'],
    }
  )

type RegularizationFormValues = z.infer<typeof regularizationSchema>

const emptyForm: RegularizationFormValues = {
  attendanceDate: todayIsoDate(),
  requestedCheckIn: '',
  requestedCheckOut: '',
  reason: '',
}

export function MyRegularizationPage() {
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
  const { confirm, dialog } = useConfirm()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [, setSuccessMessage] = useState<string | null>(null)
  const [cancelError, setCancelError] = useState<string | null>(null)
  const [cancelMessage, setCancelMessage] = useState<string | null>(null)

  const requestsQuery = useQuery({
    queryKey: ['my-regularizations'],
    queryFn: fetchMyRegularizations,
    retry: false,
  })

  const {
    register,
    control,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<RegularizationFormValues>({
    resolver: zodResolver(regularizationSchema),
    defaultValues: emptyForm,
  })

  const mutation = useMutation({
    mutationFn: createRegularization,
    onSuccess: () => {
      setSubmitError(null)
      notifySuccess('Regularization request submitted for review.')
      reset(emptyForm)
      queryClient.invalidateQueries({ queryKey: ['my-regularizations'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to submit the request.', setSubmitError)
    },
  })

  const onSubmit = (values: RegularizationFormValues) => {
    setSubmitError(null)
    setSuccessMessage(null)
    mutation.mutate({
      attendanceDate: values.attendanceDate,
      requestedCheckIn: values.requestedCheckIn || null,
      requestedCheckOut: values.requestedCheckOut || null,
      reason: values.reason.trim(),
    })
  }

  const cancelMutation = useMutation({
    mutationFn: cancelRegularization,
    onSuccess: () => {
      setCancelError(null)
      setCancelMessage('Regularization request cancelled.')
      queryClient.invalidateQueries({ queryKey: ['my-regularizations'] })
    },
    onError: (error) => {
      setCancelMessage(null)
      notifyFailure(error, 'Unable to cancel the request.', setCancelError)
    },
  })

  const onCancel = async (requestId: string, attendanceDate: string) => {
    const confirmed = await confirm({
      title: 'Cancel regularization request?',
      description: `Cancel the regularization request for ${formatDate(attendanceDate)}?`,
      confirmLabel: 'Cancel request',
    })
    if (!confirmed) {
      return
    }
    setCancelError(null)
    setCancelMessage(null)
    cancelMutation.mutate(requestId)
  }

  const columns: Column<RegularizationRequest>[] = [
    { key: 'date', header: 'Date', render: (request) => formatDate(request.attendanceDate) },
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
      key: 'remarks',
      header: 'Review remarks',
      render: (request) => request.reviewRemarks || '-',
    },
    {
      key: 'actions',
      header: 'Actions',
      render: (request) =>
        request.status === 'PENDING' ? (
          <button
            type="button"
            onClick={() =>
              onCancel(request.regularizationRequestId, request.attendanceDate)
            }
            disabled={
              cancelMutation.isPending &&
              cancelMutation.variables === request.regularizationRequestId
            }
            className="font-medium text-red-600 hover:text-red-700 disabled:opacity-60"
          >
            {cancelMutation.isPending &&
            cancelMutation.variables === request.regularizationRequestId
              ? 'Cancelling...'
              : 'Cancel'}
          </button>
        ) : (
          <span className="text-text-muted">-</span>
        ),
    },
  ]

  return (
    <RequirePermission permission="ATTENDANCE_REGULARIZATION_SELF_CREATE">
      <div className="max-w-5xl mx-auto space-y-4">
        {dialog}
        <PageHeader title="My Regularizations" description="Ask HR to correct a missed or wrong attendance punch." />

        <Card as="form"
          onSubmit={handleSubmit(onSubmit)}
          className="p-4 space-y-4" padded={false}
        >
          <div className="grid gap-4 sm:grid-cols-3">
            <TextField
              label="Attendance date"
              type="date"
              max={todayIsoDate()}
              error={errors.attendanceDate?.message}
              {...register('attendanceDate')}
            />
            <TextField
              label="Requested check-in"
              type="datetime-local"
              error={errors.requestedCheckIn?.message}
              {...register('requestedCheckIn')}
            />
            <TextField
              label="Requested check-out"
              type="datetime-local"
              error={errors.requestedCheckOut?.message}
              {...register('requestedCheckOut')}
            />
          </div>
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
                placeholder="Explain what happened and what times should be recorded"
              />
            )}
          />
          {submitError && (
            <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
              {submitError}
            </div>
          )}
          <div>
            <button
              type="submit"
              disabled={isSubmitting}
              className="px-4 py-2 text-sm font-medium text-white bg-brand-navy rounded-lg hover:bg-brand-navy/90 disabled:opacity-60"
            >
              Submit request
            </button>
          </div>
        </Card>

        <Card className="overflow-hidden">
          <div className="px-4 py-3 border-b border-border-default">
            <h2 className="text-lg font-semibold text-text-primary">My requests</h2>
          </div>

          {cancelError && (
            <div className="m-4 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
              {cancelError}
            </div>
          )}
          {cancelMessage && (
            <div className="m-4 rounded-lg border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">
              {cancelMessage}
            </div>
          )}

          <DataTable
            data={requestsQuery.data}
            columns={columns}
            rowKey={(request) => request.regularizationRequestId}
            loading={requestsQuery.isLoading}
            error={requestsQuery.isError ? requestsQuery.error : undefined}
            onRetry={() => requestsQuery.refetch()}
            caption="My regularization requests"
            empty={{ title: "You have not submitted any regularization requests." }}
          />
        </Card>
      </div>
    </RequirePermission>
  )
}
