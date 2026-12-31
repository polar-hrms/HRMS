import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { PlayCircle } from 'lucide-react'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { Badge, type BadgeTone } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import { api } from '../../services/api'

interface LastRun {
  jobRunId: string
  startedAt: string
  finishedAt: string | null
  status: 'RUNNING' | 'COMPLETED' | 'FAILED' | 'SKIPPED'
  processedCount: number
  errorMessage: string | null
}

interface JobStatus {
  jobName: string
  description?: string
  schedule?: string
  lastRun: LastRun | null
}

const JOB_LABELS: Record<string, string> = {
  AUTO_ABSENT_MARKER: 'Auto absent marker',
  LEAVE_ACCRUAL: 'Leave accrual',
  AUDIT_RETENTION: 'Audit retention',
  DATA_RETENTION: 'Data retention',
  BREACH_DEADLINE_REMINDER: 'Breach deadline reminder',
  LEAVE_CARRY_FORWARD: 'Leave carry-forward',
  OVERTIME_CALCULATION: 'Overtime calculation',
  MISSING_PUNCH_DETECTION: 'Missing punch detection',
  NOTIFICATION_RETRY: 'Notification retry',
}

const JOB_DESCRIPTIONS: Record<string, string> = {
  AUTO_ABSENT_MARKER:
    'Marks the previous working day absent for employees with no attendance record.',
  LEAVE_ACCRUAL: 'Adds this month’s leave entitlement to each active employee’s ledger.',
  AUDIT_RETENTION: 'Deletes this tenant’s audit events older than the retention window.',
  DATA_RETENTION:
    'Applies configured per-category data retention (dry-run by default).',
  BREACH_DEADLINE_REMINDER:
    'Reminds security contacts of breach notification deadlines within 24 hours.',
  LEAVE_CARRY_FORWARD:
    'Carries forward or lapses unused leave at the start of the leave year.',
  OVERTIME_CALCULATION:
    'Calculates overtime and comp-off credits from the previous day’s attendance.',
  MISSING_PUNCH_DETECTION:
    'Flags completed shifts that are missing a check-in or check-out.',
  NOTIFICATION_RETRY: 'Retries failed workflow email outbox rows.',
}

const STATUS_TONES: Record<LastRun['status'], BadgeTone> = {
  RUNNING: 'info',
  COMPLETED: 'success',
  FAILED: 'error',
  SKIPPED: 'warning',
}

function formatRunTime(value: string | null): string {
  if (!value) {
    return '—'
  }
  return new Date(value).toLocaleString('en-IN', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

const REQUIRED_PERMISSION: Record<string, string> = {
  AUDIT_RETENTION: 'AUDIT_RETENTION_RUN',
  DATA_RETENTION: 'AUDIT_RETENTION_RUN',
}

export function OperationsPage() {
  const queryClient = useQueryClient()
  const { push } = useToast()
  const { user } = useAuth()
  const canRunJob = (jobName: string) =>
    user?.permissions.includes(REQUIRED_PERMISSION[jobName] ?? 'SCHEDULER_JOB_RUN') ?? false

  const jobsQuery = useQuery({
    queryKey: ['scheduler-jobs'],
    queryFn: async () => {
      const response = await api.get<JobStatus[]>('/scheduler/jobs')
      return response.data
    },
    retry: false,
  })

  const runMutation = useMutation({
    mutationFn: async (jobName: string) => {
      const response = await api.post<{ status: string; processedCount: number }>(
        `/scheduler/jobs/${jobName}/run`
      )
      return { jobName, ...response.data }
    },
    onSuccess: (result) => {
      push({
        tone: 'success',
        title: `${JOB_LABELS[result.jobName] ?? result.jobName} finished`,
        description: `${result.processedCount} record${result.processedCount === 1 ? '' : 's'} processed (${result.status.toLowerCase()}).`,
      })
      queryClient.invalidateQueries({ queryKey: ['scheduler-jobs'] })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Job could not run',
        description: apiErrorMessage(error, 'The scheduled job failed.'),
      })
    },
  })

  return (
    <RequirePermission permission="SCHEDULER_JOB_RUN">
      <div className="space-y-4">
        <PageHeader
          title="Operations"
          description="Run the scheduled attendance, overtime, leave and audit-retention jobs for this tenant, and check their last result."
        />

        {jobsQuery.isLoading && <SkeletonCards count={6} />}

        {jobsQuery.isError && (
          <ErrorState
            error={jobsQuery.error}
            onRetry={() => jobsQuery.refetch()}
            fallback="Unable to load scheduled jobs."
          />
        )}

        {jobsQuery.isSuccess && jobsQuery.data.length === 0 && (
          <EmptyState title="No scheduled jobs are registered." />
        )}

        <div className="grid gap-4 lg:grid-cols-2">
          {jobsQuery.data?.map((job) => {
            const running = runMutation.isPending && runMutation.variables === job.jobName
            const permitted = canRunJob(job.jobName)
            const requiredPermission = REQUIRED_PERMISSION[job.jobName] ?? 'SCHEDULER_JOB_RUN'
            return (
              <Card key={job.jobName}>
                <CardHeader
                  title={JOB_LABELS[job.jobName] ?? job.jobName}
                  description={JOB_DESCRIPTIONS[job.jobName]}
                  action={
                    <Button
                      type="button"
                      onClick={() => runMutation.mutate(job.jobName)}
                      disabled={runMutation.isPending || !permitted}
                      title={
                        permitted
                          ? undefined
                          : `Requires ${requiredPermission} permission`
                      }
                      aria-label={`Run ${JOB_LABELS[job.jobName] ?? job.jobName}`}
                    >
                      <PlayCircle className="h-4 w-4" aria-hidden="true" />
                      {running ? 'Running…' : 'Run now'}
                    </Button>
                  }
                />
                {job.schedule ? (
                  <p className="mt-3 text-xs text-text-muted">Schedule: {job.schedule}</p>
                ) : null}
                <dl className="mt-5 grid grid-cols-2 gap-3 text-sm">
                  <div>
                    <dt className="text-text-muted">Last run</dt>
                    <dd className="mt-0.5 text-text-primary">
                      {formatRunTime(job.lastRun?.startedAt ?? null)}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-text-muted">Processed</dt>
                    <dd className="mt-0.5 text-text-primary">
                      {job.lastRun ? `${job.lastRun.processedCount} record${job.lastRun.processedCount === 1 ? '' : 's'}` : '—'}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-text-muted">Status</dt>
                    <dd className="mt-0.5">
                      {job.lastRun ? (
                        <Badge tone={STATUS_TONES[job.lastRun.status]}>{job.lastRun.status}</Badge>
                      ) : (
                        <span className="text-text-secondary">Never run</span>
                      )}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-text-muted">Finished</dt>
                    <dd className="mt-0.5 text-text-primary">
                      {formatRunTime(job.lastRun?.finishedAt ?? null)}
                    </dd>
                  </div>
                </dl>
                {job.lastRun?.errorMessage && (
                  <p className="mt-4 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800">
                    {job.lastRun.errorMessage}
                  </p>
                )}
              </Card>
            )
          })}
        </div>

        <p className="text-xs text-text-muted">
          Manual runs are audited and limited to this tenant. The scheduler itself still
          runs only when enabled by the operator.
        </p>
      </div>
    </RequirePermission>
  )
}
