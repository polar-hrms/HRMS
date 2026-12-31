import { useEffect, useState } from 'react'
import { useToast } from '../../components/ui/toastContext'
import { PageHeader } from '../../components/ui/PageHeader'
import { Controller, useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { api } from '../../services/api'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { useConfirm } from '../../components/ui/useConfirm'
import { TextAreaField, TextField } from '../../components/FormFields'
import { createLeaveType, deleteLeaveType, fetchLeaveTypes, updateLeaveType } from './api'
import type { LeaveType } from './types'
import { Badge } from '../../components/ui/Badge'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { DataTable, type Column } from '../../components/ui/DataTable'

const typeSchema = z.object({
  leaveTypeCode: z
    .string()
    .trim()
    .min(2, 'Code must be at least 2 characters')
    .max(40, 'Code supports up to 40 characters')
    .regex(
      /^[A-Za-z0-9][A-Za-z0-9_-]*$/,
      'Code may only contain letters, digits, underscores and hyphens'
    ),
  leaveTypeName: z
    .string()
    .trim()
    .min(2, 'Name must be at least 2 characters')
    .max(100, 'Name supports up to 100 characters'),
  paid: z.boolean(),
  description: z.string().max(1000, 'Description supports up to 1000 characters'),
  active: z.boolean(),
})

type TypeFormValues = z.infer<typeof typeSchema>

const emptyType: TypeFormValues = {
  leaveTypeCode: '',
  leaveTypeName: '',
  paid: true,
  description: '',
  active: true,
}

export function LeaveTypesPage() {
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
  const { confirm, dialog } = useConfirm()
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState<LeaveType | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [, setSuccessMessage] = useState<string | null>(null)

  const canWrite = user?.permissions.includes('LEAVE_TYPE_WRITE') ?? false

  const typesQuery = useQuery({
    queryKey: ['leave-types'],
    queryFn: () => fetchLeaveTypes(false),
    retry: false,
  })

  const {
    register,
    control,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<TypeFormValues>({
    resolver: zodResolver(typeSchema),
    defaultValues: emptyType,
  })

  useEffect(() => {
    if (editing) {
      reset({
        leaveTypeCode: editing.leaveTypeCode,
        leaveTypeName: editing.leaveTypeName,
        paid: editing.paid,
        description: editing.description ?? '',
        active: editing.active,
      })
    } else {
      reset(emptyType)
    }
  }, [editing, reset])

  const saveMutation = useMutation({
    mutationFn: (values: TypeFormValues) => {
      const payload = {
        leaveTypeCode: values.leaveTypeCode.trim().toUpperCase(),
        leaveTypeName: values.leaveTypeName.trim(),
        paid: values.paid,
        description: values.description.trim() || null,
        active: values.active,
      }
      return editing
        ? updateLeaveType(editing.leaveTypeId, payload)
        : createLeaveType(payload)
    },
    onSuccess: () => {
      setFormError(null)
      notifySuccess(editing ? 'Leave type updated.' : 'Leave type created.')
      setEditing(null)
      reset(emptyType)
      queryClient.invalidateQueries({ queryKey: ['leave-types'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to save the leave type.', setFormError)
    },
  })

  const importMutation = useMutation({
    mutationFn: async () => {
      const response = await api.post<{ inserted: number; skipped: number }>(
        '/leave/types/import-platform-defaults'
      )
      return response.data
    },
    onSuccess: (result) => {
      queryClient.invalidateQueries({ queryKey: ['leave-types'] })
      queryClient.invalidateQueries({ queryKey: ['leave-policies'] })
      push({
        tone: 'success',
        title: `${result.inserted} leave types imported.`,
        description:
          result.skipped > 0
            ? `${result.skipped} already existed and were left unchanged.`
            : undefined,
      })
    },
    onError: (error) => {
      notifyFailure(error, 'Unable to import platform defaults.', setFormError)
    },
  })

  const deleteMutation = useMutation({
    mutationFn: deleteLeaveType,
    onSuccess: () => {
      setFormError(null)
      notifySuccess('Leave type deleted.')
      setEditing(null)
      queryClient.invalidateQueries({ queryKey: ['leave-types'] })
    },
    onError: (error) => {
      setSuccessMessage(null)
      notifyFailure(error, 'Unable to delete the leave type.', setFormError)
    },
  })

  const columns: Column<LeaveType>[] = [
    {
      key: 'code',
      header: 'Code',
      render: (type) => <span className="font-medium text-text-primary">{type.leaveTypeCode}</span>,
    },
    { key: 'name', header: 'Name', render: (type) => type.leaveTypeName },
    { key: 'paid', header: 'Paid', render: (type) => (type.paid ? 'Paid' : 'Unpaid') },
    {
      key: 'status',
      header: 'Status',
      render: (type) => (
        <Badge tone={type.active ? 'success' : 'neutral'}>
          {type.active ? 'Active' : 'Inactive'}
        </Badge>
      ),
    },
    { key: 'description', header: 'Description', render: (type) => type.description || '-' },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (type) =>
        canWrite ? (
          <div className="flex justify-end gap-1">
            <Button
              variant="ghost"
              size="sm"
              onClick={() => {
                setEditing(type)
                setFormError(null)
                setSuccessMessage(null)
              }}
            >
              Edit
            </Button>
            <Button
              variant="destructive"
              size="sm"
              onClick={async () => {
                const confirmed = await confirm({
                  title: 'Delete leave type?',
                  description: `Delete ${type.leaveTypeName}? Existing requests keep their history.`,
                  confirmLabel: 'Delete',
                  tone: 'destructive',
                })
                if (confirmed) {
                  deleteMutation.mutate(type.leaveTypeId)
                }
              }}
            >
              Delete
            </Button>
          </div>
        ) : null,
    },
  ]

  return (
    <RequirePermission permission="LEAVE_TYPE_READ">
      <div className="space-y-4">
        {dialog}
        <PageHeader
          title="Leave Types"
          description="Configure the leave categories available to employees. Annual entitlement is set per type on the Leave Policies page."
          meta={
            <span>
              Looking for annual entitlement, carry-forward or approval rules? Open{' '}
              <a
                href="/dashboard/leave/policies"
                className="font-medium text-brand-navy hover:underline"
              >
                Leave Policies
              </a>.
            </span>
          }
          actions={
            canWrite ? (
              <Button
                variant="secondary"
                loading={importMutation.isPending}
                onClick={() => importMutation.mutate()}
              >
                Import platform defaults
              </Button>
            ) : undefined
          }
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
                {editing ? `Edit leave type · ${editing.leaveTypeCode}` : 'New leave type'}
              </h2>
              {editing && (
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => {
                    setEditing(null)
                    setFormError(null)
                  }}
                >
                  Cancel edit
                </Button>
              )}
            </div>
            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                label="Code"
                maxLength={40}
                error={errors.leaveTypeCode?.message}
                {...register('leaveTypeCode')}
              />
              <TextField
                label="Name"
                maxLength={100}
                error={errors.leaveTypeName?.message}
                {...register('leaveTypeName')}
              />
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-navy"
                  {...register('paid')}
                />
                Paid leave
              </label>
              <label className="flex items-center gap-2 text-sm font-medium text-text-secondary">
                <input
                  type="checkbox"
                  className="h-4 w-4 rounded border-border-default text-brand-navy"
                  {...register('active')}
                />
                Active
              </label>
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
            <Button type="submit" loading={isSubmitting}>
              {editing ? 'Save changes' : 'Create leave type'}
            </Button>
          </Card>
        )}

        <DataTable
          data={typesQuery.data}
          columns={columns}
          rowKey={(type) => type.leaveTypeId}
          loading={typesQuery.isLoading}
          error={typesQuery.isError ? typesQuery.error : undefined}
          onRetry={() => typesQuery.refetch()}
          caption="Leave types"
          empty={{
            title: 'No leave types configured yet.',
            description: 'Start from the platform baseline or create a custom type.',
            action:
              canWrite
                ? {
                    label: importMutation.isPending
                      ? 'Importing...'
                      : 'Import platform defaults',
                    onClick: () => importMutation.mutate(),
                  }
                : undefined,
          }}
        />
      </div>
    </RequirePermission>
  )
}
