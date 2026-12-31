import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { isPlatformOwner } from '../../auth/platformRoles'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { formatPlatformDateTime } from './format'
import { stepUpFieldLabel, stepUpPayload, stepUpRequirement } from './stepUp'
import {
  downloadComplianceDocument,
  fetchComplianceReviewStatus,
  uploadComplianceSignoff,
  type ComplianceSignoff,
} from '../billing/api'

interface PrivacyNotice {
  noticeId: string
  version: string
  title: string
  content: string
  purposeSummary: string
  effectiveFrom: string | null
  publishedAt: string
  tenantSpecific: boolean
  current: boolean
}

interface Catalog {
  platformDefaultVersion: string | null
  effectiveVersion: string | null
  tenantOverride: boolean
  notices: PrivacyNotice[]
}

interface RetentionCategory {
  category: string
  platformMinimumDays: number
  tenantRetentionDays: number | null
  effectiveDays: number
  action: string
  legalHold: boolean
  updatedAt: string
}

interface RetentionSettings {
  dryRunDefault: boolean
  categories: RetentionCategory[]
  lastRun: {
    jobRunId: string
    status: string
    processedCount: number
    startedAt: string
    finishedAt: string | null
  } | null
}

export function PlatformCompliancePage() {
  const { user } = useAuth()
  const owner = isPlatformOwner(user)
  const queryClient = useQueryClient()
  const [version, setVersion] = useState('')
  const [title, setTitle] = useState('')
  const [content, setContent] = useState('')
  const [purpose, setPurpose] = useState('')
  const [effectiveFrom, setEffectiveFrom] = useState('')
  const [days, setDays] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)

  const notices = useQuery({
    queryKey: ['platform-privacy-notices'],
    queryFn: async () => (await api.get<Catalog>('/platform/privacy/notices')).data,
    retry: false,
  })
  const retention = useQuery({
    queryKey: ['platform-retention'],
    queryFn: async () => (await api.get<RetentionSettings>('/platform/privacy/retention')).data,
    retry: false,
  })

  const publish = useMutation({
    mutationFn: async () =>
      api.post('/platform/privacy/notices', {
        version,
        title,
        content,
        purposeSummary: purpose,
        effectiveFrom: effectiveFrom ? new Date(effectiveFrom).toISOString() : undefined,
      }),
    onSuccess: async () => {
      setVersion('')
      setTitle('')
      setContent('')
      setPurpose('')
      setEffectiveFrom('')
      setError(null)
      await queryClient.invalidateQueries({ queryKey: ['platform-privacy-notices'] })
    },
    onError: (err) => setError(apiErrorMessage(err, 'Unable to publish the notice.')),
  })

  const saveRetention = useMutation({
    mutationFn: async () => {
      const categories: Record<string, { retentionDays: number; action: string }> = {}
      for (const [category, value] of Object.entries(days)) {
        if (value !== '') {
          const existing = retention.data?.categories.find((c) => c.category === category)
          categories[category] = {
            retentionDays: Number(value),
            action: existing?.action ?? 'DELETE',
          }
        }
      }
      return api.put('/platform/privacy/retention', { categories })
    },
    onSuccess: async () => {
      setDays({})
      setError(null)
      await queryClient.invalidateQueries({ queryKey: ['platform-retention'] })
    },
    onError: (err) => setError(apiErrorMessage(err, 'Unable to save retention floors.')),
  })

  return (
    <div className="space-y-4">
      <PageHeader
        title="Privacy notices and retention floors"
        description="Platform privacy notice versions and minimum retention days that tenant overrides must meet."
      />
      {error && (
        <p role="alert" className="rounded-lg bg-red-50 p-4 text-sm text-red-800">
          {error}
        </p>
      )}

      <Card>
        <h2 className="text-base font-semibold text-text-primary">Platform privacy notice</h2>
        <p className="mt-1 text-sm text-text-secondary">
          Current platform version: {notices.data?.platformDefaultVersion ?? 'none'} · Effective:{' '}
          {notices.data?.effectiveVersion ?? 'none'}
        </p>
        {!owner && (
          <p className="mt-2 text-sm text-text-muted">Only the platform Owner can publish notices.</p>
        )}
        <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
          <label className="text-sm font-medium text-text-secondary">
            Version
            <input
              aria-label="Notice version"
              value={version}
              disabled={!owner}
              onChange={(event) => setVersion(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <label className="text-sm font-medium text-text-secondary">
            Title
            <input
              aria-label="Notice title"
              value={title}
              disabled={!owner}
              onChange={(event) => setTitle(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <label className="text-sm font-medium text-text-secondary">
            Effective from (optional)
            <input
              type="datetime-local"
              value={effectiveFrom}
              disabled={!owner}
              onChange={(event) => setEffectiveFrom(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <label className="text-sm font-medium text-text-secondary">
            Purpose summary
            <input
              aria-label="Purpose summary"
              value={purpose}
              disabled={!owner}
              onChange={(event) => setPurpose(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
        </div>
        <label className="mt-3 block text-sm font-medium text-text-secondary">
          Content
          <textarea
            aria-label="Notice content"
            value={content}
            disabled={!owner}
            onChange={(event) => setContent(event.target.value)}
            rows={3}
            className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        {owner && (
          <Button
            className="mt-3"
            disabled={!version.trim() || !title.trim() || !content.trim() || !purpose.trim()}
            loading={publish.isPending}
            onClick={() => publish.mutate()}
          >
            Publish notice version
          </Button>
        )}
        <ul className="mt-4 divide-y divide-border-subtle text-sm">
          {(notices.data?.notices ?? []).map((notice) => (
            <li key={notice.noticeId} className="py-2">
              <p className="font-medium text-text-primary">
                v{notice.version} · {notice.title}{' '}
                {notice.current ? <span className="text-green-700">(current)</span> : null}
                {notice.tenantSpecific ? <span className="text-text-muted"> (tenant override)</span> : null}
              </p>
              <p className="text-xs text-text-secondary">
                Published {formatPlatformDateTime(notice.publishedAt)}
                {notice.effectiveFrom
                  ? ` · effective ${formatPlatformDateTime(notice.effectiveFrom)}`
                  : ''}
              </p>
            </li>
          ))}
        </ul>
      </Card>

      <Card>
        <h2 className="text-base font-semibold text-text-primary">Retention floors</h2>
        <p className="mt-1 text-sm text-text-secondary">
          Legal review pending: confirm CERT-In 180-day log retention and DPDP retention duties
          with counsel before production reliance.
        </p>
        <div className="mt-3 overflow-x-auto">
          <table className="min-w-full text-left text-sm">
            <thead>
              <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                <th className="py-2 pr-4">Category</th>
                <th className="py-2 pr-4">Platform floor (days)</th>
                <th className="py-2 pr-4">Action</th>
                <th className="py-2 pr-4">Legal hold</th>
                <th className="py-2">New floor</th>
              </tr>
            </thead>
            <tbody>
              {(retention.data?.categories ?? []).map((category) => (
                <tr key={category.category} className="border-b border-border-default/60">
                  <td className="py-2 pr-4 font-medium text-text-primary">{category.category}</td>
                  <td className="py-2 pr-4">{category.platformMinimumDays}</td>
                  <td className="py-2 pr-4">{category.action}</td>
                  <td className="py-2 pr-4">{category.legalHold ? 'Yes' : 'No'}</td>
                  <td className="py-2">
                    <input
                      type="number"
                      min={1}
                      aria-label={`Retention days for ${category.category}`}
                      value={days[category.category] ?? ''}
                      disabled={!owner}
                      onChange={(event) =>
                        setDays((prev) => ({ ...prev, [category.category]: event.target.value }))
                      }
                      className="w-24 rounded-lg border border-border-default px-2 py-1 text-sm"
                    />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {owner && (
          <Button
            className="mt-3"
            disabled={Object.values(days).every((value) => value === '')}
            loading={saveRetention.isPending}
            onClick={() => saveRetention.mutate()}
          >
            Save retention floors
          </Button>
        )}
        {retention.data?.lastRun && (
          <p className="mt-3 text-xs text-text-muted">
            Last retention run: {retention.data.lastRun.status} · {retention.data.lastRun.processedCount}{' '}
            rows · {formatPlatformDateTime(retention.data.lastRun.startedAt)}
          </p>
        )}
      </Card>

      <LegalReviewSignoffPanel />
    </div>
  )
}

/**
 * Part B / PADM-018: Owner-only legal review sign-off record. The record is
 * append-only and audited; any change to the reviewed wording or breach clocks
 * returns the status to pending review. PADM-018 stays BLOCKED until a real
 * signed review is recorded.
 */
function LegalReviewSignoffPanel() {
  const { user } = useAuth()
  const owner = isPlatformOwner(user)
  const canRead = owner || (user?.roles.includes('PLATFORM_COMPLIANCE') ?? false)
    || (user?.roles.includes('PLATFORM_AUDITOR') ?? false)
  const queryClient = useQueryClient()
  const [reviewerName, setReviewerName] = useState('')
  const [organisation, setOrganisation] = useState('')
  const [reviewDate, setReviewDate] = useState('')
  const [versionReviewed, setVersionReviewed] = useState('')
  const [document, setDocument] = useState<File | null>(null)
  const [credential, setCredential] = useState('')
  const [error, setError] = useState<string | null>(null)

  const statusQuery = useQuery({
    queryKey: ['platform-compliance-reviews'],
    queryFn: fetchComplianceReviewStatus,
    enabled: canRead,
    retry: false,
  })

  const signMutation = useMutation({
    mutationFn: async () => {
      if (!document) {
        throw new Error('Upload the signed review document.')
      }
      if (!credential.trim()) {
        throw new Error(stepUpRequirement(user))
      }
      const stepUp = await api.post<{ stepUpToken: string }>(
        '/auth/step-up',
        stepUpPayload(user, credential),
      )
      return uploadComplianceSignoff(
        { reviewerName, organisation, reviewDate, versionReviewed, document },
        stepUp.data.stepUpToken,
      )
    },
    onSuccess: async () => {
      setReviewerName('')
      setOrganisation('')
      setReviewDate('')
      setVersionReviewed('')
      setDocument(null)
      setCredential('')
      setError(null)
      await queryClient.invalidateQueries({ queryKey: ['platform-compliance-reviews'] })
    },
    onError: (err) => setError(apiErrorMessage(err, 'Unable to record the review sign-off.')),
  })

  const downloadMutation = useMutation({
    mutationFn: downloadComplianceDocument,
    onError: (err) => setError(apiErrorMessage(err, 'Unable to download the signed document.')),
  })

  if (!canRead) {
    return null
  }
  const status = statusQuery.data
  const signoffs = status?.signoffs ?? []
  const stateLabel = status?.status === 'SIGNED_CURRENT'
    ? 'Signed review recorded for the current wording'
    : status?.status === 'PENDING_REVIEW'
      ? 'Pending review: wording or clocks changed after the recorded sign-off'
      : 'Pending review: no counsel sign-off recorded'

  return (
    <Card className="space-y-3">
      <div>
        <h2 className="text-base font-semibold text-text-primary">Legal review sign-off (PADM-018)</h2>
        <p className="mt-1 text-sm text-text-secondary">
          Owner-only, append-only and audited record of the signed counsel review. PADM-018 stays{' '}
          BLOCKED in the audit report until a real signed review is uploaded.
        </p>
        <p className="mt-2 text-sm font-medium text-text-primary" role="status">
          {stateLabel}
        </p>
        {status && (
          <p className="mt-1 break-all font-mono text-xs text-text-muted">
            Current wording hash: {status.currentWordingHash}
          </p>
        )}
      </div>
      {error && (
        <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">
          {error}
        </p>
      )}
      {!owner && (
        <p className="text-sm text-text-muted">
          Only the platform Owner can record a legal review sign-off.
        </p>
      )}
      {owner && (
        <div className="space-y-3 rounded-lg bg-surface-muted p-3">
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <label className="text-sm font-medium text-text-secondary">
              Reviewer name
              <input
                aria-label="Reviewer name"
                value={reviewerName}
                onChange={(event) => setReviewerName(event.target.value)}
                className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
              />
            </label>
            <label className="text-sm font-medium text-text-secondary">
              Organisation
              <input
                aria-label="Reviewer organisation"
                value={organisation}
                onChange={(event) => setOrganisation(event.target.value)}
                className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
              />
            </label>
            <label className="text-sm font-medium text-text-secondary">
              Review date
              <input
                type="date"
                aria-label="Review date"
                value={reviewDate}
                onChange={(event) => setReviewDate(event.target.value)}
                className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
              />
            </label>
            <label className="text-sm font-medium text-text-secondary">
              Version reviewed
              <input
                aria-label="Version reviewed"
                value={versionReviewed}
                onChange={(event) => setVersionReviewed(event.target.value)}
                className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
              />
            </label>
            <label className="text-sm font-medium text-text-secondary">
              Signed review document
              <input
                type="file"
                aria-label="Signed review document"
                onChange={(event) => setDocument(event.target.files?.[0] ?? null)}
                className="mt-1 block w-full text-sm"
              />
            </label>
            <div>
              <span className="block text-sm font-medium text-text-secondary">
                {stepUpFieldLabel(user)}
              </span>
              <input
                type="password"
                aria-label="Sign-off step-up code"
                value={credential}
                onChange={(event) => setCredential(event.target.value)}
                autoComplete="one-time-code"
                className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
              />
            </div>
          </div>
          <Button
            loading={signMutation.isPending}
            disabled={
              !reviewerName.trim() || !organisation.trim() || !reviewDate
              || !versionReviewed.trim() || !document || !credential.trim()
            }
            onClick={() => signMutation.mutate()}
          >
            Record legal review sign-off
          </Button>
        </div>
      )}
      {statusQuery.isError && (
        <p role="alert" className="text-sm text-red-700">
          Unable to load legal review sign-offs.
        </p>
      )}
      {signoffs.length > 0 && (
        <div className="overflow-x-auto">
          <table className="min-w-full text-left text-sm">
            <thead>
              <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                <th className="py-2 pr-4">Reviewer</th>
                <th className="py-2 pr-4">Organisation</th>
                <th className="py-2 pr-4">Review date</th>
                <th className="py-2 pr-4">Version</th>
                <th className="py-2 pr-4">Status</th>
                <th className="py-2 pr-4">Document</th>
              </tr>
            </thead>
            <tbody>
              {signoffs.map((signoff: ComplianceSignoff) => (
                <tr key={signoff.signoffId} className="border-b border-border-default/60">
                  <td className="py-2 pr-4">{signoff.reviewerName}</td>
                  <td className="py-2 pr-4">{signoff.organisation}</td>
                  <td className="py-2 pr-4">{signoff.reviewDate}</td>
                  <td className="py-2 pr-4">{signoff.versionReviewed}</td>
                  <td className="py-2 pr-4">
                    {signoff.matchesCurrentWording ? 'Current' : 'Superseded (pending review)'}
                  </td>
                  <td className="py-2 pr-4">
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={() => downloadMutation.mutate(signoff)}
                    >
                      Download {signoff.documentFilename}
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Card>
  )
}
