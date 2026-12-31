import { useHealth } from '../../hooks/useHealth'
import { Card } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import type { PlatformHealthDetails } from '../../types/health'
import { formatPlatformDateTime } from '../platform/format'

export function HealthPage() {
  const { data, isLoading, isError, error, refetch } = useHealth()
  const details = data as PlatformHealthDetails | undefined
  const pageHeader = (
    <PageHeader
      title="System health and operations"
      description="Database, migration, scheduler, mail, storage, backup evidence and failed job runs. Metadata only; no tenant HR data."
    />
  )

  if (isLoading) {
    return (
      <div className="space-y-4">
        {pageHeader}
        <Card className="p-4" padded={false}>
          <div className="flex items-center space-x-3">
            <svg
              className="animate-spin h-6 w-6 text-brand-blue"
              fill="none"
              viewBox="0 0 24 24"
            >
              <circle
                className="opacity-25"
                cx="12"
                cy="12"
                r="10"
                stroke="currentColor"
                strokeWidth="4"
              />
              <path
                className="opacity-75"
                fill="currentColor"
                d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4zm2 5.291A7.962 7.962 0 014 12H0c0 3.042 1.135 5.824 3 7.938l3-2.647z"
              />
            </svg>
            <span className="text-text-secondary">Checking system health...</span>
          </div>
        </Card>
      </div>
    )
  }

  if (isError) {
    return (
      <div className="space-y-4">
        {pageHeader}
        <Card className="p-4" padded={false}>
          <div className="flex items-center space-x-3 text-red-600">
            <svg className="w-6 h-6" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path
                strokeLinecap="round"
                strokeLinejoin="round"
                strokeWidth={2}
                d="M12 9v2m0 4h.01m-6.938 4h13.856c1.54 0 2.502-1.667 1.732-3L13.732 4c-.77-1.333-2.694-1.333-3.464 0L3.34 16c-.77 1.333.192 3 1.732 3z"
              />
            </svg>
            <span>Failed to connect to backend</span>
          </div>
          <p className="text-sm text-text-muted mt-2">
            {error instanceof Error ? error.message : 'Unknown error'}
          </p>
          <button
            onClick={() => refetch()}
            className="mt-4 px-4 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90 transition-colors"
          >
            Retry
          </button>
        </Card>
      </div>
    )
  }

  return (
    <div className="space-y-4">
      {pageHeader}
      <Card className="p-4" padded={false}>
        <div className="flex items-center space-x-3 text-green-700">
          <svg className="w-6 h-6" fill="none" stroke="currentColor" viewBox="0 0 24 24">
            <path
              strokeLinecap="round"
              strokeLinejoin="round"
              strokeWidth={2}
              d="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z"
            />
          </svg>
          <span className="font-medium">System is healthy</span>
        </div>
        <dl className="mt-4 grid grid-cols-1 gap-4 text-sm sm:grid-cols-2 lg:grid-cols-4">
          <div>
            <dt className="text-text-muted">Status</dt>
            <dd className="font-medium text-text-primary capitalize">{data?.status?.toLowerCase()}</dd>
          </div>
          <div>
            <dt className="text-text-muted">Service</dt>
            <dd className="font-medium text-text-primary">{data?.service}</dd>
          </div>
          <div>
            <dt className="text-text-muted">Version</dt>
            <dd className="font-medium text-text-primary">{details?.version ?? '—'}</dd>
          </div>
          <div>
            <dt className="text-text-muted">Generated</dt>
            <dd className="font-medium text-text-primary">
              {details?.generatedAt ? formatPlatformDateTime(details.generatedAt) : '—'}
            </dd>
          </div>
        </dl>
        <button
          onClick={() => refetch()}
          className="mt-4 px-4 py-2 text-sm font-medium text-brand-blue bg-brand-blue/5 rounded-lg hover:bg-brand-blue/10 transition-colors"
        >
          Refresh
        </button>
      </Card>

      {details?.components && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">Components</h2>
          <dl className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {Object.entries(details.components).map(([name, component]) => (
              <div key={name} className="rounded-lg border border-border-default p-3">
                <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">
                  {name}
                </dt>
                <dd className="mt-1 text-sm font-semibold text-text-primary">
                  {component.status}
                </dd>
                <dd className="mt-1 text-xs text-text-secondary">{component.detail}</dd>
              </div>
            ))}
          </dl>
        </Card>
      )}

      {details?.alerts && details.alerts.length > 0 && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">Alerts needing action</h2>
          <ul className="mt-2 list-disc space-y-1 pl-5 text-sm text-red-700">
            {details.alerts.map((alert) => (
              <li key={alert}>{alert}</li>
            ))}
          </ul>
        </Card>
      )}

      {details?.mailOutbox && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">Mail outbox</h2>
          <p className="mt-2 text-sm text-text-secondary">
            Pending {details.mailOutbox.pending ?? 0} · Failed {details.mailOutbox.failed ?? 0} · Sent{' '}
            {details.mailOutbox.sent ?? 0}
          </p>
        </Card>
      )}

      {details?.failedJobs && details.failedJobs.length > 0 && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">
            Failed or skipped job runs (24 h)
          </h2>
          <div className="mt-3 overflow-x-auto">
            <table className="min-w-full text-left text-sm">
              <thead>
                <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                  <th className="py-2 pr-4">Job</th>
                  <th className="py-2 pr-4">Status</th>
                  <th className="py-2 pr-4">Tenant</th>
                  <th className="py-2 pr-4">Started</th>
                </tr>
              </thead>
              <tbody>
                {details.failedJobs.map((job) => (
                  <tr key={job.jobRunId} className="border-b border-border-default/60">
                    <td className="py-2 pr-4 font-medium text-text-primary">{job.jobName}</td>
                    <td className="py-2 pr-4 text-red-700">{job.status}</td>
                    <td className="py-2 pr-4 font-mono text-xs">
                      {job.tenantId ? (
                        <a
                          className="text-brand-blue underline"
                          href={`/dashboard/platform/tenants?tenant=${job.tenantId}`}
                        >
                          {job.tenantId.slice(0, 8)}…
                        </a>
                      ) : (
                        '—'
                      )}
                    </td>
                    <td className="py-2 pr-4">{formatPlatformDateTime(job.startedAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Card>
      )}
    </div>
  )
}