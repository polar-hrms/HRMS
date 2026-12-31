import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Modal } from '../../components/ui/Modal'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import type { ClearanceItem, LifecycleEvent } from '../../types/employee'
import {
  fetchExitProcess,
  fetchLifecycleEvents,
  initiateExit,
  recordLifecycleEvent,
  recordProbationReview,
  updateClearanceItem,
} from './api'

const EVENT_TYPES = [
  { value: 'PROMOTION', label: 'Promotion' },
  { value: 'TRANSFER', label: 'Transfer' },
  { value: 'CONFIRMATION', label: 'Confirmation' },
  { value: 'SALARY_REVISION', label: 'Salary revision' },
  { value: 'CONTRACT_RENEWAL', label: 'Contract renewal' },
  { value: 'SEPARATION', label: 'Separation' },
]

const EXIT_TYPES = [
  { value: 'RESIGNATION', label: 'Resignation' },
  { value: 'RETIREMENT', label: 'Retirement' },
  { value: 'TERMINATION', label: 'Termination' },
  { value: 'ABSCONDING', label: 'Absconding' },
]

function today(): string {
  return new Date().toISOString().slice(0, 10)
}

function inDays(days: number): string {
  const date = new Date()
  date.setDate(date.getDate() + days)
  return date.toISOString().slice(0, 10)
}

export function EmployeeLifecycleSection({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}) {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const [reviewOpen, setReviewOpen] = useState(false)
  const [values, setValues] = useState<Record<string, string>>({})
  const [review, setReview] = useState<Record<string, string>>({
    effectiveDate: today(),
    remarks: '',
  })

  const query = useQuery({
    queryKey: ['employee-lifecycle', employeeId],
    queryFn: () => fetchLifecycleEvents(employeeId),
  })

  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: ['employee-lifecycle', employeeId] })
    void queryClient.invalidateQueries({ queryKey: ['employee', employeeId] })
  }

  const saveMutation = useMutation({
    mutationFn: () =>
      recordLifecycleEvent(employeeId, {
        eventType: values.eventType ?? '',
        effectiveDate: values.effectiveDate ?? '',
        remarks: values.remarks?.trim() || undefined,
        newValues: values.designation?.trim()
          ? { designation: values.designation.trim() }
          : undefined,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Lifecycle event recorded.' })
      setOpen(false)
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to record the event',
        description: apiErrorMessage(error, 'Check the event details.'),
      }),
  })

  const reviewMutation = useMutation({
    mutationFn: () =>
      recordProbationReview(employeeId, {
        effectiveDate: review.effectiveDate,
        remarks: review.remarks?.trim() || undefined,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Probation review recorded.' })
      setReviewOpen(false)
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to record the review',
        description: apiErrorMessage(error, 'The probation review could not be saved.'),
      }),
  })

  const columns: Column<LifecycleEvent>[] = [
    {
      key: 'event',
      header: 'Event',
      render: (row) => <Badge tone="info">{row.eventType.replaceAll('_', ' ')}</Badge>,
    },
    { key: 'date', header: 'Effective', render: (row) => row.effectiveDate },
    { key: 'remarks', header: 'Remarks', render: (row) => row.remarks ?? '—' },
    {
      key: 'recorded',
      header: 'Recorded',
      render: (row) => new Date(row.createdAt).toLocaleString(),
    },
  ]

  return (
    <Card className="space-y-4 p-4" padded={false}>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-lg font-semibold text-text-primary">Lifecycle</h2>
          <p className="text-sm text-text-secondary">
            Append-only history of promotions, transfers, confirmations and separations.
          </p>
        </div>
        {canWrite && (
          <div className="flex flex-wrap gap-2">
            <Button
              variant="secondary"
              onClick={() => {
                setReview({ effectiveDate: today(), remarks: '' })
                setReviewOpen(true)
              }}
            >
              Probation review
            </Button>
            <Button
              onClick={() => {
                setValues({ eventType: 'PROMOTION', effectiveDate: today() })
                setOpen(true)
              }}
            >
              Record event
            </Button>
          </div>
        )}
      </div>

      <DataTable
        data={query.data}
        columns={columns}
        rowKey={(row) => row.lifecycleEventId}
        loading={query.isLoading}
        error={query.isError ? query.error : undefined}
        onRetry={() => query.refetch()}
        caption="Lifecycle events"
        empty={{ title: 'No lifecycle events recorded.' }}
      />

      <Modal
        open={open}
        title="Record lifecycle event"
        description="Events are append-only and cannot be edited after saving."
        onClose={() => setOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button
              onClick={() => saveMutation.mutate()}
              disabled={!values.effectiveDate}
              loading={saveMutation.isPending}
            >
              Record event
            </Button>
          </>
        }
      >
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <SelectField
            label="Event type *"
            name="lifecycle-event-type"
            value={values.eventType ?? 'PROMOTION'}
            options={EVENT_TYPES}
            onChange={(value) => setValues((v) => ({ ...v, eventType: value }))}
          />
          <TextField
            label="Effective date *"
            name="lifecycle-effective-date"
            type="date"
            value={values.effectiveDate ?? ''}
            onChange={(event) => setValues((v) => ({ ...v, effectiveDate: event.target.value }))}
          />
          <TextField
            label="New designation"
            name="lifecycle-designation"
            value={values.designation ?? ''}
            maxLength={150}
            hint="Optional. Stored in the event's new-values snapshot."
            onChange={(event) => setValues((v) => ({ ...v, designation: event.target.value }))}
          />
          <div className="sm:col-span-2">
            <TextAreaField
              label="Remarks"
              name="lifecycle-remarks"
              value={values.remarks ?? ''}
              maxLength={2000}
              onChange={(value) => setValues((v) => ({ ...v, remarks: value }))}
            />
          </div>
        </div>
      </Modal>

      <Modal
        open={reviewOpen}
        title="Probation review"
        description="Records a CONFIRMATION lifecycle event for this employee."
        onClose={() => setReviewOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setReviewOpen(false)}>
              Cancel
            </Button>
            <Button
              onClick={() => reviewMutation.mutate()}
              loading={reviewMutation.isPending}
            >
              Confirm probation
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          <TextField
            label="Effective date"
            name="probation-effective-date"
            type="date"
            value={review.effectiveDate}
            onChange={(event) =>
              setReview((current) => ({ ...current, effectiveDate: event.target.value }))
            }
          />
          <TextAreaField
            label="Review remarks"
            name="probation-remarks"
            value={review.remarks ?? ''}
            maxLength={2000}
            onChange={(value) => setReview((current) => ({ ...current, remarks: value }))}
          />
        </div>
      </Modal>
    </Card>
  )
}

export function EmployeeExitSection({
  employeeId,
  canWrite,
}: {
  employeeId: string
  canWrite: boolean
}) {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [wizardOpen, setWizardOpen] = useState(false)
  const [step, setStep] = useState(1)
  const [values, setValues] = useState<Record<string, string>>({})

  const query = useQuery({
    queryKey: ['employee-exit', employeeId],
    queryFn: () => fetchExitProcess(employeeId),
  })

  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: ['employee-exit', employeeId] })
    void queryClient.invalidateQueries({ queryKey: ['employee', employeeId] })
  }

  const startMutation = useMutation({
    mutationFn: () =>
      initiateExit(employeeId, {
        resignationDate: values.resignationDate ?? '',
        lastWorkingDay: values.lastWorkingDay ?? '',
        exitType: values.exitType ?? '',
        noticePeriodDays: values.noticePeriodDays
          ? Number(values.noticePeriodDays)
          : undefined,
        exitInterviewNotes: values.notes?.trim() || undefined,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Exit process started.' })
      setWizardOpen(false)
      setStep(1)
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to start the exit process',
        description: apiErrorMessage(error, 'Check the dates and try again.'),
      }),
  })

  const clearanceMutation = useMutation({
    mutationFn: ({ itemId, status }: { itemId: string; status: string }) =>
      updateClearanceItem(employeeId, itemId, { status }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Clearance item updated.' })
      invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to update clearance',
        description: apiErrorMessage(error, 'The clearance item could not be updated.'),
      }),
  })

  if (query.isLoading) {
    return (
      <Card className="p-4 text-sm text-text-secondary" padded={false}>
        Loading exit information…
      </Card>
    )
  }

  if (query.isError) {
    return (
      <Card className="p-4" padded={false}>
        <p role="alert" className="text-sm text-red-700">
          {apiErrorMessage(query.error, 'Unable to load the exit process.')}
        </p>
        <Button variant="secondary" className="mt-3" onClick={() => query.refetch()}>
          Retry
        </Button>
      </Card>
    )
  }

  const exit = query.data

  const columns: Column<ClearanceItem>[] = [
    { key: 'category', header: 'Category', render: (row) => row.category },
    { key: 'item', header: 'Item', render: (row) => row.itemName },
    {
      key: 'status',
      header: 'Status',
      render: (row) => (
        <Badge
          tone={
            row.status === 'CLEARED' ? 'success' : row.status === 'WAIVED' ? 'warning' : 'neutral'
          }
        >
          {row.status}
        </Badge>
      ),
    },
    {
      key: 'cleared',
      header: 'Cleared',
      render: (row) =>
        row.clearedAt ? new Date(row.clearedAt).toLocaleDateString() : '—',
    },
    ...(canWrite
      ? [
          {
            key: 'actions',
            header: 'Actions',
            align: 'right' as const,
            render: (row: ClearanceItem) => (
              <div className="flex justify-end gap-1">
                <Button
                  variant="secondary"
                  size="sm"
                  disabled={row.status !== 'PENDING' || clearanceMutation.isPending}
                  onClick={() =>
                    clearanceMutation.mutate({ itemId: row.clearanceItemId, status: 'CLEARED' })
                  }
                >
                  Clear
                </Button>
                <Button
                  variant="ghost"
                  size="sm"
                  disabled={row.status !== 'PENDING' || clearanceMutation.isPending}
                  onClick={() =>
                    clearanceMutation.mutate({ itemId: row.clearanceItemId, status: 'WAIVED' })
                  }
                >
                  Waive
                </Button>
              </div>
            ),
          },
        ]
      : []),
  ]

  return (
    <Card className="space-y-4 p-4" padded={false}>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-lg font-semibold text-text-primary">Exit Process</h2>
          <p className="text-sm text-text-secondary">
            Resignation details and the clearance checklist completed before the last working day.
          </p>
        </div>
        {!exit && canWrite && (
          <Button
            onClick={() => {
              setValues({
                resignationDate: today(),
                lastWorkingDay: inDays(30),
                exitType: 'RESIGNATION',
                noticePeriodDays: '30',
                notes: '',
              })
              setStep(1)
              setWizardOpen(true)
            }}
          >
            Start exit process
          </Button>
        )}
      </div>

      {!exit && (
        <div className="rounded-lg border border-dashed border-border-default px-4 py-8 text-center">
          <p className="text-sm text-text-secondary">
            No exit process has been started for this employee.
          </p>
        </div>
      )}

      {exit && (
        <>
          <dl className="grid grid-cols-1 gap-3 sm:grid-cols-4">
            <div>
              <dt className="text-xs uppercase tracking-wide text-text-muted">Exit type</dt>
              <dd className="text-sm font-medium text-text-primary">
                {exit.exitType.replaceAll('_', ' ')}
              </dd>
            </div>
            <div>
              <dt className="text-xs uppercase tracking-wide text-text-muted">Resignation</dt>
              <dd className="text-sm font-medium text-text-primary">{exit.resignationDate}</dd>
            </div>
            <div>
              <dt className="text-xs uppercase tracking-wide text-text-muted">Last working day</dt>
              <dd className="text-sm font-medium text-text-primary">{exit.lastWorkingDay}</dd>
            </div>
            <div>
              <dt className="text-xs uppercase tracking-wide text-text-muted">Clearance</dt>
              <dd className="flex items-center gap-2">
                <Badge
                  tone={
                    exit.clearanceStatus === 'COMPLETE'
                      ? 'success'
                      : exit.clearanceStatus === 'IN_PROGRESS'
                        ? 'warning'
                        : 'neutral'
                  }
                >
                  {exit.clearanceStatus.replaceAll('_', ' ')}
                </Badge>
                <span className="text-xs text-text-muted">
                  {exit.pendingClearanceCount} pending
                </span>
              </dd>
            </div>
          </dl>

          <DataTable
            data={exit.clearanceItems}
            columns={columns}
            rowKey={(row) => row.clearanceItemId}
            caption="Exit clearance checklist"
            empty={{ title: 'No clearance items.' }}
          />
        </>
      )}

      <Modal
        open={wizardOpen}
        title={step === 1 ? 'Start exit · details' : 'Start exit · review'}
        description={
          step === 1
            ? 'Step 1 of 2 — resignation dates and notice period.'
            : 'Step 2 of 2 — confirm and create the default clearance checklist.'
        }
        onClose={() => setWizardOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setWizardOpen(false)}>
              Cancel
            </Button>
            {step === 1 ? (
              <Button
                onClick={() => setStep(2)}
                disabled={!values.resignationDate || !values.lastWorkingDay}
              >
                Continue
              </Button>
            ) : (
              <Button
                onClick={() => startMutation.mutate()}
                loading={startMutation.isPending}
              >
                Start exit process
              </Button>
            )}
          </>
        }
      >
        <ol className="mb-4 flex items-center gap-2 text-xs" aria-label="Exit process steps">
          {['Dates & notice', 'Review & create'].map((label, index) => {
            const number = index + 1
            const isCurrent = step === number
            const isDone = step > number
            return (
              <li key={label} className="flex flex-1 items-center gap-2">
                <span
                  aria-current={isCurrent ? 'step' : undefined}
                  className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-full border text-[11px] font-semibold ${
                    isCurrent
                      ? 'border-brand-navy bg-brand-navy text-white'
                      : isDone
                        ? 'border-brand-navy bg-brand-navy/10 text-brand-navy'
                        : 'border-border-default text-text-muted'
                  }`}
                >
                  {isDone ? '✓' : number}
                </span>
                <span
                  className={
                    isCurrent
                      ? 'truncate font-medium text-text-primary'
                      : 'truncate text-text-muted'
                  }
                >
                  {label}
                </span>
                {index === 0 && (
                  <span className="h-px flex-1 bg-border-default" aria-hidden="true" />
                )}
              </li>
            )
          })}
        </ol>
        {step === 1 ? (
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <TextField
              label="Resignation date *"
              name="exit-resignation-date"
              type="date"
              value={values.resignationDate ?? ''}
              onChange={(event) =>
                setValues((v) => ({ ...v, resignationDate: event.target.value }))
              }
            />
            <TextField
              label="Last working day *"
              name="exit-last-working-day"
              type="date"
              value={values.lastWorkingDay ?? ''}
              onChange={(event) =>
                setValues((v) => ({ ...v, lastWorkingDay: event.target.value }))
              }
            />
            <SelectField
              label="Exit type *"
              name="exit-type"
              value={values.exitType ?? 'RESIGNATION'}
              options={EXIT_TYPES}
              onChange={(value) => setValues((v) => ({ ...v, exitType: value }))}
            />
            <TextField
              label="Notice period (days)"
              name="exit-notice-days"
              type="number"
              min={0}
              value={values.noticePeriodDays ?? ''}
              onChange={(event) =>
                setValues((v) => ({ ...v, noticePeriodDays: event.target.value }))
              }
            />
            <div className="sm:col-span-2">
              <TextAreaField
                label="Exit interview notes"
                name="exit-notes"
                value={values.notes ?? ''}
                maxLength={4000}
                onChange={(value) => setValues((v) => ({ ...v, notes: value }))}
              />
            </div>
          </div>
        ) : (
          <div className="space-y-3 text-sm text-text-secondary">
            <p>
              <strong className="text-text-primary">{values.exitType}</strong> · resignation{' '}
              {values.resignationDate} · last working day {values.lastWorkingDay}
            </p>
            <p>
              A six-item default clearance checklist is created for IT assets, finance,
              HR records, knowledge transfer, access revocation and facilities. Items can be
              marked cleared or waived from this tab.
            </p>
            <p className="text-xs text-text-muted">
              The employee&apos;s employment status moves to ON NOTICE.
            </p>
          </div>
        )}
      </Modal>
    </Card>
  )
}
