import { useMemo, useState } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useAuth } from '../../auth/AuthContext'
import { Button } from '../../components/ui/Button'
import { PageHeader } from '../../components/ui/PageHeader'
import { ReportSchedulesPanel } from './ReportSchedulesPanel'
import { useToast } from '../../components/ui/toastContext'
import { downloadReportExport, fetchReport, fetchReportCatalogue } from './api'
import type { ReportQuery } from './types'

const REPORT_PERMISSIONS = [
  'EMPLOYEE_READ',
  'EMPLOYEE_READ_TEAM',
  'ATTENDANCE_READ',
  'ATTENDANCE_TEAM_READ',
  'LEAVE_BALANCE_READ',
  'LEAVE_BALANCE_READ_TEAM',
  'SHIFT_ASSIGNMENT_READ',
  'AUDIT_LOG_READ',
]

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

function isoDate(date: Date) {
  return date.toISOString().slice(0, 10)
}

function defaultRange() {
  const to = new Date()
  const from = new Date()
  from.setDate(from.getDate() - 30)
  return { from: isoDate(from), to: isoDate(to) }
}

function formatCell(value: unknown) {
  if (value === null || value === undefined || value === '') return '—'
  if (typeof value === 'boolean') return value ? 'Yes' : 'No'
  return String(value)
}

export function ReportsPage() {
  const { user } = useAuth()
  const { push } = useToast()
  const canRead =
    user?.permissions.some((permission) => REPORT_PERMISSIONS.includes(permission)) ??
    false
  const range = useMemo(() => defaultRange(), [])
  const [selectedCode, setSelectedCode] = useState('')
  const [from, setFrom] = useState(range.from)
  const [to, setTo] = useState(range.to)
  const [status, setStatus] = useState('')
  const [q, setQ] = useState('')
  const [applied, setApplied] = useState<{ from: string; to: string }>(range)
  const [page, setPage] = useState(0)

  const catalogue = useQuery({
    queryKey: ['report-catalogue'],
    queryFn: fetchReportCatalogue,
    enabled: canRead,
    retry: false,
  })

  const activeCode = selectedCode || (catalogue.data?.[0]?.code ?? '')

  const filters: ReportQuery = {
    from: applied.from || undefined,
    to: applied.to || undefined,
    status: status.trim() || undefined,
    q: q.trim() || undefined,
    page,
    size: 20,
  }

  const report = useQuery({
    queryKey: ['report', activeCode, filters],
    queryFn: () => fetchReport(activeCode, filters),
    enabled: canRead && Boolean(activeCode),
    retry: false,
  })

  const exportMutation = useMutation({
    mutationFn: (format: 'csv' | 'xlsx') =>
      downloadReportExport(activeCode, { ...filters, format }),
    onSuccess: (blob, format) => {
      saveBlob(blob, `report-${activeCode.toLowerCase()}-${applied.from}-to-${applied.to}.${format}`)
      push({ tone: 'success', title: 'Report export downloaded.' })
    },
    onError: () => {
      push({
        tone: 'error',
        title: 'Unable to export the report',
        description: 'Check your permissions and try again.',
      })
    },
  })

  if (!canRead) {
    return (
      <div role="alert" className="mx-auto max-w-6xl rounded-lg bg-red-50 p-4">
        <p className="text-sm text-red-800">
          You do not have permission to view reports.
        </p>
      </div>
    )
  }

  const items = catalogue.data ?? []
  const data = report.data

  return (
    <div className="space-y-4">
      <PageHeader
        title="Reports"
        description="Standard reports with role-scoped data, filters and CSV or XLSX export."
        actions={
          <div className="flex gap-2">
            <Button
              type="button"
              variant="secondary"
              disabled={!activeCode || exportMutation.isPending}
              onClick={() => exportMutation.mutate('csv')}
            >
              Export CSV
            </Button>
            <Button
              type="button"
              variant="secondary"
              disabled={!activeCode || exportMutation.isPending}
              onClick={() => exportMutation.mutate('xlsx')}
            >
              Export XLSX
            </Button>
          </div>
        }
      />

      {catalogue.isLoading && (
        <div className="rounded-lg border border-border-default bg-white p-4 text-text-secondary">
          Loading reports...
        </div>
      )}
      {catalogue.isError && (
        <div role="alert" className="rounded-lg bg-red-50 p-4">
          <p className="text-sm text-red-800">Unable to load the reports catalogue.</p>
        </div>
      )}

      {catalogue.data && (
        <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
          {items.map((item) => (
            <button
              key={item.code}
              type="button"
              onClick={() => {
                setSelectedCode(item.code)
                setPage(0)
              }}
              aria-pressed={item.code === activeCode}
              className={`rounded-lg border p-3 text-left text-sm ${
                item.code === activeCode
                  ? 'border-brand-navy bg-brand-navy/5'
                  : 'border-border-default bg-white hover:border-brand-navy'
              }`}
            >
              <span className="block font-medium text-text-primary">{item.title}</span>
              <span className="mt-1 block text-xs text-text-secondary">
                {item.description}
              </span>
            </button>
          ))}
          {items.length === 0 && (
            <p className="text-sm text-text-secondary">
              No reports are available for your role.
            </p>
          )}
        </div>
      )}

      <form
        className="flex flex-wrap items-end gap-3 rounded-lg border border-border-default bg-white p-4"
        onSubmit={(event) => {
          event.preventDefault()
          setPage(0)
          setApplied({ from, to })
        }}
      >
        <label className="text-sm font-medium text-text-secondary">
          From
          <input
            type="date"
            value={from}
            onChange={(event) => setFrom(event.target.value)}
            className="mt-1 block rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        <label className="text-sm font-medium text-text-secondary">
          To
          <input
            type="date"
            value={to}
            onChange={(event) => setTo(event.target.value)}
            className="mt-1 block rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        <label className="text-sm font-medium text-text-secondary">
          Status
          <input
            value={status}
            onChange={(event) => {
              setStatus(event.target.value)
              setPage(0)
            }}
            placeholder="Optional status"
            className="mt-1 block w-40 rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        <label className="text-sm font-medium text-text-secondary">
          Search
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
          className="rounded-lg bg-brand-navy px-3 py-2 text-sm font-medium text-white hover:bg-brand-navy/90"
        >
          Apply filters
        </button>
      </form>

      {report.isLoading && (
        <div className="rounded-lg border border-border-default bg-white p-4 text-text-secondary">
          Loading report...
        </div>
      )}
      {report.isError && (
        <div role="alert" className="rounded-lg bg-red-50 p-4">
          <p className="text-sm text-red-800">Unable to load the selected report.</p>
          <button
            type="button"
            onClick={() => report.refetch()}
            className="mt-2 text-sm font-medium text-red-800 underline"
          >
            Retry
          </button>
        </div>
      )}

      {data && (
        <>
          <div className="overflow-x-auto rounded-lg border border-border-default bg-white">
            <table className="min-w-full text-left text-xs">
              <caption className="sr-only">{data.title}</caption>
              <thead className="bg-surface-muted">
                <tr>
                  {data.columns.map((column) => (
                    <th key={column.key} className="px-3 py-2 text-text-secondary">
                      {column.label}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {data.content.map((row, index) => (
                  <tr key={index} className="border-t border-border-default">
                    {data.columns.map((column) => (
                      <td key={column.key} className="px-3 py-2 text-text-primary">
                        {formatCell(row[column.key])}
                      </td>
                    ))}
                  </tr>
                ))}
                {data.content.length === 0 && (
                  <tr>
                    <td
                      colSpan={Math.max(data.columns.length, 1)}
                      className="px-3 py-6 text-center text-text-secondary"
                    >
                      No rows match these report filters.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <div className="flex items-center justify-between text-sm text-text-secondary">
            <span>
              Page {data.page + 1} of {Math.max(data.totalPages, 1)} · {data.totalElements} rows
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

      <ReportSchedulesPanel />
    </div>
  )
}
