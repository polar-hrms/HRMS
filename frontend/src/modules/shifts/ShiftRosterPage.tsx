import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { Modal } from '../../components/ui/Modal'
import { SelectField, TextField } from '../../components/FormFields'
import { useToast } from '../../components/ui/toastContext'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import type { PageResponse } from '../../types/auth'
import type { Department, WorkLocation } from '../../types/org'
import { api } from '../../services/api'
import { fetchEmployees } from '../employees/api'
import {
  bulkAssignShifts,
  fetchShiftRoster,
  fetchShifts,
  type ShiftRosterEntry,
} from './api'
import type { Shift } from './types'

function isoDate(date: Date): string {
  return date.toISOString().slice(0, 10)
}

function dateRange(from: string, to: string): string[] {
  const dates: string[] = []
  const cursor = new Date(`${from}T00:00:00Z`)
  const end = new Date(`${to}T00:00:00Z`)
  while (cursor.getTime() <= end.getTime() && dates.length < 63) {
    dates.push(isoDate(cursor))
    cursor.setUTCDate(cursor.getUTCDate() + 1)
  }
  return dates
}

const TODAY = isoDate(new Date())
const DEFAULT_TO = isoDate(new Date(Date.now() + 6 * 86400000))

export function ShiftRosterPage() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canWrite = user?.permissions.includes('SHIFT_ASSIGNMENT_WRITE') ?? false
  const today = TODAY
  const [from, setFrom] = useState(today)
  const [to, setTo] = useState(DEFAULT_TO)
  const [departmentId, setDepartmentId] = useState('')
  const [workLocationId, setWorkLocationId] = useState('')
  const [employeeId, setEmployeeId] = useState('')
  const [bulkOpen, setBulkOpen] = useState(false)
  const [bulkShiftId, setBulkShiftId] = useState('')
  const [bulkFrom, setBulkFrom] = useState(today)
  const [bulkTo, setBulkTo] = useState('')
  const [bulkEmployeeIds, setBulkEmployeeIds] = useState<string[]>([])
  const [bulkError, setBulkError] = useState<string | null>(null)
  const [bulkConflict, setBulkConflict] = useState<string[]>([])

  const departmentsQuery = useQuery({
    queryKey: ['org-departments', 'roster-options'],
    queryFn: async () => {
      const response = await api.get<PageResponse<Department>>('/org/departments', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
  })
  const locationsQuery = useQuery({
    queryKey: ['org-work-locations', 'roster-options'],
    queryFn: async () => {
      const response = await api.get<PageResponse<WorkLocation>>('/org/work-locations', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
  })
  const employeesQuery = useQuery({
    queryKey: ['employees', 'roster-options'],
    queryFn: () => fetchEmployees({ page: 0, size: 200, employmentStatus: 'ACTIVE' }),
  })
  const shiftsQuery = useQuery({
    queryKey: ['shifts', 'roster-options'],
    queryFn: () => fetchShifts({ page: 0, size: 100, active: true }),
    enabled: canWrite,
  })

  const rosterQuery = useQuery({
    queryKey: ['shift-roster', from, to, departmentId, workLocationId, employeeId],
    queryFn: () =>
      fetchShiftRoster({
        from,
        to,
        departmentId: departmentId || undefined,
        workLocationId: workLocationId || undefined,
        employeeId: employeeId || undefined,
      }),
    enabled: Boolean(from && to && from <= to),
    retry: false,
  })

  const dates = useMemo(() => (from && to && from <= to ? dateRange(from, to) : []), [from, to])
  const grid = useMemo(() => {
    const map = new Map<
      string,
      { name: string; code: string; cells: Map<string, ShiftRosterEntry> }
    >()
    for (const entry of rosterQuery.data?.entries ?? []) {
      const row = map.get(entry.employeeId) ?? {
        name: entry.employeeName,
        code: entry.employeeCode,
        cells: new Map<string, ShiftRosterEntry>(),
      }
      row.cells.set(entry.date, entry)
      map.set(entry.employeeId, row)
    }
    return map
  }, [rosterQuery.data])

  const bulkMutation = useMutation({
    mutationFn: () =>
      bulkAssignShifts({
        shiftId: bulkShiftId,
        effectiveFrom: bulkFrom,
        effectiveTo: bulkTo || undefined,
        employeeIds: bulkEmployeeIds,
      }),
    onSuccess: (result) => {
      if (result.errors.length > 0) {
        setBulkConflict(
          result.errors.map(
            (error) =>
              `${error.employeeCode ?? 'Employee'}: ${error.message}`
          )
        )
        setBulkError(
          `No assignments were applied. ${result.errors.length} row(s) conflict.`
        )
        return
      }
      push({ tone: 'success', title: `${result.applied} shift assignment(s) saved.` })
      setBulkOpen(false)
      setBulkConflict([])
      setBulkError(null)
      setBulkEmployeeIds([])
      queryClient.invalidateQueries({ queryKey: ['shift-roster'] })
    },
    onError: (error) => {
      setBulkError(apiErrorMessage(error, 'Unable to assign the shift.'))
    },
  })

  const toggleEmployee = (id: string) => {
    setBulkEmployeeIds((current) =>
      current.includes(id) ? current.filter((item) => item !== id) : [...current, id]
    )
  }

  return (
    <div className="space-y-4">
      <PageHeader
        title="Shift roster"
        description="See resolved shifts with leave and holiday overlays for a date range of up to 62 days."
        actions={
          canWrite ? (
            <Button
              type="button"
              onClick={() => {
                setBulkError(null)
                setBulkConflict([])
                setBulkOpen(true)
              }}
            >
              <Plus className="h-4 w-4" aria-hidden /> Bulk assign
            </Button>
          ) : undefined
        }
      />

      <Card className="grid grid-cols-1 gap-4 p-4 sm:grid-cols-2 lg:grid-cols-5" padded={false}>
        <TextField
          label="From"
          name="rosterFrom"
          type="date"
          value={from}
          onChange={(event) => setFrom(event.target.value)}
        />
        <TextField
          label="To"
          name="rosterTo"
          type="date"
          value={to}
          onChange={(event) => setTo(event.target.value)}
        />
        <SelectField
          label="Department"
          name="rosterDepartment"
          value={departmentId}
          onChange={setDepartmentId}
          placeholder="All departments"
          options={(departmentsQuery.data?.content ?? []).map((department) => ({
            value: department.departmentId,
            label: department.departmentName,
          }))}
        />
        <SelectField
          label="Work location"
          name="rosterLocation"
          value={workLocationId}
          onChange={setWorkLocationId}
          placeholder="All locations"
          options={(locationsQuery.data?.content ?? []).map((location) => ({
            value: location.workLocationId,
            label: location.workLocationName,
          }))}
        />
        <SelectField
          label="Employee"
          name="rosterEmployee"
          value={employeeId}
          onChange={setEmployeeId}
          placeholder="All employees"
          options={(employeesQuery.data?.content ?? []).map((employee) => ({
            value: employee.employeeId,
            label: `${employee.firstName} ${employee.lastName}`,
          }))}
        />
      </Card>

      <Card padded={false} className="p-4">
        {rosterQuery.isLoading ? (
          <p className="text-sm text-text-secondary">Loading roster...</p>
        ) : rosterQuery.isError ? (
          <div className="flex items-center gap-3">
            <p className="text-sm text-red-700">
              {apiErrorMessage(rosterQuery.error, 'Unable to load the roster.')}
            </p>
            <Button type="button" variant="secondary" onClick={() => rosterQuery.refetch()}>
              Retry
            </Button>
          </div>
        ) : grid.size === 0 ? (
          <p className="text-sm text-text-secondary">No roster entries for this range.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full border-collapse text-xs">
              <thead>
                <tr>
                  <th className="sticky left-0 z-10 bg-surface-white px-3 py-2 text-left text-sm font-medium text-text-secondary">
                    Employee
                  </th>
                  {dates.map((date) => (
                    <th key={date} className="min-w-[110px] px-2 py-2 text-left font-medium text-text-secondary">
                      {date}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {Array.from(grid.entries()).map(([id, row]) => (
                  <tr key={id} className="border-t border-border-subtle align-top">
                    <th scope="row" className="sticky left-0 z-10 bg-surface-white px-3 py-2 text-left font-medium text-text-primary">
                      {row.name}
                      <span className="block font-mono text-[11px] text-text-muted">{row.code}</span>
                    </th>
                    {dates.map((date) => {
                      const cell = row.cells.get(date)
                      return (
                        <td key={date} className="px-2 py-2">
                          {cell?.shiftCode ? (
                            <div className="font-medium text-text-primary">
                              {cell.shiftCode}
                              <span className="block text-[11px] font-normal text-text-muted">
                                {cell.startTime?.slice(0, 5)}-{cell.endTime?.slice(0, 5)}
                              </span>
                            </div>
                          ) : (
                            <span className="text-text-muted">OFF</span>
                          )}
                          {cell?.leaveTypeName && (
                            <span className="mt-1 block rounded bg-amber-100 px-1 py-0.5 text-[11px] text-amber-800">
                              {cell.leaveTypeName}
                            </span>
                          )}
                          {cell?.holidayName && (
                            <span className="mt-1 block rounded bg-emerald-100 px-1 py-0.5 text-[11px] text-emerald-800">
                              {cell.holidayName}
                            </span>
                          )}
                          {cell?.source === 'SWAP' && (
                            <span className="mt-1 block rounded bg-indigo-100 px-1 py-0.5 text-[11px] text-indigo-800">
                              Swapped
                            </span>
                          )}
                        </td>
                      )
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <Modal
        open={bulkOpen}
        title="Bulk assign shift"
        description="Assignments apply to all selected employees or none when any row conflicts."
        onClose={() => setBulkOpen(false)}
        footer={
          <>
            <Button type="button" variant="secondary" onClick={() => setBulkOpen(false)}>
              Cancel
            </Button>
            <Button
              type="button"
              loading={bulkMutation.isPending}
              disabled={!bulkShiftId || !bulkFrom || bulkEmployeeIds.length === 0}
              onClick={() => {
                setBulkError(null)
                setBulkConflict([])
                bulkMutation.mutate()
              }}
            >
              Assign shift
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          {bulkError && (
            <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
              <p>{bulkError}</p>
              {bulkConflict.length > 0 && (
                <ul className="mt-2 list-disc pl-5">
                  {bulkConflict.map((line) => (
                    <li key={line}>{line}</li>
                  ))}
                </ul>
              )}
            </div>
          )}
          <SelectField
            label="Shift *"
            name="bulkShift"
            value={bulkShiftId}
            onChange={setBulkShiftId}
            placeholder="Select a shift"
            options={((shiftsQuery.data as PageResponse<Shift> | undefined)?.content ?? []).map(
              (shift) => ({
                value: shift.shiftId,
                label: `${shift.shiftCode} - ${shift.shiftName}`,
              })
            )}
          />
          <div className="grid grid-cols-2 gap-4">
            <TextField
              label="Effective from *"
              name="bulkFrom"
              type="date"
              value={bulkFrom}
              onChange={(event) => setBulkFrom(event.target.value)}
            />
            <TextField
              label="Effective to"
              name="bulkTo"
              type="date"
              value={bulkTo}
              onChange={(event) => setBulkTo(event.target.value)}
            />
          </div>
          <div>
            <p className="mb-2 text-sm font-medium text-text-secondary">Employees *</p>
            <div className="max-h-56 space-y-1 overflow-y-auto rounded-lg border border-border-default p-2">
              {(employeesQuery.data?.content ?? []).map((employee) => (
                <label key={employee.employeeId} className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    checked={bulkEmployeeIds.includes(employee.employeeId)}
                    onChange={() => toggleEmployee(employee.employeeId)}
                  />
                  {employee.firstName} {employee.lastName}
                  <span className="font-mono text-xs text-text-muted">{employee.employeeCode}</span>
                </label>
              ))}
            </div>
          </div>
        </div>
      </Modal>
    </div>
  )
}
