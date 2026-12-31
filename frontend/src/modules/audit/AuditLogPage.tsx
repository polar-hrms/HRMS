import { useState, type ReactNode } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useAuth } from '../../auth/AuthContext'
import { Pagination } from '../../components/Pagination'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { PageHeader } from '../../components/ui/PageHeader'
import { formatPlatformDateTime } from '../platform/format'
import { downloadAuditEvents, downloadPlatformAuditEvents, fetchAuditEvents, fetchPlatformAuditEvents } from './api'
import type { AuditEvent, AuditEventPage } from './types'

const PAGE_SIZE = 20

function humanise(value: string | null | undefined): string | null {
  if (!value) {
    return null
  }
  return value
    .toLowerCase()
    .split('_')
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ')
}

function toInstant(value: string, endOfDay: boolean): string | undefined {
  if (!value) {
    return undefined
  }
  const suffix = endOfDay ? 'T23:59:59.999Z' : 'T00:00:00.000Z'
  return `${value}${suffix}`
}

function AuditTable({ page }: { page: AuditEventPage }) {
  const columns: Column<AuditEvent>[] = [
    {
      key: 'occurred',
      header: 'Occurred',
      render: (event) => (
        <span className="whitespace-nowrap">{formatPlatformDateTime(event.occurredAt)}</span>
      ),
    },
    {
      key: 'action',
      header: 'Action',
      render: (event) => <span className="font-medium text-text-primary">{event.action}</span>,
    },
    {
      key: 'entity',
      header: 'Entity',
      render: (event) => (
        <>
          {event.entityType ?? '—'}
          {event.entityId && (
            <span className="block text-xs text-text-muted" title={event.entityId}>
              {event.entityId.slice(0, 8)}…
            </span>
          )}
        </>
      ),
    },
    {
      key: 'actor',
      header: 'Actor',
      render: (event) => (
        <span className="text-text-primary">
          {event.actorName
            ?? (event.actorType === 'SYSTEM' ? 'System' : event.actorType)}
        </span>
      ),
    },
    {
      key: 'request',
      header: 'Request',
      render: (event) => <span className="text-text-muted">{event.requestId ?? '—'}</span>,
    },
    {
      key: 'metadata',
      header: 'Metadata',
      render: (event) => {
        const entries = Object.entries(event.safeMetadata ?? {})
        if (entries.length === 0) {
          return <span className="text-text-muted">—</span>
        }
        return (
          <span className="flex max-w-md flex-wrap gap-1 text-xs">
            {entries.map(([key, value]) => (
              <span
                key={key}
                className="rounded bg-surface-muted px-1.5 py-0.5 text-text-secondary"
              >
                <span className="font-medium">{humanise(key)}:</span>{' '}
                {typeof value === 'object' ? JSON.stringify(value) : String(value)}
              </span>
            ))}
          </span>
        )
      },
    },
  ]

  return (
    <DataTable
      data={page.content}
      columns={columns}
      rowKey={(event) => event.auditId}
      caption="Audit events"
      empty={{ title: 'No audit events match these filters.' }}
    />
  )
}

interface AuditPageProps {
  title: string
  description: string
  permissionDenied: boolean
  deniedMessage: string
  load: (filters: {
    action?: string
    entityType?: string
    entityId?: string
    actorUserId?: string
    tenantId?: string
    q?: string
    from?: string
    to?: string
    page: number
    size: number
  }) => Promise<AuditEventPage>
  exportEvents?: (filters: {
    action?: string
    entityType?: string
    entityId?: string
    actorUserId?: string
    tenantId?: string
    q?: string
    from?: string
    to?: string
    page: number
    size: number
  }) => Promise<Blob>
  extra?: ReactNode
  platformFilters?: boolean
}

export function AuditEventsView({
  title,
  description,
  permissionDenied,
  deniedMessage,
  load,
  exportEvents,
  extra,
  platformFilters = false,
}: AuditPageProps) {
  const [action, setAction] = useState('')
  const [entityType, setEntityType] = useState('')
  const [entityId, setEntityId] = useState('')
  const [actorUserId, setActorUserId] = useState('')
  const [tenantId, setTenantId] = useState('')
  const [q, setQ] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [page, setPage] = useState(0)
  const [applied, setApplied] = useState({
    action: '',
    entityType: '',
    entityId: '',
    actorUserId: '',
    tenantId: '',
    q: '',
    from: '',
    to: '',
  })

  const filters = {
    action: applied.action,
    entityType: applied.entityType,
    entityId: applied.entityId,
    actorUserId: applied.actorUserId,
    tenantId: applied.tenantId,
    q: applied.q,
    from: toInstant(applied.from, false),
    to: toInstant(applied.to, true),
    page,
    size: PAGE_SIZE,
  }

  const query = useQuery({
    queryKey: ['audit-events', title, applied, page],
    queryFn: () => load(filters),
    enabled: !permissionDenied,
    retry: false,
  })

  const exportMutation = useMutation({
    mutationFn: () =>
      exportEvents!({
        action: applied.action,
        entityType: applied.entityType,
        entityId: applied.entityId,
        actorUserId: applied.actorUserId,
        tenantId: applied.tenantId,
        q: applied.q,
        from: toInstant(applied.from, false),
        to: toInstant(applied.to, true),
        page: 0,
        size: PAGE_SIZE,
      }),
    onSuccess: (blob) => {
      const url = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = url
      anchor.download = 'audit-events.csv'
      document.body.appendChild(anchor)
      anchor.click()
      anchor.remove()
      URL.revokeObjectURL(url)
    },
  })

  if (permissionDenied) {
    return (
      <div role="alert" className="max-w-6xl mx-auto rounded-lg bg-red-50 p-4">
        <p className="text-sm text-red-800">{deniedMessage}</p>
      </div>
    )
  }

  return (
    <div className="space-y-4">
      <PageHeader title={title} description={description} />
      {extra}

      <form
        className="flex flex-wrap items-end gap-3 rounded-lg border border-border-default bg-white p-4"
        onSubmit={(event) => {
          event.preventDefault()
          setPage(0)
          setApplied({
            action,
            entityType,
            entityId,
            actorUserId,
            tenantId,
            q,
            from,
            to,
          })
        }}
      >
        <label className="text-sm font-medium text-text-secondary">
          Action
          <input
            value={action}
            onChange={(event) => setAction(event.target.value)}
            placeholder="e.g. LEAVE_APPROVED"
            className="mt-1 block w-52 rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        <label className="text-sm font-medium text-text-secondary">
          Entity type
          <input
            value={entityType}
            onChange={(event) => setEntityType(event.target.value)}
            placeholder="e.g. EMPLOYEE"
            className="mt-1 block w-44 rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        {platformFilters && (
          <>
            <label className="text-sm font-medium text-text-secondary">
              Tenant ID
              <input
                value={tenantId}
                onChange={(event) => setTenantId(event.target.value)}
                placeholder="UUID"
                className="mt-1 block w-44 rounded-lg border border-border-default px-3 py-2 text-sm"
              />
            </label>
            <label className="text-sm font-medium text-text-secondary">
              Actor user ID
              <input
                value={actorUserId}
                onChange={(event) => setActorUserId(event.target.value)}
                placeholder="UUID"
                className="mt-1 block w-44 rounded-lg border border-border-default px-3 py-2 text-sm"
              />
            </label>
            <label className="text-sm font-medium text-text-secondary">
              Entity ID
              <input
                value={entityId}
                onChange={(event) => setEntityId(event.target.value)}
                placeholder="UUID"
                className="mt-1 block w-44 rounded-lg border border-border-default px-3 py-2 text-sm"
              />
            </label>
            <label className="text-sm font-medium text-text-secondary">
              Search
              <input
                value={q}
                onChange={(event) => setQ(event.target.value)}
                placeholder="Action, entity or metadata"
                className="mt-1 block w-56 rounded-lg border border-border-default px-3 py-2 text-sm"
              />
            </label>
          </>
        )}
        <label className="text-sm font-medium text-text-secondary">
          From
          <input
            type="date"
            value={from}
            onChange={(event) => setFrom(event.target.value)}
            className="mt-1 block rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        <label className="text-sm font-medium text-text-secondary">
          To
          <input
            type="date"
            value={to}
            onChange={(event) => setTo(event.target.value)}
            className="mt-1 block rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        <button
          type="submit"
          className="rounded-lg bg-brand-blue px-3 py-2 text-sm font-medium text-white hover:bg-brand-blue/90"
        >
          Apply filters
        </button>
        {exportEvents && (
          <button
            type="button"
            disabled={exportMutation.isPending}
            onClick={() => exportMutation.mutate()}
            className="rounded-lg border border-border-default px-3 py-2 text-sm font-medium text-text-secondary hover:bg-surface-muted"
          >
            {exportMutation.isPending ? 'Exporting...' : 'Export CSV'}
          </button>
        )}
      </form>
      {exportMutation.isError && (
        <div role="alert" className="rounded-lg bg-red-50 p-4">
          <p className="text-sm text-red-800">Unable to export the audit log.</p>
        </div>
      )}

      {query.isLoading && (
        <div className="rounded-lg border border-border-default bg-white p-4 text-text-secondary">
          Loading audit events...
        </div>
      )}
      {query.isError && (
        <div role="alert" className="rounded-lg bg-red-50 p-4">
          <p className="text-sm text-red-800">Unable to load the audit log.</p>
          <button
            type="button"
            onClick={() => query.refetch()}
            className="mt-2 text-sm font-medium text-red-800 underline"
          >
            Retry
          </button>
        </div>
      )}
      {query.data && (
        <>
          <AuditTable page={query.data} />
          <Pagination
            page={query.data.page}
            totalPages={query.data.totalPages}
            totalElements={query.data.totalElements}
            entityLabel="events"
            onPageChange={setPage}
          />
        </>
      )}
    </div>
  )
}

export function AuditLogPage() {
  const { user } = useAuth()
  const canRead = user?.permissions.includes('AUDIT_LOG_READ') ?? false
  return (
    <AuditEventsView
      title="Audit log"
      description="Append-only record of every state change in your organisation."
      permissionDenied={!canRead}
      deniedMessage="You do not have permission to view the audit log."
      load={fetchAuditEvents}
      exportEvents={downloadAuditEvents}
    />
  )
}

function isPlatformAdmin(user: { roles: string[] } | null | undefined): boolean {
  return user?.roles.includes('PLATFORM_ADMIN') ?? false
}

export function PlatformAuditPage() {
  const { user } = useAuth()
  return (
    <AuditEventsView
      title="Platform audit"
      description="Platform-level events. Tenant events are never visible here."
      permissionDenied={!isPlatformAdmin(user)}
      deniedMessage="Only platform administrators can view platform audit events."
      load={fetchPlatformAuditEvents}
      exportEvents={downloadPlatformAuditEvents}
      platformFilters
    />
  )
}

export type { AuditEvent }
