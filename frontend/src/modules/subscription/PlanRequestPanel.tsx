import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import {
  createTenantPlanRequest,
  fetchTenantPlanRequests,
  fetchTenantPlans,
  type SubscriptionPlan,
} from '../platform/api'

function formatPrice(plan: SubscriptionPlan, amount: number): string {
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: plan.currencyCode || 'INR',
    maximumFractionDigits: 0,
  }).format(amount)
}

function formatDate(value: string | null): string {
  if (!value) {
    return '—'
  }
  return new Date(value).toLocaleDateString('en-IN', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  })
}

/**
 * Task 2: tenant administrators choose a paid plan and send a request to the
 * platform team. The Free plan is trial-only and is not offered here.
 */
export function PlanRequestPanel() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canManage = user?.permissions.includes('TENANT_SETTINGS_MANAGE') ?? false
  const [selectedCode, setSelectedCode] = useState('')
  const [note, setNote] = useState('')

  const plansQuery = useQuery({
    queryKey: ['tenant-paid-plans'],
    queryFn: fetchTenantPlans,
    enabled: canManage,
    retry: false,
  })
  const requestsQuery = useQuery({
    queryKey: ['tenant-subscription-requests'],
    queryFn: fetchTenantPlanRequests,
    enabled: canManage,
    retry: false,
  })

  const requestMutation = useMutation({
    mutationFn: () => createTenantPlanRequest(selectedCode, note),
    onSuccess: (created) => {
      setNote('')
      setSelectedCode('')
      push({
        tone: 'success',
        title: 'Plan request sent',
        description: `${created.planName ?? created.planCode ?? 'The plan'} is now waiting for platform approval.`,
      })
      void queryClient.invalidateQueries({ queryKey: ['tenant-subscription-requests'] })
      void queryClient.invalidateQueries({ queryKey: ['tenant-subscription-status'] })
      void queryClient.invalidateQueries({ queryKey: ['tenant-subscription'] })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to send the plan request',
        description: apiErrorMessage(error, 'Unable to send the plan request.'),
      })
    },
  })

  if (!canManage) {
    return null
  }

  const plans = plansQuery.data ?? []
  const requests = requestsQuery.data ?? []
  const pending = requests.find((request) => request.status === 'PENDING')
  const history = requests.filter((request) => request.status !== 'PENDING')

  return (
    <Card className="space-y-4">
      <div>
        <h2 className="text-base font-semibold text-text-primary">Choose a paid plan</h2>
        <p className="mt-1 text-sm text-text-secondary">
          Select a plan and send a request. A platform billing operator activates it after
          offline payment. The Free plan is for the trial only.
        </p>
      </div>

      {plansQuery.isLoading && (
        <p className="text-sm text-text-secondary">Loading plans…</p>
      )}
      {plansQuery.isError && (
        <p className="text-sm text-red-700" role="alert">
          Unable to load the paid plans.
        </p>
      )}

      {pending ? (
        <div
          className="rounded-lg border border-amber-300 bg-amber-50 p-4"
          role="status"
          aria-label="Pending plan request"
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-sm font-medium text-amber-900">
              Request pending approval: {pending.planName ?? pending.planCode}
            </p>
            <Badge tone="warning">PENDING</Badge>
          </div>
          <p className="mt-1 text-xs text-amber-800">
            Sent {formatDate(pending.createdAt)}
            {pending.note ? ` · ${pending.note}` : ''}
          </p>
          <p className="mt-2 text-sm text-amber-900">
            Platform billing will activate the plan after offline payment is confirmed.
          </p>
        </div>
      ) : (
        <>
          {plans.length > 0 && (
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
              {plans.map((plan) => (
                <button
                  key={plan.planId}
                  type="button"
                  onClick={() => setSelectedCode(plan.code)}
                  aria-pressed={selectedCode === plan.code}
                  className={`rounded-lg border p-4 text-left transition-colors motion-reduce:transition-none ${
                    selectedCode === plan.code
                      ? 'border-brand-navy bg-brand-navy/5 ring-2 ring-brand-navy/30'
                      : 'border-border-subtle hover:border-brand-navy/60'
                  }`}
                >
                  <p className="text-sm font-semibold text-text-primary">{plan.name}</p>
                  <p className="mt-1 font-mono text-xs text-text-muted">{plan.code}</p>
                  {plan.description && (
                    <p className="mt-2 text-xs text-text-secondary">{plan.description}</p>
                  )}
                  <p className="mt-3 text-sm font-semibold text-text-primary">
                    {formatPrice(plan, plan.monthlyPrice)} / month
                  </p>
                  <p className="text-xs text-text-muted">
                    {formatPrice(plan, plan.annualPrice)} / year
                  </p>
                  {plan.features.length > 0 && (
                    <ul className="mt-2 space-y-0.5 text-[11px] text-text-secondary">
                      {plan.features.slice(0, 4).map((feature) => (
                        <li key={feature.featureCode}>
                          {feature.name}: {feature.unlimited ? 'Unlimited' : feature.limitValue}
                        </li>
                      ))}
                    </ul>
                  )}
                </button>
              ))}
            </div>
          )}

          {plansQuery.isSuccess && plans.length === 0 && (
            <p className="text-sm text-text-secondary">
              No paid plans are available right now. Contact support.
            </p>
          )}

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <label className="space-y-1 text-sm">
              <span className="block text-xs font-medium text-text-secondary">Paid plan</span>
              <select
                aria-label="Paid plan"
                value={selectedCode}
                onChange={(event) => setSelectedCode(event.target.value)}
                className="w-full rounded-md border border-border-subtle bg-surface px-3 py-2 text-sm text-text-primary"
              >
                <option value="">Select a plan</option>
                {plans.map((plan) => (
                  <option key={plan.planId} value={plan.code}>
                    {plan.name} ({formatPrice(plan, plan.monthlyPrice)} / month)
                  </option>
                ))}
              </select>
            </label>
            <label className="space-y-1 text-sm sm:col-span-2">
              <span className="block text-xs font-medium text-text-secondary">
                Request note (optional)
              </span>
              <textarea
                aria-label="Request note (optional)"
                value={note}
                onChange={(event) => setNote(event.target.value)}
                rows={2}
                maxLength={500}
                className="w-full rounded-md border border-border-subtle bg-surface px-3 py-2 text-sm text-text-primary"
                placeholder="Tell the platform billing team about your team size or needs."
              />
            </label>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <Button
              onClick={() => requestMutation.mutate()}
              disabled={!selectedCode || requestMutation.isPending}
            >
              {requestMutation.isPending ? 'Sending request…' : 'Send plan request'}
            </Button>
            <p className="text-xs text-text-muted">
              Offline payment only. No payment gateway, invoice or GST is generated yet.
            </p>
          </div>
        </>
      )}

      {history.length > 0 && (
        <div className="space-y-2 border-t border-border-subtle pt-3">
          <h3 className="text-sm font-semibold text-text-primary">Request history</h3>
          <ul className="space-y-2">
            {history.map((request) => (
              <li
                key={request.requestId}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-surface-muted px-3 py-2 text-sm"
              >
                <div>
                  <p className="font-medium text-text-primary">
                    {request.planName ?? request.planCode}
                  </p>
                  <p className="text-xs text-text-secondary">
                    {formatDate(request.createdAt)}
                    {request.decisionNote ? ` · ${request.decisionNote}` : ''}
                  </p>
                </div>
                <Badge tone={request.status === 'APPROVED' ? 'success' : 'neutral'}>
                  {request.status}
                </Badge>
              </li>
            ))}
          </ul>
        </div>
      )}
    </Card>
  )
}
