import { useMutation, useQuery } from '@tanstack/react-query'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { Badge, type BadgeTone } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import {
  exportTenantData,
  fetchTenantSubscription,
  type TenantSubscription,
  type UsageMeter,
} from '../platform/api'
import { PlanRequestPanel } from '../subscription/PlanRequestPanel'

function statusTone(status: TenantSubscription['status']): BadgeTone {
  switch (status) {
    case 'ACTIVE':
      return 'success'
    case 'TRIAL':
      return 'info'
    case 'PAST_DUE':
      return 'warning'
    default:
      return 'neutral'
  }
}

function formatDate(value: string | null): string {
  if (!value) {
    return '—'
  }
  return new Date(value).toLocaleDateString()
}

function UsageBar({ meter }: { meter: UsageMeter }) {
  const percent = meter.unlimited
    ? 0
    : Math.min(100, Math.round((meter.currentValue / Math.max(meter.limitValue ?? 1, 1)) * 100))
  const nearLimit = !meter.unlimited && percent >= 90
  return (
    <div>
      <div className="flex items-baseline justify-between gap-2">
        <p className="text-sm font-medium text-text-primary">{meter.name}</p>
        <p className="text-xs text-text-secondary tabular-nums">
          {meter.currentValue} / {meter.unlimited ? 'Unlimited' : meter.limitValue}
        </p>
      </div>
      <div
        className="mt-1.5 h-2 w-full overflow-hidden rounded-full bg-surface-muted"
        role="progressbar"
        aria-valuemin={0}
        aria-valuemax={meter.unlimited ? undefined : (meter.limitValue ?? undefined)}
        aria-valuenow={meter.currentValue}
        aria-label={`${meter.name} usage`}
      >
        <div
          className={`h-full rounded-full ${
            meter.unlimited ? 'bg-brand-orange/40' : nearLimit ? 'bg-amber-500' : 'bg-brand-navy'
          }`}
          style={{ width: `${meter.unlimited ? 100 : percent}%` }}
        />
      </div>
      <p className="mt-1 text-[11px] text-text-muted">
        {meter.unlimited
          ? 'No limit on this plan'
          : `${meter.remaining ?? 0} remaining this period`}
        {meter.periodStart && meter.periodEnd
          ? ` · ${formatDate(meter.periodStart)} to ${formatDate(meter.periodEnd)}`
          : ''}
      </p>
    </div>
  )
}

export function SubscriptionPage() {
  const { user } = useAuth()
  const { push } = useToast()
  const canManage = user?.permissions.includes('TENANT_SETTINGS_MANAGE') ?? false

  const exportMutation = useMutation({
    mutationFn: exportTenantData,
    onSuccess: (blob) => {
      const objectUrl = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = objectUrl
      anchor.download = 'tenant-export.json'
      document.body.appendChild(anchor)
      anchor.click()
      anchor.remove()
      URL.revokeObjectURL(objectUrl)
      push({ tone: 'success', title: 'Tenant data export downloaded.' })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to export tenant data',
        description: apiErrorMessage(error, 'Unable to build the tenant data export.'),
      })
    },
  })

  const subscriptionQuery = useQuery({
    queryKey: ['tenant-subscription'],
    queryFn: fetchTenantSubscription,
    enabled: canManage,
    retry: false,
  })

  if (!canManage) {
    return (
      <Card className="mx-auto max-w-2xl space-y-2" padded={false}>
        <h1 className="text-lg font-semibold text-text-primary">Access denied</h1>
        <p className="text-sm text-text-secondary">
          This area requires the TENANT_SETTINGS_MANAGE permission.
        </p>
      </Card>
    )
  }

  const subscription = subscriptionQuery.data

  return (
    <div className="max-w-4xl mx-auto space-y-4">
      <PageHeader
        title="Subscription &amp; Usage"
        description="Your current plan and how much of each allowance this tenant has used."
      />

      {subscriptionQuery.isLoading && (
        <Card className="text-sm text-text-secondary" padded={false}>
          Loading subscription...
        </Card>
      )}

      {subscriptionQuery.isError && (
        <Card className="space-y-3" padded={false}>
          <p className="text-sm text-red-700">Unable to load the subscription.</p>
          <Button variant="secondary" size="sm" onClick={() => subscriptionQuery.refetch()}>
            Retry
          </Button>
        </Card>
      )}

      {subscription && (
        <>
          <Card className="space-y-4" padded={false}>
            <div className="flex flex-wrap items-start justify-between gap-3 border-b border-border-subtle px-5 py-4">
              <div>
                <p className="text-xs uppercase tracking-wide text-text-muted">Current plan</p>
                <h2 className="mt-1 text-xl font-semibold text-text-primary">
                  {subscription.planName}
                </h2>
                <p className="font-mono text-xs text-text-muted">{subscription.planCode}</p>
              </div>
              <div className="flex flex-col items-end gap-1.5">
                <Badge tone={statusTone(subscription.status)}>{subscription.status}</Badge>
                {subscription.status === 'TRIAL' && (
                  <p className="text-xs text-text-secondary">
                    {subscription.trialDaysRemaining} trial day
                    {subscription.trialDaysRemaining === 1 ? '' : 's'} remaining
                  </p>
                )}
              </div>
            </div>
            <dl className="grid grid-cols-1 gap-3 px-5 pb-5 text-sm sm:grid-cols-3">
              <div>
                <dt className="text-xs text-text-muted">Period start</dt>
                <dd className="text-text-primary">{formatDate(subscription.currentPeriodStart)}</dd>
              </div>
              <div>
                <dt className="text-xs text-text-muted">Period end</dt>
                <dd className="text-text-primary">{formatDate(subscription.currentPeriodEnd)}</dd>
              </div>
              <div>
                <dt className="text-xs text-text-muted">Trial ends</dt>
                <dd className="text-text-primary">
                  {subscription.trialEndsAt
                    ? new Date(subscription.trialEndsAt).toLocaleDateString()
                    : '—'}
                </dd>
              </div>
            </dl>
          </Card>

          <Card className="space-y-5" padded={false}>
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-border-subtle px-5 py-3">
              <div>
                <h2 className="text-base font-semibold text-text-primary">Usage</h2>
                <p className="text-sm text-text-secondary">
                  Live counts against the limits of your current plan.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <Button
                  variant="secondary"
                  size="sm"
                  loading={exportMutation.isPending}
                  onClick={() => exportMutation.mutate()}
                >
                  Download tenant data
                </Button>
              </div>
            </div>
            <div className="space-y-5 px-5 pb-5">
              <p className="text-xs text-text-muted">
                Plan changes are managed by the platform administrator. Contact support to upgrade
                or downgrade.
              </p>
              {subscription.usage.length === 0 && (
                <p className="text-sm text-text-secondary">No usage meters are configured for this plan.</p>
              )}
              {subscription.usage.map((meter) => (
                <UsageBar key={meter.featureCode} meter={meter} />
              ))}
            </div>
          </Card>

          <PlanRequestPanel />
        </>
      )}
    </div>
  )
}
