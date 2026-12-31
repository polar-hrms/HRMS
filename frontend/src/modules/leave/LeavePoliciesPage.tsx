import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useToast } from '../../components/ui/toastContext'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { useConfirm } from '../../components/ui/useConfirm'
import { SelectField, TextField } from '../../components/FormFields'
import { Combobox } from '../../components/ui/Combobox'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { EmployeeCategory, EstablishmentType, WorkLocation } from '../../types/org'
import {
  createLeavePolicy,
  deleteLeavePolicy,
  fetchLeavePolicies,
  fetchLeaveTypes,
  updateLeavePolicy,
} from './api'
import { formatDays, formatLeaveDate } from './format'
import {
  ACCRUAL_FREQUENCIES,
  type LeaveAccrualFrequency,
  type LeavePolicy,
} from './types'

const policySchema = z
  .object({
    leaveTypeId: z.string().min(1, 'Leave type is required'),
    leaveCategoryId: z.string(),
    annualEntitlementDays: z
      .string()
      .trim()
      .min(1, 'Annual entitlement is required')
      .refine((value) => {
        const parsed = Number(value)
        return Number.isFinite(parsed) && parsed > 0 && parsed <= 365
      }, 'Entitlement must be greater than 0 and at most 365'),
    accrualFrequency: z.enum(['NONE', 'MONTHLY', 'QUARTERLY', 'YEARLY']),
    carryForwardEnabled: z.boolean(),
    maxCarryForwardDays: z.string(),
    maxConsecutiveDays: z.string(),
    halfDayAllowed: z.boolean(),
    allowsNegativeBalance: z.boolean(),
    requiresManagerApproval: z.boolean(),
    requiresHrFinalApproval: z.boolean(),
    sandwichRuleEnabled: z.boolean(),
    applicableWorkLocationId: z.string(),
    applicableEmployeeCategoryId: z.string(),
    applicableEstablishmentTypeId: z.string(),
    applicableState: z.string().max(100),
    effectiveFrom: z.string().min(1, 'Effective-from date is required'),
    effectiveTo: z.string(),
    active: z.boolean(),
  })
  .superRefine((values, ctx) => {
    if (values.carryForwardEnabled) {
      const parsed = Number(values.maxCarryForwardDays)
      if (
        !values.maxCarryForwardDays.trim() ||
        !Number.isFinite(parsed) ||
        parsed < 0
      ) {
        ctx.addIssue({
          code: 'custom',
          path: ['maxCarryForwardDays'],
          message: 'Maximum carry-forward is required when carry-forward is enabled',
        })
      }
    }
    if (values.maxConsecutiveDays.trim()) {
      const parsed = Number(values.maxConsecutiveDays)
      if (!Number.isInteger(parsed) || parsed <= 0) {
        ctx.addIssue({
          code: 'custom',
          path: ['maxConsecutiveDays'],
          message: 'Maximum consecutive days must be a positive whole number',
        })
      }
    }
    if (values.effectiveTo && values.effectiveTo < values.effectiveFrom) {
      ctx.addIssue({
        code: 'custom',
        path: ['effectiveTo'],
        message: 'Effective-to must be on or after effective-from',
      })
    }
  })

type PolicyFormValues = z.infer<typeof policySchema>

const emptyPolicy: PolicyFormValues = {
  leaveTypeId: '',
  leaveCategoryId: '',
  annualEntitlementDays: '',
  accrualFrequency: 'NONE',
  carryForwardEnabled: false,
  maxCarryForwardDays: '',
  maxConsecutiveDays: '',
  halfDayAllowed: true,
  allowsNegativeBalance: false,
  requiresManagerApproval: true,
  requiresHrFinalApproval: false,
  sandwichRuleEnabled: false,
  applicableWorkLocationId: '',
  applicableEmployeeCategoryId: '',
  applicableEstablishmentTypeId: '',
  applicableState: '',
  effectiveFrom: '',
  effectiveTo: '',
  active: true,
}

export function LeavePoliciesPage() {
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
  const [editing, setEditing] = useState<LeavePolicy | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [, setSuccessMessage] = useState<string | null>(null)

  const canWrite = user?.permissions.includes('LEAVE_POLICY_WRITE') ?? false
  const canReadLocations =
    user?.permissions.includes('ORG_WORK_LOCATION_READ') ?? false

  const policiesQuery = useQuery({
    queryKey: ['leave-policies'],
    queryFn: () => fetchLeavePolicies(),
    retry: false,
  })

  const typesQuery = useQuery({
    queryKey: ['leave-types'],
    queryFn: () => fetchLeaveTypes(false),
    retry: false,
  })

  const categoriesQuery = useQuery({
    queryKey: ['leave-categories'],
    queryFn: async () => {
      const response = await api.get<
        Array<{ id: string; code: string; name: string; active: boolean }>
      >('/platform/leave-categories')
      return response.data.filter((category) => category.active)
    },
    retry: false,
  })

  const locationsQuery = useQuery({
    queryKey: ['work-locations', 'leave-policy-options'],
    queryFn: async () => {
      const response = await api.get<PageResponse<WorkLocation>>('/org/work-locations', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
    enabled: canReadLocations,
  })


  const employeeCategoriesQuery = useQuery({
    queryKey: ['org-employee-categories', 'leave-policy-options'],
    queryFn: async () => {
      const response = await api.get<EmployeeCategory[]>('/org/employee-categories')
      return response.data
    },
  })

  const establishmentTypesQuery = useQuery({
    queryKey: ['org-establishment-types', 'leave-policy-options'],
    queryFn: async () => {
      const response = await api.get<EstablishmentType[]>('/org/establishment-types')
      return response.data
    },
  })

  const {
    register,
    control,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<PolicyFormValues>({
    resolver: zodResolver(policySchema),
    defaultValues: emptyPolicy,
  })

  const carryForwardEnabled = useWatch({
    control,
    name: 'carryForwardEnabled',
  })

  useEffect(() => {
    if (editing) {
      reset({
        leaveTypeId: editing.leaveTypeId,
        leaveCategoryId: editing.leaveCategoryId ?? '',
        annualEntitlementDays: String(editing.annualEntitlementDays),
        accrualFrequency: editing.accrualFrequency,
        carryForwardEnabled: editing.carryForwardEnabled,
        maxCarryForwardDays:
          editing.maxCarryForwardDays === null
            ? ''
            : String(editing.maxCarryForwardDays),
        maxConsecutiveDays:
          editing.maxConsecutiveDays === null ? '' : String(editing.maxConsecutiveDays),
        halfDayAllowed: editing.halfDayAllowed,
        allowsNegativeBalance: editing.allowsNegativeBalance,
        requiresManagerApproval: editing.requiresManagerApproval,
        requiresHrFinalApproval: editing.requiresHrFinalApproval,
        sandwichRuleEnabled: editing.sandwichRuleEnabled,
        applicableWorkLocationId: editing.applicableWorkLocationId ?? '',
        applicableEmployeeCategoryId: editing.applicableEmployeeCategoryId ?? '',
        applicableEstablishmentTypeId: editing.applicableEstablishmentTypeId ?? '',
        applicableState: editing.applicableState ?? '',
        effectiveFrom: editing.effectiveFrom,
        effectiveTo: editing.effectiveTo ?? '',
        active: editing.active,
      })
    } else {
      reset(emptyPolicy)
    }
  }, [editing, reset])

  const saveMutation = useMutation({
    mutationFn: (values: PolicyFormValues) => {
      const payload = {
        leaveTypeId: values.leaveTypeId,
        leaveCategoryId: values.leaveCategoryId || null,
        annualEntitlementDays: Number(values.annualEntitlementDays),
        accrualFrequency: values.accrualFrequency,
        carryForwardEnabled: values.carryForwardEnabled,
        maxCarryForwardDays:
          values.carryForwardEnabled && values.maxCarryForwardDays.trim()
            ? Number(values.maxCarryForwardDays)
            : null,
        maxConsecutiveDays: values.maxConsecutiveDays.trim()
          ? Number(values.maxConsecutiveDays)
          : null,
        halfDayAllowed: values.halfDayAllowed,
        allowsNegativeBalance: values.allowsNegativeBalance,
        requiresManagerApproval: values.requiresManagerApproval,
        requiresHrFinalApproval: values.requiresHrFinalApproval,
        sandwichRuleEnabled: values.sandwichRuleEnabled,
        applicableWorkLocationId: values.applicableWorkLocationId || null,
        applicableEmployeeCategoryId: values.applicableEmployeeCategoryId || null,
        applicableEstablishmentTypeId: values.applicableEstablishmentTypeId || null,
        applicableState: values.applicableState?.trim() || null,
        effectiveFrom: values.effectiveFrom,
        effectiveTo: values.effectiveTo || null,
        active: values.active,
      }
      return editing
        ? updateLeavePolicy(editing.leavePolicyId, payload)
        : createLeavePolicy(payload)
    },
    onSuccess: () => {
      setFormError(null)
      notifySuccess(editing ? 'Leave policy updated.' : 'Leave policy created.')
      setEditing(null)
      reset(emptyPolicy)
      queryClient.invalidateQueries({ queryKey: ['leave-policies'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to save the leave policy.', setFormError)
    },
  })

  const deleteMutation = useMutation({
    mutationFn: deleteLeavePolicy,
    onSuccess: () => {
      setFormError(null)
      notifySuccess('Leave policy deleted.')
      setEditing(null)
      queryClient.invalidateQueries({ queryKey: ['leave-policies'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to delete the leave policy.', setFormError)
    },
  })

  const typeOptions =
    typesQuery.data?.map((type) => ({
      value: type.leaveTypeId,
      label: `${type.leaveTypeCode} · ${type.leaveTypeName}`,
    })) ?? []

  const categoryOptions =
    categoriesQuery.data?.map((category) => ({
      value: category.id,
      label: `${category.code} · ${category.name}`,
    })) ?? []


  const employeeCategoryOptions =
    employeeCategoriesQuery.data
      ?.filter((category) => category.active)
      .map((category) => ({
        value: category.employeeCategoryId,
        label: `${category.categoryCode} · ${category.categoryName}`,
      })) ?? []

  const establishmentTypeOptions =
    establishmentTypesQuery.data
      ?.filter((type) => type.active)
      .map((type) => ({
        value: type.establishmentTypeId,
        label: `${type.typeCode} · ${type.typeName}`,
      })) ?? []

  const locationOptions =
    locationsQuery.data?.content.map((location) => ({
      value: location.workLocationId,
      label: `${location.workLocationCode} · ${location.workLocationName}`,
    })) ?? []


  const columns: Column<LeavePolicy>[] = [
    {
      key: 'type',
      header: 'Leave type',
      render: (policy) => (
        <span className="font-medium text-text-primary">
          {policy.leaveTypeName ?? policy.leaveTypeCode ?? 'Leave'}
        </span>
      ),
    },
    {
      key: 'entitlement',
      header: 'Entitlement',
      render: (policy) => `${formatDays(policy.annualEntitlementDays)} days`,
    },
    { key: 'accrual', header: 'Accrual', render: (policy) => policy.accrualFrequency },
    {
      key: 'carry',
      header: 'Carry forward',
      render: (policy) =>
        policy.carryForwardEnabled
          ? `${formatDays(policy.maxCarryForwardDays)} days`
          : 'No',
    },
    { key: 'halfDay', header: 'Half day', render: (policy) => (policy.halfDayAllowed ? 'Yes' : 'No') },
    {
      key: 'consecutive',
      header: 'Consecutive',
      render: (policy) => policy.maxConsecutiveDays ?? '-',
    },
    {
      key: 'effective',
      header: 'Effective',
      render: (policy) =>
        `${formatLeaveDate(policy.effectiveFrom)} – ${
          policy.effectiveTo ? formatLeaveDate(policy.effectiveTo) : 'Open'
        }`,
    },
    {
      key: 'status',
      header: 'Status',
      render: (policy) => (
        <span
          className={`inline-flex rounded-full px-2 py-1 text-xs font-medium ${
            policy.active
              ? 'bg-green-100 text-green-800'
              : 'bg-surface-muted text-text-secondary'
          }`}
        >
          {policy.active ? 'Active' : 'Inactive'}
        </span>
      ),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (policy) =>
        canWrite ? (
          <div className="flex justify-end gap-3">
            <Link
              to={`/dashboard/leave/policies/${policy.leavePolicyId}/workflow`}
              className="text-brand-blue hover:underline"
            >
              Workflow
            </Link>
            <button
              type="button"
              onClick={() => {
                setEditing(policy)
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
                  title: 'Delete leave policy?',
                  description: 'Employees will no longer accrue leave under this policy.',
                  confirmLabel: 'Delete',
                  tone: 'destructive',
                })
                if (confirmed) {
                  deleteMutation.mutate(policy.leavePolicyId)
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
    <RequirePermission permission="LEAVE_POLICY_READ">
      <div className="max-w-6xl mx-auto space-y-4">
        {dialog}
        <PageHeader title="Leave Policies" description="Configure entitlement, accrual, carry-forward, half-day and approval rules per leave type and location." />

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
                {editing ? 'Edit leave policy' : 'New leave policy'}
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

            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              <Controller
                control={control}
                name="leaveTypeId"
                render={({ field }) => (
                  <SelectField
                    label="Leave type"
                    name="leaveTypeId"
                    value={field.value}
                    onChange={field.onChange}
                    options={typeOptions}
                    placeholder="Select a leave type"
                    error={errors.leaveTypeId?.message}
                  />
                )}
              />
              <Controller
                control={control}
                name="leaveCategoryId"
                render={({ field }) => (
                  <Combobox
                    label="Leave category"
                    name="leaveCategoryId"
                    value={field.value}
                    onChange={field.onChange}
                    options={categoryOptions}
                    placeholder="Uncategorised"
                    loading={categoriesQuery.isLoading}
                    hint="Links this policy to statutory reporting categories."
                  />
                )}
              />
              <TextField
                label="Annual entitlement (days)"
                type="number"
                step="0.25"
                min="0.25"
                max="365"
                error={errors.annualEntitlementDays?.message}
                {...register('annualEntitlementDays')}
              />
              <Controller
                control={control}
                name="accrualFrequency"
                render={({ field }) => (
                  <SelectField
                    label="Accrual frequency"
                    name="accrualFrequency"
                    value={field.value}
                    onChange={(value) =>
                      field.onChange(value as LeaveAccrualFrequency)
                    }
                    options={ACCRUAL_FREQUENCIES}
                    error={errors.accrualFrequency?.message}
                  />
                )}
              />
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-blue"
                  {...register('carryForwardEnabled')}
                />
                Carry forward enabled
              </label>
              <TextField
                label="Maximum carry-forward (days)"
                type="number"
                step="0.25"
                min="0"
                disabled={!carryForwardEnabled}
                error={errors.maxCarryForwardDays?.message}
                {...register('maxCarryForwardDays')}
              />
              <TextField
                label="Maximum consecutive days"
                type="number"
                min="1"
                error={errors.maxConsecutiveDays?.message}
                {...register('maxConsecutiveDays')}
              />
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-blue"
                  {...register('halfDayAllowed')}
                />
                Half-day allowed
              </label>
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-blue"
                  {...register('allowsNegativeBalance')}
                />
                Allow negative balance
              </label>
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-blue"
                  {...register('requiresManagerApproval')}
                />
                Manager approval required
              </label>
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-blue"
                  {...register('requiresHrFinalApproval')}
                />
                HR final approval required
              </label>
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-blue"
                  {...register('sandwichRuleEnabled')}
                />
                Apply sandwich rule
                <span className="text-xs font-normal text-text-secondary">
                  (count off-days and holidays between leave dates)
                </span>
              </label>
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-blue"
                  {...register('active')}
                />
                Active
              </label>
              <Controller
                control={control}
                name="applicableWorkLocationId"
                render={({ field }) => (
                  <SelectField
                    label="Work location"
                    name="applicableWorkLocationId"
                    value={field.value}
                    onChange={field.onChange}
                    options={locationOptions}
                    placeholder="All work locations"
                    disabled={!canReadLocations}
                    hint={
                      canReadLocations
                        ? undefined
                        : 'You need work location read permission to scope a policy.'
                    }
                  />
                )}
              />
              <Controller
                control={control}
                name="applicableEmployeeCategoryId"
                render={({ field }) => (
                  <SelectField
                    label="Applicable employee category"
                    name="applicableEmployeeCategoryId"
                    value={field.value}
                    onChange={field.onChange}
                    options={employeeCategoryOptions}
                    placeholder="All employee categories"
                  />
                )}
              />
              <Controller
                control={control}
                name="applicableEstablishmentTypeId"
                render={({ field }) => (
                  <SelectField
                    label="Applicable establishment type"
                    name="applicableEstablishmentTypeId"
                    value={field.value}
                    onChange={field.onChange}
                    options={establishmentTypeOptions}
                    placeholder="All establishment types"
                  />
                )}
              />
              <TextField
                label="Applicable state"
                maxLength={100}
                placeholder="All states"
                error={errors.applicableState?.message}
                {...register('applicableState')}
              />
              <TextField
                label="Effective from"
                type="date"
                error={errors.effectiveFrom?.message}
                {...register('effectiveFrom')}
              />
              <TextField
                label="Effective to"
                type="date"
                error={errors.effectiveTo?.message}
                {...register('effectiveTo')}
              />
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
              {editing ? 'Save changes' : 'Create leave policy'}
            </button>
          </Card>
        )}

        {policiesQuery.isLoading && (
          <Card className="p-4 text-sm text-text-secondary" padded={false}>
            Loading leave policies...
          </Card>
        )}

        {policiesQuery.isError && (
          <Card className="p-4" padded={false}>
            <p className="text-sm text-red-700">Unable to load leave policies.</p>
            <button
              type="button"
              onClick={() => policiesQuery.refetch()}
              className="mt-3 px-3 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90"
            >
              Retry
            </button>
          </Card>
        )}

        <DataTable
          data={policiesQuery.data}
          columns={columns}
          rowKey={(policy) => policy.leavePolicyId}
          loading={policiesQuery.isLoading}
          error={policiesQuery.isError ? policiesQuery.error : undefined}
          onRetry={() => policiesQuery.refetch()}
          caption="Leave policies"
          empty={{ title: "No leave policies configured yet." }}
        />
      </div>
    </RequirePermission>
  )
}
