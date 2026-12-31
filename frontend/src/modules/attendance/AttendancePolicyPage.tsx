import { useEffect, useState } from 'react'
import { useToast } from '../../components/ui/toastContext'
import { PageHeader } from '../../components/ui/PageHeader'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { TextAreaField, TextField } from '../../components/FormFields'
import { fetchCurrentPolicy, updateCurrentPolicy } from './api'
import { DAY_OPTIONS } from '../shifts/format'
import { Card } from '../../components/ui/Card'

const timePattern = /^([01]\d|2[0-3]):[0-5]\d$/

const policySchema = z.object({
  policyName: z
    .string()
    .trim()
    .min(2, 'Policy name must be at least 2 characters')
    .max(150, 'Policy name supports up to 150 characters'),
  standardStartTime: z.string().regex(timePattern, 'Start time is required'),
  standardEndTime: z.string().regex(timePattern, 'End time is required'),
  gracePeriodMinutes: z
    .string()
    .min(1, 'Grace period is required')
    .refine((value) => Number(value) >= 0 && Number(value) <= 120, {
      message: 'Grace period must be between 0 and 120 minutes',
    }),
  earlyDepartureGraceMinutes: z
    .string()
    .min(1, 'Early departure grace is required')
    .refine((value) => Number(value) >= 0 && Number(value) <= 120, {
      message: 'Early departure grace must be between 0 and 120 minutes',
    }),
  halfDayMinimumMinutes: z
    .string()
    .min(1, 'Half day minimum is required')
    .refine((value) => Number(value) >= 1 && Number(value) <= 1440, {
      message: 'Half day minimum must be between 1 and 1440 minutes',
    }),
  fullDayMinimumMinutes: z
    .string()
    .min(1, 'Full day minimum is required')
    .refine((value) => Number(value) >= 1 && Number(value) <= 1440, {
      message: 'Full day minimum must be between 1 and 1440 minutes',
    }),
  weeklyOffDays: z.array(z.number()).min(1, 'Select at least one weekly off day'),
  maxRegularizationDaysBack: z
    .string()
    .min(1, 'Regularization window is required')
    .refine((value) => Number(value) >= 0 && Number(value) <= 365, {
      message: 'Regularization window must be between 0 and 365 days',
    }),
  compOffEnabled: z.boolean(),
  compOffExpiryDays: z.string(),
  compOffRequiresApproval: z.boolean(),
  compOffMinWorkedMinutes: z.string(),
  swapMaxPerMonth: z.string(),
  swapMinNoticeHours: z.string(),
  description: z.string().max(2000, 'Description supports up to 2000 characters'),
})

type PolicyFormValues = z.infer<typeof policySchema>

const emptyPolicy: PolicyFormValues = {
  policyName: '',
  standardStartTime: '09:00',
  standardEndTime: '18:00',
  gracePeriodMinutes: '10',
  earlyDepartureGraceMinutes: '0',
  halfDayMinimumMinutes: '240',
  fullDayMinimumMinutes: '480',
  weeklyOffDays: [6, 7],
  maxRegularizationDaysBack: '7',
  compOffEnabled: false,
  compOffExpiryDays: '90',
  compOffRequiresApproval: false,
  compOffMinWorkedMinutes: '480',
  swapMaxPerMonth: '4',
  swapMinNoticeHours: '24',
  description: '',
}

export function AttendancePolicyPage() {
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
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [, setSuccessMessage] = useState<string | null>(null)

  const canWrite = user?.permissions.includes('ATTENDANCE_POLICY_WRITE') ?? false

  const policyQuery = useQuery({
    queryKey: ['attendance-policy'],
    queryFn: fetchCurrentPolicy,
    retry: false,
  })

  const {
    register,
    control,
    handleSubmit,
    reset,
    setValue,
    formState: { errors, isSubmitting },
  } = useForm<PolicyFormValues>({
    resolver: zodResolver(policySchema),
    defaultValues: emptyPolicy,
  })

  const weeklyOffDays = useWatch({ control, name: 'weeklyOffDays' })

  useEffect(() => {
    if (policyQuery.data) {
      const policy = policyQuery.data
      reset({
        policyName: policy.policyName,
        standardStartTime: policy.standardStartTime.slice(0, 5),
        standardEndTime: policy.standardEndTime.slice(0, 5),
        gracePeriodMinutes: String(policy.gracePeriodMinutes),
        earlyDepartureGraceMinutes: String(policy.earlyDepartureGraceMinutes),
        halfDayMinimumMinutes: String(policy.halfDayMinimumMinutes),
        fullDayMinimumMinutes: String(policy.fullDayMinimumMinutes),
        weeklyOffDays: policy.weeklyOffDays,
        maxRegularizationDaysBack: String(policy.maxRegularizationDaysBack),
        compOffEnabled: policy.compOffEnabled,
        compOffExpiryDays: String(policy.compOffExpiryDays),
        compOffRequiresApproval: policy.compOffRequiresApproval,
        compOffMinWorkedMinutes: String(policy.compOffMinWorkedMinutes),
        swapMaxPerMonth: String(policy.swapMaxPerMonth),
        swapMinNoticeHours: String(policy.swapMinNoticeHours),
        description: policy.description ?? '',
      })
    }
  }, [policyQuery.data, reset])

  const mutation = useMutation({
    mutationFn: (values: PolicyFormValues) =>
      updateCurrentPolicy({
        policyName: values.policyName.trim(),
        standardStartTime: values.standardStartTime,
        standardEndTime: values.standardEndTime,
        gracePeriodMinutes: Number(values.gracePeriodMinutes),
        earlyDepartureGraceMinutes: Number(values.earlyDepartureGraceMinutes),
        halfDayMinimumMinutes: Number(values.halfDayMinimumMinutes),
        fullDayMinimumMinutes: Number(values.fullDayMinimumMinutes),
        weeklyOffDays: values.weeklyOffDays,
        maxRegularizationDaysBack: Number(values.maxRegularizationDaysBack),
        compOffEnabled: values.compOffEnabled,
        compOffExpiryDays: Number(values.compOffExpiryDays),
        compOffRequiresApproval: values.compOffRequiresApproval,
        compOffMinWorkedMinutes: Number(values.compOffMinWorkedMinutes),
        swapMaxPerMonth: Number(values.swapMaxPerMonth),
        swapMinNoticeHours: Number(values.swapMinNoticeHours),
        description: values.description.trim() || null,
      }),
    onSuccess: () => {
      setSubmitError(null)
      notifySuccess('Attendance policy updated.')
      queryClient.invalidateQueries({ queryKey: ['attendance-policy'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to update the attendance policy.', setSubmitError)
    },
  })

  const toggleDay = (day: number) => {
    const next = weeklyOffDays.includes(day)
      ? weeklyOffDays.filter((value) => value !== day)
      : [...weeklyOffDays, day].sort((left, right) => left - right)
    setValue('weeklyOffDays', next, { shouldValidate: true })
  }

  return (
    <RequirePermission permission="ATTENDANCE_POLICY_READ">
      <div className="max-w-3xl mx-auto space-y-4">
        <PageHeader title="Attendance Policy" description="Organization-wide working hours, grace periods, thresholds, and weekly offs." />

        {policyQuery.isLoading && (
          <Card className="p-4 text-text-secondary" padded={false}>
            Loading attendance policy...
          </Card>
        )}

        {policyQuery.isError && (
          <Card className="p-4" padded={false}>
            <p className="text-sm text-red-700">Unable to load the attendance policy.</p>
            <button
              type="button"
              onClick={() => policyQuery.refetch()}
              className="mt-3 px-3 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90"
            >
              Retry
            </button>
          </Card>
        )}

        {policyQuery.data && (
          <Card as="form"
            onSubmit={handleSubmit((values) => mutation.mutate(values))}
            className="p-4 space-y-4" padded={false}
            noValidate
          >
            <label className="block text-sm font-medium text-text-secondary">
              Policy name
              <input
                type="text"
                maxLength={150}
                disabled={!canWrite}
                className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm disabled:bg-surface-bg"
                {...register('policyName')}
              />
              {errors.policyName && (
                <p className="mt-1 text-xs text-red-600">{errors.policyName.message}</p>
              )}
            </label>

            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                label="Standard start time"
                type="time"
                disabled={!canWrite}
                error={errors.standardStartTime?.message}
                {...register('standardStartTime')}
              />
              <TextField
                label="Standard end time"
                type="time"
                disabled={!canWrite}
                error={errors.standardEndTime?.message}
                {...register('standardEndTime')}
              />
              <TextField
                label="Late grace (minutes)"
                type="number"
                min={0}
                max={120}
                disabled={!canWrite}
                error={errors.gracePeriodMinutes?.message}
                {...register('gracePeriodMinutes')}
              />
              <TextField
                label="Early departure grace (minutes)"
                type="number"
                min={0}
                max={120}
                disabled={!canWrite}
                error={errors.earlyDepartureGraceMinutes?.message}
                {...register('earlyDepartureGraceMinutes')}
              />
              <TextField
                label="Half day minimum (minutes)"
                type="number"
                min={1}
                max={1440}
                disabled={!canWrite}
                error={errors.halfDayMinimumMinutes?.message}
                {...register('halfDayMinimumMinutes')}
              />
              <TextField
                label="Full day minimum (minutes)"
                type="number"
                min={1}
                max={1440}
                disabled={!canWrite}
                error={errors.fullDayMinimumMinutes?.message}
                {...register('fullDayMinimumMinutes')}
              />
              <TextField
                label="Regularization window (days back)"
                type="number"
                min={0}
                max={365}
                disabled={!canWrite}
                error={errors.maxRegularizationDaysBack?.message}
                {...register('maxRegularizationDaysBack')}
              />
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  disabled={!canWrite}
                  className="h-4 w-4 rounded border-border-default text-brand-blue"
                  {...register('compOffEnabled')}
                />
                Compensatory off enabled
              </label>
              <TextField
                label="Comp-off expiry (days)"
                type="number"
                min={0}
                max={365}
                disabled={!canWrite}
                error={errors.compOffExpiryDays?.message}
                {...register('compOffExpiryDays')}
              />
              <TextField
                label="Comp-off minimum worked (minutes)"
                type="number"
                min={1}
                max={1440}
                disabled={!canWrite}
                error={errors.compOffMinWorkedMinutes?.message}
                {...register('compOffMinWorkedMinutes')}
              />
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  disabled={!canWrite}
                  className="h-4 w-4 rounded border-border-default text-brand-blue"
                  {...register('compOffRequiresApproval')}
                />
                Comp-off needs approval
              </label>
              <TextField
                label="Maximum swaps per month"
                type="number"
                min={0}
                max={31}
                disabled={!canWrite}
                error={errors.swapMaxPerMonth?.message}
                {...register('swapMaxPerMonth')}
              />
              <TextField
                label="Swap notice (hours)"
                type="number"
                min={0}
                max={720}
                disabled={!canWrite}
                error={errors.swapMinNoticeHours?.message}
                {...register('swapMinNoticeHours')}
              />
            </div>

            <div>
              <p className="text-sm font-medium text-text-secondary">Weekly off days</p>
              <div className="mt-2 flex flex-wrap gap-2">
                {DAY_OPTIONS.map((day) => {
                  const active = weeklyOffDays.includes(day.value)
                  return (
                    <button
                      key={day.value}
                      type="button"
                      disabled={!canWrite}
                      onClick={() => toggleDay(day.value)}
                      aria-pressed={active}
                      className={`px-3 py-1.5 text-sm font-medium rounded-lg border ${
                        active
                          ? 'bg-brand-blue text-white border-brand-blue'
                          : 'bg-white text-text-secondary border-border-default hover:bg-surface-hover'
                      } disabled:opacity-60`}
                    >
                      {day.label}
                    </button>
                  )
                })}
              </div>
              {errors.weeklyOffDays && (
                <p className="mt-1 text-xs text-red-600">{errors.weeklyOffDays.message}</p>
              )}
            </div>

            <Controller
              control={control}
              name="description"
              render={({ field }) => (
                <TextAreaField
                  label="Description"
                  name="description"
                  rows={2}
                  maxLength={2000}
                  value={field.value}
                  onChange={field.onChange}
                  error={errors.description?.message}
                />
              )}
            />

            {submitError && (
              <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
                {submitError}
              </div>
            )}

            {canWrite ? (
              <button
                type="submit"
                disabled={isSubmitting}
                className="px-4 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90 disabled:opacity-60"
              >
                Save policy
              </button>
            ) : (
              <p className="text-sm text-text-muted">
                You have read-only access to the attendance policy.
              </p>
            )}
          </Card>
        )}
      </div>
    </RequirePermission>
  )
}
