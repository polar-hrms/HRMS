import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { fetchApprovalInbox } from './api'

const TYPE_TABS = [
  { value: '', label: 'All' },
  { value: 'LEAVE', label: 'Leave' },
  { value: 'REGULARIZATION', label: 'Regularization' },
  { value: 'OVERTIME', label: 'Overtime' },
  { value: 'SHIFT_SWAP', label: 'Shift swaps' },
] as const

export function ApprovalInboxPage() {
  const [type, setType] = useState('')
  const [page, setPage] = useState(0)

  const inboxQuery = useQuery({
    queryKey: ['approval-inbox', type, page],
    queryFn: () =>
      fetchApprovalInbox({
        type: type || undefined,
        page,
        size: 20,
        sort: 'submittedAt',
        direction: 'desc',
      }),
  })

  const counts = inboxQuery.data?.counts
  const items = inboxQuery.data?.items ?? []

  const countFor = (value: string) => {
    if (!counts) return null
    switch (value) {
      case 'LEAVE':
        return counts.leave
      case 'REGULARIZATION':
        return counts.regularization
      case 'OVERTIME':
        return counts.overtime
      case 'SHIFT_SWAP':
        return counts.shiftSwap
      default:
        return counts.total
    }
  }

  return (
    <div className="space-y-4">
      <PageHeader
        title="Pending approvals"
        description="All pending leave, attendance, overtime and shift swap reviews in one place."
      />

      <div className="flex flex-wrap gap-2">
        {TYPE_TABS.map((tab) => (
          <button
            key={tab.value}
            type="button"
            onClick={() => {
              setType(tab.value)
              setPage(0)
            }}
            className={`rounded-lg border px-3 py-2 text-sm font-medium ${
              type === tab.value
                ? 'border-brand-navy bg-brand-navy text-white'
                : 'border-border-default bg-surface-white text-text-secondary hover:text-text-primary'
            }`}
          >
            {tab.label}
            {counts ? ` (${countFor(tab.value)})` : ''}
          </button>
        ))}
      </div>

      <Card padded={false} className="p-4">
        {inboxQuery.isLoading ? (
          <p className="text-sm text-text-secondary">Loading pending approvals...</p>
        ) : inboxQuery.isError ? (
          <div className="flex items-center gap-3">
            <p className="text-sm text-red-700">
              {apiErrorMessage(inboxQuery.error, 'Unable to load pending approvals.')}
            </p>
            <Button type="button" variant="secondary" onClick={() => inboxQuery.refetch()}>
              Retry
            </Button>
          </div>
        ) : items.length === 0 ? (
          <p className="text-sm text-text-secondary">No pending approvals in this view.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead>
                <tr className="border-b border-border-default text-left text-text-secondary">
                  <th className="py-2 pr-4 font-medium">Type</th>
                  <th className="py-2 pr-4 font-medium">Employee</th>
                  <th className="py-2 pr-4 font-medium">Details</th>
                  <th className="py-2 pr-4 font-medium">Date</th>
                  <th className="py-2 pr-4 font-medium">Submitted</th>
                  <th className="py-2 font-medium" />
                </tr>
              </thead>
              <tbody>
                {items.map((item) => (
                  <tr key={`${item.type}-${item.recordId}`} className="border-b border-border-subtle">
                    <td className="py-2 pr-4">
                      <span className="rounded-full bg-surface-muted px-2 py-0.5 text-xs font-medium text-text-secondary">
                        {item.type.replace('_', ' ')}
                      </span>
                    </td>
                    <td className="py-2 pr-4">
                      {item.employeeName || '—'}
                      <span className="block font-mono text-xs text-text-muted">
                        {item.employeeCode ?? ''}
                      </span>
                    </td>
                    <td className="py-2 pr-4">
                      <span className="font-medium text-text-primary">{item.title}</span>
                      <span className="block text-xs text-text-muted">{item.summary ?? ''}</span>
                    </td>
                    <td className="whitespace-nowrap py-2 pr-4">
                      {item.fromDate ?? '—'}
                      {item.toDate && item.toDate !== item.fromDate ? ` to ${item.toDate}` : ''}
                    </td>
                    <td className="whitespace-nowrap py-2 pr-4">
                      {item.submittedAt ? item.submittedAt.slice(0, 10) : '—'}
                    </td>
                    <td className="py-2 text-right">
                      <Link
                        to={item.deepLink}
                        className="text-sm font-medium text-brand-navy hover:underline"
                      >
                        Review
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      {inboxQuery.data && inboxQuery.data.totalPages > 1 && (
        <div className="flex items-center justify-end gap-3">
          <Button
            type="button"
            variant="secondary"
            disabled={page <= 0}
            onClick={() => setPage((current) => Math.max(current - 1, 0))}
          >
            Previous
          </Button>
          <span className="text-sm text-text-secondary">
            Page {page + 1} of {inboxQuery.data.totalPages}
          </span>
          <Button
            type="button"
            variant="secondary"
            disabled={page + 1 >= inboxQuery.data.totalPages}
            onClick={() => setPage((current) => current + 1)}
          >
            Next
          </Button>
        </div>
      )}
    </div>
  )
}
