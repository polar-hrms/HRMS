import { useState, type ReactNode } from 'react'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import type { PageResponse } from '../../types/auth'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { useConfirm } from '../../components/ui/useConfirm'
import { ActiveBadge } from '../../components/StatusBadge'
import { Button } from '../../components/ui/Button'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { PageHeader } from '../../components/ui/PageHeader'
import { useToast } from '../../components/ui/toastContext'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import { Card } from '../../components/ui/Card'

const PAGE_SIZE = 10

export interface MasterDataField {
  name: string
  label: string
  required?: boolean
  type?: 'text' | 'select' | 'textarea'
  options?: Array<{ value: string; label: string }>
  placeholder?: string
  maxLength?: number
  hint?: string
  validate?: (value: string) => string | null
  /** Keep the value in the form schema but render it through fieldRenderers. */
  hidden?: boolean
}

export interface MasterDataColumn<T> {
  header: string
  render: (item: T) => ReactNode
}

interface MasterDataItem {
  active: boolean
  createdAt: string
}

interface OrgMasterDataPageProps<T extends MasterDataItem> {
  title: string
  description: string
  endpoint: string
  /** Optional recovery endpoint that copies missing platform defaults. */
  importEndpoint?: string
  idKey: keyof T & string
  queryKey: string
  entityLabel: string
  entityLabelPlural: string
  readPermission: string
  writePermission: string
  columns: Array<MasterDataColumn<T>>
  fields: MasterDataField[]
  filterFields?: MasterDataField[]
  emptyValues: Record<string, string>
  toFormValues: (item: T) => Record<string, string>
  buildPayload: (values: Record<string, string>) => Record<string, unknown>
  onAfterMutation?: () => Promise<unknown> | void
  /** Hide the page header when the page is rendered inside a tab. */
  embedded?: boolean
  /** Replace a standard input with a composed control (for example geography). */
  fieldRenderers?: Record<
    string,
    (context: {
      values: Record<string, string>
      setValue: (name: string, value: string) => void
      error?: string
      disabled: boolean
    }) => ReactNode
  >
}

export function OrgMasterDataPage<T extends MasterDataItem>({
  title,
  description,
  endpoint,
  importEndpoint,
  idKey,
  queryKey,
  entityLabel,
  entityLabelPlural,
  readPermission,
  writePermission,
  columns,
  fields,
  filterFields = [],
  emptyValues,
  toFormValues,
  buildPayload,
  onAfterMutation,
  embedded = false,
  fieldRenderers = {},
}: OrgMasterDataPageProps<T>) {
  const { user } = useAuth()
  const { confirm, dialog } = useConfirm()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canWrite = user?.permissions.includes(writePermission) ?? false

  const [page, setPage] = useState(0)
  const [search, setSearch] = useState('')
  const [appliedSearch, setAppliedSearch] = useState('')
  const [filters, setFilters] = useState<Record<string, string>>({})
  const [formOpen, setFormOpen] = useState(false)
  const [editing, setEditing] = useState<T | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [, setActionError] = useState<string | null>(null)

  const schema = z
    .object(
      Object.fromEntries(
        fields.map((field) => [
          field.name,
          z.string().max(field.maxLength ?? 2000, `${field.label} is too long`),
        ])
      )
    )
    .superRefine((formValues, context) => {
      for (const field of fields) {
        const value = (formValues[field.name] ?? '').trim()
        if (field.required && value === '') {
          context.addIssue({
            code: 'custom',
            path: [field.name],
            message: `${field.label} is required`,
          })
        } else if (field.validate) {
          const message = value === '' ? null : field.validate(value)
          if (message) {
            context.addIssue({ code: 'custom', path: [field.name], message })
          }
        }
      }
    })

  type FormValues = Record<string, string>

  const {
    register,
    control,
    handleSubmit: submitForm,
    reset,
    setValue,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: emptyValues,
  })

  const watchedValues = useWatch({ control }) as Record<string, string>

  const listQuery = useQuery({
    queryKey: [queryKey, page, appliedSearch, filters],
    queryFn: async () => {
      const response = await api.get<PageResponse<T>>(endpoint, {
        params: {
          page,
          size: PAGE_SIZE,
          q: appliedSearch || undefined,
          ...Object.fromEntries(
            Object.entries(filters).filter(([, value]) => value !== '')
          ),
        },
      })
      return response.data
    },
  })

  const invalidate = async () => {
    await queryClient.invalidateQueries({ queryKey: [queryKey] })
    await onAfterMutation?.()
  }

  const importMutation = useMutation({
    mutationFn: async () => {
      const response = await api.post<{ inserted: number; skipped: number }>(
        importEndpoint as string
      )
      return response.data
    },
    onSuccess: async (result) => {
      push({
        tone: 'success',
        title: `${result.inserted} ${entityLabelPlural.toLowerCase()} imported.`,
        description:
          result.skipped > 0
            ? `${result.skipped} already existed and were left unchanged.`
            : undefined,
      })
      await invalidate()
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to import platform defaults',
        description: apiErrorMessage(error, 'The import did not complete.'),
      })
    },
  })

  const saveMutation = useMutation({
    mutationFn: async (formValues: Record<string, string>) => {
      const payload = buildPayload(formValues)
      if (editing) {
        await api.put(`${endpoint}/${String(editing[idKey])}`, payload)
      } else {
        await api.post(endpoint, payload)
      }
    },
    onSuccess: async () => {
      push({ tone: 'success', title: `${entityLabel} saved.` })
      setFormOpen(false)
      setEditing(null)
      setFormError(null)
      setActionError(null)
      await invalidate()
    },
    onError: (error) => {
      setFormError(null)
      push({
        tone: 'error',
        title: `Unable to save the ${entityLabel.toLowerCase()}`,
        description: apiErrorMessage(error, `Unable to save the ${entityLabel.toLowerCase()}.`),
      })
    },
  })

  const statusMutation = useMutation({
    mutationFn: async (item: T) => {
      await api.patch(`${endpoint}/${String(item[idKey])}/status`, {
        status: item.active ? 'INACTIVE' : 'ACTIVE',
      })
    },
    onSuccess: async () => {
      push({ tone: 'success', title: `${entityLabel} status updated.` })
      setActionError(null)
      await invalidate()
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to update status',
        description: apiErrorMessage(
          error,
          `Unable to update the ${entityLabel.toLowerCase()} status.`
        ),
      })
    },
  })

  const deleteMutation = useMutation({
    mutationFn: async (item: T) => {
      await api.delete(`${endpoint}/${String(item[idKey])}`)
    },
    onSuccess: async () => {
      push({ tone: 'success', title: `${entityLabel} deleted.` })
      setActionError(null)
      await invalidate()
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to delete',
        description: apiErrorMessage(error, `Unable to delete the ${entityLabel.toLowerCase()}.`),
      })
    },
  })

  const openCreate = () => {
    setEditing(null)
    reset({ ...emptyValues })
    setFormError(null)
    setFormOpen(true)
  }

  const openEdit = (item: T) => {
    setEditing(item)
    reset(toFormValues(item))
    setFormError(null)
    setFormOpen(true)
  }

  const handleSubmit = submitForm((formValues) => {
    setFormError(null)
    saveMutation.mutate(formValues)
  })

  const handleDelete = async (item: T) => {
    const confirmed = await confirm({
      title: `Delete ${entityLabel.toLowerCase()}?`,
      description: 'This action cannot be undone from the UI.',
      confirmLabel: 'Delete',
      tone: 'destructive',
    })
    if (confirmed) {
      deleteMutation.mutate(item)
    }
  }

  const tableColumns: Column<T>[] = [
    ...columns.map((column, index) => ({
      key: `column-${index}`,
      header: column.header,
      render: column.render,
    })),
    {
      key: 'status',
      header: 'Status',
      render: (item) => <ActiveBadge active={item.active} />,
    },
    {
      key: 'created',
      header: 'Created',
      render: (item) => new Date(item.createdAt).toLocaleDateString(),
    },
    ...(canWrite
      ? [
          {
            key: 'actions',
            header: 'Actions',
            align: 'right' as const,
            render: (item: T) => (
              <div className="flex justify-end gap-1 whitespace-nowrap">
                <Button variant="ghost" size="sm" onClick={() => openEdit(item)}>
                  Edit
                </Button>
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() => statusMutation.mutate(item)}
                  disabled={statusMutation.isPending}
                >
                  {item.active ? 'Deactivate' : 'Activate'}
                </Button>
                <Button
                  variant="destructive"
                  size="sm"
                  onClick={() => handleDelete(item)}
                  disabled={deleteMutation.isPending}
                >
                  Delete
                </Button>
              </div>
            ),
          },
        ]
      : []),
  ]

  return (
    <RequirePermission permission={readPermission}>
      <div className="space-y-4">
        {!embedded && (
          <PageHeader
            title={title}
            description={description}
            actions={
              canWrite ? (
                <>
                  {importEndpoint && (
                    <Button
                      type="button"
                      variant="secondary"
                      loading={importMutation.isPending}
                      onClick={() => importMutation.mutate()}
                    >
                      Import platform defaults
                    </Button>
                  )}
                  <Button type="button" onClick={openCreate}>
                    New {entityLabel.toLowerCase()}
                  </Button>
                </>
              ) : undefined
            }
          />
        )}

        <Card as="form"
          className="p-4" padded={false}
          onSubmit={(event) => {
            event.preventDefault()
            setAppliedSearch(search.trim())
            setPage(0)
          }}
        >
          <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
            <div className="flex-1">
              <TextField
                label={`Search ${entityLabelPlural.toLowerCase()}`}
                name={`${queryKey}-search`}
                value={search}
                maxLength={150}
                onChange={(event) => setSearch(event.target.value)}
                placeholder="Code or name"
              />
            </div>
            {filterFields.map((field) => (
              <div key={field.name} className="sm:w-52">
                <SelectField
                  label={field.label}
                  name={`${queryKey}-filter-${field.name}`}
                  value={filters[field.name] ?? ''}
                  placeholder={field.placeholder ?? 'All'}
                  options={field.options ?? []}
                  onChange={(value) => {
                    setFilters((current) => ({ ...current, [field.name]: value }))
                    setPage(0)
                  }}
                />
              </div>
            ))}
            <Button type="submit" variant="secondary">
              Search
            </Button>
          </div>
        </Card>

        {formOpen && (
          <Card as="form"
            onSubmit={handleSubmit}
            aria-label={editing ? `Edit ${entityLabel}` : `New ${entityLabel}`}
            className="p-4 space-y-4" padded={false}
          >
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-semibold text-text-primary">
                {editing ? `Edit ${entityLabel.toLowerCase()}` : `New ${entityLabel.toLowerCase()}`}
              </h2>
              <Button type="button" variant="ghost" size="sm" onClick={() => setFormOpen(false)}>
                Cancel
              </Button>
            </div>
            {formError && (
              <div role="alert" className="p-3 bg-red-50 border border-red-200 rounded-lg">
                <p className="text-red-800 text-sm">{formError}</p>
              </div>
            )}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              {fields.map((field) => {
                const error = errors[field.name]?.message as string | undefined
                const customRenderer = fieldRenderers[field.name]
                if (customRenderer) {
                  return (
                    <div key={field.name} className="sm:col-span-2">
                      {customRenderer({
                        values: watchedValues,
                        setValue: (name, value) =>
                          setValue(name, value, { shouldDirty: true, shouldValidate: true }),
                        error,
                        disabled: !canWrite,
                      })}
                    </div>
                  )
                }
                if (field.hidden) {
                  return null
                }
                if (field.type === 'select') {
                  return (
                    <Controller
                      key={field.name}
                      control={control}
                      name={field.name}
                      render={({ field: controlled }) => (
                        <SelectField
                          label={`${field.label}${field.required ? ' *' : ''}`}
                          name={`${queryKey}-form-${field.name}`}
                          value={controlled.value ?? ''}
                          options={field.options ?? []}
                          placeholder={field.placeholder ?? 'Select an option'}
                          error={error}
                          hint={field.hint}
                          onChange={controlled.onChange}
                        />
                      )}
                    />
                  )
                }
                if (field.type === 'textarea') {
                  return (
                    <div key={field.name} className="sm:col-span-2">
                      <Controller
                        control={control}
                        name={field.name}
                        render={({ field: controlled }) => (
                          <TextAreaField
                            label={`${field.label}${field.required ? ' *' : ''}`}
                            name={`${queryKey}-form-${field.name}`}
                            value={controlled.value ?? ''}
                            rows={3}
                            maxLength={field.maxLength}
                            placeholder={field.placeholder}
                            error={error}
                            onChange={controlled.onChange}
                          />
                        )}
                      />
                    </div>
                  )
                }
                return (
                  <TextField
                    key={field.name}
                    label={`${field.label}${field.required ? ' *' : ''}`}
                    maxLength={field.maxLength}
                    placeholder={field.placeholder}
                    error={error}
                    hint={field.hint}
                    {...register(field.name)}
                  />
                )
              })}
            </div>
            <div className="flex justify-end">
              <Button type="submit" loading={saveMutation.isPending}>
                Save
              </Button>
            </div>
          </Card>
        )}

        <DataTable
          data={listQuery.data?.content}
          columns={tableColumns}
          rowKey={(item) => String(item[idKey])}
          loading={listQuery.isLoading}
          error={listQuery.isError ? listQuery.error : undefined}
          onRetry={() => listQuery.refetch()}
          caption={entityLabelPlural}
          empty={{
            title: `No ${entityLabelPlural.toLowerCase()} found.`,
            description: 'Adjust the search, add the first record, or import the platform baseline.',
            action:
              importEndpoint && canWrite
                ? {
                    label: importMutation.isPending
                      ? 'Importing...'
                      : 'Import platform defaults',
                    onClick: () => importMutation.mutate(),
                  }
                : undefined,
          }}
          pagination={
            listQuery.data
              ? {
                  page: listQuery.data.page,
                  totalPages: listQuery.data.totalPages,
                  totalElements: listQuery.data.totalElements,
                  onPageChange: setPage,
                }
              : undefined
          }
        />

        {dialog}
      </div>
    </RequirePermission>
  )
}
