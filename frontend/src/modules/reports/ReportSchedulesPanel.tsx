import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { Card } from '../../components/ui/Card'
import {
  createReportSchedule,
  deleteReportSchedule,
  fetchReportSchedules,
  runReportScheduleNow,
} from './api'

export function ReportSchedulesPanel() {
  const { user } = useAuth()
  const canManage =
    user?.permissions.includes('SCHEDULER_JOB_RUN') ?? false
  const queryClient = useQueryClient()
  const [reportCode, setReportCode] = useState('HEADCOUNT')
  const [format, setFormat] = useState('CSV')
  const [frequency, setFrequency] = useState('DAILY')
  const [recipients, setRecipients] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)

  const schedulesQuery = useQuery({
    queryKey: ['report-schedules'],
    queryFn: fetchReportSchedules,
    enabled: canManage,
    retry: false,
  })

  const createMutation = useMutation({
    mutationFn: () =>
      createReportSchedule({
        reportCode,
        format,
        frequency,
        recipients: recipients
          .split(',')
          .map((item) => item.trim())
          .filter(Boolean),
      }),
    onSuccess: () => {
      setError(null)
      setMessage('Report schedule created.')
      setRecipients('')
      queryClient.invalidateQueries({ queryKey: ['report-schedules'] })
    },
    onError: (err) => {
      setMessage(null)
      setError(apiErrorMessage(err, 'Unable to create the report schedule.'))
    },
  })

  const runMutation = useMutation({
    mutationFn: (scheduleId: string) => runReportScheduleNow(scheduleId),
    onSuccess: (schedule) => {
      setError(null)
      setMessage(`Schedule ran with status ${schedule.lastStatus ?? 'unknown'}.`)
      queryClient.invalidateQueries({ queryKey: ['report-schedules'] })
    },
    onError: (err) => {
      setMessage(null)
      setError(apiErrorMessage(err, 'Unable to run the report schedule.'))
    },
  })

  const deleteMutation = useMutation({
    mutationFn: (scheduleId: string) => deleteReportSchedule(scheduleId),
    onSuccess: () => {
      setError(null)
      setMessage('Report schedule deleted.')
      queryClient.invalidateQueries({ queryKey: ['report-schedules'] })
    },
    onError: (err) => {
      setMessage(null)
      setError(apiErrorMessage(err, 'Unable to delete the report schedule.'))
    },
  })

  if (!canManage) {
    return null
  }

  return (
    <Card className="space-y-4 p-4" padded={false}>
      <div>
        <h2 className="text-lg font-semibold text-text-primary">
          Scheduled reports
        </h2>
        <p className="text-sm text-text-secondary">
          Email a CSV or XLSX report to tenant users on a daily, weekly or
          monthly schedule. Recipients must be active users in this tenant.
        </p>
      </div>

      {error && (
        <div role="alert" className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-800">
          {error}
        </div>
      )}
      {message && (
        <div className="rounded-lg bg-green-50 px-3 py-2 text-sm text-green-800">
          {message}
        </div>
      )}

      <div className="grid gap-3 sm:grid-cols-2">
        <label className="text-sm font-medium text-text-secondary">
          Report code
          <input
            aria-label="Schedule report code"
            value={reportCode}
            onChange={(event) => setReportCode(event.target.value.toUpperCase())}
            className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary"
          />
        </label>
        <label className="text-sm font-medium text-text-secondary">
          Format
          <select
            aria-label="Schedule format"
            value={format}
            onChange={(event) => setFormat(event.target.value)}
            className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary"
          >
            <option value="CSV">CSV</option>
            <option value="XLSX">XLSX</option>
          </select>
        </label>
        <label className="text-sm font-medium text-text-secondary">
          Frequency
          <select
            aria-label="Schedule frequency"
            value={frequency}
            onChange={(event) => setFrequency(event.target.value)}
            className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary"
          >
            <option value="DAILY">DAILY</option>
            <option value="WEEKLY">WEEKLY</option>
            <option value="MONTHLY">MONTHLY</option>
          </select>
        </label>
        <label className="text-sm font-medium text-text-secondary">
          Recipients (comma separated emails)
          <input
            aria-label="Schedule recipients"
            value={recipients}
            onChange={(event) => setRecipients(event.target.value)}
            className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary"
          />
        </label>
      </div>
      <button
        type="button"
        disabled={
          createMutation.isPending || !reportCode.trim() || !recipients.trim()
        }
        onClick={() => createMutation.mutate()}
        className="rounded-lg bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/90 disabled:opacity-60"
      >
        Create schedule
      </button>

      {schedulesQuery.isLoading && (
        <p className="text-sm text-text-secondary">Loading schedules...</p>
      )}
      {schedulesQuery.data && schedulesQuery.data.length === 0 && (
        <p className="text-sm text-text-secondary">No schedules yet.</p>
      )}
      {schedulesQuery.data && schedulesQuery.data.length > 0 && (
        <ul className="divide-y divide-border-default">
          {schedulesQuery.data.map((schedule) => (
            <li key={schedule.scheduleId} className="flex flex-wrap items-center justify-between gap-2 py-2 text-sm">
              <span>
                <span className="font-medium text-text-primary">
                  {schedule.reportCode}
                </span>{' '}
                · {schedule.format} · {schedule.frequency} ·{' '}
                {schedule.recipients.join(', ')}
                {schedule.lastStatus ? ` · last: ${schedule.lastStatus}` : ''}
              </span>
              <span className="flex gap-3">
                <button
                  type="button"
                  onClick={() => runMutation.mutate(schedule.scheduleId)}
                  disabled={runMutation.isPending}
                  className="text-brand-navy hover:underline disabled:opacity-60"
                >
                  Run now
                </button>
                <button
                  type="button"
                  onClick={() => deleteMutation.mutate(schedule.scheduleId)}
                  disabled={deleteMutation.isPending}
                  className="text-red-600 hover:underline disabled:opacity-60"
                >
                  Delete
                </button>
              </span>
            </li>
          ))}
        </ul>
      )}
    </Card>
  )
}
