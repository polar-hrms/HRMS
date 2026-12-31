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
import { useConfirm } from '../../components/ui/useConfirm'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { Branch, EstablishmentType, WorkLocation } from '../../types/org'
import { createHoliday, deleteHoliday, fetchHolidays, updateHoliday } from './api'
import { formatDate, yearRange } from './format'
import type { AttendanceHoliday } from './types'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'

const holidaySchema = z.object({
  holidayDate: z.string().min(1, 'Holiday date is required'),
  holidayName: z
    .string()
    .trim()
    .min(2, 'Holiday name must be at least 2 characters')
    .max(150, 'Holiday name supports up to 150 characters'),
  applicableWorkLocationId: z.string(),
  applicableBranchId: z.string(),
  applicableState: z
    .string()
    .trim()
    .max(100, 'State supports up to 100 characters'),
  applicableEstablishmentTypeId: z.string(),
  description: z.string().max(1000, 'Description supports up to 1000 characters'),
  holidayType: z.enum(['PUBLIC', 'OPTIONAL', 'RESTRICTED']),
})

type HolidayFormValues = z.infer<typeof holidaySchema>

const emptyHoliday: HolidayFormValues = {
  holidayDate: '',
  holidayName: '',
  applicableWorkLocationId: '',
  applicableBranchId: '',
  applicableState: '',
  applicableEstablishmentTypeId: '',
  description: '',
  holidayType: 'PUBLIC',
}

export function HolidaysPage() {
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
  const [year, setYear] = useState(() => new Date().getFullYear())
  const [month, setMonth] = useState(() => new Date().getMonth())
  const [editing, setEditing] = useState<AttendanceHoliday | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [, setSuccessMessage] = useState<string | null>(null)

  const canWrite = user?.permissions.includes('ATTENDANCE_HOLIDAY_WRITE') ?? false
  const canReadWorkLocations = user?.permissions.includes('ORG_WORK_LOCATION_READ') ?? false
  const canReadBranches = user?.permissions.includes('ORG_BRANCH_READ') ?? false
  const canReadEstablishmentTypes =
    user?.permissions.some((permission) =>
      [
        'ORG_PROFILE_READ',
        'ORG_BRANCH_READ',
        'EMPLOYEE_READ',
        'TENANT_SETTINGS_MANAGE',
      ].includes(permission),
    ) ?? false

  const range = yearRange(year)

  const holidaysQuery = useQuery({
    queryKey: ['attendance-holidays', range],
    queryFn: () => fetchHolidays(range),
    retry: false,
  })

  const locationsQuery = useQuery({
    queryKey: ['work-locations', 'holiday-options'],
    queryFn: async () => {
      const response = await api.get<PageResponse<WorkLocation>>('/org/work-locations', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
    enabled: canReadWorkLocations,
  })

  const branchesQuery = useQuery({
    queryKey: ['branches', 'holiday-options'],
    queryFn: async () => {
      const response = await api.get<PageResponse<Branch>>('/org/branches', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
    enabled: canReadBranches,
  })

  const establishmentTypesQuery = useQuery({
    queryKey: ['org-establishment-types', 'holiday-options'],
    queryFn: async () => {
      const response = await api.get<EstablishmentType[]>('/org/establishment-types')
      return response.data
    },
    enabled: canReadEstablishmentTypes,
  })

  const {
    register,
    control,
    handleSubmit,
    reset,
    setValue,
    formState: { errors, isSubmitting },
  } = useForm<HolidayFormValues>({
    resolver: zodResolver(holidaySchema),
    defaultValues: emptyHoliday,
  })

  const selectedWorkLocation = useWatch({
    control,
    name: 'applicableWorkLocationId',
  })
  const selectedBranch = useWatch({
    control,
    name: 'applicableBranchId',
  })
  const selectedEstablishmentType = useWatch({
    control,
    name: 'applicableEstablishmentTypeId',
  })
  const holidayType = useWatch({
    control,
    name: 'holidayType',
  })

  useEffect(() => {
    if (editing) {
      reset({
        holidayDate: editing.holidayDate,
        holidayName: editing.holidayName,
        applicableWorkLocationId: editing.applicableWorkLocationId ?? '',
        applicableBranchId: editing.applicableBranchId ?? '',
        applicableState: editing.applicableState ?? '',
        applicableEstablishmentTypeId: editing.applicableEstablishmentTypeId ?? '',
        description: editing.description ?? '',
        holidayType: editing.holidayType ?? 'PUBLIC',
      })
    } else {
      reset({ ...emptyHoliday, holidayDate: `${year}-01-01` })
    }
  }, [editing, year, reset])

  const saveMutation = useMutation({
    mutationFn: (values: HolidayFormValues) => {
      const payload = {
        holidayDate: values.holidayDate,
        holidayName: values.holidayName.trim(),
        applicableWorkLocationId: values.applicableWorkLocationId || null,
        applicableBranchId: values.applicableBranchId || null,
        applicableState: values.applicableState.trim() || null,
        applicableEstablishmentTypeId: values.applicableEstablishmentTypeId || null,
        description: values.description.trim() || null,
        holidayType: values.holidayType,
      }
      return editing ? updateHoliday(editing.holidayId, payload) : createHoliday(payload)
    },
    onSuccess: () => {
      setFormError(null)
      notifySuccess(editing ? 'Holiday updated.' : 'Holiday created.')
      setEditing(null)
      reset({ ...emptyHoliday, holidayDate: `${year}-01-01` })
      queryClient.invalidateQueries({ queryKey: ['attendance-holidays'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to save the holiday.', setFormError)
    },
  })

  const deleteMutation = useMutation({
    mutationFn: deleteHoliday,
    onSuccess: () => {
      setFormError(null)
      notifySuccess('Holiday deleted.')
      setEditing(null)
      queryClient.invalidateQueries({ queryKey: ['attendance-holidays'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to delete the holiday.', setFormError)
    },
  })

  const locationOptions =
    locationsQuery.data?.content.map((location) => ({
      value: location.workLocationId,
      label: `${location.workLocationCode} · ${location.workLocationName}`,
    })) ?? []
  const branchOptions =
    branchesQuery.data?.content.map((branch) => ({
      value: branch.branchId,
      label: `${branch.branchCode} · ${branch.branchName}`,
    })) ?? []
  const establishmentTypeOptions =
    establishmentTypesQuery.data?.map((type) => ({
      value: type.establishmentTypeId,
      label: `${type.typeCode} · ${type.typeName}`,
    })) ?? []
  const scopeLabel = (holiday: AttendanceHoliday) => {
    const scopes: string[] = []
    if (holiday.applicableWorkLocationName) scopes.push(holiday.applicableWorkLocationName)
    if (holiday.applicableBranchName) scopes.push(`Branch: ${holiday.applicableBranchName}`)
    if (holiday.applicableState) scopes.push(`State: ${holiday.applicableState}`)
    if (holiday.applicableEstablishmentTypeName) {
      scopes.push(`Establishment: ${holiday.applicableEstablishmentTypeName}`)
    }
    return scopes.length > 0 ? scopes.join(' · ') : 'All scopes'
  }

  const columns: Column<AttendanceHoliday>[] = [
    { key: 'date', header: 'Date', render: (holiday) => formatDate(holiday.holidayDate) },
    {
      key: 'name',
      header: 'Holiday',
      render: (holiday) => (
        <span className="font-medium text-text-primary">{holiday.holidayName}</span>
      ),
    },
    {
      key: 'type',
      header: 'Type',
      render: (holiday) => holiday.holidayType ?? 'PUBLIC',
    },
    {
      key: 'location',
      header: 'Applies to',
      render: (holiday) => scopeLabel(holiday),
    },
    { key: 'description', header: 'Description', render: (holiday) => holiday.description || '-' },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (holiday) =>
        canWrite ? (
          <div className="flex justify-end gap-3">
            <button
              type="button"
              onClick={() => {
                setEditing(holiday)
                setFormError(null)
                setSuccessMessage(null)
              }}
              className="text-brand-blue hover:underline"
            >
              Edit
            </button>
            <button
              type="button"
              onClick={async () => {
                const confirmed = await confirm({
                  title: 'Delete holiday?',
                  description: `Delete ${holiday.holidayName}? This cannot be undone.`,
                  confirmLabel: 'Delete',
                  tone: 'destructive',
                })
                if (confirmed) {
                  deleteMutation.mutate(holiday.holidayId)
                }
              }}
              className="text-red-700 hover:underline"
            >
              Delete
            </button>
          </div>
        ) : null,
    },
  ]

  return (
    <RequirePermission permission="ATTENDANCE_POLICY_READ">
      <div className="max-w-5xl mx-auto space-y-4">
        {dialog}
        <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
          <PageHeader title="Holidays" description="Configure the holiday calendar used when attendance status is derived." />
          <label className="block text-sm font-medium text-text-secondary">
            Year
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

        <HolidayMonthCalendar
          year={year}
          month={month}
          holidays={holidaysQuery.data ?? []}
          onMonthChange={(nextYear, nextMonth) => {
            setYear(nextYear)
            setMonth(nextMonth)
          }}
        />

        {canWrite && (
          <Card as="form"
            onSubmit={handleSubmit((values) => {
              setFormError(null)
              setSuccessMessage(null)
              saveMutation.mutate(values)
            })}
            className="p-4 space-y-4" padded={false}
            noValidate
          >
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-semibold text-text-primary">
                {editing ? `Edit holiday · ${editing.holidayName}` : 'Add holiday'}
              </h2>
              {editing && (
                <button
                  type="button"
                  onClick={() => {
                    setEditing(null)
                    setFormError(null)
                  }}
                  className="text-sm text-text-secondary hover:underline"
                >
                  Cancel edit
                </button>
              )}
            </div>
            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                label="Date"
                type="date"
                error={errors.holidayDate?.message}
                {...register('holidayDate')}
              />
              <TextField
                label="Holiday name"
                maxLength={150}
                error={errors.holidayName?.message}
                {...register('holidayName')}
              />
              <SelectField
                label="Holiday type"
                name="holidayType"
                value={holidayType}
                options={[
                  { value: 'PUBLIC', label: 'Public (applies to all)' },
                  { value: 'OPTIONAL', label: 'Optional (employee selects)' },
                  { value: 'RESTRICTED', label: 'Restricted (employee selects)' },
                ]}
                onChange={(value) =>
                  setValue('holidayType', value as 'PUBLIC' | 'OPTIONAL' | 'RESTRICTED')
                }
              />
              <SelectField
                label="Applies to work location"
                name="applicableWorkLocationId"
                value={selectedWorkLocation}
                onChange={(value) => setValue('applicableWorkLocationId', value)}
                options={locationOptions}
                placeholder="All work locations"
                disabled={!canReadWorkLocations}
                hint={
                  canReadWorkLocations
                    ? undefined
                    : 'You need work location read permission to filter by location.'
                }
              />
              <SelectField
                label="Applies to branch"
                name="applicableBranchId"
                value={selectedBranch}
                onChange={(value) => setValue('applicableBranchId', value)}
                options={branchOptions}
                placeholder="All branches"
                disabled={!canReadBranches}
                hint={
                  canReadBranches
                    ? undefined
                    : 'You need branch read permission to scope by branch.'
                }
              />
              <TextField
                label="Applies to state"
                maxLength={100}
                placeholder="e.g. Telangana"
                error={errors.applicableState?.message}
                {...register('applicableState')}
              />
              <SelectField
                label="Applies to establishment type"
                name="applicableEstablishmentTypeId"
                value={selectedEstablishmentType}
                onChange={(value) => setValue('applicableEstablishmentTypeId', value)}
                options={establishmentTypeOptions}
                placeholder="All establishment types"
                disabled={!canReadEstablishmentTypes}
                hint={
                  canReadEstablishmentTypes
                    ? undefined
                    : 'You need organisation read permission to scope by establishment type.'
                }
              />
              <div className="sm:col-span-2">
                <Controller
                  control={control}
                  name="description"
                  render={({ field }) => (
                    <TextAreaField
                      label="Description"
                      name="description"
                      rows={2}
                      maxLength={1000}
                      value={field.value}
                      onChange={field.onChange}
                      error={errors.description?.message}
                    />
                  )}
                />
              </div>
            </div>
            {formError && (
              <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
                {formError}
              </div>
            )}
            <button
              type="submit"
              disabled={isSubmitting}
              className="px-4 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90 disabled:opacity-60"
            >
              {editing ? 'Save changes' : 'Add holiday'}
            </button>
          </Card>
        )}

        {holidaysQuery.isLoading && (
          <Card className="p-4 text-text-secondary" padded={false}>
            Loading holidays...
          </Card>
        )}

        {holidaysQuery.isError && (
          <Card className="p-4" padded={false}>
            <p className="text-sm text-red-700">Unable to load holidays.</p>
            <button
              type="button"
              onClick={() => holidaysQuery.refetch()}
              className="mt-3 px-3 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90"
            >
              Retry
            </button>
          </Card>
        )}

        <DataTable
          data={holidaysQuery.data}
          columns={columns}
          rowKey={(holiday) => holiday.holidayId}
          loading={holidaysQuery.isLoading}
          error={holidaysQuery.isError ? holidaysQuery.error : undefined}
          onRetry={() => holidaysQuery.refetch()}
          caption={"Holidays for " + year}
          empty={{ title: "No holidays configured for " + year + "." }}
        />
      </div>
    </RequirePermission>
  )
}

const MONTH_NAMES = [
  'January', 'February', 'March', 'April', 'May', 'June',
  'July', 'August', 'September', 'October', 'November', 'December',
]
const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun']

/** Month grid so a holiday can be seen in the calendar, not only a table. */
function HolidayMonthCalendar({
  year,
  month,
  holidays,
  onMonthChange,
}: {
  year: number
  month: number
  holidays: AttendanceHoliday[]
  onMonthChange: (year: number, month: number) => void
}) {
  const holidaysByDay = new Map<number, AttendanceHoliday[]>()
  for (const holiday of holidays) {
    const date = new Date(`${holiday.holidayDate}T00:00:00`)
    if (date.getFullYear() !== year || date.getMonth() !== month) {
      continue
    }
    const day = date.getDate()
    holidaysByDay.set(day, [...(holidaysByDay.get(day) ?? []), holiday])
  }

  const firstWeekday = (new Date(year, month, 1).getDay() + 6) % 7
  const daysInMonth = new Date(year, month + 1, 0).getDate()
  const cells: Array<number | null> = [
    ...Array.from({ length: firstWeekday }, () => null),
    ...Array.from({ length: daysInMonth }, (_, index) => index + 1),
  ]
  const [today] = useState(() => new Date())

  const move = (offset: number) => {
    const next = new Date(year, month + offset, 1)
    onMonthChange(next.getFullYear(), next.getMonth())
  }

  return (
    <Card className="p-4" padded={false}>
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-base font-semibold text-text-primary">
          {MONTH_NAMES[month]} {year}
        </h2>
        <div className="flex gap-2">
          <button
            type="button"
            onClick={() => move(-1)}
            aria-label="Previous month"
            className="rounded-lg border border-border-default px-2 py-1 text-sm hover:bg-surface-muted"
          >
            ←
          </button>
          <button
            type="button"
            onClick={() => move(1)}
            aria-label="Next month"
            className="rounded-lg border border-border-default px-2 py-1 text-sm hover:bg-surface-muted"
          >
            →
          </button>
        </div>
      </div>
      <div className="mt-4 grid grid-cols-7 gap-1 text-center text-xs font-medium text-text-muted">
        {WEEKDAYS.map((day) => (
          <span key={day} className="py-1">
            {day}
          </span>
        ))}
      </div>
      <div className="mt-1 grid grid-cols-7 gap-1">
        {cells.map((day, index) => {
          if (day === null) {
            return <span key={`blank-${index}`} />
          }
          const dayHolidays = holidaysByDay.get(day) ?? []
          const isToday =
            today.getFullYear() === year &&
            today.getMonth() === month &&
            today.getDate() === day
          return (
            <div
              key={day}
              className={`min-h-16 rounded-lg border p-1.5 text-left ${
                dayHolidays.length > 0
                  ? 'border-amber-300 bg-amber-50'
                  : 'border-border-subtle bg-white'
              } ${isToday ? 'ring-2 ring-brand-blue/30' : ''}`}
            >
              <span className="text-xs font-medium text-text-secondary">{day}</span>
              {dayHolidays.map((holiday) => (
                <span
                  key={holiday.holidayId}
                  title={holiday.holidayName}
                  className="mt-1 block truncate text-[11px] font-medium text-amber-800"
                >
                  {holiday.holidayName}
                </span>
              ))}
            </div>
          )
        })}
      </div>
    </Card>
  )
}
