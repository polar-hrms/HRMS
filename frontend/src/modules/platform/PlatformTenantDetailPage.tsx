import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useParams } from 'react-router-dom'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { isPlatformOwner, isPlatformOperator } from '../../auth/platformRoles'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { formatPlatformDate, formatPlatformDateTime } from './format'
import { stepUpFieldLabel, stepUpPayload, stepUpRequirement } from './stepUp'
import type { PlatformTenantSummary } from '../../types/auth'

interface Usage {
  featureCode: string
  featureName?: string
  currentValue: number
  limitValue: number | null
  unlimited?: boolean
}

interface Subscription {
  subscriptionId: string
  planCode: string
  planName: string
  status: string
  currentPeriodStart: string
  currentPeriodEnd: string
  trialEndsAt: string | null
  trialDaysRemaining: number
  usage: Usage[]
}

interface Offboarding {
  offboardingId: string
  status: string
  reason: string | null
  graceDays: number
  scheduledAt: string | null
  archiveDueAt: string | null
  archivedAt: string | null
  purgedAt: string | null
}

interface Detail {
  tenant: PlatformTenantSummary
  subscription: Subscription
  usage: Usage[]
  offboarding: Offboarding[]
}

interface Plan {
  planId: string
  code: string
  name: string
  active: boolean
}

const STATUS_LABEL: Record<number, string> = { 0: 'Inactive', 1: 'Active', 2: 'Suspended' }

export function PlatformTenantDetailPage() {
  const { tenantId = '' } = useParams()
  const { user } = useAuth()
  const owner = isPlatformOwner(user)
  const operator = isPlatformOperator(user)
  const queryClient = useQueryClient()
  const [targetPlan, setTargetPlan] = useState('')
  const [planReason, setPlanReason] = useState('')
  const [actionError, setActionError] = useState<string | null>(null)
  const [offboardReason, setOffboardReason] = useState('')
  const [offboardGrace, setOffboardGrace] = useState('30')
  const [confirmName, setConfirmName] = useState('')
  const [stepUp, setStepUp] = useState('')
  const [offboardError, setOffboardError] = useState<string | null>(null)

  const detail = useQuery({
    queryKey: ['platform-tenant-360', tenantId],
    queryFn: async () => (await api.get<Detail>(`/platform/tenants/${tenantId}`)).data,
    enabled: operator && tenantId !== '',
    retry: false,
  })
  const history = useQuery({
    queryKey: ['platform-tenant-subscription-history', tenantId],
    queryFn: async () =>
      (await api.get<Array<Record<string, unknown>>>(`/platform/tenants/${tenantId}/subscription/history`)).data,
    enabled: operator && tenantId !== '',
    retry: false,
  })
  const plans = useQuery({
    queryKey: ['platform-plans'],
    queryFn: async () => (await api.get<Plan[]>('/platform/subscription-plans')).data,
    enabled: operator,
    retry: false,
  })

  const stepUpToken = async () => {
    if (!stepUp.trim()) {
      throw new Error(stepUpRequirement(user))
    }
    const response = await api.post<{ stepUpToken: string }>(
      '/auth/step-up',
      stepUpPayload(user, stepUp),
    )
    return response.data.stepUpToken
  }

  const changePlan = useMutation({
    mutationFn: async () => {
      const token = await stepUpToken()
      return api.post(
        `/platform/tenants/${tenantId}/subscription/change`,
        { planCode: targetPlan, reason: planReason.trim() },
        { headers: { 'X-Step-Up-Token': token } },
      )
    },
    onSuccess: async () => {
      setActionError(null)
      setTargetPlan('')
      setPlanReason('')
      setStepUp('')
      await queryClient.invalidateQueries({ queryKey: ['platform-tenant-360', tenantId] })
      await queryClient.invalidateQueries({ queryKey: ['platform-tenant-subscription-history', tenantId] })
    },
    onError: (err) => setActionError(apiErrorMessage(err, 'Unable to change the plan.')),
  })

  const scheduleOffboard = useMutation({
    mutationFn: async () => {
      const token = await stepUpToken()
      return api.post(
        `/platform/tenants/${tenantId}/offboard`,
        { reason: offboardReason.trim(), graceDays: Number(offboardGrace) },
        { headers: { 'X-Step-Up-Token': token } },
      )
    },
    onSuccess: async () => {
      setOffboardReason('')
      setConfirmName('')
      setStepUp('')
      setOffboardError(null)
      await queryClient.invalidateQueries({ queryKey: ['platform-tenant-360', tenantId] })
    },
    onError: (err) => setOffboardError(apiErrorMessage(err, 'Unable to schedule offboarding.')),
  })

  const archive = useMutation({
    mutationFn: async () => {
      const token = await stepUpToken()
      return api.post(`/platform/tenants/${tenantId}/offboarding/archive`, {}, {
        headers: { 'X-Step-Up-Token': token },
      })
    },
    onSuccess: async () => {
      setOffboardError(null)
      await queryClient.invalidateQueries({ queryKey: ['platform-tenant-360', tenantId] })
    },
    onError: (err) => setOffboardError(apiErrorMessage(err, 'Unable to archive the tenant.')),
  })

  const purge = useMutation({
    mutationFn: async () => {
      const token = await stepUpToken()
      return api.post(`/platform/tenants/${tenantId}/offboarding/purge`, {}, {
        headers: { 'X-Step-Up-Token': token },
      })
    },
    onSuccess: async () => {
      setOffboardError(null)
      await queryClient.invalidateQueries({ queryKey: ['platform-tenant-360', tenantId] })
    },
    onError: (err) => setOffboardError(apiErrorMessage(err, 'Unable to purge the tenant.')),
  })

  if (!operator) {
    return <p className="text-sm text-red-700">This area requires a platform operator role.</p>
  }

  const data = detail.data
  const usage = data?.subscription.usage ?? data?.usage ?? []
  const activeOffboarding = data?.offboarding?.find((item) => !['COMPLETED', 'PURGED', 'CANCELLED'].includes(item.status))

  return (
    <div className="space-y-4">
      <PageHeader
        title={data ? data.tenant.displayName : 'Tenant 360'}
        description="Metadata only: profile, plan, usage, offboarding and history. No employee HR content."
        actions={
          <Link to="/dashboard/platform/tenants" className="text-sm font-medium text-brand-navy hover:underline">
            Back to tenants
          </Link>
        }
      />
      {detail.isLoading && <Card>Loading tenant 360…</Card>}
      {detail.isError && (
        <p role="alert" className="rounded-lg bg-red-50 p-4 text-sm text-red-800">
          Unable to load this tenant.
        </p>
      )}
      {data && (
        <>
          <Card>
            <h2 className="text-base font-semibold text-text-primary">Tenant profile</h2>
            <dl className="mt-3 grid grid-cols-1 gap-3 text-sm sm:grid-cols-2 lg:grid-cols-3">
              <div>
                <dt className="text-text-muted">Slug</dt>
                <dd className="font-mono text-text-primary">{data.tenant.slug}</dd>
              </div>
              <div>
                <dt className="text-text-muted">Business email</dt>
                <dd className="text-text-primary">{data.tenant.businessEmail}</dd>
              </div>
              <div>
                <dt className="text-text-muted">Status</dt>
                <dd>
                  <Badge tone={data.tenant.status === 1 ? 'success' : data.tenant.status === 2 ? 'error' : 'neutral'}>
                    {STATUS_LABEL[data.tenant.status] ?? 'Unknown'}
                  </Badge>
                </dd>
              </div>
              <div>
                <dt className="text-text-muted">Created</dt>
                <dd className="text-text-primary">{formatPlatformDate(data.tenant.createdAt)}</dd>
              </div>
              <div>
                <dt className="text-text-muted">Onboarding</dt>
                <dd className="text-text-primary">{data.tenant.onboardingStatus ?? '—'}</dd>
              </div>
              <div>
                <dt className="text-text-muted">Tenant ID</dt>
                <dd className="break-all font-mono text-xs text-text-primary">{data.tenant.tenantId}</dd>
              </div>
            </dl>
          </Card>

          <Card>
            <h2 className="text-base font-semibold text-text-primary">Commercial</h2>
            <div className="mt-2 flex flex-wrap items-center gap-3 text-sm">
              <Badge tone="neutral">{data.subscription.planCode}</Badge>
              <span className="text-text-secondary">{data.subscription.planName}</span>
              <Badge tone={data.subscription.status === 'PAST_DUE' ? 'error' : 'success'}>
                {data.subscription.status}
              </Badge>
              <span className="text-text-secondary">
                Period {formatPlatformDate(data.subscription.currentPeriodStart)} –{' '}
                {formatPlatformDate(data.subscription.currentPeriodEnd)}
              </span>
              {data.subscription.trialEndsAt && (
                <span className="text-text-secondary">
                  Trial ends {formatPlatformDate(data.subscription.trialEndsAt)} (
                  {data.subscription.trialDaysRemaining} days left)
                </span>
              )}
            </div>
            <div className="mt-4 space-y-2">
              {usage.map((meter) => {
                const limit = meter.limitValue
                const pct = limit && limit > 0 ? Math.min(100, Math.round((meter.currentValue / limit) * 100)) : 0
                return (
                  <div key={meter.featureCode}>
                    <div className="flex justify-between text-xs text-text-secondary">
                      <span>
                        {meter.featureName ?? meter.featureCode}
                      </span>
                      <span>
                        {meter.currentValue} / {meter.unlimited || limit == null ? 'Unlimited' : limit}
                      </span>
                    </div>
                    <div className="mt-1 h-2 rounded-full bg-surface-muted">
                      <div
                        className={`h-2 rounded-full ${pct >= 80 ? 'bg-red-500' : 'bg-brand-navy'}`}
                        style={{ width: `${limit == null ? 10 : pct}%` }}
                      />
                    </div>
                  </div>
                )
              })}
            </div>

            {owner && (
              <div className="mt-5 border-t border-border-subtle pt-4">
                <h3 className="text-sm font-semibold text-text-primary">Change plan</h3>
                <div className="mt-2 grid grid-cols-1 gap-3 sm:grid-cols-3">
                  <label className="text-sm font-medium text-text-secondary">
                    Target plan
                    <select
                      aria-label="Target plan"
                      value={targetPlan}
                      onChange={(event) => setTargetPlan(event.target.value)}
                      className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                    >
                      <option value="">Select a plan</option>
                      {(plans.data ?? [])
                        .filter((plan) => plan.active)
                        .map((plan) => (
                          <option key={plan.planId} value={plan.code}>
                            {plan.name} ({plan.code})
                          </option>
                        ))}
                    </select>
                  </label>
                  <label className="text-sm font-medium text-text-secondary">
                    Reason
                    <input
                      aria-label="Plan change reason"
                      value={planReason}
                      onChange={(event) => setPlanReason(event.target.value)}
                      className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                    />
                  </label>
                  <label className="text-sm font-medium text-text-secondary">
                    {stepUpFieldLabel(user)}
                    <input
                      aria-label={
                        user?.mfaEnabled === false
                          ? 'Plan change step-up password'
                          : 'Plan change step-up code'
                      }
                      type={user?.mfaEnabled === false ? 'password' : 'text'}
                      autoComplete={user?.mfaEnabled === false ? 'current-password' : 'one-time-code'}
                      value={stepUp}
                      onChange={(event) => setStepUp(event.target.value)}
                      className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                    />
                  </label>
                </div>
                {actionError && (
                  <p role="alert" className="mt-2 text-sm text-red-700">
                    {actionError}
                  </p>
                )}
                <Button
                  className="mt-3"
                  disabled={!targetPlan || !planReason.trim() || !stepUp.trim()}
                  loading={changePlan.isPending}
                  onClick={() => changePlan.mutate()}
                >
                  Change plan
                </Button>
              </div>
            )}
          </Card>

          <Card>
            <h2 className="text-base font-semibold text-text-primary">Plan history</h2>
            <ul className="mt-2 divide-y divide-border-subtle text-sm">
              {(history.data ?? []).map((row) => (
                <li key={String(row.historyId)} className="py-2">
                  <span className="font-medium text-text-primary">
                    {String(row.fromPlanCode ?? '—')} → {String(row.toPlanCode ?? '—')}
                  </span>
                  <span className="ml-2 text-text-secondary">
                    {String(row.toStatus ?? '')} {row.reason ? `· ${String(row.reason)}` : ''}
                  </span>
                  <span className="block text-xs text-text-muted">
                    {row.changedAt ? formatPlatformDateTime(String(row.changedAt)) : ''}
                  </span>
                </li>
              ))}
            </ul>
          </Card>

          <Card>
            <h2 className="text-base font-semibold text-text-primary">Offboarding</h2>
            {(data.offboarding ?? []).length === 0 ? (
              <p className="mt-2 text-sm text-text-secondary">No offboarding requests recorded.</p>
            ) : (
              <ul className="mt-2 divide-y divide-border-subtle text-sm">
                {data.offboarding.map((item) => (
                  <li key={item.offboardingId} className="py-2">
                    <div className="flex flex-wrap items-center gap-2">
                      <Badge tone={item.status === 'PURGED' ? 'error' : 'warning'}>{item.status}</Badge>
                      <span className="text-text-secondary">
                        {item.reason} · grace {item.graceDays} days
                      </span>
                    </div>
                    <p className="mt-1 text-xs text-text-muted">
                      Scheduled {item.scheduledAt ? formatPlatformDateTime(item.scheduledAt) : '—'} · Archive due{' '}
                      {item.archiveDueAt ? formatPlatformDateTime(item.archiveDueAt) : '—'} · Archived{' '}
                      {item.archivedAt ? formatPlatformDateTime(item.archivedAt) : '—'} · Purged{' '}
                      {item.purgedAt ? formatPlatformDateTime(item.purgedAt) : '—'}
                    </p>
                  </li>
                ))}
              </ul>
            )}

            {owner && (
              <div className="mt-4 border-t border-border-subtle pt-4">
                <h3 className="text-sm font-semibold text-text-primary">Schedule offboarding</h3>
                <p className="mt-1 text-sm text-text-secondary">
                  The tenant keeps access during the grace period so it can export its own data. After the grace
                  period it is suspended.
                </p>
                <div className="mt-2 grid grid-cols-1 gap-3 sm:grid-cols-3">
                  <label className="text-sm font-medium text-text-secondary">
                    Reason
                    <input
                      aria-label="Offboarding reason"
                      value={offboardReason}
                      onChange={(event) => setOffboardReason(event.target.value)}
                      className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                    />
                  </label>
                  <label className="text-sm font-medium text-text-secondary">
                    Grace days
                    <input
                      type="number"
                      min={1}
                      max={365}
                      aria-label="Offboarding grace days"
                      value={offboardGrace}
                      onChange={(event) => setOffboardGrace(event.target.value)}
                      className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                    />
                  </label>
                  <label className="text-sm font-medium text-text-secondary">
                    Type tenant name to confirm
                    <input
                      aria-label="Type tenant name to confirm"
                      value={confirmName}
                      onChange={(event) => setConfirmName(event.target.value)}
                      className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                    />
                  </label>
                  <label className="text-sm font-medium text-text-secondary">
                    {stepUpFieldLabel(user)}
                    <input
                      aria-label={
                        user?.mfaEnabled === false
                          ? 'Offboarding step-up password'
                          : 'Offboarding step-up code'
                      }
                      type={user?.mfaEnabled === false ? 'password' : 'text'}
                      autoComplete={user?.mfaEnabled === false ? 'current-password' : 'one-time-code'}
                      value={stepUp}
                      onChange={(event) => setStepUp(event.target.value)}
                      className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                    />
                  </label>
                </div>
                {offboardError && (
                  <p role="alert" className="mt-2 text-sm text-red-700">
                    {offboardError}
                  </p>
                )}
                <div className="mt-3 flex flex-wrap gap-2">
                  <Button
                    disabled={
                      !offboardReason.trim() ||
                      confirmName.trim() !== data.tenant.displayName ||
                      !stepUp.trim()
                    }
                    loading={scheduleOffboard.isPending}
                    onClick={() => scheduleOffboard.mutate()}
                  >
                    Confirm offboarding
                  </Button>
                  {activeOffboarding && (
                    <>
                      <Button
                        variant="secondary"
                        disabled={!stepUp.trim()}
                        loading={archive.isPending}
                        onClick={() => {
                          if (window.confirm('Archive this tenant now? This locks its data until purge.')) {
                            archive.mutate()
                          }
                        }}
                      >
                        Archive when due
                      </Button>
                      <Button
                        variant="destructive"
                        disabled={!stepUp.trim() || confirmName.trim() !== data.tenant.displayName}
                        loading={purge.isPending}
                        onClick={() => {
                          if (window.confirm('Purge this tenant permanently? This cannot be undone.')) {
                            purge.mutate()
                          }
                        }}
                      >
                        Purge when enabled
                      </Button>
                    </>
                  )}
                </div>
              </div>
            )}
          </Card>
        </>
      )}
    </div>
  )
}
