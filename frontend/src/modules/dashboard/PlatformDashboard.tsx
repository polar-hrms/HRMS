import { useQuery } from '@tanstack/react-query'
import { RotateCw } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Badge, type BadgeTone } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { EmptyState } from '../../components/ui/EmptyState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { StatCard } from '../../components/ui/StatCard'
import { formatPlatformDate, formatPlatformDateTime } from '../platform/format'
import { fetchPlatformDashboard } from './api'

function statusLabel(status: number): string {
  if (status === 1) {
    return 'Active'
  }
  if (status === 2) {
    return 'Suspended'
  }
  return 'Inactive'
}

function statusTone(status: number): BadgeTone {
  if (status === 1) {
    return 'success'
  }
  if (status === 2) {
    return 'error'
  }
  return 'neutral'
}

const TENANTS_PATH = '/dashboard/platform/tenants'

export function PlatformDashboard() {
  const query = useQuery({
    queryKey: ['dashboard', 'platform'],
    queryFn: fetchPlatformDashboard,
    retry: false,
    staleTime: 0,
    refetchOnWindowFocus: true,
  })

  const lastUpdated = query.dataUpdatedAt
    ? formatPlatformDateTime(query.dataUpdatedAt)
    : null

  const header = (
    <PageHeader
      title="Platform dashboard"
      description="Tenant registry overview."
      meta={lastUpdated ? `As of ${lastUpdated}` : 'Loading…'}
      actions={
        <Button
          variant="secondary"
          size="sm"
          onClick={() => query.refetch()}
          loading={query.isFetching}
        >
          <RotateCw className="h-4 w-4" aria-hidden="true" />
          Refresh
        </Button>
      }
    />
  )

  if (query.isLoading) {
    return (
      <div className="space-y-4">
        {header}
        <SkeletonCards count={4} />
      </div>
    )
  }

  if (query.isError) {
    return (
      <div className="space-y-4">
        {header}
        <div role="alert" className="rounded-xl border border-red-200 p-4">
          <p className="text-sm text-red-700">Unable to load the platform dashboard.</p>
          <Button variant="secondary" size="sm" className="mt-3" onClick={() => query.refetch()}>
            <RotateCw className="h-4 w-4" aria-hidden="true" />
            Retry
          </Button>
        </div>
      </div>
    )
  }

  const dashboard = query.data
  if (!dashboard) {
    return null
  }

  return (
    <div className="space-y-4">
      {header}

      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard label="Total tenants" value={dashboard.tenants.totalTenants} />
        <StatCard
          label="Active tenants"
          value={dashboard.tenants.activeTenants}
          tone="positive"
        />
        <StatCard
          label="Suspended tenants"
          value={dashboard.tenants.suspendedTenants}
          tone="danger"
        />
        {/* DASH-003: the fourth counter makes the cards reconcile to the total. */}
        <StatCard label="Inactive tenants" value={dashboard.tenants.inactiveTenants} />
      </div>

      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard label="Trial tenants" value={dashboard.trialTenants ?? 0} />
        <StatCard
          label="Past-due subscriptions"
          value={dashboard.pastDueTenants ?? 0}
          tone={(dashboard.pastDueTenants ?? 0) > 0 ? 'danger' : undefined}
        />
        <StatCard
          label="Trials expiring within 7 days"
          value={dashboard.trialsExpiringSoon?.length ?? 0}
        />
        <StatCard
          label="Onboarding incomplete"
          value={dashboard.onboardingIncomplete ?? 0}
        />
      </div>

      {dashboard.actionsNeeded && dashboard.actionsNeeded.length > 0 && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">Actions needed</h2>
          <ul className="mt-2 list-disc space-y-1 pl-5 text-sm text-text-secondary">
            {dashboard.actionsNeeded.map((item) => (
              <li key={item}>{item}</li>
            ))}
          </ul>
        </Card>
      )}

      {dashboard.trialsExpiringSoon && dashboard.trialsExpiringSoon.length > 0 && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">Trials expiring within 7 days</h2>
          <ul className="mt-2 divide-y divide-border-subtle">
            {dashboard.trialsExpiringSoon.map((tenant) => (
              <li key={tenant.tenantId} className="py-2">
                <Link
                  to={`${TENANTS_PATH}?tenant=${tenant.slug}`}
                  className="text-sm font-medium text-brand-navy hover:underline"
                >
                  {tenant.displayName}
                </Link>
              </li>
            ))}
          </ul>
        </Card>
      )}

      {dashboard.nearLimitTenants && dashboard.nearLimitTenants.length > 0 && (
        <Card>
          <h2 className="text-base font-semibold text-text-primary">Plan limits near breach (&gt;80%)</h2>
          <ul className="mt-2 divide-y divide-border-subtle text-sm">
            {dashboard.nearLimitTenants.map((item) => (
              <li key={`${item.tenantId}-${item.featureCode}`} className="flex justify-between gap-2 py-2">
                <Link
                  to={`/dashboard/platform/tenants/${item.tenantId}`}
                  className="font-medium text-brand-navy hover:underline"
                >
                  {item.tenantName}
                </Link>
                <span className="text-text-secondary">
                  {item.featureCode}: {item.current} / {item.limit}
                </span>
              </li>
            ))}
          </ul>
        </Card>
      )}

      {dashboard.failedJobs && dashboard.failedJobs.length > 0 && (
        <Card>
          <div className="flex items-center justify-between gap-2">
            <h2 className="text-base font-semibold text-text-primary">
              Failed or skipped jobs (24 h)
            </h2>
            <Link
              to="/dashboard/platform/health"
              className="text-sm font-medium text-brand-navy hover:underline"
            >
              Open system health
            </Link>
          </div>
          <ul className="mt-2 divide-y divide-border-subtle text-sm">
            {dashboard.failedJobs.map((job) => (
              <li key={job.jobRunId} className="flex flex-wrap justify-between gap-2 py-2">
                <span className="font-medium text-text-primary">{job.jobName}</span>
                <span className="text-red-700">{job.status}</span>
                <span className="text-xs text-text-muted">{formatPlatformDateTime(job.startedAt)}</span>
              </li>
            ))}
          </ul>
        </Card>
      )}

      {dashboard.openIncidents && dashboard.openIncidents.length > 0 && (
        <Card>
          <div className="flex items-center justify-between gap-2">
            <h2 className="text-base font-semibold text-text-primary">Open breach incidents</h2>
            <Link
              to="/dashboard/platform/breach-incidents"
              className="text-sm font-medium text-brand-navy hover:underline"
            >
              Open breach register
            </Link>
          </div>
          <ul className="mt-2 divide-y divide-border-subtle text-sm">
            {dashboard.openIncidents.map((incident) => (
              <li key={incident.incidentId} className="flex flex-wrap justify-between gap-2 py-2">
                <span className="font-medium text-text-primary">
                  {incident.referenceNumber} · {incident.title}
                </span>
                <span className="text-text-secondary">
                  {incident.severity} · {incident.status}
                </span>
              </li>
            ))}
          </ul>
        </Card>
      )}

      <Card>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-base font-semibold text-text-primary">
            Recently created tenants
          </h2>
          <Link
            to={TENANTS_PATH}
            className="text-sm font-medium text-brand-navy hover:underline"
          >
            View all tenants
          </Link>
        </div>
        <div className="mt-4">
          {dashboard.recentTenants.length === 0 ? (
            <EmptyState title="No tenants have been created yet." />
          ) : (
            <ul className="divide-y divide-border-subtle">
              {dashboard.recentTenants.map((tenant) => (
                <li key={tenant.tenantId}>
                  <Link
                    to={`${TENANTS_PATH}?tenant=${tenant.slug}`}
                    className="flex flex-wrap items-center justify-between gap-2 py-2 hover:bg-surface-hover"
                  >
                    <div>
                      <p className="text-sm font-medium text-text-primary">
                        {tenant.displayName}
                      </p>
                      <p className="text-xs text-text-muted">{tenant.slug}</p>
                    </div>
                    <div className="text-right">
                      <Badge tone={statusTone(tenant.status)}>
                        {statusLabel(tenant.status)}
                      </Badge>
                      <p className="mt-1 text-xs text-text-muted">
                        Created {formatPlatformDate(tenant.createdAt)}
                      </p>
                    </div>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </div>
      </Card>

      {/* DASH-009: suspended tenants are listed, not just counted. */}
      <Card>
        <h2 className="text-base font-semibold text-text-primary">Suspended tenants</h2>
        <p className="mt-1 text-sm text-text-secondary">
          These tenants cannot sign in until they are reactivated.
        </p>
        <div className="mt-4">
          {dashboard.suspendedTenants.length === 0 ? (
            <EmptyState title="No tenants are suspended." tone="positive" />
          ) : (
            <ul className="divide-y divide-border-subtle">
              {dashboard.suspendedTenants.map((tenant) => (
                <li key={tenant.tenantId}>
                  <Link
                    to={`${TENANTS_PATH}?tenant=${tenant.slug}`}
                    className="flex flex-wrap items-center justify-between gap-2 py-2 hover:bg-surface-hover"
                  >
                    <span>
                      <span className="block text-sm font-medium text-text-primary">
                        {tenant.displayName}
                      </span>
                      <span className="block text-xs text-text-muted">{tenant.slug}</span>
                    </span>
                    <span className="text-xs font-medium text-red-700">Review tenant</span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </div>
      </Card>
    </div>
  )
}
