import { useState, type ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import type { PageResponse } from '../../types/auth'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { useConfirm } from '../../components/ui/useConfirm'
import { useToast } from '../../components/ui/toastContext'
import { ActiveBadge } from '../../components/StatusBadge'
import { Button } from '../../components/ui/Button'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Modal } from '../../components/ui/Modal'
import { SearchInput } from '../../components/ui/SearchInput'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'

const PAGE_SIZE = 10

export interface StructureField {
  name: string
  label: string
  type?: 'text' | 'number' | 'date' | 'select' | 'textarea'
  required?: boolean
  options?: Array<{ value: string; label: string }>
  placeholder?: string
  maxLength?: number
  hint?: string
  min?: number
  step?: string
}

interface StructureItem {
  active: boolean
  createdAt: string
}

export interface StructurePanelProps<T extends StructureItem> {
  title: string
  description: string
  endpoint: string
  idKey: keyof T & string
  queryKey: string
  entityLabel: string
  readPermission: string
  writePermission: string
  columns: Array<{ header: string; render: (item: T) => ReactNode }>
  fields: StructureField[]
  emptyValues: Record<string, string>
  toFormValues: (item: T) => Record<string, string>
  buildPayload: (values: Record<string, string>) => Record<string, unknown>
  supportsStatus?: boolean
  filters?: Array<{
    name: string
    label: string
    options: Array<{ value: string; label: string }>
  }>
  rowActions?: (item: T) => ReactNode
  toolbarActions?: ReactNode
}

/**
 * Phase 12 organization-depth list. Table, search, filters, modal create/edit
 * and status/delete actions are shared, so Divisions, Teams, Job Grades, Cost
 * Centers and Positions all behave identically.
 */
export function StructurePanel<T extends StructureItem>({
  title,
  description,
  endpoint,
  idKey,
  queryKey,
  entityLabel,
  readPermission,
  writePermission,
  columns,
  fields,
  emptyValues,
  toFormValues,
  buildPayload,
  supportsStatus = true,
  filters = [],
  rowActions,
  toolbarActions,
}: StructurePanelProps<T>) {
  const { user } = useAuth()
  const { confirm, dialog } = useConfirm()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canWrite = user?.permissions.includes(writePermission) ?? false

  const [page, setPage] = useState(0)
  const [search, setSearch] = useState('')
  const [appliedSearch, setAppliedSearch] = useState('')
  const [activeFilters, setActiveFilters] = useState<Record<string, string>>({})
  const [formOpen, setFormOpen] = useState(false)
  const [editing, setEditing] = useState<T | null>(null)
  const [values, setValues] = useState<Record<string, string>>(emptyValues)
  const [errors, setErrors] = useState<Record<string, string>>({})

  const listQuery = useQuery({
    queryKey: [queryKey, page, appliedSearch, activeFilters],
    queryFn: async () => {
      const response = await api.get<PageResponse<T>>(endpoint, {
        params: {
          page,
          size: PAGE_SIZE,
          q: appliedSearch || undefined,
          ...Object.fromEntries(
            Object.entries(activeFilters).filter(([, value]) => value !== '')
          ),
        },
      })
      return response.data
    },
  })

  const invalidate = async () => {
    await queryClient.invalidateQueries({ queryKey: [queryKey] })
    await queryClient.invalidateQueries({ queryKey: ['org-structure-lookups'] })
  }

  const saveMutation = useMutation({
    mutationFn: async (payload: Record<string, unknown>) => {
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
      await invalidate()
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: `Unable to save the ${entityLabel.toLowerCase()}`,
        description: apiErrorMessage(error, 'Check the values and try again.'),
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
      await invalidate()
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to update status',
        description: apiErrorMessage(error, 'The status could not be changed.'),
      })
    },
  })

  const deleteMutation = useMutation({
    mutationFn: async (item: T) => {
      await api.delete(`${endpoint}/${String(item[idKey])}`)
    },
    onSuccess: async () => {
      push({ tone: 'success', title: `${entityLabel} deleted.` })
      await invalidate()
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to delete',
        description: apiErrorMessage(error, 'The record could not be deleted.'),
      })
    },
  })

  const openCreate = () => {
    setEditing(null)
    setValues({ ...emptyValues })
    setErrors({})
    setFormOpen(true)
  }

  const openEdit = (item: T) => {
    setEditing(item)
    setValues(toFormValues(item))
    setErrors({})
    setFormOpen(true)
  }

  const setValue = (name: string, value: string) => {
    setValues((current) => ({ ...current, [name]: value }))
    setErrors((current) => {
      if (!current[name]) {
        return current
      }
      const next = { ...current }
      delete next[name]
      return next
    })
  }

  const handleSubmit = () => {
    const nextErrors: Record<string, string> = {}
    for (const field of fields) {
      if (field.required && (values[field.name] ?? '').trim() === '') {
        nextErrors[field.name] = `${field.label} is required`
      }
    }
    setErrors(nextErrors)
    if (Object.keys(nextErrors).length > 0) {
      return
    }
    saveMutation.mutate(buildPayload(values))
  }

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
      key: 'active',
      header: 'Active',
      render: (item) => <ActiveBadge active={item.active} />,
    },
    ...(canWrite
      ? [
          {
            key: 'actions',
            header: 'Actions',
            align: 'right' as const,
            render: (item: T) => (
              <div className="flex flex-wrap justify-end gap-1 whitespace-nowrap">
                {rowActions?.(item)}
                <Button variant="ghost" size="sm" onClick={() => openEdit(item)}>
                  Edit
                </Button>
                {supportsStatus && (
                  <Button
                    variant="secondary"
                    size="sm"
                    onClick={() => statusMutation.mutate(item)}
                    disabled={statusMutation.isPending}
                  >
                    {item.active ? 'Deactivate' : 'Activate'}
                  </Button>
                )}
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
      <section className="space-y-4" aria-label={title}>
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <h2 className="text-lg font-semibold text-text-primary">{title}</h2>
            <p className="text-sm text-text-secondary">{description}</p>
          </div>
          <div className="flex flex-wrap gap-2">
            {toolbarActions}
            {canWrite && <Button onClick={openCreate}>New {entityLabel.toLowerCase()}</Button>}
          </div>
        </div>

        <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
          <div className="sm:w-80">
            <SearchInput
              value={search}
              onChange={(value) => {
                setSearch(value)
                setAppliedSearch(value)
                setPage(0)
              }}
              placeholder={`Search ${entityLabel.toLowerCase()}s`}
              label={`Search ${entityLabel.toLowerCase()}s`}
            />
          </div>
          {filters.map((filter) => (
            <div key={filter.name} className="sm:w-52">
              <SelectField
                label={filter.label}
                name={`${queryKey}-filter-${filter.name}`}
                value={activeFilters[filter.name] ?? ''}
                placeholder="All"
                options={filter.options}
                onChange={(value) => {
                  setActiveFilters((current) => ({ ...current, [filter.name]: value }))
                  setPage(0)
                }}
              />
            </div>
          ))}
        </div>

        <DataTable
          data={listQuery.data?.content}
          columns={tableColumns}
          rowKey={(item) => String(item[idKey])}
          loading={listQuery.isLoading}
          error={listQuery.isError ? listQuery.error : undefined}
          onRetry={() => listQuery.refetch()}
          caption={`${entityLabel}s`}
          empty={{
            title: `No ${entityLabel.toLowerCase()}s yet.`,
            description: canWrite
              ? `Add the first ${entityLabel.toLowerCase()} to build out the organization.`
              : 'Nothing has been configured yet.',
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

        <Modal
          open={formOpen}
          title={editing ? `Edit ${entityLabel.toLowerCase()}` : `New ${entityLabel.toLowerCase()}`}
          onClose={() => setFormOpen(false)}
          footer={
            <>
              <Button variant="secondary" onClick={() => setFormOpen(false)}>
                Cancel
              </Button>
              <Button onClick={handleSubmit} loading={saveMutation.isPending}>
                Save {entityLabel.toLowerCase()}
              </Button>
            </>
          }
        >
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            {fields.map((field) => {
              const value = values[field.name] ?? ''
              const error = errors[field.name]
              if (field.type === 'select') {
                return (
                  <SelectField
                    key={field.name}
                    label={`${field.label}${field.required ? ' *' : ''}`}
                    name={`${queryKey}-form-${field.name}`}
                    value={value}
                    options={field.options ?? []}
                    placeholder={field.placeholder ?? 'None'}
                    error={error}
                    hint={field.hint}
                    onChange={(next) => setValue(field.name, next)}
                  />
                )
              }
              if (field.type === 'textarea') {
                return (
                  <div key={field.name} className="sm:col-span-2">
                    <TextAreaField
                      label={`${field.label}${field.required ? ' *' : ''}`}
                      name={`${queryKey}-form-${field.name}`}
                      value={value}
                      maxLength={field.maxLength}
                      placeholder={field.placeholder}
                      error={error}
                      onChange={(next) => setValue(field.name, next)}
                    />
                  </div>
                )
              }
              return (
                <TextField
                  key={field.name}
                  label={`${field.label}${field.required ? ' *' : ''}`}
                  name={`${queryKey}-form-${field.name}`}
                  type={field.type === 'number' ? 'number' : field.type === 'date' ? 'date' : 'text'}
                  value={value}
                  min={field.min}
                  step={field.step}
                  maxLength={field.maxLength}
                  placeholder={field.placeholder}
                  error={error}
                  hint={field.hint}
                  onChange={(event) => setValue(field.name, event.target.value)}
                />
              )
            })}
          </div>
        </Modal>

        {dialog}
      </section>
    </RequirePermission>
  )
}
