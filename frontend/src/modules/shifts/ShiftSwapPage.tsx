import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Combobox } from '../../components/ui/Combobox'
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
import { fetchEmployees } from '../employees/api'
import {
  cancelShiftSwap,
  createShiftSwap,
  fetchMyShift,
  fetchShiftSwaps,
  recordShiftSwapConsent,
  reviewShiftSwap,
} from './api'
import type { ShiftSwap } from './types'
import { invalidateDashboardCounts } from '../dashboard/dashboardCache'

const TODAY = new Date().toISOString().slice(0, 10)

export function ShiftSwapPage() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canCreate =
    user?.permissions.includes('SHIFT_SWAP_CREATE') ?? false
  const canReview =
    user?.permissions.includes('SHIFT_SWAP_REVIEW') ?? false

  const [status, setStatus] = useState('')
  const [requestOpen, setRequestOpen] = useState(false)
  const [targetEmployeeId, setTargetEmployeeId] = useState('')
  const [swapDate, setSwapDate] = useState(TODAY)
  const [reason, setReason] = useState('')

  const swapsQuery = useQuery({
    queryKey: ['shift-swaps', status],
    queryFn: () => fetchShiftSwaps(status || undefined),
  })

  const employeesQuery = useQuery({
    queryKey: ['employees', 'swap-options'],
    queryFn: () =>
      fetchEmployees({ page: 0, size: 200, employmentStatus: 'ACTIVE' }),
    enabled: canCreate,
  })

  const myShiftQuery = useQuery({
    queryKey: ['my-shift'],
    queryFn: fetchMyShift,
    retry: false,
    enabled: canCreate,
  })
  const myEmployeeId = myShiftQuery.data?.employeeId ?? null

  const createMutation = useMutation({
    mutationFn: () =>
      createShiftSwap({
        targetEmployeeId,
        swapDate,
        reason: reason.trim(),
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Swap request submitted.' })
      setRequestOpen(false)
      setTargetEmployeeId('')
      setReason('')
      queryClient.invalidateQueries({ queryKey: ['shift-swaps'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to request the swap.',
        description: apiErrorMessage(
          error,
          'Both employees need a fixed shift on that date.',
        ),
      }),
  })

  const reviewMutation = useMutation({
    mutationFn: (input: {
      swapRequestId: string
      action: 'approve' | 'reject' | 'cancel' | 'accept' | 'decline'
    }) => {
      if (input.action === 'cancel') {
        return cancelShiftSwap(input.swapRequestId)
      }
      if (input.action === 'accept' || input.action === 'decline') {
        return recordShiftSwapConsent(input.swapRequestId, input.action)
      }
      return reviewShiftSwap(input.swapRequestId, input.action)
    },
    onSuccess: () => {
      push({ tone: 'success', title: 'Swap request updated.' })
      queryClient.invalidateQueries({ queryKey: ['shift-swaps'] })
      invalidateDashboardCounts(queryClient)
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to update the swap request.',
        description: apiErrorMessage(error, 'Try again.'),
      }),
  })

  const columns: Column<ShiftSwap>[] = useMemo(
    () => [
      {
        key: 'date',
        header: 'Date',
        render: (swap) => (
          <span className="whitespace-nowrap">{swap.swapDate}</span>
        ),
      },
      {
        key: 'requester',
        header: 'Requester',
        render: (swap) => (
          <span className="whitespace-nowrap">
            {swap.requesterName
              ? `${swap.requesterName} (${swap.requesterCode})`
              : swap.requesterCode}
          </span>
        ),
      },
      {
        key: 'target',
        header: 'Swap with',
        render: (swap) => (
          <span className="whitespace-nowrap">
            {swap.targetName
              ? `${swap.targetName} (${swap.targetCode})`
              : swap.targetCode}
          </span>
        ),
      },
      {
        key: 'reason',
        header: 'Reason',
        render: (swap) => (
          <span className="block min-w-[220px] max-w-[360px]">
            {swap.reason}
          </span>
        ),
      },
      {
        key: 'status',
        header: 'Status',
        render: (swap) => <StatusBadge status={swap.status} />,
      },
      {
        key: 'actions',
        header: '',
        align: 'right',
        render: (swap) => {
          const isTarget = myEmployeeId !== null && swap.targetEmployeeId === myEmployeeId
          const isRequester = myEmployeeId !== null && swap.requesterId === myEmployeeId
          const canConsent =
            canCreate &&
            isTarget &&
            swap.status === 'AWAITING_TARGET_CONSENT' &&
            swap.consentStatus === 'PENDING'
          const canCancel =
            canCreate &&
            isRequester &&
            (swap.status === 'PENDING' || swap.status === 'AWAITING_TARGET_CONSENT')
          const canReviewNow =
            canReview && swap.status === 'PENDING' && swap.consentStatus === 'ACCEPTED'
          if (!canConsent && !canCancel && !canReviewNow) {
            return null
          }
          return (
            <div className="flex justify-end gap-3">
              {canConsent && (
                <>
                  <button
                    type="button"
                    className="text-sm font-medium text-emerald-700 hover:underline"
                    onClick={() =>
                      reviewMutation.mutate({
                        swapRequestId: swap.swapRequestId,
                        action: 'accept',
                      })
                    }
                  >
                    Accept
                  </button>
                  <button
                    type="button"
                    className="text-sm font-medium text-red-700 hover:underline"
                    onClick={() =>
                      reviewMutation.mutate({
                        swapRequestId: swap.swapRequestId,
                        action: 'decline',
                      })
                    }
                  >
                    Decline
                  </button>
                </>
              )}
              {canReviewNow && (
                <>
                  <button
                    type="button"
                    className="text-sm font-medium text-emerald-700 hover:underline"
                    onClick={() =>
                      reviewMutation.mutate({
                        swapRequestId: swap.swapRequestId,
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
                      reviewMutation.mutate({
                        swapRequestId: swap.swapRequestId,
                        action: 'reject',
                      })
                    }
                  >
                    Reject
                  </button>
                </>
              )}
              {canCancel && (
                <button
                  type="button"
                  className="text-sm font-medium text-text-secondary hover:underline"
                  onClick={() =>
                    reviewMutation.mutate({
                      swapRequestId: swap.swapRequestId,
                      action: 'cancel',
                    })
                  }
                >
                  Cancel
                </button>
              )}
            </div>
          )
        },
      },
    ],
    [canCreate, canReview, myEmployeeId, reviewMutation],
  )

  return (
    <div className="space-y-4">
      <PageHeader
        title="Shift swaps"
        description={
          canReview
            ? 'Review swap requests from your team. Approved swaps change which shift each employee works on the date.'
            : 'Request a one-day swap with a colleague who has a fixed shift on the same date.'
        }
        actions={
          canCreate ? (
            <button
              type="button"
              className="inline-flex items-center gap-1 rounded-lg bg-brand-blue px-4 py-2 text-sm font-medium text-white hover:bg-brand-blue/90"
              onClick={() => setRequestOpen(true)}
            >
              <Plus className="h-4 w-4" aria-hidden /> Request swap
            </button>
          ) : undefined
        }
      />

      <Card padded={false} className="p-4">
        <div className="max-w-xs">
          <SelectField
            label="Status"
            name="swap-status"
            value={status}
            onChange={setStatus}
            options={[
              { value: '', label: 'All statuses' },
              { value: 'AWAITING_TARGET_CONSENT', label: 'Awaiting consent' },
              { value: 'PENDING', label: 'Pending' },
              { value: 'APPROVED', label: 'Approved' },
              { value: 'REJECTED', label: 'Rejected' },
              { value: 'DECLINED', label: 'Declined' },
              { value: 'CANCELLED', label: 'Cancelled' },
            ]}
          />
        </div>
      </Card>

      <DataTable
        data={swapsQuery.data}
        columns={columns}
        rowKey={(swap) => swap.swapRequestId}
        loading={swapsQuery.isLoading}
        error={swapsQuery.isError ? swapsQuery.error : undefined}
        onRetry={() => swapsQuery.refetch()}
        caption="Shift swap requests"
        empty={{
          title: 'No swap requests.',
          description: 'Requests appear here for the requester and the reviewer.',
        }}
      />

      <Modal
        open={requestOpen}
        title="Request a shift swap"
        description="The colleague must have a fixed shift assignment on the selected date."
        onClose={() => setRequestOpen(false)}
        footer={
          <>
            <button
              type="button"
              className="rounded-lg border border-border-default px-4 py-2 text-sm"
              onClick={() => setRequestOpen(false)}
            >
              Cancel
            </button>
            <button
              type="button"
              className="rounded-lg bg-brand-blue px-4 py-2 text-sm font-medium text-white disabled:opacity-60"
              disabled={
                createMutation.isPending ||
                !targetEmployeeId ||
                !swapDate ||
                reason.trim().length < 5
              }
              onClick={() => createMutation.mutate()}
            >
              Submit request
            </button>
          </>
        }
      >
        <div className="space-y-4">
          <Combobox
            label="Swap with"
            name="swap-target"
            value={targetEmployeeId}
            onChange={setTargetEmployeeId}
            options={
              employeesQuery.data?.content.map((employee) => ({
                value: employee.employeeId,
                label: `${employee.firstName} ${employee.lastName}`,
                hint: employee.employeeCode,
              })) ?? []
            }
            loading={employeesQuery.isLoading}
          />
          <TextField
            label="Date"
            name="swapDate"
            type="date"
            value={swapDate}
            onChange={(event) => setSwapDate(event.target.value)}
          />
          <TextAreaField
            label="Reason"
            name="swap-reason"
            rows={3}
            value={reason}
            onChange={setReason}
          />
        </div>
      </Modal>
    </div>
  )
}
