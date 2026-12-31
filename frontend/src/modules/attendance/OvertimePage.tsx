import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card, CardHeader } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Combobox } from '../../components/ui/Combobox'
import { Modal } from '../../components/ui/Modal'
import { Skeleton } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import {
  SelectField,
  TextAreaField,
  TextField,
} from '../../components/FormFields'
import { StatusBadge } from '../../components/StatusBadge'
import { fetchEmployees } from '../employees/api'
import {
  approveOvertime,
  fetchOvertimeEntries,
  fetchOvertimePolicy,
  rejectOvertime,
  updateOvertimePolicy,
} from './api'
import type {
  OvertimeEntry,
  OvertimePolicy,
  OvertimePolicyRequest,
} from './types'
import { invalidateDashboardCounts } from '../dashboard/dashboardCache'

function isoDate(date: Date): string {
  return date.toISOString().slice(0, 10)
}

function monthStart(): string {
  const now = new Date()
  return isoDate(new Date(now.getFullYear(), now.getMonth(), 1))
}

const INITIAL_FROM = monthStart()
const INITIAL_TO = isoDate(new Date())

function formatOt(minutes: number): string {
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours === 0) {
    return `${rest}m`
  }
  return rest === 0 ? `${hours}h` : `${hours}h ${rest}m`
}

const defaultPolicy: OvertimePolicyRequest = {
  policyName: 'Standard Overtime',
  dailyCapMinutes: 180,
  weeklyCapMinutes: 720,
  monthlyCapMinutes: 2880,
  minimumOtMinutes: 30,
  weekdayMultiplier: 1.5,
  weekendMultiplier: 2,
  holidayMultiplier: 3,
  approvalRequired: true,
  effectiveFrom: INITIAL_TO,
}

function toPolicyRequest(policy: OvertimePolicy): OvertimePolicyRequest {
  return {
    policyName: policy.policyName,
    eligibilityEmploymentTypeIds: policy.eligibilityEmploymentTypeIds,
    dailyCapMinutes: policy.dailyCapMinutes,
    weeklyCapMinutes: policy.weeklyCapMinutes,
    monthlyCapMinutes: policy.monthlyCapMinutes,
    minimumOtMinutes: policy.minimumOtMinutes,
    weekdayMultiplier: policy.weekdayMultiplier,
    weekendMultiplier: policy.weekendMultiplier,
    holidayMultiplier: policy.holidayMultiplier,
    approvalRequired: policy.approvalRequired,
    effectiveFrom: policy.effectiveFrom,
  }
}

function OvertimePolicyForm({
  initial,
  canWrite,
}: {
  initial: OvertimePolicy | null
  canWrite: boolean
}) {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [policy, setPolicy] = useState<OvertimePolicyRequest>(() =>
    initial ? toPolicyRequest(initial) : defaultPolicy,
  )

  const savePolicy = useMutation({
    mutationFn: () => updateOvertimePolicy(policy),
    onSuccess: () => {
      push({ tone: 'success', title: 'Overtime policy saved.' })
      queryClient.invalidateQueries({ queryKey: ['overtime-policy'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to save the overtime policy.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  return (
    <Card>
      <CardHeader
        title="Overtime policy"
        description="Caps are per employee and per day; rates apply to weekday, weekend and holiday work."
      />
      <div className="mt-4 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <TextField
          label="Policy name"
          name="policyName"
          value={policy.policyName}
          disabled={!canWrite}
          onChange={(event) =>
            setPolicy({ ...policy, policyName: event.target.value })
          }
        />
        <TextField
          label="Daily cap (minutes)"
          name="dailyCapMinutes"
          type="number"
          min={1}
          value={policy.dailyCapMinutes}
          disabled={!canWrite}
          onChange={(event) =>
            setPolicy({
              ...policy,
              dailyCapMinutes: Number(event.target.value),
            })
          }
        />
        <TextField
          label="Weekly cap (minutes)"
          name="weeklyCapMinutes"
          type="number"
          min={1}
          value={policy.weeklyCapMinutes}
          disabled={!canWrite}
          onChange={(event) =>
            setPolicy({
              ...policy,
              weeklyCapMinutes: Number(event.target.value),
            })
          }
        />
        <TextField
          label="Monthly cap (minutes)"
          name="monthlyCapMinutes"
          type="number"
          min={1}
          value={policy.monthlyCapMinutes}
          disabled={!canWrite}
          onChange={(event) =>
            setPolicy({
              ...policy,
              monthlyCapMinutes: Number(event.target.value),
            })
          }
        />
        <TextField
          label="Minimum overtime (minutes)"
          name="minimumOtMinutes"
          type="number"
          min={1}
          value={policy.minimumOtMinutes}
          disabled={!canWrite}
          onChange={(event) =>
            setPolicy({
              ...policy,
              minimumOtMinutes: Number(event.target.value),
            })
          }
        />
        <TextField
          label="Effective from"
          name="effectiveFrom"
          type="date"
          value={policy.effectiveFrom}
          disabled={!canWrite}
          onChange={(event) =>
            setPolicy({ ...policy, effectiveFrom: event.target.value })
          }
        />
        <TextField
          label="Weekday multiplier"
          name="weekdayMultiplier"
          type="number"
          step="0.01"
          min={1}
          value={policy.weekdayMultiplier}
          disabled={!canWrite}
          onChange={(event) =>
            setPolicy({
              ...policy,
              weekdayMultiplier: Number(event.target.value),
            })
          }
        />
        <TextField
          label="Weekend multiplier"
          name="weekendMultiplier"
          type="number"
          step="0.01"
          min={1}
          value={policy.weekendMultiplier}
          disabled={!canWrite}
          onChange={(event) =>
            setPolicy({
              ...policy,
              weekendMultiplier: Number(event.target.value),
            })
          }
        />
        <TextField
          label="Holiday multiplier"
          name="holidayMultiplier"
          type="number"
          step="0.01"
          min={1}
          value={policy.holidayMultiplier}
          disabled={!canWrite}
          onChange={(event) =>
            setPolicy({
              ...policy,
              holidayMultiplier: Number(event.target.value),
            })
          }
        />
      </div>
      <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-border-subtle pt-4">
        <label className="flex items-center gap-2 text-sm text-text-secondary">
          <input
            type="checkbox"
            checked={policy.approvalRequired}
            disabled={!canWrite}
            onChange={(event) =>
              setPolicy({
                ...policy,
                approvalRequired: event.target.checked,
              })
            }
          />
          Overtime needs approval
        </label>
        {canWrite && (
          <button
            type="button"
            className="rounded-lg bg-brand-blue px-4 py-2 text-sm font-medium text-white hover:bg-brand-blue/90 disabled:opacity-60"
            disabled={savePolicy.isPending}
            onClick={() => savePolicy.mutate()}
          >
            Save policy
          </button>
        )}
      </div>
    </Card>
  )
}

export function OvertimePage() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canRead = user?.permissions.includes('ATTENDANCE_READ') ?? false
  const canWrite = user?.permissions.includes('ATTENDANCE_WRITE') ?? false
  const canConfigure =
    user?.permissions.includes('ATTENDANCE_POLICY_WRITE') ?? false

  const [from, setFrom] = useState(INITIAL_FROM)
  const [to, setTo] = useState(INITIAL_TO)
  const [status, setStatus] = useState('')
  const [employeeId, setEmployeeId] = useState('')
  const [rejecting, setRejecting] = useState<OvertimeEntry | null>(null)
  const [remarks, setRemarks] = useState('')

  const policyQuery = useQuery({
    queryKey: ['overtime-policy'],
    queryFn: fetchOvertimePolicy,
    enabled: canRead,
  })

  const employeesQuery = useQuery({
    queryKey: ['employees', 'overtime-options'],
    queryFn: () =>
      fetchEmployees({ page: 0, size: 200, employmentStatus: 'ACTIVE' }),
    enabled: canRead,
  })

  const entriesQuery = useQuery({
    queryKey: ['overtime-entries', { from, to, status, employeeId }],
    queryFn: () =>
      fetchOvertimeEntries({
        from,
        to,
        status: status || undefined,
        employeeId: employeeId || undefined,
      }),
    enabled: canRead && Boolean(from && to),
  })

  const review = useMutation({
    mutationFn: (input: { entryId: string; approve: boolean; note?: string }) =>
      input.approve
        ? approveOvertime(input.entryId, input.note)
        : rejectOvertime(input.entryId, input.note),
    onSuccess: () => {
      push({ tone: 'success', title: 'Overtime entry updated.' })
      setRejecting(null)
      setRemarks('')
      queryClient.invalidateQueries({ queryKey: ['overtime-entries'] })
      invalidateDashboardCounts(queryClient)
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to review the overtime entry.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  const columns: Column<OvertimeEntry>[] = [
    { key: 'date', header: 'Date', render: (entry) => entry.attendanceDate },
    {
      key: 'employee',
      header: 'Employee',
      render: (entry) =>
        entry.employeeName
          ? `${entry.employeeName} (${entry.employeeCode})`
          : entry.employeeCode,
    },
    { key: 'type', header: 'Type', render: (entry) => entry.otType },
    {
      key: 'minutes',
      header: 'Overtime',
      render: (entry) => formatOt(entry.otMinutes),
    },
    { key: 'multiplier', header: 'Rate', render: (entry) => `${entry.multiplier}x` },
    {
      key: 'status',
      header: 'Status',
      render: (entry) => <StatusBadge status={entry.approvalStatus} />,
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (entry) =>
        canWrite && entry.approvalStatus === 'PENDING' ? (
          <div className="flex justify-end gap-3">
            <button
              type="button"
              className="text-sm font-medium text-emerald-700 hover:underline"
              onClick={() =>
                review.mutate({ entryId: entry.overtimeEntryId, approve: true })
              }
            >
              Approve
            </button>
            <button
              type="button"
              className="text-sm font-medium text-red-700 hover:underline"
              onClick={() => setRejecting(entry)}
            >
              Reject
            </button>
          </div>
        ) : null,
    },
  ]

  return (
    <div className="space-y-4">
      <PageHeader
        title="Overtime"
        description="Review overtime calculated from completed attendance and set the caps and rates used by the daily job."
      />

      {canConfigure &&
        (policyQuery.isLoading ? (
          <Card>
            <Skeleton className="h-24 w-full" />
          </Card>
        ) : (
          <OvertimePolicyForm
            key={policyQuery.data?.overtimePolicyId ?? 'default'}
            initial={policyQuery.data ?? null}
            canWrite={canConfigure}
          />
        ))}

      <Card padded={false} className="p-4">
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
          <TextField
            label="From"
            name="overtime-from"
            type="date"
            value={from}
            onChange={(event) => setFrom(event.target.value)}
          />
          <TextField
            label="To"
            name="overtime-to"
            type="date"
            value={to}
            onChange={(event) => setTo(event.target.value)}
          />
          <SelectField
            label="Status"
            name="overtime-status"
            value={status}
            onChange={setStatus}
            options={[
              { value: '', label: 'All statuses' },
              { value: 'PENDING', label: 'Pending' },
              { value: 'APPROVED', label: 'Approved' },
              { value: 'REJECTED', label: 'Rejected' },
            ]}
          />
          <div className="lg:col-span-2">
            <Combobox
              label="Employee"
              name="overtime-employee"
              value={employeeId}
              onChange={setEmployeeId}
              options={
                employeesQuery.data?.content.map((employee) => ({
                  value: employee.employeeId,
                  label: `${employee.firstName} ${employee.lastName}`,
                  hint: employee.employeeCode,
                })) ?? []
              }
              placeholder="All employees"
            />
          </div>
        </div>
      </Card>

      <DataTable
        data={entriesQuery.data}
        columns={columns}
        rowKey={(entry) => entry.overtimeEntryId}
        loading={entriesQuery.isLoading}
        error={entriesQuery.isError ? entriesQuery.error : undefined}
        onRetry={() => entriesQuery.refetch()}
        caption="Overtime entries"
        empty={{
          title: 'No overtime entries for this period.',
          description:
            'The daily overtime job creates entries after attendance is completed.',
        }}
      />

      <Modal
        open={rejecting !== null}
        title="Reject overtime"
        description="The rejection reason is stored on the entry."
        onClose={() => setRejecting(null)}
        footer={
          <>
            <button
              type="button"
              className="rounded-lg border border-border-default px-4 py-2 text-sm"
              onClick={() => setRejecting(null)}
            >
              Cancel
            </button>
            <button
              type="button"
              className="rounded-lg bg-red-600 px-4 py-2 text-sm font-medium text-white"
              disabled={review.isPending || !remarks.trim()}
              onClick={() => {
                if (rejecting) {
                  review.mutate({
                    entryId: rejecting.overtimeEntryId,
                    approve: false,
                    note: remarks.trim(),
                  })
                }
              }}
            >
              Reject
            </button>
          </>
        }
      >
        <TextAreaField
          label="Reason"
          name="overtime-rejection-reason"
          rows={3}
          value={remarks}
          onChange={setRemarks}
        />
      </Modal>
    </div>
  )
}
