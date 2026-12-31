import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { cardClassName } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { ErrorState } from '../../components/ui/ErrorState'
import { SkeletonText } from '../../components/ui/Skeleton'
import {
  assignShift,
  endShiftAssignment,
  fetchEmployeeCurrentShift,
  fetchEmployeeShiftAssignments,
  fetchShifts,
} from './api'
import { formatDate, formatShiftWindow, todayIsoDate } from './format'
import type { ShiftAssignment } from './types'

interface EmployeeShiftPanelProps {
  employeeId: string
  employeeWorkLocationId?: string | null
  employeeWorkLocationName?: string | null
}

const cardClasses = `${cardClassName} p-4 space-y-4`
const inputClasses =
  'mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm focus:border-transparent focus:outline-none focus:ring-1 focus:ring-brand-blue'

export function EmployeeShiftPanel({ employeeId, employeeWorkLocationId, employeeWorkLocationName }: EmployeeShiftPanelProps) {
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const canWrite = user?.permissions.includes('SHIFT_ASSIGNMENT_WRITE') ?? false

  const [shiftId, setShiftId] = useState('')
  const [effectiveFrom, setEffectiveFrom] = useState(todayIsoDate())
  const [effectiveTo, setEffectiveTo] = useState('')
  const [changeReason, setChangeReason] = useState('')
  const [endDate, setEndDate] = useState(todayIsoDate())
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const currentQuery = useQuery({
    queryKey: ['employee-current-shift', employeeId],
    queryFn: () => fetchEmployeeCurrentShift(employeeId),
    enabled: Boolean(employeeId),
  })

  const historyQuery = useQuery({
    queryKey: ['employee-shift-assignments', employeeId],
    queryFn: () => fetchEmployeeShiftAssignments(employeeId),
    enabled: Boolean(employeeId),
  })

  const shiftOptionsQuery = useQuery({
    queryKey: ['shifts', 'assignment-options'],
    queryFn: () => fetchShifts({ page: 0, size: 100, active: true }),
    enabled: canWrite,
  })

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['employee-current-shift', employeeId] })
    queryClient.invalidateQueries({ queryKey: ['employee-shift-assignments', employeeId] })
  }

  const assignMutation = useMutation({
    mutationFn: () =>
      assignShift(employeeId, {
        shiftId,
        effectiveFrom,
        effectiveTo: effectiveTo || null,
        changeReason: changeReason.trim() || null,
      }),
    onSuccess: (assignment) => {
      refresh()
      setMessage(`Assigned ${assignment.shiftName ?? 'shift'} from ${assignment.effectiveFrom}.`)
      setError(null)
      setShiftId('')
      setEffectiveTo('')
      setChangeReason('')
    },
    onError: (mutationError) => {
      setMessage(null)
      setError(apiErrorMessage(mutationError, 'Unable to assign the shift.'))
    },
  })

  const endMutation = useMutation({
    mutationFn: () => {
      if (!currentQuery.data || !currentQuery.data.shiftAssignmentId) {
        throw new Error('No current assignment')
      }
      return endShiftAssignment(employeeId, currentQuery.data.shiftAssignmentId, endDate)
    },
    onSuccess: () => {
      refresh()
      setMessage('The current shift assignment has been ended.')
      setError(null)
    },
    onError: (mutationError) => {
      setMessage(null)
      setError(apiErrorMessage(mutationError, 'Unable to end the shift assignment.'))
    },
  })

  const handleAssign = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (!shiftId) {
      setError('Select a shift to assign.')
      return
    }
    assignMutation.mutate()
  }

  const current = currentQuery.data ?? null
  const selectedShift = shiftOptionsQuery.data?.content.find(
    (shift) => shift.shiftId === shiftId
  )
  const selectedShiftMismatch =
    Boolean(selectedShift?.applicableWorkLocationId) &&
    selectedShift?.applicableWorkLocationId !== (employeeWorkLocationId ?? '')

  const historyColumns: Column<ShiftAssignment>[] = [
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

  return (
    <div className={cardClasses}>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-lg font-semibold text-text-primary">Shift</h2>
          <p className="text-sm text-text-secondary">
            Current schedule and assignment history for this employee.
          </p>
        </div>
      </div>

      {message && (
        <div role="status" className="p-3 bg-green-50 border border-green-200 rounded-lg">
          <p className="text-green-800 text-sm">{message}</p>
        </div>
      )}
      {error && (
        <div role="alert" className="p-3 bg-red-50 border border-red-200 rounded-lg">
          <p className="text-red-800 text-sm">{error}</p>
        </div>
      )}

      {currentQuery.isLoading && <SkeletonText lines={2} />}

      {currentQuery.isError && (
        <ErrorState
          compact
          error={currentQuery.error}
          fallback="Unable to load the current shift."
          onRetry={() => currentQuery.refetch()}
        />
      )}

      {currentQuery.isSuccess && !current && (
        <div className="rounded-lg border border-dashed border-border-default p-4">
          <p className="text-sm text-text-secondary">No shift is currently effective.</p>
        </div>
      )}

      {current && (
        <div className="rounded-lg border border-brand-blue/30 bg-brand-blue/5 p-4">
          <div className="flex flex-col gap-1 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <p className="text-base font-semibold text-text-primary">
                {current.shiftName ?? 'Shift'}
                {current.shiftCode && (
                  <span className="ml-2 font-mono text-xs text-text-secondary">
                    {current.shiftCode}
                  </span>
                )}
              </p>
              <p className="text-sm text-text-secondary">{formatShiftWindow(current)}</p>
            </div>
            <p className="text-sm text-text-secondary">
              {formatDate(current.effectiveFrom)} -{' '}
              {current.effectiveTo ? formatDate(current.effectiveTo) : 'Open'}
            </p>
          </div>
          {current.isOvernight && (
            <p className="mt-2 text-xs text-text-secondary">
              Ends next day{current.endsAtLocal ? ` at ${current.endsAtLocal.slice(11, 16)}` : ''}.
            </p>
          )}
        </div>
      )}

      {canWrite && (
        <div className="grid gap-4 lg:grid-cols-2">
          <form onSubmit={handleAssign} className="space-y-3 border-t border-border-default pt-4">
            <h3 className="text-sm font-semibold text-text-primary">Assign a shift</h3>
            <label className="block text-sm font-medium text-text-secondary">
              Shift
              <select
                value={shiftId}
                onChange={(event) => setShiftId(event.target.value)}
                className={inputClasses}
              >
                <option value="">Select a shift</option>
                {(shiftOptionsQuery.data?.content ?? []).map((shift) => (
                  <option key={shift.shiftId} value={shift.shiftId}>
                    {shift.shiftCode} - {shift.shiftName}
                  </option>
                ))}
              </select>
            </label>
            {selectedShiftMismatch && (
              <p
                role="status"
                className="rounded-lg border border-amber-200 bg-amber-50 p-2 text-xs text-amber-800"
              >
                This shift applies to {selectedShift?.applicableWorkLocationName}.
                {employeeWorkLocationName
                  ? ` This employee is at ${employeeWorkLocationName}.`
                  : ' This employee has no work location.'}{' '}
                The assignment will be rejected.
              </p>
            )}
            <div className="grid gap-3 sm:grid-cols-2">
              <label className="block text-sm font-medium text-text-secondary">
                Effective from
                <input
                  type="date"
                  value={effectiveFrom}
                  onChange={(event) => setEffectiveFrom(event.target.value)}
                  className={inputClasses}
                  required
                />
              </label>
              <label className="block text-sm font-medium text-text-secondary">
                Effective to (optional)
                <input
                  type="date"
                  value={effectiveTo}
                  onChange={(event) => setEffectiveTo(event.target.value)}
                  className={inputClasses}
                />
              </label>
            </div>
            <label className="block text-sm font-medium text-text-secondary">
              Reason (optional)
              <input
                type="text"
                value={changeReason}
                maxLength={500}
                onChange={(event) => setChangeReason(event.target.value)}
                className={inputClasses}
                placeholder="Shift rotation, promotion..."
              />
            </label>
            <button
              type="submit"
              disabled={assignMutation.isPending || shiftOptionsQuery.isLoading}
              className="px-3 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90 disabled:opacity-50"
            >
              Assign shift
            </button>
          </form>

          <div className="space-y-3 border-t border-border-default pt-4">
            <h3 className="text-sm font-semibold text-text-primary">End current assignment</h3>
            {current ? (
              <>
                <label className="block text-sm font-medium text-text-secondary">
                  Effective to
                  <input
                    type="date"
                    value={endDate}
                    onChange={(event) => setEndDate(event.target.value)}
                    className={inputClasses}
                    required
                  />
                </label>
                <button
                  type="button"
                  disabled={endMutation.isPending}
                  onClick={() => endMutation.mutate()}
                  className="px-3 py-2 text-sm font-medium text-red-700 bg-red-50 rounded-lg hover:bg-red-100 disabled:opacity-50"
                >
                  End assignment
                </button>
              </>
            ) : (
              <p className="text-sm text-text-secondary">
                There is no active assignment to end.
              </p>
            )}
          </div>
        </div>
      )}

      <div className="border-t border-border-default pt-4">
        <h3 className="text-sm font-semibold text-text-primary">Assignment history</h3>
        <DataTable
          data={historyQuery.data}
          columns={historyColumns}
          rowKey={(assignment) => assignment.shiftAssignmentId}
          loading={historyQuery.isLoading}
          error={historyQuery.isError ? historyQuery.error : undefined}
          onRetry={() => historyQuery.refetch()}
          caption="Assignment history"
          empty={{ title: "No shift assignments recorded." }}
        />
      </div>
    </div>
  )
}
