import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Eraser, Scale, ShieldAlert } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import { invalidateDashboardCounts } from '../dashboard/dashboardCache'
import {
  createErasureRequest,
  decideErasureRequest,
  dryRunErasureRequest,
  executeErasureRequest,
  fetchErasureRequests,
  type ErasureDryRun,
  type ErasureRequest,
} from './erasureApi'

function formatDateTime(value: string | null) {
  if (!value) {
    return '—'
  }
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

function statusTone(status: ErasureRequest['status']) {
  switch (status) {
    case 'COMPLETED':
      return 'success' as const
    case 'APPROVED':
      return 'info' as const
    case 'REJECTED':
      return 'error' as const
    default:
      return 'warning' as const
  }
}

function ErasureRequestCard({
  request,
  canManage,
  onChanged,
}: {
  request: ErasureRequest
  canManage: boolean
  onChanged: () => void
}) {
  const { push } = useToast()
  const [remarks, setRemarks] = useState('')
  const [legalHold, setLegalHold] = useState(request.legalHold)
  const [holdReason, setHoldReason] = useState(request.legalHoldReason ?? '')
  const [plan, setPlan] = useState<ErasureDryRun | null>(null)
  const [error, setError] = useState<string | null>(null)

  const decisionMutation = useMutation({
    mutationFn: async (decision: 'approve' | 'reject') =>
      decideErasureRequest(request.requestId, decision, {
        remarks: remarks.trim() || undefined,
        legalHold: decision === 'approve' ? legalHold : undefined,
        legalHoldReason:
          decision === 'approve' && legalHold ? holdReason.trim() : undefined,
      }),
    onSuccess: (updated) => {
      setError(null)
      push({
        tone: 'success',
        title: updated.status === 'APPROVED' ? 'Erasure request approved' : 'Erasure request rejected',
        description: 'The decision was recorded in the request timeline.',
      })
      onChanged()
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to record the review decision.'))
    },
  })

  const executeMutation = useMutation({
    mutationFn: () => executeErasureRequest(request.requestId),
    onSuccess: () => {
      setError(null)
      push({
        tone: 'success',
        title: 'Erasure completed',
        description: 'Personal fields were anonymised and the completion report is stored.',
      })
      onChanged()
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to execute the erasure request.'))
    },
  })

  const dryRunMutation = useMutation({
    mutationFn: () => dryRunErasureRequest(request.requestId),
    onSuccess: (data) => {
      setError(null)
      setPlan(data)
    },
    onError: (err) => {
      setError(apiErrorMessage(err, 'Unable to preview the erasure plan.'))
    },
  })

  return (
    <li className="rounded-lg border border-border-default p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-sm font-semibold text-text-primary">
              Request {request.requestId.slice(0, 8)}
            </span>
            <Badge tone={statusTone(request.status)}>{request.status}</Badge>
            {request.requestedForSelf && <Badge tone="neutral">Self request</Badge>}
            {request.legalHold && (
              <Badge tone="error">
                <Scale className="mr-1 inline h-3 w-3" aria-hidden="true" />
                Legal hold
              </Badge>
            )}
          </div>
          <p className="mt-1 text-sm text-text-secondary">{request.reason}</p>
          <p className="mt-1 text-xs text-text-muted">
            Employee {request.employeeId} · Requested {formatDateTime(request.createdAt)}
          </p>
        </div>
      </div>

      {request.decisions.length > 0 && (
        <ol className="mt-3 space-y-1 border-l-2 border-border-default pl-3 text-xs text-text-secondary">
          {request.decisions.map((decision) => (
            <li key={decision.decisionId}>
              <span className="font-medium text-text-primary">{decision.decision}</span> by{' '}
              {decision.actorUserId} · {formatDateTime(decision.decidedAt)}
              {decision.remarks ? ` — ${decision.remarks}` : ''}
              {decision.legalHold ? ` (legal hold: ${decision.legalHoldReason})` : ''}
            </li>
          ))}
        </ol>
      )}

      {request.status === 'COMPLETED' && request.completionReport && (
        <p className="mt-3 text-xs text-text-muted">
          Completion report stored · Executed {formatDateTime(request.executedAt)} · Retained
          exceptions documented.
        </p>
      )}

      {canManage && request.status !== 'COMPLETED' && (
        <div className="mt-3 space-y-2 border-t border-border-subtle pt-3">
          {request.status === 'REQUESTED' && (
            <>
              <textarea
                className="min-h-16 w-full rounded-md border border-border-default px-3 py-2 text-sm"
                placeholder="Review remarks"
                value={remarks}
                onChange={(event) => setRemarks(event.target.value)}
                aria-label={`Review remarks for ${request.requestId}`}
              />
              <div className="flex flex-wrap items-center gap-3">
                <label className="flex items-center gap-2 text-sm text-text-secondary">
                  <input
                    type="checkbox"
                    checked={legalHold}
                    onChange={(event) => setLegalHold(event.target.checked)}
                  />
                  Legal hold
                </label>
                {legalHold && (
                  <input
                    className="rounded-md border border-border-default px-3 py-1.5 text-sm"
                    placeholder="Legal hold reason"
                    value={holdReason}
                    onChange={(event) => setHoldReason(event.target.value)}
                    aria-label={`Legal hold reason for ${request.requestId}`}
                  />
                )}
              </div>
              <div className="flex flex-wrap gap-2">
                <Button
                  size="sm"
                  onClick={() => decisionMutation.mutate('approve')}
                  loading={decisionMutation.isPending}
                >
                  Approve
                </Button>
                <Button
                  size="sm"
                  variant="destructive"
                  onClick={() => decisionMutation.mutate('reject')}
                  loading={decisionMutation.isPending}
                >
                  Reject
                </Button>
              </div>
            </>
          )}
          {request.status === 'APPROVED' && (
            <div className="flex flex-wrap gap-2">
              <Button
                size="sm"
                variant="secondary"
                onClick={() => dryRunMutation.mutate()}
                loading={dryRunMutation.isPending}
              >
                Dry run
              </Button>
              <Button
                size="sm"
                onClick={() => executeMutation.mutate()}
                loading={executeMutation.isPending}
                disabled={request.legalHold}
              >
                <Eraser className="h-3.5 w-3.5" aria-hidden="true" />
                Execute erasure
              </Button>
              <Button
                size="sm"
                variant="destructive"
                onClick={() => decisionMutation.mutate('reject')}
                loading={decisionMutation.isPending}
              >
                Reject
              </Button>
            </div>
          )}
          {error && (
            <p role="alert" className="flex items-center gap-1 text-sm text-red-700">
              <ShieldAlert className="h-4 w-4" aria-hidden="true" />
              {error}
            </p>
          )}
        </div>
      )}

      {plan && (
        <div className="mt-3 rounded-md bg-surface-subtle p-3 text-xs text-text-secondary">
          <p className="font-medium text-text-primary">Dry-run plan (no data changed)</p>
          <ul className="mt-1 space-y-0.5">
            {Object.entries(plan.anonymisationPlan).map(([key, value]) => (
              <li key={key}>
                {key}: {value}
              </li>
            ))}
          </ul>
          {plan.retainedExceptions.length > 0 && (
            <p className="mt-2">Retained: {plan.retainedExceptions.join('; ')}</p>
          )}
        </div>
      )}
    </li>
  )
}

export function ErasureRequestsPage() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [reason, setReason] = useState('')
  const [employeeId, setEmployeeId] = useState('')
  const [formError, setFormError] = useState<string | null>(null)

  const canManage = user?.permissions.includes('PRIVACY_ERASURE_MANAGE') ?? false

  const requestsQuery = useQuery({
    queryKey: ['privacy-erasure-requests'],
    queryFn: fetchErasureRequests,
    retry: false,
  })

  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: ['privacy-erasure-requests'] })
    invalidateDashboardCounts(queryClient)
  }

  const createMutation = useMutation({
    mutationFn: createErasureRequest,
    onSuccess: () => {
      setReason('')
      setEmployeeId('')
      setFormError(null)
      push({
        tone: 'success',
        title: 'Erasure request submitted',
        description: 'A privacy reviewer will approve or reject the request.',
      })
      invalidate()
    },
    onError: (err) => {
      setFormError(apiErrorMessage(err, 'Unable to submit the erasure request.'))
    },
  })

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault()
    createMutation.mutate({
      reason: reason.trim(),
      ...(canManage && employeeId.trim() ? { employeeId: employeeId.trim() } : {}),
    })
  }

  const requests = requestsQuery.data ?? []

  return (
    <div className="space-y-4">
      <PageHeader
        title="Privacy Erasure Requests"
        description="Request anonymisation of personal data and track review, legal holds and completion."
      />

      <Card>
        <CardHeader
          title="New erasure request"
          description="Data principals can request their own erasure. Privacy officers can request on behalf of an employee."
        />
        <form className="space-y-3 px-5 pb-5" onSubmit={handleSubmit}>
          <label className="block text-sm">
            <span className="mb-1 block font-medium text-text-primary">Reason</span>
            <textarea
              className="min-h-20 w-full rounded-md border border-border-default px-3 py-2 text-sm"
              placeholder="Describe the erasure request"
              value={reason}
              onChange={(event) => setReason(event.target.value)}
              required
              maxLength={2000}
            />
          </label>
          {canManage && (
            <label className="block text-sm">
              <span className="mb-1 block font-medium text-text-primary">
                Employee ID (leave empty for your own record)
              </span>
              <input
                className="w-full rounded-md border border-border-default px-3 py-2 text-sm"
                placeholder="Employee UUID"
                value={employeeId}
                onChange={(event) => setEmployeeId(event.target.value)}
              />
            </label>
          )}
          {formError && (
            <p role="alert" className="text-sm text-red-700">
              {formError}
            </p>
          )}
          <Button type="submit" loading={createMutation.isPending}>
            Submit erasure request
          </Button>
        </form>
      </Card>

      <Card>
        <CardHeader
          title="Request queue"
          description="Execution is disabled by default and requires approval by someone other than the requester."
        />
        <div className="px-5 pb-5">
          {requestsQuery.isLoading && <SkeletonCards count={1} />}
          {requestsQuery.isError && (
            <ErrorState
              error={requestsQuery.error}
              onRetry={() => {
                void requestsQuery.refetch()
              }}
            />
          )}
          {!requestsQuery.isLoading && !requestsQuery.isError && requests.length === 0 && (
            <p className="text-sm text-text-muted">No erasure requests yet.</p>
          )}
          {requests.length > 0 && (
            <ul className="space-y-3">
              {requests.map((request) => (
                <ErasureRequestCard
                  key={request.requestId}
                  request={request}
                  canManage={canManage}
                  onChanged={invalidate}
                />
              ))}
            </ul>
          )}
        </div>
      </Card>
    </div>
  )
}
