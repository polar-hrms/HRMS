import { useQuery } from '@tanstack/react-query'
import { PageHeader } from '../../components/ui/PageHeader'
import { isAxiosError } from 'axios'
import { RequirePermission } from '../../components/RequirePermission'
import { fetchMyShift } from './api'
import { formatDate, formatShiftWindow } from './format'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import type { ShiftAssignment } from './types'

export function MyShiftPage() {
  const shiftQuery = useQuery({
    queryKey: ['my-shift'],
    queryFn: fetchMyShift,
    retry: false,
  })

  const columns: Column<ShiftAssignment>[] = [
    { key: 'shift', header: 'Shift', render: (assignment) => assignment.shiftName ?? '-' },
    {
      key: 'from',
      header: 'From',
      render: (assignment) => formatDate(assignment.effectiveFrom),
    },
    {
      key: 'to',
      header: 'To',
      render: (assignment) =>
        assignment.effectiveTo ? formatDate(assignment.effectiveTo) : 'Open',
    },
    { key: 'reason', header: 'Reason', render: (assignment) => assignment.changeReason || '-' },
  ]

  const notLinked =
    shiftQuery.isError &&
    isAxiosError(shiftQuery.error) &&
    shiftQuery.error.response?.status === 404

  return (
    <RequirePermission permission="SHIFT_SELF_READ">
      <div className="max-w-4xl mx-auto space-y-4">
        <PageHeader title="My Shift" description="Your current schedule and shift assignment history." />

        {shiftQuery.isLoading && (
          <Card className="p-4 text-text-secondary" padded={false}>
            Loading your shift...
          </Card>
        )}

        {notLinked && (
          <Card className="p-4" padded={false}>
            <p className="text-text-secondary text-sm">
              Your account is not linked to an employee profile yet. Contact HR to
              complete the setup.
            </p>
          </Card>
        )}

        {shiftQuery.isError && !notLinked && (
          <Card className="p-4" padded={false}>
            <p className="text-red-700 text-sm">Unable to load your shift.</p>
            <button
              type="button"
              onClick={() => shiftQuery.refetch()}
              className="mt-3 px-3 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90"
            >
              Retry
            </button>
          </Card>
        )}

        {shiftQuery.data && (
          <>
            <Card className="p-4" padded={false}>
              <p className="text-xs font-semibold uppercase tracking-wider text-text-muted">
                Employee
              </p>
              <p className="mt-1 text-sm text-text-primary">
                {shiftQuery.data.employeeName}
                <span className="ml-2 font-mono text-xs text-text-muted">
                  {shiftQuery.data.employeeCode}
                </span>
              </p>
            </Card>

            <Card className="p-4 space-y-3" padded={false}>
              <h2 className="text-lg font-semibold text-text-primary">Current shift</h2>
              {!shiftQuery.data.current ? (
                <div className="rounded-lg border border-dashed border-border-default p-4">
                  <p className="text-sm text-text-secondary">
                    No shift is currently effective for you.
                  </p>
                </div>
              ) : (
                <div className="rounded-lg border border-brand-blue/30 bg-brand-blue/5 p-4 space-y-2">
                  <div className="flex flex-col gap-1 sm:flex-row sm:items-center sm:justify-between">
                    <p className="text-base font-semibold text-text-primary">
                      {shiftQuery.data.current.shiftName ?? 'Shift'}
                      {shiftQuery.data.current.shiftCode && (
                        <span className="ml-2 font-mono text-xs text-text-secondary">
                          {shiftQuery.data.current.shiftCode}
                        </span>
                      )}
                    </p>
                    {shiftQuery.data.current.effectiveFrom && (
                      <p className="text-sm text-text-secondary">
                        {formatDate(shiftQuery.data.current.effectiveFrom)} -{' '}
                        {shiftQuery.data.current.effectiveTo
                          ? formatDate(shiftQuery.data.current.effectiveTo)
                          : 'Open'}
                      </p>
                    )}
                  </div>
                  <p className="text-sm text-text-primary">
                    {formatShiftWindow(shiftQuery.data.current)}
                  </p>
                  {shiftQuery.data.current.swapApplied && (
                    <p className="text-xs text-text-secondary">
                      Swapped with {shiftQuery.data.current.swappedWithName ?? 'a colleague'} for{' '}
                      {formatDate(shiftQuery.data.current.asOfDate)}.
                    </p>
                  )}
                  {shiftQuery.data.current.isOvernight && (
                    <p className="text-xs text-text-secondary">
                      This shift ends on the next calendar day
                      {shiftQuery.data.current.endsAtLocal
                        ? ` (${shiftQuery.data.current.endsAtLocal.slice(11, 16)})`
                        : ''}
                      .
                    </p>
                  )}
                  <p className="text-xs text-text-secondary">
                    As of {formatDate(shiftQuery.data.current.asOfDate)}
                  </p>
                </div>
              )}
            </Card>

            <Card className="p-4 space-y-3" padded={false}>
              <h2 className="text-lg font-semibold text-text-primary">Assignment history</h2>
              <DataTable
                data={shiftQuery.data.history}
                columns={columns}
                rowKey={(assignment) => assignment.shiftAssignmentId}
                caption="Assignment history"
                empty={{ title: "No shift assignments recorded." }}
              />
            </Card>
          </>
        )}
      </div>
    </RequirePermission>
  )
}
