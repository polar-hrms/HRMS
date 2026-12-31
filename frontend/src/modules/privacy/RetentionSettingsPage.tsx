import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Clock3, Play, Save } from 'lucide-react'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import { api } from '../../services/api'

interface RetentionCategory {
  category: string
  platformMinimumDays: number
  tenantRetentionDays: number | null
  effectiveDays: number
  action: 'DELETE' | 'ANONYMIZE'
  legalHold: boolean
  updatedAt: string
}

interface RetentionLastRun {
  jobRunId: string
  jobName: string
  status: string
  processedCount: number
  startedAt: string
  finishedAt: string | null
  errorMessage: string | null
}

interface RetentionSettings {
  dryRunDefault: boolean
  categories: RetentionCategory[]
  lastRun: RetentionLastRun | null
}

interface RetentionDryRun {
  generatedAt: string
  dryRunDefault: boolean
  totalCandidates: number
  categories: Array<{
    category: string
    action: string
    held: boolean
    retentionDays: number
    cutoff: string
    candidateCount: number
  }>
}

interface DraftCategory {
  retentionDays: string
  action: 'DELETE' | 'ANONYMIZE'
  legalHold: boolean
}

const CATEGORY_LABELS: Record<string, string> = {
  EMPLOYEES: 'Employee profiles',
  ATTENDANCE: 'Attendance records',
  LEAVE_REQUESTS: 'Leave requests',
  EMPLOYEE_DOCUMENTS: 'Employee documents',
  NOTIFICATIONS: 'Notifications',
  DATA_EXPORTS: 'Personal-data exports',
}

function formatDateTime(value: string | null) {
  if (!value) {
    return '—'
  }
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return value
  }
  return date.toLocaleString(undefined, {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

export function RetentionSettingsPage() {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [edits, setEdits] = useState<Record<string, Partial<DraftCategory>>>({})
  const [error, setError] = useState<string | null>(null)
  const [dryRun, setDryRun] = useState<RetentionDryRun | null>(null)

  const settingsQuery = useQuery({
    queryKey: ['retention-settings'],
    queryFn: async () => {
      const response = await api.get<RetentionSettings>('/tenant/settings/retention')
      return response.data
    },
    retry: false,
  })

  const draft = useMemo(() => {
    const next: Record<string, DraftCategory> = {}
    for (const item of settingsQuery.data?.categories ?? []) {
      next[item.category] = {
        retentionDays: String(item.effectiveDays),
        action: item.action,
        legalHold: item.legalHold,
        ...(edits[item.category] ?? {}),
      }
    }
    return next
  }, [settingsQuery.data, edits])

  const updateDraft = (category: string, patch: Partial<DraftCategory>) => {
    setEdits((current) => ({
      ...current,
      [category]: { ...(current[category] ?? {}), ...patch },
    }))
  }

  const saveMutation = useMutation({
    mutationFn: async () => {
      const categories: Record<
        string,
        { retentionDays: number; action: string; legalHold: boolean }
      > = {}
      for (const [category, value] of Object.entries(draft)) {
        categories[category] = {
          retentionDays: Number(value.retentionDays),
          action: value.action,
          legalHold: value.legalHold,
        }
      }
      const response = await api.put<RetentionSettings>('/tenant/settings/retention', {
        categories,
      })
      return response.data
    },
    onSuccess: () => {
      setError(null)
      push({
        tone: 'success',
        title: 'Retention settings saved',
        description: 'The new periods apply to the next retention run.',
      })
      void queryClient.invalidateQueries({ queryKey: ['retention-settings'] })
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to save retention settings.'))
    },
  })

  const dryRunMutation = useMutation({
    mutationFn: async () => {
      const response = await api.post<RetentionDryRun>('/tenant/settings/retention/dry-run')
      return response.data
    },
    onSuccess: (data) => {
      setError(null)
      setDryRun(data)
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to preview the retention run.'))
    },
  })

  const settings = settingsQuery.data

  return (
    <div className="space-y-4">
      <PageHeader
        title="Data Retention"
        description="Configure per-category retention periods bounded by platform minimums."
      />

      {settingsQuery.isLoading && <SkeletonCards count={2} />}
      {settingsQuery.isError && (
        <ErrorState
          error={settingsQuery.error}
          onRetry={() => {
            void settingsQuery.refetch()
          }}
        />
      )}

      {settings && (
        <>
          <Card>
            <CardHeader
              title="Retention policy"
              description="Periods cannot be shorter than the platform minimum. Legal hold skips a category."
              action={
                <div className="flex flex-wrap gap-2">
                  <Button
                    variant="secondary"
                    onClick={() => dryRunMutation.mutate()}
                    loading={dryRunMutation.isPending}
                  >
                    <Play className="h-4 w-4" aria-hidden="true" />
                    Dry run
                  </Button>
                  <Button
                    onClick={() => saveMutation.mutate()}
                    loading={saveMutation.isPending}
                  >
                    <Save className="h-4 w-4" aria-hidden="true" />
                    Save policies
                  </Button>
                </div>
              }
            />
            <div className="space-y-4 px-5 pb-5">
              <div className="flex flex-wrap items-center gap-2 text-sm text-text-secondary">
                <Badge tone={settings.dryRunDefault ? 'success' : 'warning'}>
                  {settings.dryRunDefault ? 'Dry-run default' : 'Purge enabled'}
                </Badge>
                {settings.lastRun ? (
                  <span>
                    Last run {formatDateTime(settings.lastRun.startedAt)} ·{' '}
                    {settings.lastRun.status} · {settings.lastRun.processedCount} row(s)
                  </span>
                ) : (
                  <span>No retention run recorded yet.</span>
                )}
              </div>

              <div className="overflow-x-auto">
                <table className="min-w-full text-left text-sm">
                  <thead className="border-b border-border-default text-xs uppercase text-text-muted">
                    <tr>
                      <th className="py-2 pr-4 font-medium">Category</th>
                      <th className="py-2 pr-4 font-medium">Platform minimum</th>
                      <th className="py-2 pr-4 font-medium">Tenant days</th>
                      <th className="py-2 pr-4 font-medium">Action</th>
                      <th className="py-2 pr-4 font-medium">Legal hold</th>
                      <th className="py-2 font-medium">Updated</th>
                    </tr>
                  </thead>
                  <tbody>
                    {settings.categories.map((category) => {
                      const value = draft[category.category]
                      return (
                        <tr key={category.category} className="border-b border-border-subtle">
                          <td className="py-2 pr-4">
                            <div className="font-medium text-text-primary">
                              {CATEGORY_LABELS[category.category] ?? category.category}
                            </div>
                            <div className="text-xs text-text-muted">{category.category}</div>
                          </td>
                          <td className="py-2 pr-4 text-text-secondary">
                            {category.platformMinimumDays} days
                          </td>
                          <td className="py-2 pr-4">
                            {value && (
                              <input
                                type="number"
                                min={category.platformMinimumDays}
                                className="w-24 rounded-md border border-border-default px-2 py-1.5 text-sm"
                                aria-label={`Retention days for ${category.category}`}
                                value={value.retentionDays}
                                onChange={(event) =>
                                  updateDraft(category.category, {
                                    retentionDays: event.target.value,
                                  })
                                }
                              />
                            )}
                          </td>
                          <td className="py-2 pr-4">
                            {value && (
                              <select
                                className="rounded-md border border-border-default px-2 py-1.5 text-sm"
                                aria-label={`Retention action for ${category.category}`}
                                value={value.action}
                                onChange={(event) =>
                                  updateDraft(category.category, {
                                    action: event.target.value as 'DELETE' | 'ANONYMIZE',
                                  })
                                }
                              >
                                <option value="DELETE">Delete</option>
                                <option value="ANONYMIZE">Anonymise</option>
                              </select>
                            )}
                          </td>
                          <td className="py-2 pr-4">
                            {value && (
                              <input
                                type="checkbox"
                                aria-label={`Legal hold for ${category.category}`}
                                checked={value.legalHold}
                                onChange={(event) =>
                                  updateDraft(category.category, {
                                    legalHold: event.target.checked,
                                  })
                                }
                              />
                            )}
                          </td>
                          <td className="py-2 text-xs text-text-muted">
                            {formatDateTime(category.updatedAt)}
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>

              {error && (
                <p role="alert" className="text-sm text-red-700">
                  {error}
                </p>
              )}
            </div>
          </Card>

          {dryRun && (
            <Card>
              <CardHeader
                title="Dry-run preview"
                description={`No data was changed. Total candidates: ${dryRun.totalCandidates}.`}
              />
              <ul className="space-y-1 px-5 pb-5 text-sm text-text-secondary">
                {dryRun.categories.map((item) => (
                  <li key={item.category} className="flex items-center gap-2">
                    <Clock3 className="h-3.5 w-3.5 text-text-muted" aria-hidden="true" />
                    <span className="font-medium text-text-primary">{item.category}</span>
                    <span>
                      {item.candidateCount} candidate(s) older than {item.retentionDays} days
                      {item.held ? ' · on legal hold' : ''}
                    </span>
                  </li>
                ))}
              </ul>
            </Card>
          )}
        </>
      )}
    </div>
  )
}
