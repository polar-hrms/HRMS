import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { AlertTriangle, Download, Plus, ShieldAlert } from 'lucide-react'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Badge, type BadgeTone } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import { api } from '../../services/api'
import { formatPlatformDateTime } from '../platform/format'

type BreachScope = 'tenant' | 'platform'

interface BreachIncident {
  incidentId: string
  tenantId: string | null
  scope: string
  referenceNumber: string
  title: string
  description: string
  category: string
  severity: string
  status: 'DETECTED' | 'ASSESSED' | 'CONTAINED' | 'NOTIFIED' | 'CLOSED'
  detectedAt: string
  assessedAt: string | null
  containedAt: string | null
  notifiedBoardAt: string | null
  notifiedAffectedAt: string | null
  closedAt: string | null
  boardNotificationDeadline: string
  detailedReportDeadline: string
  certInDueAt: string
  certInReportedAt: string | null
  dpdpInitialNotifiedAt: string | null
  dpdpDetailedDueAt: string
  dpdpDetailedReportedAt: string | null
  boardNotificationOverdue: boolean
  certInOverdue: boolean
  dpdpDetailedOverdue: boolean
  rootCause: string | null
  remediation: string | null
  affectedTenantIds?: string[]
}

const STATUS_TONES: Record<BreachIncident['status'], BadgeTone> = {
  DETECTED: 'error',
  ASSESSED: 'warning',
  CONTAINED: 'info',
  NOTIFIED: 'info',
  CLOSED: 'success',
}

const SEVERITY_TONES: Record<string, BadgeTone> = {
  LOW: 'info',
  MEDIUM: 'warning',
  HIGH: 'error',
  CRITICAL: 'error',
}

function formatDateTime(value: string | null) {
  return formatPlatformDateTime(value)
}

function BreachRegister({ scope }: { scope: BreachScope }) {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const basePath =
    scope === 'platform'
      ? '/platform/privacy/breach-incidents'
      : '/privacy/breach-incidents'
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [category, setCategory] = useState('CONFIDENTIALITY')
  const [severity, setSeverity] = useState('MEDIUM')
  const [error, setError] = useState<string | null>(null)

  const incidentsQuery = useQuery({
    queryKey: ['breach-incidents', scope],
    queryFn: async () => {
      const response = await api.get<BreachIncident[]>(basePath)
      return response.data
    },
    retry: false,
  })

  const createMutation = useMutation({
    mutationFn: async () => {
      const payload: Record<string, unknown> = { title, description, category, severity }
      if (detectedAt) payload.detectedAt = new Date(detectedAt).toISOString()
      if (scope === 'platform') {
        const affectedTenantIds = affectedTenants
          .split(/[\s,]+/)
          .map((value) => value.trim())
          .filter(Boolean)
        if (affectedTenantIds.length > 0) payload.affectedTenantIds = affectedTenantIds
      }
      const response = await api.post<BreachIncident>(basePath, payload)
      return response.data
    },
    onSuccess: (created) => {
      setError(null)
      setTitle('')
      setDescription('')
      push({
        tone: 'success',
        title: 'Breach incident recorded',
        description: `${created.referenceNumber} is now in the register.`,
      })
      void queryClient.invalidateQueries({ queryKey: ['breach-incidents', scope] })
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to record the breach incident.'))
    },
  })

  const updateMutation = useMutation({
    mutationFn: async ({
      incidentId,
      payload,
    }: {
      incidentId: string
      payload: Record<string, unknown>
    }) => {
      const response = await api.patch<BreachIncident>(
        `${basePath}/${incidentId}`,
        payload,
      )
      return response.data
    },
    onSuccess: (updated) => {
      setError(null)
      push({
        tone: 'success',
        title: 'Breach incident updated',
        description: `${updated.referenceNumber} is now ${updated.status}.`,
      })
      void queryClient.invalidateQueries({ queryKey: ['breach-incidents', scope] })
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to update the breach incident.'))
    },
  })

  const [detectedAt, setDetectedAt] = useState('')
  const [affectedTenants, setAffectedTenants] = useState('')
  const [scopeFilter, setScopeFilter] = useState<'ALL' | 'TENANT' | 'PLATFORM'>('ALL')
  const [detailsDraft, setDetailsDraft] = useState<Record<string, { rootCause: string; remediation: string }>>({})

  const advance = (
    incident: BreachIncident,
    status: BreachIncident['status'],
    notification?: 'BOARD' | 'AFFECTED',
  ) => {
    const payload: Record<string, unknown> = { status }
    if (status === 'NOTIFIED') {
      payload.boardNotified = notification === 'BOARD'
      payload.affectedNotified = notification === 'AFFECTED'
    }
    updateMutation.mutate({ incidentId: incident.incidentId, payload })
  }

  const markClock = (
    incident: BreachIncident,
    field: 'certInReported' | 'dpdpInitialNotified' | 'dpdpDetailedReported',
  ) => {
    updateMutation.mutate({
      incidentId: incident.incidentId,
      payload: { status: incident.status, [field]: true },
    })
  }

  const exportEvidence = async (incident: BreachIncident) => {
    try {
      const response = await api.get<Blob>(
        `${basePath}/${incident.incidentId}/evidence`,
        { responseType: 'blob' },
      )
      const url = URL.createObjectURL(response.data)
      const link = document.createElement('a')
      link.href = url
      link.download = `breach-evidence-${incident.referenceNumber}.json`
      link.click()
      URL.revokeObjectURL(url)
    } catch (err) {
      setError(apiErrorMessage(err, 'Unable to export breach evidence.'))
    }
  }

  return (
    <div className="space-y-4">
      <PageHeader
        title="Breach Register"
        description={
          scope === 'platform'
            ? 'Personal-data breach incidents across the platform and tenants.'
            : 'Record, assess, notify and close personal-data breach incidents.'
        }
      />

      <Card>
        <CardHeader
          title="Record a breach incident"
          description="Record the incident as soon as it is detected; deadlines are calculated from the detected time."
        />
        <form
          className="space-y-3 px-5 pb-5"
          onSubmit={(event) => {
            event.preventDefault()
            createMutation.mutate()
          }}
        >
          <div className="grid gap-3 md:grid-cols-2">
            <label className="text-sm text-text-secondary">
              Title
              <input
                required
                className="mt-1 w-full rounded-md border border-border-default px-3 py-2 text-sm text-text-primary"
                value={title}
                onChange={(event) => setTitle(event.target.value)}
              />
            </label>
            <label className="text-sm text-text-secondary">
              Description
              <input
                required
                className="mt-1 w-full rounded-md border border-border-default px-3 py-2 text-sm text-text-primary"
                value={description}
                onChange={(event) => setDescription(event.target.value)}
              />
            </label>
            <label className="text-sm text-text-secondary">
              Category
              <select
                className="mt-1 w-full rounded-md border border-border-default px-3 py-2 text-sm text-text-primary"
                value={category}
                onChange={(event) => setCategory(event.target.value)}
              >
                <option value="CONFIDENTIALITY">Confidentiality</option>
                <option value="INTEGRITY">Integrity</option>
                <option value="AVAILABILITY">Availability</option>
              </select>
            </label>
            <label className="text-sm text-text-secondary">
              Detected at (optional; defaults to now)
              <input
                type="datetime-local"
                aria-label="Detected at"
                className="mt-1 w-full rounded-md border border-border-default px-3 py-2 text-sm text-text-primary"
                value={detectedAt}
                onChange={(event) => setDetectedAt(event.target.value)}
              />
            </label>
            {scope === 'platform' && (
              <label className="text-sm text-text-secondary">
                Affected tenant IDs (optional; comma-separated; leave empty for platform-wide)
                <textarea
                  aria-label="Affected tenant IDs"
                  placeholder="Tenant UUIDs separated by commas"
                  rows={2}
                  className="mt-1 w-full rounded-md border border-border-default px-3 py-2 text-sm text-text-primary"
                  value={affectedTenants}
                  onChange={(event) => setAffectedTenants(event.target.value)}
                />
              </label>
            )}
            <label className="text-sm text-text-secondary">
              Severity
              <select
                className="mt-1 w-full rounded-md border border-border-default px-3 py-2 text-sm text-text-primary"
                value={severity}
                onChange={(event) => setSeverity(event.target.value)}
              >
                <option value="LOW">Low</option>
                <option value="MEDIUM">Medium</option>
                <option value="HIGH">High</option>
                <option value="CRITICAL">Critical</option>
              </select>
            </label>
          </div>
          <Button type="submit" loading={createMutation.isPending}>
            <Plus className="h-4 w-4" aria-hidden="true" />
            Record breach
          </Button>
        </form>
      </Card>

      {error && (
        <p role="alert" className="text-sm text-red-700">
          {error}
        </p>
      )}

      {incidentsQuery.isLoading && <SkeletonCards count={2} />}
      {incidentsQuery.isError && (
        <ErrorState
          error={incidentsQuery.error}
          onRetry={() => {
            void incidentsQuery.refetch()
          }}
        />
      )}

      {incidentsQuery.data && incidentsQuery.data.length === 0 && (
        <Card>
          <p className="px-5 py-6 text-sm text-text-secondary">
            No breach incidents are recorded.
          </p>
        </Card>
      )}

      {scope === 'platform' && (
        <label className="text-sm font-medium text-text-secondary">
          Scope filter
          <select
            aria-label="Scope filter"
            value={scopeFilter}
            onChange={(event) => setScopeFilter(event.target.value as 'ALL' | 'TENANT' | 'PLATFORM')}
            className="ml-2 rounded-lg border border-border-default px-3 py-2 text-sm"
          >
            <option value="ALL">All scopes</option>
            <option value="PLATFORM">Platform incidents</option>
            <option value="TENANT">Tenant incidents</option>
          </select>
        </label>
      )}

      {incidentsQuery.data
        ?.filter((incident) => scope !== 'platform' || scopeFilter === 'ALL' || incident.scope === scopeFilter)
        .map((incident) => (
        <Card key={incident.incidentId}>
          <div className="space-y-3 px-5 py-4">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <div className="flex flex-wrap items-center gap-2">
                  <ShieldAlert className="h-4 w-4 text-amber-500" aria-hidden="true" />
                  <h3 className="font-semibold text-text-primary">{incident.title}</h3>
                  <Badge tone={STATUS_TONES[incident.status]}>{incident.status}</Badge>
                  <Badge tone={SEVERITY_TONES[incident.severity] ?? 'info'}>
                    {incident.severity}
                  </Badge>
                  {incident.scope === 'PLATFORM' && <Badge tone="info">PLATFORM</Badge>}
                </div>
                <p className="mt-1 text-sm text-text-secondary">{incident.description}</p>
                <p className="mt-1 text-xs text-text-muted">
                  {incident.referenceNumber} · Detected {formatDateTime(incident.detectedAt)}
                </p>
              </div>
              <div className="flex flex-wrap gap-2">
                {incident.status === 'DETECTED' && (
                  <Button
                    size="sm"
                    variant="secondary"
                    onClick={() => advance(incident, 'ASSESSED')}
                  >
                    Mark assessed
                  </Button>
                )}
                {(incident.status === 'DETECTED' || incident.status === 'ASSESSED') && (
                  <Button
                    size="sm"
                    variant="secondary"
                    onClick={() => advance(incident, 'CONTAINED')}
                  >
                    Mark contained
                  </Button>
                )}
                {incident.status === 'CONTAINED' && (
                  <>
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={() => advance(incident, 'NOTIFIED', 'BOARD')}
                    >
                      Record board notification
                    </Button>
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={() => advance(incident, 'NOTIFIED', 'AFFECTED')}
                    >
                      Record affected notification
                    </Button>
                  </>
                )}
                {incident.status === 'NOTIFIED' && !incident.notifiedBoardAt && (
                  <Button
                    size="sm"
                    variant="secondary"
                    onClick={() => advance(incident, 'NOTIFIED', 'BOARD')}
                  >
                    Record board notification
                  </Button>
                )}
                {incident.status === 'NOTIFIED' && !incident.notifiedAffectedAt && (
                  <Button
                    size="sm"
                    variant="secondary"
                    onClick={() => advance(incident, 'NOTIFIED', 'AFFECTED')}
                  >
                    Record affected notification
                  </Button>
                )}
                {(incident.status === 'CONTAINED' || incident.status === 'NOTIFIED') && (
                  <Button size="sm" onClick={() => advance(incident, 'CLOSED')}>
                    Close incident
                  </Button>
                )}
              </div>
            </div>

            <div className="grid gap-2 text-xs text-text-secondary md:grid-cols-2">
              <span>
                Board notification due {formatDateTime(incident.boardNotificationDeadline)} (DPDP initial intimation without delay; detailed report within 72 h from 13 May 2027; pending legal review)
                {incident.notifiedBoardAt
                  ? ` · notified ${formatDateTime(incident.notifiedBoardAt)}`
                  : ''}
              </span>
              <span>
                CERT-In 6 h due {formatDateTime(incident.certInDueAt)}
                {incident.certInReportedAt
                  ? ` · reported ${formatDateTime(incident.certInReportedAt)}`
                  : ''}
              </span>
              <span>
                DPDP detailed report due {formatDateTime(incident.dpdpDetailedDueAt)}
                {incident.dpdpDetailedReportedAt
                  ? ` · reported ${formatDateTime(incident.dpdpDetailedReportedAt)}`
                  : ''}
              </span>
              <span>
                Affected persons notified
                {incident.notifiedAffectedAt
                  ? ` ${formatDateTime(incident.notifiedAffectedAt)}`
                  : ' · pending (without delay)'}
                {incident.dpdpInitialNotifiedAt
                  ? ` · DPDP initial intimation ${formatDateTime(incident.dpdpInitialNotifiedAt)}`
                  : ''}
              </span>
            </div>
            {incident.boardNotificationOverdue && (
              <p className="flex items-center gap-1 text-xs font-medium text-red-700">
                <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
                Board notification deadline has passed.
              </p>
            )}
            {(incident.certInOverdue || incident.dpdpDetailedOverdue) && (
              <p className="flex items-center gap-1 text-xs font-medium text-red-700">
                <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
                {incident.certInOverdue ? 'CERT-In 6 h clock is overdue. ' : ''}
                {incident.dpdpDetailedOverdue ? 'DPDP 72 h detailed report is overdue.' : ''}
              </p>
            )}
            <div className="flex flex-wrap gap-2">
              {!incident.certInReportedAt && incident.status !== 'CLOSED' && (
                <Button size="sm" variant="secondary" onClick={() => markClock(incident, 'certInReported')}>
                  Mark CERT-In reported
                </Button>
              )}
              {!incident.dpdpInitialNotifiedAt && incident.status !== 'CLOSED' && (
                <Button size="sm" variant="secondary" onClick={() => markClock(incident, 'dpdpInitialNotified')}>
                  Mark DPDP initial intimation
                </Button>
              )}
              {!incident.dpdpDetailedReportedAt && incident.status !== 'CLOSED' && (
                <Button size="sm" variant="secondary" onClick={() => markClock(incident, 'dpdpDetailedReported')}>
                  Mark DPDP detailed report
                </Button>
              )}
              <Button size="sm" variant="secondary" onClick={() => void exportEvidence(incident)}>
                <Download className="h-3.5 w-3.5" aria-hidden="true" />
                Export evidence
              </Button>
            </div>
            {incident.affectedTenantIds && incident.affectedTenantIds.length > 0 && (
              <p className="text-xs text-text-secondary">
                Affected tenants:{' '}
                <span className="font-mono">{incident.affectedTenantIds.join(', ')}</span>
              </p>
            )}
            <div className="grid gap-2 md:grid-cols-2">
              <label className="text-xs text-text-secondary">
                Root cause
                <input
                  aria-label={`Root cause for ${incident.referenceNumber}`}
                  value={
                    detailsDraft[incident.incidentId]?.rootCause ?? incident.rootCause ?? ''
                  }
                  onChange={(event) =>
                    setDetailsDraft((prev) => ({
                      ...prev,
                      [incident.incidentId]: {
                        rootCause: event.target.value,
                        remediation:
                          prev[incident.incidentId]?.remediation ?? incident.remediation ?? '',
                      },
                    }))
                  }
                  className="mt-1 w-full rounded-md border border-border-default px-2 py-1 text-sm"
                />
              </label>
              <label className="text-xs text-text-secondary">
                Remediation
                <input
                  aria-label={`Remediation for ${incident.referenceNumber}`}
                  value={
                    detailsDraft[incident.incidentId]?.remediation ?? incident.remediation ?? ''
                  }
                  onChange={(event) =>
                    setDetailsDraft((prev) => ({
                      ...prev,
                      [incident.incidentId]: {
                        rootCause:
                          prev[incident.incidentId]?.rootCause ?? incident.rootCause ?? '',
                        remediation: event.target.value,
                      },
                    }))
                  }
                  className="mt-1 w-full rounded-md border border-border-default px-2 py-1 text-sm"
                />
              </label>
              <Button
                size="sm"
                variant="secondary"
                onClick={() =>
                  updateMutation.mutate({
                    incidentId: incident.incidentId,
                    payload: {
                      status: incident.status,
                      rootCause: detailsDraft[incident.incidentId]?.rootCause ?? incident.rootCause ?? '',
                      remediation:
                        detailsDraft[incident.incidentId]?.remediation ?? incident.remediation ?? '',
                    },
                  })
                }
              >
                Save root cause and remediation
              </Button>
            </div>
          </div>
        </Card>
      ))}
    </div>
  )
}

export function BreachRegisterPage() {
  return <BreachRegister scope="tenant" />
}

export function PlatformBreachRegisterPage() {
  return <BreachRegister scope="platform" />
}
