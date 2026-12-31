import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { SelectField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { invalidateDashboardCounts } from '../dashboard/dashboardCache'
import {
  approveChangeRequest,
  fetchChangeRequestQueue,
  rejectChangeRequest,
  type ChangeRequestStatus,
} from './changeRequestsApi'

const STATUS_OPTIONS: Array<{ value: string; label: string }> = [
  { value: 'PENDING', label: 'Pending' },
  { value: 'APPROVED', label: 'Approved' },
  { value: 'REJECTED', label: 'Rejected' },
  { value: 'CANCELLED', label: 'Cancelled' },
]

export function EmployeeChangeRequestsPage() {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [status, setStatus] = useState('PENDING')

  const queueQuery = useQuery({
    queryKey: ['employee-change-requests', status],
    queryFn: () => fetchChangeRequestQueue(status as ChangeRequestStatus),
  })

  const decisionMutation = useMutation({
    mutationFn: ({ requestId, action }: { requestId: string; action: 'approve' | 'reject' }) =>
      action === 'approve'
        ? approveChangeRequest(requestId, 'Approved in change request queue')
        : rejectChangeRequest(requestId, 'Rejected in change request queue'),
    onSuccess: (result) => {
      push({
        tone: 'success',
        title:
          result.status === 'APPROVED'
            ? 'Change request approved and profile updated.'
            : 'Change request rejected.',
      })
      queryClient.invalidateQueries({ queryKey: ['employee-change-requests'] })
      invalidateDashboardCounts(queryClient)
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to review the change request.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  const rows = queueQuery.data ?? []

  return (
    <div className="space-y-4">
      <PageHeader
        title="Profile change requests"
        description="Review employee-submitted profile changes. Approved values update the employee record."
      />

      <Card className="p-4 max-w-xs" padded={false}>
        <SelectField
          label="Status filter"
          name="changeRequestStatusFilter"
          value={status}
          onChange={setStatus}
          options={STATUS_OPTIONS}
        />
      </Card>

      <Card className="p-4" padded={false}>
        {queueQuery.isLoading ? (
          <p className="text-sm text-text-secondary">Loading change requests...</p>
        ) : queueQuery.isError ? (
          <div className="flex items-center gap-3">
            <p className="text-sm text-red-700">Unable to load change requests.</p>
            <Button type="button" variant="secondary" onClick={() => queueQuery.refetch()}>
              Retry
            </Button>
          </div>
        ) : rows.length === 0 ? (
          <p className="text-sm text-text-secondary">No change requests for this status.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead>
                <tr className="border-b border-border-default text-left text-text-secondary">
                  <th className="py-2 pr-4 font-medium">Employee</th>
                  <th className="py-2 pr-4 font-medium">Field</th>
                  <th className="py-2 pr-4 font-medium">Current</th>
                  <th className="py-2 pr-4 font-medium">Requested</th>
                  <th className="py-2 pr-4 font-medium">Reason</th>
                  <th className="py-2 pr-4 font-medium">Status</th>
                  <th className="py-2 font-medium" />
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.changeRequestId} className="border-b border-border-subtle">
                    <td className="py-2 pr-4 font-medium text-text-primary">
                      {row.employeeName}
                      <span className="block text-xs text-text-secondary">{row.employeeCode}</span>
                    </td>
                    <td className="py-2 pr-4">{row.fieldName}</td>
                    <td className="py-2 pr-4">{row.oldValue ?? '—'}</td>
                    <td className="py-2 pr-4">{row.newValue}</td>
                    <td className="py-2 pr-4">{row.reason ?? '—'}</td>
                    <td className="py-2 pr-4">{row.status}</td>
                    <td className="py-2 text-right">
                      {row.status === 'PENDING' && (
                        <div className="flex justify-end gap-3">
                          <button
                            type="button"
                            className="text-sm font-medium text-brand-navy hover:underline"
                            onClick={() =>
                              decisionMutation.mutate({
                                requestId: row.changeRequestId,
                                action: 'approve',
                              })
                            }
                          >
                            Approve
                          </button>
                          <button
                            type="button"
                            className="text-sm font-medium text-red-700 hover:underline"
                            onClick={() =>
                              decisionMutation.mutate({
                                requestId: row.changeRequestId,
                                action: 'reject',
                              })
                            }
                          >
                            Reject
                          </button>
                        </div>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  )
}
