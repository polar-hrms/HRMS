import { useState } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useAuth } from '../../auth/AuthContext'
import { Button } from '../../components/ui/Button'
import { PageHeader } from '../../components/ui/PageHeader'
import { useToast } from '../../components/ui/toastContext'
import { downloadMusterExport, fetchMuster } from './api'
import {
  STATUS_CLASSES,
  currentMonthValue,
  formatMinutes,
  monthRange,
  statusLabel,
} from './format'
import { ATTENDANCE_STATUSES, type AttendanceMusterResponse } from './types'

function saveBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  URL.revokeObjectURL(url)
}

function dayNumber(date: string) {
  return date.slice(8, 10)
}

export function MusterRollPage() {
  const { user } = useAuth()
  const { push } = useToast()
  const canRead =
    (user?.permissions.includes('ATTENDANCE_READ') ?? false) ||
    (user?.permissions.includes('ATTENDANCE_TEAM_READ') ?? false)
  const initial = monthRange(currentMonthValue())
  const [month, setMonth] = useState(currentMonthValue())
  const [status, setStatus] = useState('')
  const [q, setQ] = useState('')
  const [applied, setApplied] = useState({ from: initial.from, to: initial.to })
  const [page, setPage] = useState(0)

  const query = useQuery({
    queryKey: ['attendance-muster', applied, status, q, page],
    queryFn: () =>
      fetchMuster({
        from: applied.from,
        to: applied.to,
        status: status || undefined,
        q: q.trim() || undefined,
        page,
        size: 50,
      }),
    enabled: canRead,
    retry: false,
  })

  const exportMutation = useMutation({
    mutationFn: (format: 'csv' | 'xlsx') =>
      downloadMusterExport({
        from: applied.from,
        to: applied.to,
        status: status || undefined,
        q: q.trim() || undefined,
        format,
      }),
    onSuccess: (blob, format) => {
      saveBlob(blob, `attendance-muster-${applied.from}-to-${applied.to}.${format}`)
      push({ tone: 'success', title: 'Muster roll export downloaded.' })
    },
    onError: () => {
      push({
        tone: 'error',
        title: 'Unable to export the muster roll',
        description: 'Check your permissions and try again.',
      })
    },
  })

  if (!canRead) {
    return (
      <div role="alert" className="mx-auto max-w-6xl rounded-lg bg-red-50 p-4">
        <p className="text-sm text-red-800">
          You do not have permission to view the muster roll.
        </p>
      </div>
    )
  }

  const data: AttendanceMusterResponse | undefined = query.data

  return (
    <div className="space-y-4">
      <PageHeader
        title="Muster Roll"
        description="Monthly employee attendance register with marks, lock state and export."
        actions={
          <div className="flex gap-2">
            <Button
              type="button"
              variant="secondary"
              disabled={exportMutation.isPending}
              onClick={() => exportMutation.mutate('csv')}
            >
              Export CSV
            </Button>
            <Button
              type="button"
              variant="secondary"
              disabled={exportMutation.isPending}
              onClick={() => exportMutation.mutate('xlsx')}
            >
              Export XLSX
            </Button>
          </div>
        }
      />

      <form
        className="flex flex-wrap items-end gap-3 rounded-lg border border-border-default bg-white p-4"
        onSubmit={(event) => {
          event.preventDefault()
          setPage(0)
          setApplied(monthRange(month || currentMonthValue()))
        }}
      >
        <label className="text-sm font-medium text-text-secondary">
          Month
          <input
            type="month"
            value={month}
            onChange={(event) => setMonth(event.target.value)}
            className="mt-1 block rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        <label className="text-sm font-medium text-text-secondary">
          Status
          <select
            value={status}
            onChange={(event) => {
              setStatus(event.target.value)
              setPage(0)
            }}
            className="mt-1 block rounded-lg border border-border-default px-3 py-2 text-sm"
          >
            <option value="">All statuses</option>
            {ATTENDANCE_STATUSES.map((value) => (
              <option key={value} value={value}>
                {statusLabel(value)}
              </option>
            ))}
          </select>
        </label>
        <label className="text-sm font-medium text-text-secondary">
          Employee
          <input
            value={q}
            onChange={(event) => {
              setQ(event.target.value)
              setPage(0)
            }}
            placeholder="Name or code"
            className="mt-1 block w-48 rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        <button
          type="submit"
          className="rounded-lg bg-brand-blue px-3 py-2 text-sm font-medium text-white hover:bg-brand-blue/90"
        >
          Apply filters
        </button>
      </form>

      {query.isLoading && (
        <div className="rounded-lg border border-border-default bg-white p-4 text-text-secondary">
          Loading muster roll...
        </div>
      )}
      {query.isError && (
        <div role="alert" className="rounded-lg bg-red-50 p-4">
          <p className="text-sm text-red-800">Unable to load the muster roll.</p>
          <button
            type="button"
            onClick={() => query.refetch()}
            className="mt-2 text-sm font-medium text-red-800 underline"
          >
            Retry
          </button>
        </div>
      )}

      {data && (
        <>
          {data.periodLocked && (
            <p className="rounded-lg bg-amber-50 p-3 text-sm text-amber-800">
              This period is locked. The muster roll remains readable.
            </p>
          )}
          <div className="overflow-x-auto rounded-lg border border-border-default bg-white">
            <table className="min-w-full text-left text-xs">
              <caption className="sr-only">Attendance muster roll</caption>
              <thead className="bg-surface-muted">
                <tr>
                  <th className="sticky left-0 z-10 bg-surface-muted px-3 py-2 text-text-secondary">
                    Employee
                  </th>
                  {data.dates.map((date) => (
                    <th key={date} className="px-2 py-2 text-center text-text-secondary">
                      {dayNumber(date)}
                    </th>
                  ))}
                  <th className="px-2 py-2 text-center text-text-secondary">Present</th>
                  <th className="px-2 py-2 text-center text-text-secondary">Absent</th>
                  <th className="px-2 py-2 text-center text-text-secondary">Worked</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((row) => (
                  <tr key={row.employeeId} className="border-t border-border-default">
                    <th className="sticky left-0 z-10 bg-white px-3 py-2 font-medium text-text-primary">
                      <span className="block">{row.employeeName ?? '-'}</span>
                      <span className="font-mono text-[10px] text-text-muted">
                        {row.employeeCode}
                      </span>
                    </th>
                    {row.days.map((day) => (
                      <td key={day.date} className="px-1 py-1 text-center">
                        <span
                          title={`${day.date}: ${statusLabel(day.status)}${day.locked ? ' (locked)' : ''}`}
                          className={`inline-block min-w-7 rounded px-1 py-0.5 text-[10px] font-medium ${
                            STATUS_CLASSES[day.status] ?? STATUS_CLASSES.NOT_MARKED
                          }`}
                        >
                          {day.status === 'NOT_MARKED' ? '—' : day.status.charAt(0)}
                        </span>
                      </td>
                    ))}
                    <td className="px-2 py-1 text-center tabular-nums">{row.totals.presentDays}</td>
                    <td className="px-2 py-1 text-center tabular-nums">{row.totals.absentDays}</td>
                    <td className="px-2 py-1 text-center tabular-nums">
                      {formatMinutes(row.totals.totalWorkedMinutes)}
                    </td>
                  </tr>
                ))}
                {data.content.length === 0 && (
                  <tr>
                    <td colSpan={data.dates.length + 4} className="px-3 py-6 text-center text-text-secondary">
                      No employees match these muster filters.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <div className="flex items-center justify-between text-sm text-text-secondary">
            <span>
              Page {data.page + 1} of {Math.max(data.totalPages, 1)} · {data.totalElements} employees
            </span>
            <div className="flex gap-2">
              <Button
                type="button"
                variant="secondary"
                disabled={data.page <= 0}
                onClick={() => setPage((current) => Math.max(0, current - 1))}
              >
                Previous
              </Button>
              <Button
                type="button"
                variant="secondary"
                disabled={data.page + 1 >= data.totalPages}
                onClick={() => setPage((current) => current + 1)}
              >
                Next
              </Button>
            </div>
          </div>
        </>
      )}
    </div>
  )
}
