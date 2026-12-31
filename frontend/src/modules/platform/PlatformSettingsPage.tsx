import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { isPlatformOwner } from '../../auth/platformRoles'
import { stepUpFieldLabel, stepUpPayload } from './stepUp'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { useToast } from '../../components/ui/toastContext'

interface SettingsResponse {
  values: Record<string, unknown>
  secretStatus: Record<string, string>
  allowlistedKeys: string[]
  legalNotice: string
}

const LABELS: Record<string, string> = {
  'org.default.country': 'Default country code',
  'org.default.timezone': 'Default timezone',
  'org.default.date_format': 'Default date format',
  'org.default.currency': 'Default currency code',
  'org.default.week_start': 'Default week start (1=Monday)',
  'org.default.financial_year_start_month': 'Financial year start month',
  'org.default.default_working_days': 'Default working days per week',
  'subscription.default_plan_code': 'Default plan code',
  'subscription.trial_days': 'Default trial days',
  'registration.open': 'Registration open',
  'branding.platform_name': 'Platform name',
  'branding.support_email': 'Support email',
  'support.sender_name': 'Support sender name',
  'maintenance.mode': 'Maintenance mode',
  'maintenance.banner': 'Maintenance banner',
  'compliance.breach_board_notification_hours': 'Breach board notification clock (hours)',
  'compliance.breach_detailed_report_days': 'Detailed breach report clock (days)',
  'compliance.log_retention_years': 'Audit log retention floor (years)',
  'compliance.clock_source': 'Compliance clock source',
  'security.ip_allowlist_enabled': 'Restrict platform console by IP allowlist',
  'security.ip_allowlist': 'Allowed IPs or CIDRs (comma-separated; empty means no restriction)',
}

const GROUPS: Array<{ title: string; keys: string[] }> = [
  {
    title: 'Registration and tenant defaults',
    keys: [
      'registration.open',
      'org.default.country',
      'org.default.timezone',
      'org.default.date_format',
      'org.default.currency',
      'org.default.week_start',
      'org.default.financial_year_start_month',
      'org.default.default_working_days',
      'subscription.default_plan_code',
      'subscription.trial_days',
    ],
  },
  {
    title: 'Branding, support and maintenance',
    keys: [
      'branding.platform_name',
      'branding.support_email',
      'support.sender_name',
      'maintenance.mode',
      'maintenance.banner',
    ],
  },
  {
    title: 'Platform access security',
    keys: ['security.ip_allowlist_enabled', 'security.ip_allowlist'],
  },
  {
    title: 'Compliance clocks (pending legal review)',
    keys: [
      'compliance.breach_board_notification_hours',
      'compliance.breach_detailed_report_days',
      'compliance.log_retention_years',
      'compliance.clock_source',
    ],
  },
]

export function PlatformSettingsPage() {
  const { user } = useAuth()
  const owner = isPlatformOwner(user)
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [draft, setDraft] = useState<Record<string, string | boolean>>({})
  const [stepUpCode, setStepUpCode] = useState('')
  const [error, setError] = useState<string | null>(null)

  const query = useQuery({
    queryKey: ['platform-settings'],
    queryFn: async () => (await api.get<SettingsResponse>('/platform/settings')).data,
    retry: false,
  })

  const valueFor = (key: string): string | boolean => {
    if (key in draft) {
      return draft[key] ?? ''
    }
    const raw = query.data?.values[key]
    return typeof raw === 'boolean' ? raw : String(raw ?? '')
  }

  const saveMutation = useMutation({
    mutationFn: async () => {
      const values: Record<string, unknown> = {}
      for (const key of query.data?.allowlistedKeys ?? []) {
        const raw = valueFor(key)
        if (typeof raw === 'boolean') {
          values[key] = raw
        } else if (raw !== undefined && raw !== '') {
          const asNumber = Number(raw)
          values[key] =
            /^(org\.default\.(week_start|financial_year_start_month|default_working_days)|subscription\.trial_days|compliance\..*_(hours|days|years))$/.test(key) &&
            Number.isFinite(asNumber)
              ? asNumber
              : raw
        }
      }
      const step = await api.post<{ stepUpToken: string }>(
        '/auth/step-up',
        stepUpPayload(user, stepUpCode),
      )
      return api.put<SettingsResponse>(
        '/platform/settings',
        { values },
        { headers: { 'X-Step-Up-Token': step.data.stepUpToken } },
      )
    },
    onSuccess: (response) => {
      queryClient.setQueryData(['platform-settings'], response.data)
      setStepUpCode('')
      setError(null)
      push({ tone: 'success', title: 'Platform settings saved.' })
    },
    onError: (err) => {
      const message = apiErrorMessage(err, 'Unable to save platform settings.')
      setError(message)
      push({ tone: 'error', title: 'Unable to save settings', description: message })
    },
  })

  return (
    <div className="space-y-4">
      <PageHeader
        title="Platform settings"
        description="Safe global configuration. Secrets stay environment-only and are shown as masked status."
      />
      {query.isLoading && <Card>Loading settings…</Card>}
      {query.isError && (
        <div role="alert" className="rounded-lg bg-red-50 p-4 text-sm text-red-800">
          Unable to load platform settings.
        </div>
      )}
      {query.data && (
        <>
          <Card>
            <h2 className="text-base font-semibold text-text-primary">Secret status</h2>
            <p className="mt-1 text-sm text-text-secondary">
              SMTP credentials: {query.data.secretStatus?.smtp ?? 'UNKNOWN'} · JWT secret:{' '}
              {query.data.secretStatus?.jwt ?? 'UNKNOWN'}. Secret values are never returned.
            </p>
            <p className="mt-2 rounded-lg bg-amber-50 p-3 text-sm text-amber-900">
              {query.data.legalNotice}
            </p>
          </Card>

          {GROUPS.map((group) => (
            <Card key={group.title}>
              <h2 className="text-base font-semibold text-text-primary">{group.title}</h2>
              <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2">
                {group.keys
                  .filter((key) => query.data.allowlistedKeys.includes(key))
                  .map((key) => {
                    const value = valueFor(key)
                    if (typeof value === 'boolean') {
                      return (
                        <label key={key} className="flex items-center gap-2 text-sm text-text-secondary">
                          <input
                            type="checkbox"
                            checked={value}
                            disabled={!owner}
                            onChange={(event) =>
                              setDraft((prev) => ({ ...prev, [key]: event.target.checked }))
                            }
                          />
                          {LABELS[key] ?? key}
                        </label>
                      )
                    }
                    return (
                      <label key={key} className="text-sm font-medium text-text-secondary">
                        {LABELS[key] ?? key}
                        <input
                          value={typeof value === 'string' ? value : ''}
                          disabled={!owner}
                          onChange={(event) =>
                            setDraft((prev) => ({ ...prev, [key]: event.target.value }))
                          }
                          className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary"
                        />
                      </label>
                    )
                  })}
              </div>
            </Card>
          ))}

          {owner ? (
            <Card>
              <h2 className="text-base font-semibold text-text-primary">Save changes</h2>
              <label className="mt-3 block max-w-xs text-sm font-medium text-text-secondary">
                {stepUpFieldLabel(user)}
                <input
                  aria-label={user?.mfaEnabled === false ? 'Step-up password' : 'Step-up code'}
                  type={user?.mfaEnabled === false ? 'password' : 'text'}
                  autoComplete={user?.mfaEnabled === false ? 'current-password' : 'one-time-code'}
                  value={stepUpCode}
                  onChange={(event) => setStepUpCode(event.target.value)}
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                />
              </label>
              {error && (
                <p role="alert" className="mt-2 text-sm text-red-700">
                  {error}
                </p>
              )}
              <Button
                className="mt-3"
                loading={saveMutation.isPending}
                disabled={!stepUpCode.trim()}
                onClick={() => saveMutation.mutate()}
              >
                Save settings
              </Button>
            </Card>
          ) : (
            <p className="text-sm text-text-muted">Only the platform Owner can change settings.</p>
          )}
        </>
      )}
    </div>
  )
}
