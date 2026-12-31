import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import { api } from '../../services/api'
import type { EmployeeCategory, EstablishmentType } from '../../types/org'

export function LabourCodeSettingsPage() {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [categoryCode, setCategoryCode] = useState('')
  const [categoryName, setCategoryName] = useState('')
  const [typeCode, setTypeCode] = useState('')
  const [typeName, setTypeName] = useState('')
  const [error, setError] = useState<string | null>(null)

  const categoriesQuery = useQuery({
    queryKey: ['org-employee-categories'],
    queryFn: async () => {
      const response = await api.get<EmployeeCategory[]>('/org/employee-categories')
      return response.data
    },
    retry: false,
  })

  const typesQuery = useQuery({
    queryKey: ['org-establishment-types'],
    queryFn: async () => {
      const response = await api.get<EstablishmentType[]>('/org/establishment-types')
      return response.data
    },
    retry: false,
  })

  const createCategory = useMutation({
    mutationFn: async () => {
      const response = await api.post<EmployeeCategory>('/org/employee-categories', {
        code: categoryCode,
        name: categoryName,
      })
      return response.data
    },
    onSuccess: (created) => {
      setError(null)
      setCategoryCode('')
      setCategoryName('')
      push({
        tone: 'success',
        title: 'Employee category created',
        description: `${created.categoryCode} is available for employees and leave policies.`,
      })
      void queryClient.invalidateQueries({ queryKey: ['org-employee-categories'] })
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to create the employee category.'))
    },
  })

  const createType = useMutation({
    mutationFn: async () => {
      const response = await api.post<EstablishmentType>('/org/establishment-types', {
        code: typeCode,
        name: typeName,
      })
      return response.data
    },
    onSuccess: (created) => {
      setError(null)
      setTypeCode('')
      setTypeName('')
      push({
        tone: 'success',
        title: 'Establishment type created',
        description: `${created.typeCode} is available for branches and leave policies.`,
      })
      void queryClient.invalidateQueries({ queryKey: ['org-establishment-types'] })
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to create the establishment type.'))
    },
  })

  return (
    <div className="space-y-4">
      <PageHeader
        title="Labour Code Configuration"
        description="Configure employee categories and establishment types for state, establishment and category rules."
      />

      {error && (
        <p role="alert" className="text-sm text-red-700">
          {error}
        </p>
      )}

      <Card>
        <CardHeader
          title="Employee categories"
          description="Categories such as permanent, probation, contract or apprentice drive leave-policy eligibility."
        />
        <form
          className="flex flex-wrap items-end gap-3 px-5 pb-3"
          onSubmit={(event) => {
            event.preventDefault()
            createCategory.mutate()
          }}
        >
          <label className="text-sm text-text-secondary">
            Code
            <input
              required
              maxLength={40}
              className="mt-1 w-36 rounded-md border border-border-default px-3 py-2 text-sm"
              value={categoryCode}
              onChange={(event) => setCategoryCode(event.target.value)}
            />
          </label>
          <label className="text-sm text-text-secondary">
            Name
            <input
              required
              maxLength={150}
              className="mt-1 w-56 rounded-md border border-border-default px-3 py-2 text-sm"
              value={categoryName}
              onChange={(event) => setCategoryName(event.target.value)}
            />
          </label>
          <Button type="submit" loading={createCategory.isPending}>
            <Plus className="h-4 w-4" aria-hidden="true" />
            Add category
          </Button>
        </form>
        {categoriesQuery.isLoading && <SkeletonCards count={1} />}
        {categoriesQuery.isError && (
          <ErrorState
            error={categoriesQuery.error}
            onRetry={() => {
              void categoriesQuery.refetch()
            }}
          />
        )}
        {categoriesQuery.data && (
          <ul className="space-y-1 px-5 pb-5 text-sm">
            {categoriesQuery.data.map((category) => (
              <li key={category.employeeCategoryId} className="flex items-center gap-2">
                <span className="font-mono text-xs text-text-muted">
                  {category.categoryCode}
                </span>
                <span className="text-text-primary">{category.categoryName}</span>
                {category.isDefault && <Badge tone="info">Default</Badge>}
                {!category.active && <Badge tone="warning">Inactive</Badge>}
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card>
        <CardHeader
          title="Establishment types"
          description="Used on branches together with working conditions and exemption flags."
        />
        <form
          className="flex flex-wrap items-end gap-3 px-5 pb-3"
          onSubmit={(event) => {
            event.preventDefault()
            createType.mutate()
          }}
        >
          <label className="text-sm text-text-secondary">
            Code
            <input
              required
              maxLength={40}
              className="mt-1 w-36 rounded-md border border-border-default px-3 py-2 text-sm"
              value={typeCode}
              onChange={(event) => setTypeCode(event.target.value)}
            />
          </label>
          <label className="text-sm text-text-secondary">
            Name
            <input
              required
              maxLength={150}
              className="mt-1 w-56 rounded-md border border-border-default px-3 py-2 text-sm"
              value={typeName}
              onChange={(event) => setTypeName(event.target.value)}
            />
          </label>
          <Button type="submit" loading={createType.isPending}>
            <Plus className="h-4 w-4" aria-hidden="true" />
            Add establishment type
          </Button>
        </form>
        {typesQuery.isError && (
          <ErrorState
            error={typesQuery.error}
            onRetry={() => {
              void typesQuery.refetch()
            }}
          />
        )}
        {typesQuery.data && (
          <ul className="space-y-1 px-5 pb-5 text-sm">
            {typesQuery.data.map((type) => (
              <li key={type.establishmentTypeId} className="flex items-center gap-2">
                <span className="font-mono text-xs text-text-muted">{type.typeCode}</span>
                <span className="text-text-primary">{type.typeName}</span>
                {!type.active && <Badge tone="warning">Inactive</Badge>}
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  )
}
