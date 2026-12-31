import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { FileCheck2, History, ShieldCheck } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import {
  acceptCurrentPrivacyNotice,
  fetchConsentHistory,
  fetchCurrentPrivacyNotice,
  fetchPrivacyCatalog,
  publishPrivacyNotice,
  withdrawOptionalConsent,
} from './privacyApi'

function formatDateTime(value: string) {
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

function purposeLabel(purpose: string) {
  if (purpose === 'CORE_HR') {
    return 'Core HR processing'
  }
  if (purpose === 'OPTIONAL_SENSITIVE_DATA') {
    return 'Optional bank & statutory data'
  }
  return purpose
}

export function PrivacyNoticePage() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [formError, setFormError] = useState<string | null>(null)
  const [version, setVersion] = useState('')
  const [title, setTitle] = useState('')
  const [content, setContent] = useState('')
  const [purposeSummary, setPurposeSummary] = useState('')

  const canManage = user?.permissions.includes('TENANT_SETTINGS_MANAGE') ?? false

  const noticeQuery = useQuery({
    queryKey: ['privacy-notice'],
    queryFn: fetchCurrentPrivacyNotice,
    retry: false,
  })

  const historyQuery = useQuery({
    queryKey: ['privacy-consent-history'],
    queryFn: fetchConsentHistory,
    retry: false,
  })

  const catalogQuery = useQuery({
    queryKey: ['privacy-catalog'],
    queryFn: fetchPrivacyCatalog,
    enabled: canManage,
    retry: false,
  })

  const invalidatePrivacy = () => {
    void queryClient.invalidateQueries({ queryKey: ['privacy-notice'] })
    void queryClient.invalidateQueries({ queryKey: ['privacy-consent-history'] })
    void queryClient.invalidateQueries({ queryKey: ['privacy-catalog'] })
  }

  const acceptMutation = useMutation({
    mutationFn: acceptCurrentPrivacyNotice,
    onSuccess: () => {
      setFormError(null)
      push({
        tone: 'success',
        title: 'Privacy notice accepted',
        description: 'Your acceptance is recorded with the notice version.',
      })
      invalidatePrivacy()
    },
    onError: (error) => {
      setFormError(apiErrorMessage(error, 'Unable to record your acceptance.'))
    },
  })

  const withdrawMutation = useMutation({
    mutationFn: withdrawOptionalConsent,
    onSuccess: () => {
      setFormError(null)
      push({
        tone: 'success',
        title: 'Optional consent withdrawn',
        description: 'Bank and statutory data processing now requires fresh consent.',
      })
      invalidatePrivacy()
    },
    onError: (error) => {
      setFormError(apiErrorMessage(error, 'Unable to withdraw optional consent.'))
    },
  })

  const publishMutation = useMutation({
    mutationFn: publishPrivacyNotice,
    onSuccess: (created) => {
      setFormError(null)
      setVersion('')
      setTitle('')
      setContent('')
      setPurposeSummary('')
      push({
        tone: 'success',
        title: 'Privacy notice published',
        description: `Users will be prompted to accept version ${created.version}.`,
      })
      invalidatePrivacy()
    },
    onError: (error) => {
      setFormError(apiErrorMessage(error, 'Unable to publish the privacy notice.'))
    },
  })

  const handlePublish = (event: FormEvent) => {
    event.preventDefault()
    publishMutation.mutate({
      version: version.trim(),
      title: title.trim(),
      content: content.trim(),
      purposeSummary: purposeSummary.trim(),
    })
  }

  const notice = noticeQuery.data
  const history = historyQuery.data ?? []

  return (
    <div className="space-y-4">
      <PageHeader
        title="Privacy Notice & Consent"
        description="Review the current privacy notice, record your acceptance and manage optional consent."
      />

      {noticeQuery.isLoading && <SkeletonCards count={2} />}

      {noticeQuery.isError && (
        <ErrorState
          error={noticeQuery.error}
          onRetry={() => {
            void noticeQuery.refetch()
          }}
        />
      )}

      {notice && (
        <Card>
          <CardHeader
            title={notice.title}
            description={`Version ${notice.version} · Effective ${formatDateTime(notice.effectiveFrom)}`}
            action={
              <div className="flex flex-wrap items-center gap-2">
                <Badge tone={notice.tenantSpecific ? 'info' : 'neutral'}>
                  {notice.tenantSpecific ? 'Tenant notice' : 'Platform default'}
                </Badge>
                <Badge tone={notice.accepted ? 'success' : 'warning'}>
                  {notice.accepted ? 'Accepted' : 'Acceptance needed'}
                </Badge>
              </div>
            }
          />
          <div className="space-y-4 px-5 pb-5">
            <div className="flex items-start gap-3 rounded-lg border border-border-default bg-surface-subtle p-4">
              <FileCheck2 className="mt-0.5 h-5 w-5 shrink-0 text-brand-navy" aria-hidden="true" />
              <p className="whitespace-pre-line text-sm text-text-secondary">{notice.content}</p>
            </div>
            <div>
              <h3 className="text-xs font-semibold uppercase tracking-wide text-text-muted">
                Purposes of processing
              </h3>
              <p className="mt-1 text-sm text-text-primary">{notice.purposeSummary}</p>
            </div>
            {formError && !canManage && (
              <p role="alert" className="text-sm text-red-700">
                {formError}
              </p>
            )}
            <div className="flex flex-wrap items-center gap-2">
              <Button
                onClick={() => acceptMutation.mutate()}
                loading={acceptMutation.isPending}
                data-testid="accept-privacy-notice"
              >
                {notice.accepted ? 'Accept again' : 'Accept privacy notice'}
              </Button>
              {notice.optionalSensitiveWithdrawn ? (
                <span className="text-sm text-amber-700">
                  Optional bank and statutory data consent is withdrawn. Accept the notice to
                  grant it again.
                </span>
              ) : (
                <Button
                  variant="secondary"
                  onClick={() => withdrawMutation.mutate()}
                  loading={withdrawMutation.isPending}
                  data-testid="withdraw-optional-consent"
                >
                  Withdraw optional consent
                </Button>
              )}
            </div>
            <p className="text-xs text-text-muted">
              This notice is informational in this release. Acceptance is recorded for audit and
              does not block access to the workspace.
            </p>
          </div>
        </Card>
      )}

      <Card>
        <CardHeader
          title="Consent history"
          description="Append-only evidence of every acceptance and withdrawal for your account."
        />
        <div className="px-5 pb-5">
          {historyQuery.isLoading && <p className="text-sm text-text-muted">Loading history…</p>}
          {historyQuery.isError && (
            <ErrorState
              error={historyQuery.error}
              onRetry={() => {
                void historyQuery.refetch()
              }}
            />
          )}
          {!historyQuery.isLoading && !historyQuery.isError && history.length === 0 && (
            <p className="text-sm text-text-muted">No consent records yet.</p>
          )}
          {history.length > 0 && (
            <div className="overflow-x-auto">
              <table className="min-w-full text-left text-sm">
                <thead className="border-b border-border-default text-xs uppercase text-text-muted">
                  <tr>
                    <th className="py-2 pr-4 font-medium">Recorded</th>
                    <th className="py-2 pr-4 font-medium">Version</th>
                    <th className="py-2 pr-4 font-medium">Purpose</th>
                    <th className="py-2 pr-4 font-medium">Action</th>
                    <th className="py-2 font-medium">Source</th>
                  </tr>
                </thead>
                <tbody>
                  {history.map((record) => (
                    <tr key={record.consentId} className="border-b border-border-subtle">
                      <td className="py-2 pr-4 text-text-primary">
                        {formatDateTime(record.recordedAt)}
                      </td>
                      <td className="py-2 pr-4 text-text-secondary">{record.noticeVersion}</td>
                      <td className="py-2 pr-4 text-text-secondary">
                        {purposeLabel(record.purpose)}
                      </td>
                      <td className="py-2 pr-4">
                        <Badge tone={record.action === 'ACCEPTED' ? 'success' : 'warning'}>
                          {record.action}
                        </Badge>
                      </td>
                      <td className="py-2 text-xs text-text-muted">
                        {record.ipAddress ?? '—'}
                        {record.userAgent ? ` · ${record.userAgent}` : ''}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </Card>

      {canManage && (
        <Card>
          <CardHeader
            title="Manage notice versions"
            description="Publish a tenant-specific notice. A new version prompts every user to accept it."
            action={
              <Badge tone="info">
                <ShieldCheck className="mr-1 inline h-3.5 w-3.5" aria-hidden="true" />
                Tenant settings
              </Badge>
            }
          />
          <div className="space-y-5 px-5 pb-5">
            {catalogQuery.isError && (
              <ErrorState
                error={catalogQuery.error}
                onRetry={() => {
                  void catalogQuery.refetch()
                }}
              />
            )}
            {catalogQuery.data && (
              <div className="overflow-x-auto">
                <table className="min-w-full text-left text-sm">
                  <thead className="border-b border-border-default text-xs uppercase text-text-muted">
                    <tr>
                      <th className="py-2 pr-4 font-medium">Version</th>
                      <th className="py-2 pr-4 font-medium">Title</th>
                      <th className="py-2 pr-4 font-medium">Scope</th>
                      <th className="py-2 pr-4 font-medium">Published</th>
                      <th className="py-2 font-medium">Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {catalogQuery.data.notices.map((item) => (
                      <tr key={item.noticeId} className="border-b border-border-subtle">
                        <td className="py-2 pr-4 font-medium text-text-primary">
                          {item.version}
                        </td>
                        <td className="py-2 pr-4 text-text-secondary">{item.title}</td>
                        <td className="py-2 pr-4 text-text-secondary">
                          {item.tenantSpecific ? 'Tenant override' : 'Platform default'}
                        </td>
                        <td className="py-2 pr-4 text-text-secondary">
                          {formatDateTime(item.publishedAt)}
                        </td>
                        <td className="py-2">
                          {item.current ? (
                            <Badge tone="success">Effective</Badge>
                          ) : (
                            <Badge tone="neutral">Superseded</Badge>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            <form className="space-y-3" onSubmit={handlePublish}>
              <div className="grid gap-3 md:grid-cols-2">
                <label className="block text-sm">
                  <span className="mb-1 block font-medium text-text-primary">Version</span>
                  <input
                    className="w-full rounded-md border border-border-default px-3 py-2 text-sm"
                    value={version}
                    onChange={(event) => setVersion(event.target.value)}
                    placeholder="2026-02"
                    required
                    maxLength={40}
                  />
                </label>
                <label className="block text-sm">
                  <span className="mb-1 block font-medium text-text-primary">Title</span>
                  <input
                    className="w-full rounded-md border border-border-default px-3 py-2 text-sm"
                    value={title}
                    onChange={(event) => setTitle(event.target.value)}
                    placeholder="Tenant Privacy Notice"
                    required
                    maxLength={200}
                  />
                </label>
              </div>
              <label className="block text-sm">
                <span className="mb-1 block font-medium text-text-primary">Notice content</span>
                <textarea
                  className="min-h-24 w-full rounded-md border border-border-default px-3 py-2 text-sm"
                  value={content}
                  onChange={(event) => setContent(event.target.value)}
                  required
                />
              </label>
              <label className="block text-sm">
                <span className="mb-1 block font-medium text-text-primary">Purpose summary</span>
                <textarea
                  className="min-h-16 w-full rounded-md border border-border-default px-3 py-2 text-sm"
                  value={purposeSummary}
                  onChange={(event) => setPurposeSummary(event.target.value)}
                  required
                />
              </label>
              {formError && canManage && (
                <p role="alert" className="text-sm text-red-700">
                  {formError}
                </p>
              )}
              <Button type="submit" loading={publishMutation.isPending}>
                <History className="mr-1.5 h-4 w-4" aria-hidden="true" />
                Publish version
              </Button>
            </form>
          </div>
        </Card>
      )}
    </div>
  )
}
