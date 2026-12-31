import { useState } from 'react'
import { invalidateDashboardCounts } from '../dashboard/dashboardCache'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Modal } from '../../components/ui/Modal'
import { useToast } from '../../components/ui/toastContext'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import {
  SelectField,
  TextAreaField,
  TextField,
} from '../../components/FormFields'
import { StatusBadge } from '../../components/StatusBadge'
import {
  createRegularization,
  fetchMissingPunches,
  regularizeMissingPunch,
} from './api'
import type { MissingPunch } from './types'

function isoDate(date: Date): string {
  return date.toISOString().slice(0, 10)
}

const INITIAL_FROM = isoDate(new Date(Date.now() - 30 * 24 * 60 * 60 * 1000))
const INITIAL_TO = isoDate(new Date())

function toLocalDateTime(iso: string | null): string {
  if (!iso) {
    return ''
  }
  const date = new Date(iso)
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(
    date.getDate(),
  )}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function formatTime(iso: string | null): string {
  return iso ? new Date(iso).toLocaleTimeString([], { timeStyle: 'short' }) : '—'
}

interface ResolveDraft {
  checkIn: string
  checkOut: string
  reason: string
}

export function MissingPunchesPage() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canWrite = user?.permissions.includes('ATTENDANCE_WRITE') ?? false
  const [from, setFrom] = useState(INITIAL_FROM)
  const [to, setTo] = useState(INITIAL_TO)
  const [status, setStatus] = useState('AUTO_DETECTED')
  const [resolving, setResolving] = useState<MissingPunch | null>(null)
  const [draft, setDraft] = useState<ResolveDraft>({
    checkIn: '',
    checkOut: '',
    reason: '',
  })

  const punchesQuery = useQuery({
    queryKey: ['missing-punches', { from, to, status }],
    queryFn: () =>
      fetchMissingPunches({
        from,
        to,
        status: status || undefined,
      }),
    enabled: Boolean(from && to),
  })

  const resolveMutation = useMutation({
    mutationFn: async () => {
      if (!resolving) {
        throw new Error('No missing punch selected')
      }
      const regularization = await createRegularization({
        attendanceDate: resolving.attendanceDate,
        requestedCheckIn: draft.checkIn || null,
        requestedCheckOut: draft.checkOut || null,
        reason: draft.reason.trim(),
      })
      return regularizeMissingPunch(
        resolving.missingPunchId,
        regularization.regularizationRequestId,
        draft.reason.trim(),
      )
    },
    onSuccess: () => {
      push({
        tone: 'success',
        title: 'Missing punch linked to a regularization request.',
      })
      setResolving(null)
      queryClient.invalidateQueries({ queryKey: ['missing-punches'] })
      invalidateDashboardCounts(queryClient)
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to regularize the missing punch.',
        description: apiErrorMessage(error, 'Check the date and times.'),
      }),
  })

  const openResolve = (punch: MissingPunch) => {
    setResolving(punch)
    setDraft({
      checkIn: toLocalDateTime(punch.expectedCheckInAt),
      checkOut: toLocalDateTime(punch.expectedCheckOutAt),
      reason: '',
    })
  }

  const columns: Column<MissingPunch>[] = [
    { key: 'date', header: 'Date', render: (punch) => punch.attendanceDate },
    {
      key: 'employee',
      header: 'Employee',
      render: (punch) =>
        punch.employeeName
          ? `${punch.employeeName} (${punch.employeeCode})`
          : punch.employeeCode,
    },
    {
      key: 'expected',
      header: 'Expected',
      render: (punch) =>
        `${formatTime(punch.expectedCheckInAt)} – ${formatTime(
          punch.expectedCheckOutAt,
        )}`,
    },
    {
      key: 'actual',
      header: 'Actual',
      render: (punch) =>
        `${formatTime(punch.actualCheckInAt)} – ${formatTime(
          punch.actualCheckOutAt,
        )}`,
    },
    {
      key: 'gap',
      header: 'Missing',
      render: (punch) =>
        [
          punch.actualCheckInAt ? null : 'check-in',
          punch.actualCheckOutAt ? null : 'check-out',
        ]
          .filter(Boolean)
          .join(', '),
    },
    {
      key: 'status',
      header: 'Status',
      render: (punch) => <StatusBadge status={punch.punchStatus} />,
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (punch) =>
        canWrite && punch.punchStatus === 'AUTO_DETECTED' ? (
          <button
            type="button"
            className="text-sm font-medium text-brand-navy hover:underline"
            onClick={() => openResolve(punch)}
          >
            Regularize
          </button>
        ) : null,
    },
  ]

  return (
    <div className="space-y-4">
      <PageHeader
        title="Missing punches"
        description="The early-morning job flags completed shifts without a check-in or check-out. Regularize by creating a linked attendance correction."
      />

      <Card padded={false} className="p-4">
        <div className="grid gap-3 sm:grid-cols-3">
          <TextField
            label="From"
            name="missing-from"
            type="date"
            value={from}
            onChange={(event) => setFrom(event.target.value)}
          />
          <TextField
            label="To"
            name="missing-to"
            type="date"
            value={to}
            onChange={(event) => setTo(event.target.value)}
          />
          <SelectField
            label="Status"
            name="missing-status"
            value={status}
            onChange={setStatus}
            options={[
              { value: '', label: 'All statuses' },
              { value: 'AUTO_DETECTED', label: 'Auto detected' },
              { value: 'REGULARIZED', label: 'Regularized' },
              { value: 'IGNORED', label: 'Ignored' },
            ]}
          />
        </div>
      </Card>

      <DataTable
        data={punchesQuery.data}
        columns={columns}
        rowKey={(punch) => punch.missingPunchId}
        loading={punchesQuery.isLoading}
        error={punchesQuery.isError ? punchesQuery.error : undefined}
        onRetry={() => punchesQuery.refetch()}
        caption="Missing punches"
        empty={{
          title: 'No missing punches.',
          description: 'Completed attendance has both a check-in and a check-out.',
        }}
      />

      <Modal
        open={resolving !== null}
        title="Regularize missing punch"
        description={
          resolving
            ? `${resolving.employeeName ?? ''} · ${resolving.attendanceDate}`
            : ''
        }
        onClose={() => setResolving(null)}
        footer={
          <>
            <button
              type="button"
              className="rounded-lg border border-border-default px-4 py-2 text-sm"
              onClick={() => setResolving(null)}
            >
              Cancel
            </button>
            <button
              type="button"
              className="rounded-lg bg-brand-navy px-4 py-2 text-sm font-medium text-white disabled:opacity-60"
              disabled={
                resolveMutation.isPending || draft.reason.trim().length < 5
              }
              onClick={() => resolveMutation.mutate()}
            >
              Create regularization
            </button>
          </>
        }
      >
        <div className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <TextField
              label="Check-in"
              name="missing-check-in"
              type="datetime-local"
              value={draft.checkIn}
              onChange={(event) =>
                setDraft({ ...draft, checkIn: event.target.value })
              }
            />
            <TextField
              label="Check-out"
              name="missing-check-out"
              type="datetime-local"
              value={draft.checkOut}
              onChange={(event) =>
                setDraft({ ...draft, checkOut: event.target.value })
              }
            />
          </div>
          <TextAreaField
            label="Reason"
            name="missing-reason"
            rows={3}
            value={draft.reason}
            onChange={(value) => setDraft({ ...draft, reason: value })}
          />
          <p className="text-xs text-text-muted">
            The correction follows the normal regularization approval flow.
          </p>
        </div>
      </Modal>
    </div>
  )
}
