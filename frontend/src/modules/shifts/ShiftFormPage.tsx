import { useEffect, useState } from 'react'
import { PageHeader } from '../../components/ui/PageHeader'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { WorkLocation } from '../../types/org'
import { createShift, fetchShift, updateShift } from './api'
import { DAY_OPTIONS } from './format'
import type { ShiftRequest } from './types'
import { Card } from '../../components/ui/Card'

const timePattern = /^([01]\d|2[0-3]):[0-5]\d$/

const shiftSchema = z
  .object({
    shiftCode: z
      .string()
      .min(2, 'Shift code must be at least 2 characters')
      .max(40, 'Shift code supports up to 40 characters')
      .regex(
        /^[A-Za-z0-9-]+$/,
        'Shift code may contain letters, digits, and hyphens only'
      ),
    shiftName: z
      .string()
      .min(1, 'Shift name is required')
      .max(150, 'Shift name supports up to 150 characters'),
    startTime: z.string().regex(timePattern, 'Start time is required'),
    endTime: z.string().regex(timePattern, 'End time is required'),
    breakDurationMinutes: z
      .string()
      .regex(/^\d{1,3}$/, 'Break duration must be a whole number')
      .refine((value) => Number(value) <= 240, 'Break duration supports up to 240 minutes'),
    gracePeriodMinutes: z
      .string()
      .regex(/^\d{1,3}$/, 'Grace period must be a whole number')
      .refine((value) => Number(value) <= 120, 'Grace period supports up to 120 minutes'),
    workingDays: z
      .array(z.number())
      .min(1, 'Select at least one working day'),
    applicableWorkLocationId: z.string(),
    description: z.string().max(5000, 'Description supports up to 5000 characters'),
    active: z.boolean(),
  })
  .refine((values) => values.startTime !== values.endTime, {
    message: 'Start time and end time must be different',
    path: ['endTime'],
  })

type ShiftFormValues = z.infer<typeof shiftSchema>

const emptyShift: ShiftFormValues = {
  shiftCode: '',
  shiftName: '',
  startTime: '09:00',
  endTime: '18:00',
  breakDurationMinutes: '60',
  gracePeriodMinutes: '10',
  workingDays: [1, 2, 3, 4, 5],
  applicableWorkLocationId: '',
  description: '',
  active: true,
}

export function ShiftFormPage() {
  const { shiftId } = useParams<{ shiftId: string }>()
  const isEdit = Boolean(shiftId)
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { user } = useAuth()
  const canReadLocations =
    user?.permissions.includes('ORG_WORK_LOCATION_READ') ?? false
  const [submitError, setSubmitError] = useState<string | null>(null)

  const workLocationsQuery = useQuery({
    queryKey: ['org-work-locations', 'shift-options'],
    queryFn: async () => {
      const response = await api.get<PageResponse<WorkLocation>>('/org/work-locations', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
    enabled: canReadLocations,
  })

  const workLocationOptions =
    workLocationsQuery.data?.content.map((location) => ({
      value: location.workLocationId,
      label: `${location.workLocationName}${location.branchName ? ` · ${location.branchName}` : ''}`,
    })) ?? []

  const shiftQuery = useQuery({
    queryKey: ['shift', shiftId],
    queryFn: () => fetchShift(shiftId as string),
    enabled: isEdit,
  })

  const {
    register,
    handleSubmit,
    reset,
    setValue,
    control,
    formState: { errors, isSubmitting },
  } = useForm<ShiftFormValues>({
    resolver: zodResolver(shiftSchema),
    defaultValues: emptyShift,
  })

  const workingDays = useWatch({ control, name: 'workingDays' })
  const active = useWatch({ control, name: 'active' })
  const description = useWatch({ control, name: 'description' })
  const applicableWorkLocationId = useWatch({
    control,
    name: 'applicableWorkLocationId',
  })

  useEffect(() => {
    if (shiftQuery.data) {
      const shift = shiftQuery.data
      reset({
        shiftCode: shift.shiftCode,
        shiftName: shift.shiftName,
        startTime: shift.startTime.slice(0, 5),
        endTime: shift.endTime.slice(0, 5),
        breakDurationMinutes: String(shift.breakDurationMinutes),
        gracePeriodMinutes: String(shift.gracePeriodMinutes),
        workingDays: shift.workingDays,
        applicableWorkLocationId: shift.applicableWorkLocationId ?? '',
        description: shift.description ?? '',
        active: shift.active,
      })
    }
  }, [shiftQuery.data, reset])

  const mutation = useMutation({
    mutationFn: (payload: ShiftRequest) =>
      isEdit ? updateShift(shiftId as string, payload) : createShift(payload),
    onSuccess: (shift) => {
      queryClient.invalidateQueries({ queryKey: ['shifts'] })
      queryClient.setQueryData(['shift', shift.shiftId], shift)
      navigate(`/dashboard/shifts/${shift.shiftId}`)
    },
    onError: (error) => {
      setSubmitError(apiErrorMessage(error, 'Unable to save the shift.'))
    },
  })

  const toggleDay = (day: number) => {
    const next = workingDays.includes(day)
      ? workingDays.filter((value) => value !== day)
      : [...workingDays, day].sort((left, right) => left - right)
    setValue('workingDays', next, { shouldValidate: true })
  }

  const onSubmit = (values: ShiftFormValues) => {
    setSubmitError(null)
    mutation.mutate({
      shiftCode: values.shiftCode.trim().toUpperCase(),
      shiftName: values.shiftName.trim(),
      startTime: values.startTime,
      endTime: values.endTime,
      breakDurationMinutes: Number(values.breakDurationMinutes),
      gracePeriodMinutes: Number(values.gracePeriodMinutes),
      workingDays: values.workingDays,
      applicableWorkLocationId: values.applicableWorkLocationId || null,
      description: values.description.trim() || null,
      active: values.active,
    })
  }

  return (
    <RequirePermission permission="SHIFT_WRITE">
      <div className="max-w-3xl mx-auto space-y-4">
        <div>
          <Link
            to={isEdit ? `/dashboard/shifts/${shiftId}` : '/dashboard/shifts'}
            className="text-sm text-brand-navy hover:underline"
          >
            Back to shifts
          </Link>
        </div>

        <PageHeader title="{isEdit ? 'Edit shift' : 'New shift'}" description="Times are wall-clock values in the organization timezone. An end time at or before the start time marks an overnight shift." />

        {shiftQuery.isLoading && (
          <Card className="p-4 text-text-secondary" padded={false}>
            Loading shift...
          </Card>
        )}

        {shiftQuery.isError && (
          <Card className="p-4" padded={false}>
            <p className="text-red-700 text-sm">Unable to load this shift.</p>
            <button
              type="button"
              onClick={() => shiftQuery.refetch()}
              className="mt-3 px-3 py-2 text-sm font-medium text-white bg-brand-navy rounded-lg hover:bg-brand-navy/90"
            >
              Retry
            </button>
          </Card>
        )}

        {(!isEdit || shiftQuery.data) && (
          <Card as="form"
            onSubmit={handleSubmit(onSubmit)}
            className="p-4 space-y-4" padded={false}
            noValidate
          >
            {submitError && (
              <div role="alert" className="p-3 bg-red-50 border border-red-200 rounded-lg">
                <p className="text-red-800 text-sm">{submitError}</p>
              </div>
            )}

            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                label="Shift code"
                error={errors.shiftCode?.message}
                placeholder="GEN"
                maxLength={40}
                {...register('shiftCode')}
              />
              <TextField
                label="Shift name"
                error={errors.shiftName?.message}
                placeholder="General Shift"
                maxLength={150}
                {...register('shiftName')}
              />
              <TextField
                label="Start time"
                type="time"
                error={errors.startTime?.message}
                {...register('startTime')}
              />
              <TextField
                label="End time"
                type="time"
                error={errors.endTime?.message}
                {...register('endTime')}
              />
              <TextField
                label="Break duration (minutes)"
                type="number"
                min={0}
                max={240}
                error={errors.breakDurationMinutes?.message}
                {...register('breakDurationMinutes')}
              />
              <TextField
                label="Grace period (minutes)"
                type="number"
                min={0}
                max={120}
                error={errors.gracePeriodMinutes?.message}
                {...register('gracePeriodMinutes')}
              />
            </div>

            <SelectField
              label="Applicable work location"
              name="applicableWorkLocationId"
              value={applicableWorkLocationId}
              options={workLocationOptions}
              placeholder="All work locations"
              disabled={!canReadLocations}
              hint={
                canReadLocations
                  ? 'Leave as all work locations to apply this shift everywhere. Only employees at the selected location can be assigned.'
                  : 'You need work location read permission to change this setting.'
              }
              onChange={(value) =>
                setValue('applicableWorkLocationId', value, { shouldValidate: true })
              }
            />

            <fieldset>
              <legend className="block text-sm font-medium text-text-secondary">Working days</legend>
              <div className="mt-2 flex flex-wrap gap-2">
                {DAY_OPTIONS.map((day) => {
                  const selected = workingDays.includes(day.value)
                  return (
                    <button
                      key={day.value}
                      type="button"
                      aria-pressed={selected}
                      onClick={() => toggleDay(day.value)}
                      className={`px-3 py-1.5 text-sm font-medium rounded-lg border ${
                        selected
                          ? 'bg-brand-navy/5 border-brand-navy/40 text-brand-navy'
                          : 'bg-white border-border-default text-text-secondary hover:bg-surface-hover'
                      }`}
                    >
                      {day.label}
                    </button>
                  )
                })}
              </div>
              {errors.workingDays?.message && (
                <p className="mt-1 text-xs text-red-600">{errors.workingDays.message}</p>
              )}
            </fieldset>

            <TextAreaField
              label="Description"
              name="description"
              value={description}
              onChange={(value) =>
                setValue('description', value, { shouldValidate: true })
              }
              error={errors.description?.message}
              maxLength={5000}
              placeholder="Optional notes about this shift"
            />

            <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
              <input
                type="checkbox"
                checked={active}
                onChange={(event) =>
                  setValue('active', event.target.checked, { shouldValidate: true })
                }
                className="h-4 w-4 rounded border-border-default text-brand-navy focus:ring-brand-navy"
              />
              Active
            </label>

            <div className="flex justify-end gap-2 pt-2">
              <Link
                to={isEdit ? `/dashboard/shifts/${shiftId}` : '/dashboard/shifts'}
                className="px-3 py-2 text-sm font-medium text-text-secondary bg-white border border-border-default rounded-lg hover:bg-surface-hover"
              >
                Cancel
              </Link>
              <button
                type="submit"
                disabled={isSubmitting || mutation.isPending}
                className="px-3 py-2 text-sm font-medium text-white bg-brand-navy rounded-lg hover:bg-brand-navy/90 disabled:opacity-50"
              >
                {isEdit ? 'Save changes' : 'Create shift'}
              </button>
            </div>
          </Card>
        )}
      </div>
    </RequirePermission>
  )
}
