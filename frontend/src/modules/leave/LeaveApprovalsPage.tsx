import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { EmployeePicker } from '../../components/EmployeePicker'
import { RequirePermission } from '../../components/RequirePermission'
import { TextAreaField, TextField } from '../../components/FormFields'
import { Button } from '../../components/ui/Button'
import { DataTable, type Column, type DataTableSort } from '../../components/ui/DataTable'
import { PageHeader } from '../../components/ui/PageHeader'
import { useToast } from '../../components/ui/toastContext'
import {
  approveLeave,
  createLeaveDelegation,
  fetchLeaveDelegations,
  fetchLeaveRequest,
  fetchLeaveRequests,
  rejectLeave,
  revokeLeaveDelegation,
} from './api'
import { ApprovalTimeline } from './ApprovalTimeline'
import { invalidateDashboardCounts } from '../dashboard/dashboardCache'
import { formatDays, formatLeaveDate, formatLeaveDateTime } from './format'
import type { LeaveRequest } from './types'
import { Card } from '../../components/ui/Card'

export function LeaveApprovalsPage() {
  const queryClient = useQueryClient()
  const { push } = useToast()
  const [selected, setSelected] = useState<LeaveRequest | null>(null)
  const [employeeId, setEmployeeId] = useState('')
  const [remarks, setRemarks] = useState('')
  const [sort, setSort] = useState<{ field: string; direction: 'asc' | 'desc' }>({
    field: 'appliedAt',
    direction: 'desc',
  })
  const [delegateId, setDelegateId] = useState('')
  const [delegationStart, setDelegationStart] = useState('')
  const [delegationEnd, setDelegationEnd] = useState('')
  const [delegationReason, setDelegationReason] = useState('')

  const pendingQuery = useQuery({
    queryKey: ['leave-requests', 'approvals', 'PENDING', sort, employeeId],
    queryFn: () =>
      fetchLeaveRequests({
        page: 0,
        size: 50,
        status: 'PENDING',
        employeeId: employeeId || undefined,
        sort: sort.field,
        direction: sort.direction,
      }),
    retry: false,
  })

  const detailQuery = useQuery({
    queryKey: ['leave-request', 'detail', selected?.leaveRequestId],
    queryFn: () => fetchLeaveRequest(selected!.leaveRequestId),
    enabled: selected !== null,
    retry: false,
  })

  const delegationsQuery = useQuery({
    queryKey: ['leave-delegations'],
    queryFn: fetchLeaveDelegations,
    retry: false,
  })

  const createDelegationMutation = useMutation({
    mutationFn: () =>
      createLeaveDelegation({
        delegateEmployeeId: delegateId,
        startDate: delegationStart,
        endDate: delegationEnd,
        reason: delegationReason.trim() || null,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Approval delegation created.' })
      setDelegateId('')
      setDelegationStart('')
      setDelegationEnd('')
      setDelegationReason('')
      queryClient.invalidateQueries({ queryKey: ['leave-delegations'] })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to create delegation',
        description: apiErrorMessage(error, 'Unable to create the approval delegation.'),
      })
    },
  })

  const revokeDelegationMutation = useMutation({
    mutationFn: (delegationId: string) => revokeLeaveDelegation(delegationId),
    onSuccess: () => {
      push({ tone: 'success', title: 'Approval delegation revoked.' })
      queryClient.invalidateQueries({ queryKey: ['leave-delegations'] })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to revoke delegation',
        description: apiErrorMessage(error, 'Unable to revoke the approval delegation.'),
      })
    },
  })

  const onSuccess = (text: string) => {
    push({ tone: 'success', title: text })
    setSelected(null)
    setRemarks('')
    queryClient.invalidateQueries({ queryKey: ['leave-requests'] })
    // Keep the shared dashboard KPI and sidebar approval counts fresh.
    invalidateDashboardCounts(queryClient)
  }

  const approveMutation = useMutation({
    mutationFn: ({ requestId, reviewRemarks }: { requestId: string; reviewRemarks: string }) =>
      approveLeave(requestId, {
        reviewRemarks: reviewRemarks.trim() || null,
      }),
    onSuccess: () => onSuccess('Leave request approved.'),
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to approve leave',
        description: apiErrorMessage(error, 'Unable to approve the leave request.'),
      })
    },
  })

  const rejectMutation = useMutation({
    mutationFn: ({ requestId, reviewRemarks }: { requestId: string; reviewRemarks: string }) =>
      rejectLeave(requestId, {
        reviewRemarks: reviewRemarks.trim() || null,
      }),
    onSuccess: () => onSuccess('Leave request rejected.'),
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to reject leave',
        description: apiErrorMessage(error, 'Unable to reject the leave request.'),
      })
    },
  })

  const busy = approveMutation.isPending || rejectMutation.isPending
  const sortProps: DataTableSort = {
    field: sort.field,
    direction: sort.direction,
    onChange: (field) =>
      setSort((current) =>
        current.field === field
          ? { field, direction: current.direction === 'asc' ? 'desc' : 'asc' }
          : { field, direction: 'asc' }
      ),
  }

  const columns: Column<LeaveRequest>[] = [
    {
      key: 'employee',
      header: 'Employee',
      render: (request) => (
        <span className="font-medium text-text-primary">
          {request.employeeName ?? request.employeeCode ?? 'Employee'}
        </span>
      ),
    },
    {
      key: 'leaveType',
      header: 'Leave type',
      render: (request) => request.leaveTypeName ?? request.leaveTypeCode ?? 'Leave',
    },
    {
      key: 'startDate',
      header: 'Dates',
      sortable: true,
      render: (request) =>
        `${formatLeaveDate(request.startDate)} – ${formatLeaveDate(request.endDate)}${
          request.halfDay ? ` (${request.halfDaySide?.toLowerCase()})` : ''
        }`,
    },
    {
      key: 'days',
      header: 'Days',
      sortable: true,
      render: (request) => formatDays(request.totalDays),
    },
    {
      key: 'reason',
      header: 'Reason',
      render: (request) => request.reason,
    },
    {
      key: 'stage',
      header: 'Approval stage',
      render: (request) =>
        request.currentStageName ? (
          <span className="text-sm text-text-secondary">
            Stage {request.currentStageOrder ?? 1} · {request.currentStageName}
            {request.currentApproverName ? ` (${request.currentApproverName})` : ''}
          </span>
        ) : (
          '—'
        ),
    },
    {
      key: 'appliedAt',
      header: 'Applied',
      sortable: true,
      render: (request) => formatLeaveDateTime(request.appliedAt),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (request) => (
        <Button
          variant="ghost"
          size="sm"
          onClick={() => {
            setSelected(request)
            setRemarks('')
          }}
        >
          Review
        </Button>
      ),
    },
  ]

  return (
    <RequirePermission permission="LEAVE_REQUEST_APPROVE">
      <div className="space-y-4">
        <PageHeader
          title="Leave Approvals"
          description="Review pending leave requests for your team or the tenant. Approval deducts the ledger balance and marks attendance as on leave."
        />

        <Card className="p-4" padded={false}>
          <div className="max-w-sm">
            <EmployeePicker
              label="Filter by employee"
              value={employeeId}
              onChange={(next) => setEmployeeId(next)}
              placeholder="All employees"
            />
          </div>
        </Card>

        <Card className="p-4 space-y-4" padded={false}>
          <div>
            <h2 className="text-lg font-semibold text-text-primary">
              Approval delegations
            </h2>
            <p className="text-sm text-text-secondary">
              Delegate your approval authority for a date range to another active
              employee who holds leave approval permission. The delegate can act
              only on stages you would normally approve, and every action shows
              both the delegator and the delegate in the audit trail.
            </p>
          </div>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            <EmployeePicker
              label="Delegate employee"
              value={delegateId}
              onChange={(next) => setDelegateId(next)}
              placeholder="Select a delegate"
            />
            <TextField
              label="Delegation start date"
              type="date"
              value={delegationStart}
              onChange={(event) => setDelegationStart(event.target.value)}
            />
            <TextField
              label="Delegation end date"
              type="date"
              value={delegationEnd}
              onChange={(event) => setDelegationEnd(event.target.value)}
            />
            <div className="sm:col-span-2 lg:col-span-3">
              <TextAreaField
                label="Delegation reason"
                name="delegationReason"
                rows={2}
                maxLength={500}
                value={delegationReason}
                onChange={setDelegationReason}
              />
            </div>
          </div>
          <button
            type="button"
            disabled={
              createDelegationMutation.isPending ||
              !delegateId ||
              !delegationStart ||
              !delegationEnd
            }
            onClick={() => createDelegationMutation.mutate()}
            className="px-4 py-2 text-sm font-medium text-white bg-brand-navy rounded-lg hover:bg-brand-navy/90 disabled:opacity-60"
          >
            Create delegation
          </button>
          {delegationsQuery.isError ? (
            <p className="text-sm text-red-700">Unable to load delegations.</p>
          ) : (delegationsQuery.data?.length ?? 0) > 0 ? (
            <ul className="divide-y divide-border-subtle rounded-lg border border-border-subtle">
              {delegationsQuery.data!.map((delegation) => (
                <li
                  key={delegation.delegationId}
                  className="flex flex-col gap-2 p-3 text-sm sm:flex-row sm:items-center sm:justify-between"
                >
                  <span className="text-text-secondary">
                    <span className="font-medium text-text-primary">
                      {delegation.delegatorName ?? 'Delegator'}
                    </span>{' '}
                    →{' '}
                    <span className="font-medium text-text-primary">
                      {delegation.delegateName ?? 'Delegate'}
                    </span>{' '}
                    · {formatLeaveDate(delegation.startDate)} –{' '}
                    {formatLeaveDate(delegation.endDate)} ·{' '}
                    {delegation.active ? 'Active' : 'Revoked'}
                  </span>
                  {delegation.active && (
                    <Button
                      variant="ghost"
                      size="sm"
                      disabled={revokeDelegationMutation.isPending}
                      onClick={() =>
                        revokeDelegationMutation.mutate(delegation.delegationId)
                      }
                    >
                      Revoke
                    </Button>
                  )}
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-sm text-text-secondary">No delegations yet.</p>
          )}
        </Card>

        <DataTable
          data={pendingQuery.data?.content}
          columns={columns}
          rowKey={(request) => request.leaveRequestId}
          loading={pendingQuery.isLoading}
          error={pendingQuery.isError ? pendingQuery.error : undefined}
          onRetry={() => pendingQuery.refetch()}
          sort={sortProps}
          caption="Pending leave requests"
          empty={{
            title: 'No pending leave requests need review.',
            description: 'New requests will appear here when employees apply.',
          }}
        />

        {selected && (
          <Card className="p-4 space-y-4" padded={false}>
            <div className="flex flex-col gap-2 sm:flex-row sm:items-start sm:justify-between">
              <div>
                <h2 className="text-lg font-semibold text-text-primary">
                  Review · {selected.employeeName ?? selected.employeeCode ?? 'Employee'}
                </h2>
                <p className="text-sm text-text-secondary">
                  {selected.leaveTypeName ?? selected.leaveTypeCode} ·{' '}
                  {formatLeaveDate(selected.startDate)} –{' '}
                  {formatLeaveDate(selected.endDate)} · {formatDays(selected.totalDays)}{' '}
                  day(s)
                </p>
              </div>
              <button
                type="button"
                onClick={() => setSelected(null)}
                className="text-sm text-text-secondary hover:underline"
              >
                Close
              </button>
            </div>
            <p className="text-sm text-text-secondary">
              <span className="font-medium">Reason:</span> {selected.reason}
            </p>
            {selected.currentStageName && (
              <p className="rounded-lg bg-surface-muted p-3 text-sm text-text-secondary">
                <span className="font-medium text-text-primary">
                  Stage {selected.currentStageOrder ?? 1} · {selected.currentStageName}
                </span>
                {selected.currentApproverName
                  ? ` · Awaiting ${selected.currentApproverName}`
                  : ''}
                {selected.canReview === true
                  ? '. You can act on this stage as an administrator or assigned approver.'
                  : '. You are not the assigned approver for this stage.'}
              </p>
            )}
            <div>
              <h3 className="mb-2 text-sm font-semibold text-text-primary">
                Approval history
              </h3>
              {detailQuery.isLoading ? (
                <p className="text-sm text-text-secondary">Loading history...</p>
              ) : (
                <ApprovalTimeline approvals={detailQuery.data?.approvals} />
              )}
            </div>
            <TextAreaField
              label="Review remarks"
              name="reviewRemarks"
              rows={3}
              value={remarks}
              onChange={setRemarks}
            />
            <div className="flex flex-wrap gap-3">
              <button
                type="button"
                disabled={busy || selected.canReview !== true}
                onClick={() => {
                  approveMutation.mutate({
                    requestId: selected.leaveRequestId,
                    reviewRemarks: remarks,
                  })
                }}
                className="px-4 py-2 text-sm font-medium text-white bg-green-600 rounded-lg hover:bg-green-700 disabled:opacity-60"
              >
                Approve
              </button>
              <button
                type="button"
                disabled={busy || selected.canReview !== true}
                onClick={() => {
                  rejectMutation.mutate({
                    requestId: selected.leaveRequestId,
                    reviewRemarks: remarks,
                  })
                }}
                className="px-4 py-2 text-sm font-medium text-white bg-red-600 rounded-lg hover:bg-red-700 disabled:opacity-60"
              >
                Reject
              </button>
            </div>
          </Card>
        )}
      </div>
    </RequirePermission>
  )
}
