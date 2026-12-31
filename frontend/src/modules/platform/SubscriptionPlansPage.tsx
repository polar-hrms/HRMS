import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useToast } from '../../components/ui/toastContext'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { TextAreaField, TextField } from '../../components/FormFields'
import { fetchFeatures, fetchPlans, type Feature, type SubscriptionPlan } from './api'

const currencyFormatter = new Intl.NumberFormat('en-IN', {
  style: 'currency',
  currency: 'INR',
  maximumFractionDigits: 0,
})

function defaultLimits(plan: SubscriptionPlan | undefined): Record<string, string> {
  if (!plan) {
    return {}
  }
  const limits: Record<string, string> = {}
  for (const feature of plan.features) {
    limits[feature.featureCode] = feature.unlimited ? '' : String(feature.limitValue ?? '')
  }
  return limits
}

function invalidLimit(value: string): boolean {
  const trimmed = value.trim()
  return trimmed !== '' && (Number.isNaN(Number(trimmed)) || Number(trimmed) < 0)
}

function planPayload(plan: SubscriptionPlan, limits: Record<string, string>) {
  const featureLimits: Record<string, number | null> = {}
  for (const feature of plan.features) {
    const raw = limits[feature.featureCode] ?? ''
    featureLimits[feature.featureCode] = raw.trim() === '' ? null : Number(raw)
  }
  return {
    code: plan.code,
    name: plan.name,
    description: plan.description,
    monthlyPrice: plan.monthlyPrice,
    annualPrice: plan.annualPrice,
    currencyCode: plan.currencyCode,
    trialDays: plan.trialDays,
    publicPlan: plan.publicPlan,
    sortOrder: plan.sortOrder,
    active: plan.active,
    featureLimits,
  }
}

function CreatePlanModal({
  open,
  features,
  onClose,
}: {
  open: boolean
  features: Feature[]
  onClose: () => void
}) {
  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [monthlyPrice, setMonthlyPrice] = useState('0')
  const [annualPrice, setAnnualPrice] = useState('0')
  const [trialDays, setTrialDays] = useState('14')
  const [limits, setLimits] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const queryClient = useQueryClient()
  const { push } = useToast()

  const createMutation = useMutation({
    mutationFn: async () => {
      const featureLimits: Record<string, number | null> = {}
      for (const feature of features) {
        const raw = limits[feature.featureCode] ?? ''
        featureLimits[feature.featureCode] = raw.trim() === '' ? null : Number(raw)
      }
      const response = await api.post<SubscriptionPlan>('/platform/subscription-plans', {
        code: code.trim().toUpperCase(),
        name: name.trim(),
        description: description.trim() || null,
        monthlyPrice: Number(monthlyPrice),
        annualPrice: Number(annualPrice),
        currencyCode: 'INR',
        trialDays: Number(trialDays),
        sortOrder: 100,
        publicPlan: true,
        active: true,
        featureLimits,
      })
      return response.data
    },
    onSuccess: (plan) => {
      void queryClient.invalidateQueries({ queryKey: ['platform-plans'] })
      push({ tone: 'success', title: 'Plan created', description: `${plan.name} is available to assign to tenants.` })
      onClose()
    },
    onError: (mutationError) => {
      setError(apiErrorMessage(mutationError, 'Unable to create the plan.'))
    },
  })

  const submit = () => {
    const nextErrors: Record<string, string> = {}
    if (!/^[A-Za-z0-9_]+$/.test(code.trim())) {
      nextErrors.code = 'Code may contain letters, digits and underscores.'
    }
    if (!name.trim()) {
      nextErrors.name = 'Enter the plan name.'
    }
    if (Number.isNaN(Number(monthlyPrice)) || Number(monthlyPrice) < 0) {
      nextErrors.monthlyPrice = 'Monthly price must be zero or more.'
    }
    if (Number.isNaN(Number(annualPrice)) || Number(annualPrice) < 0) {
      nextErrors.annualPrice = 'Annual price must be zero or more.'
    }
    if (!Number.isInteger(Number(trialDays)) || Number(trialDays) < 0) {
      nextErrors.trialDays = 'Trial days must be a whole number, zero or more.'
    }
    const badLimit = features.some((feature) => invalidLimit(limits[feature.featureCode] ?? ''))
    if (badLimit) {
      nextErrors.limits = 'Limits must be blank (unlimited) or a whole number of zero or more.'
    }
    setFieldErrors(nextErrors)
    setError(null)
    if (Object.keys(nextErrors).length === 0) {
      createMutation.mutate()
    }
  }

  return (
    <Modal
      open={open}
      title="Create subscription plan"
      description="Plans define what tenants on the plan can use. A blank feature limit means unlimited."
      onClose={onClose}
      size="xl"
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button onClick={submit} loading={createMutation.isPending}>
            Create plan
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        {error && (
          <p role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
            {error}
          </p>
        )}
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField
            label="Plan code"
            name="newPlanCode"
            maxLength={40}
            value={code}
            error={fieldErrors.code}
            hint="For example GROWTH. Codes cannot change later."
            onChange={(event) => setCode(event.target.value.toUpperCase())}
          />
          <TextField
            label="Plan name"
            name="newPlanName"
            value={name}
            error={fieldErrors.name}
            onChange={(event) => setName(event.target.value)}
          />
          <TextField
            label="Monthly price (INR)"
            name="newPlanMonthlyPrice"
            type="number"
            min={0}
            value={monthlyPrice}
            error={fieldErrors.monthlyPrice}
            onChange={(event) => setMonthlyPrice(event.target.value)}
          />
          <TextField
            label="Annual price (INR)"
            name="newPlanAnnualPrice"
            type="number"
            min={0}
            value={annualPrice}
            error={fieldErrors.annualPrice}
            onChange={(event) => setAnnualPrice(event.target.value)}
          />
          <TextField
            label="Trial days"
            name="newPlanTrialDays"
            type="number"
            min={0}
            value={trialDays}
            error={fieldErrors.trialDays}
            onChange={(event) => setTrialDays(event.target.value)}
          />
        </div>
        <TextAreaField
          label="Description"
          name="newPlanDescription"
          value={description}
          maxLength={255}
          onChange={setDescription}
        />

        <fieldset className="space-y-3">
          <legend className="text-sm font-medium text-text-secondary">Feature limits</legend>
          <p className="text-xs text-text-muted">Leave blank for unlimited.</p>
          {fieldErrors.limits && (
            <p role="alert" className="text-sm text-red-600">
              {fieldErrors.limits}
            </p>
          )}
          <div className="grid gap-3 sm:grid-cols-2">
            {features.map((feature) => (
              <TextField
                key={feature.featureCode}
                label={feature.name}
                name={`newPlanLimit-${feature.featureCode}`}
                type="number"
                min={0}
                placeholder="Unlimited"
                hint={feature.defaultLimit === null ? 'Global default: unlimited' : `Global default: ${feature.defaultLimit}`}
                value={limits[feature.featureCode] ?? ''}
                error={
                  invalidLimit(limits[feature.featureCode] ?? '')
                    ? 'Enter a whole number or leave blank.'
                    : undefined
                }
                onChange={(event) =>
                  setLimits((current) => ({ ...current, [feature.featureCode]: event.target.value }))
                }
              />
            ))}
          </div>
        </fieldset>
      </div>
    </Modal>
  )
}

export function SubscriptionPlansPage() {
  const queryClient = useQueryClient()
  const [selectedPlanId, setSelectedPlanId] = useState<string | null>(null)
  // The edited matrix is keyed by plan so switching cards discards unsaved
  // edits instead of leaking them into the next plan.
  const [draft, setDraft] = useState<{ planId: string; limits: Record<string, string> } | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [createOpen, setCreateOpen] = useState(false)
  const { push } = useToast()

  const plansQuery = useQuery({ queryKey: ['platform-plans'], queryFn: fetchPlans })
  const featuresQuery = useQuery({ queryKey: ['platform-features'], queryFn: fetchFeatures })

  const plans = plansQuery.data ?? []
  const selectedPlan = plans.find((plan) => plan.planId === selectedPlanId) ?? plans[0]
  const limits =
    draft && selectedPlan && draft.planId === selectedPlan.planId
      ? draft.limits
      : defaultLimits(selectedPlan)

  const saveMutation = useMutation({
    mutationFn: async () => {
      if (!selectedPlan) {
        return undefined
      }
      const response = await api.put<SubscriptionPlan>(
        `/platform/subscription-plans/${selectedPlan.planId}`,
        planPayload(selectedPlan, limits),
      )
      return response.data
    },
    onSuccess: (updated) => {
      if (updated) {
        push({
          tone: 'success',
          title: 'Plan limits saved',
          description: `${updated.name} limits apply to every tenant on the plan.`,
        })
      }
      setDraft(null)
      setError(null)
      void queryClient.invalidateQueries({ queryKey: ['platform-plans'] })
    },
    onError: (mutationError) => {
      setError(apiErrorMessage(mutationError, 'Unable to save the plan limits.'))
    },
  })

  const invalidPlanLimit = Object.values(limits).some(invalidLimit)

  const selectPlan = (planId: string) => {
    setSelectedPlanId(planId)
    setDraft(null)
    setError(null)
  }

  const updateLimit = (featureCode: string, value: string) => {
    if (!selectedPlan) {
      return
    }
    setDraft({ planId: selectedPlan.planId, limits: { ...limits, [featureCode]: value } })
  }

  return (
    <div className="space-y-4">
      <PageHeader
        title="Subscription Plans"
        description="Plan catalog and per-feature limit matrix. Leave a limit blank for unlimited."
        actions={
          <Button onClick={() => setCreateOpen(true)}>
            <Plus className="h-4 w-4" aria-hidden="true" />
            Create plan
          </Button>
        }
      />

      {plansQuery.isLoading && (
        <Card className="text-sm text-text-secondary" padded={false}>
          Loading plans...
        </Card>
      )}

      {plansQuery.isError && (
        <Card className="space-y-3" padded={false}>
          <p className="text-sm text-red-700">Unable to load subscription plans.</p>
          <Button variant="secondary" size="sm" onClick={() => plansQuery.refetch()}>
            Retry
          </Button>
        </Card>
      )}

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        {plans.map((plan) => {
          const selected = selectedPlan?.planId === plan.planId
          return (
            <Card
              key={plan.planId}
              as="button"
              type="button"
              padded={false}
              onClick={() => selectPlan(plan.planId)}
              aria-pressed={selected}
              className={`p-4 text-left transition-colors ${
                selected
                  ? 'border-brand-navy bg-brand-navy/5 ring-1 ring-brand-navy/30'
                  : 'hover:bg-surface-hover'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="text-sm font-semibold text-text-primary">{plan.name}</span>
                <Badge tone={plan.active ? 'success' : 'neutral'}>
                  {plan.active ? 'Active' : 'Inactive'}
                </Badge>
              </div>
              <p className="mt-0.5 font-mono text-[11px] text-text-muted">{plan.code}</p>
              <p className="mt-3 text-lg font-semibold text-text-primary">
                {currencyFormatter.format(plan.monthlyPrice)}
                <span className="text-xs font-normal text-text-secondary"> / month</span>
              </p>
              <p className="mt-1 text-xs text-text-secondary">
                {plan.trialDays} day trial · {plan.features.length} features
              </p>
            </Card>
          )
        })}
      </div>

      {selectedPlan && (
        <Card className="space-y-4" padded={false}>
          <div className="border-b border-border-subtle px-5 py-3">
            <h2 className="text-base font-semibold text-text-primary">
              Feature limits · {selectedPlan.name}
            </h2>
            <p className="mt-0.5 text-sm text-text-secondary">
              Blank means unlimited. Limits apply to every tenant on this plan.
            </p>
          </div>
          <div className="px-5 pb-5">
            {error && (
              <div role="alert" className="mb-3 rounded-lg border border-red-200 bg-red-50 p-3">
                <p className="text-sm text-red-800">{error}</p>
              </div>
            )}
            <fieldset className="space-y-4">
              <legend className="sr-only">Feature limit matrix for {selectedPlan.name}</legend>
              <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
                {selectedPlan.features.map((feature) => {
                  const defaultFeature = featuresQuery.data?.find(
                    (candidate) => candidate.featureCode === feature.featureCode,
                  )
                  const value = limits[feature.featureCode] ?? ''
                  return (
                    <div key={feature.featureCode} className="rounded-lg border border-border-subtle p-3">
                      <TextField
                        label={feature.name}
                        name={`limit-${feature.featureCode}`}
                        type="number"
                        min={0}
                        placeholder="Unlimited"
                        value={value}
                        error={invalidLimit(value) ? 'Enter a whole number or leave blank.' : undefined}
                        hint={`${feature.featureCode} · global default ${
                          defaultFeature?.defaultLimit ?? 'unlimited'
                        }`}
                        onChange={(event) => updateLimit(feature.featureCode, event.target.value)}
                      />
                    </div>
                  )
                })}
              </div>
            </fieldset>
            <div className="mt-4 flex items-center justify-end gap-2">
              <Button
                onClick={() => saveMutation.mutate()}
                loading={saveMutation.isPending}
                disabled={invalidPlanLimit}
              >
                Save limits
              </Button>
            </div>
          </div>
        </Card>
      )}

      <CreatePlanModal
        open={createOpen}
        features={featuresQuery.data ?? []}
        onClose={() => setCreateOpen(false)}
      />
    </div>
  )
}
