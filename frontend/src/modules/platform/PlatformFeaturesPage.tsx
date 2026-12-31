import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { isPlatformOwner } from '../../auth/platformRoles'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'

interface Feature {
  featureId: string
  featureCode: string
  name: string
  description: string | null
  defaultLimit: number | null
  metered: boolean
  sortOrder: number
  active: boolean
}

export function PlatformFeaturesPage() {
  const { user } = useAuth()
  const owner = isPlatformOwner(user)
  const queryClient = useQueryClient()
  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [defaultLimit, setDefaultLimit] = useState('')
  const [metered, setMetered] = useState(false)
  const [active, setActive] = useState(true)
  const [editingId, setEditingId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const query = useQuery({
    queryKey: ['platform-features'],
    queryFn: async () => (await api.get<Feature[]>('/platform/features')).data,
    retry: false,
  })

  const save = useMutation({
    mutationFn: async () => {
      const payload = {
        featureCode: code.trim().toUpperCase(),
        name: name.trim(),
        description: description.trim() || null,
        defaultLimit: defaultLimit === '' ? null : Number(defaultLimit),
        metered,
        active,
      }
      if (editingId) {
        return api.put(`/platform/features/${editingId}`, payload)
      }
      return api.post('/platform/features', payload)
    },
    onSuccess: async () => {
      setCode('')
      setName('')
      setDescription('')
      setDefaultLimit('')
      setMetered(false)
      setActive(true)
      setEditingId(null)
      setError(null)
      await queryClient.invalidateQueries({ queryKey: ['platform-features'] })
    },
    onError: (err) => setError(apiErrorMessage(err, 'Unable to save the feature.')),
  })

  const startEdit = (feature: Feature) => {
    setEditingId(feature.featureId)
    setCode(feature.featureCode)
    setName(feature.name)
    setDescription(feature.description ?? '')
    setDefaultLimit(feature.defaultLimit == null ? '' : String(feature.defaultLimit))
    setMetered(feature.metered)
    setActive(feature.active)
  }

  return (
    <div className="space-y-4">
      <PageHeader
        title="Feature catalog"
        description="Feature codes and default limit semantics used by subscription plans."
      />
      <Card>
        <h2 className="text-base font-semibold text-text-primary">
          {editingId ? 'Edit feature' : 'Create feature'}
        </h2>
        {!owner && (
          <p className="mt-2 text-sm text-text-muted">Only the platform Owner can change the feature catalog.</p>
        )}
        <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
          <label className="text-sm font-medium text-text-secondary">
            Code
            <input
              aria-label="Feature code"
              value={code}
              disabled={!owner}
              onChange={(event) => setCode(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <label className="text-sm font-medium text-text-secondary">
            Name
            <input
              aria-label="Feature name"
              value={name}
              disabled={!owner}
              onChange={(event) => setName(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <label className="text-sm font-medium text-text-secondary">
            Description
            <input
              value={description}
              disabled={!owner}
              onChange={(event) => setDescription(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <label className="text-sm font-medium text-text-secondary">
            Default limit (empty = unlimited)
            <input
              type="number"
              min={0}
              value={defaultLimit}
              disabled={!owner}
              onChange={(event) => setDefaultLimit(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <label className="flex items-center gap-2 text-sm text-text-secondary">
            <input
              type="checkbox"
              checked={metered}
              disabled={!owner}
              onChange={(event) => setMetered(event.target.checked)}
            />
            Metered feature
          </label>
          <label className="flex items-center gap-2 text-sm text-text-secondary">
            <input
              type="checkbox"
              checked={active}
              disabled={!owner}
              onChange={(event) => setActive(event.target.checked)}
            />
            Active
          </label>
        </div>
        {error && (
          <p role="alert" className="mt-2 text-sm text-red-700">
            {error}
          </p>
        )}
        {owner && (
          <div className="mt-3 flex gap-2">
            <Button
              disabled={!code.trim() || !name.trim()}
              loading={save.isPending}
              onClick={() => save.mutate()}
            >
              {editingId ? 'Save feature' : 'Create feature'}
            </Button>
            {editingId && (
              <Button variant="secondary" onClick={() => setEditingId(null)}>
                Cancel
              </Button>
            )}
          </div>
        )}
      </Card>

      <Card>
        <h2 className="text-base font-semibold text-text-primary">Features</h2>
        <div className="mt-3 overflow-x-auto">
          <table className="min-w-full text-left text-sm">
            <thead>
              <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                <th className="py-2 pr-4">Code</th>
                <th className="py-2 pr-4">Name</th>
                <th className="py-2 pr-4">Default limit</th>
                <th className="py-2 pr-4">Metered</th>
                <th className="py-2 pr-4">State</th>
                <th className="py-2" />
              </tr>
            </thead>
            <tbody>
              {(query.data ?? []).map((feature) => (
                <tr key={feature.featureId} className="border-b border-border-default/60">
                  <td className="py-2 pr-4 font-mono text-xs">{feature.featureCode}</td>
                  <td className="py-2 pr-4 font-medium text-text-primary">{feature.name}</td>
                  <td className="py-2 pr-4">
                    {feature.defaultLimit == null ? 'Unlimited' : feature.defaultLimit}
                  </td>
                  <td className="py-2 pr-4">{feature.metered ? 'Yes' : 'No'}</td>
                  <td className="py-2 pr-4">
                    <Badge tone={feature.active ? 'success' : 'neutral'}>
                      {feature.active ? 'Active' : 'Disabled'}
                    </Badge>
                  </td>
                  <td className="py-2 text-right">
                    {owner && (
                      <Button variant="ghost" size="sm" onClick={() => startEdit(feature)}>
                        Edit
                      </Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  )
}
