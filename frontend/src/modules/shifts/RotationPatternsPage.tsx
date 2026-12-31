import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus, Trash2 } from 'lucide-react'
import { PageHeader } from '../../components/ui/PageHeader'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Combobox } from '../../components/ui/Combobox'
import { Modal } from '../../components/ui/Modal'
import { useToast } from '../../components/ui/toastContext'
import { useConfirm } from '../../components/ui/useConfirm'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { TextAreaField, TextField } from '../../components/FormFields'
import { ActiveBadge } from '../../components/StatusBadge'
import { fetchEmployees } from '../employees/api'
import {
  assignRotation,
  createRotationPattern,
  deleteRotationPattern,
  fetchRotationPatterns,
  fetchShifts,
  updateRotationPattern,
} from './api'
import type {
  RotationPattern,
  RotationPatternRequest,
} from './types'

interface SequenceDraft {
  shiftId: string
  daysCount: number
}

interface PatternDraft {
  patternCode: string
  patternName: string
  cycleDays: number
  description: string
  active: boolean
  sequence: SequenceDraft[]
}

const TODAY = new Date().toISOString().slice(0, 10)

const emptyDraft: PatternDraft = {
  patternCode: '',
  patternName: '',
  cycleDays: 4,
  description: '',
  active: true,
  sequence: [{ shiftId: '', daysCount: 2 }],
}

export function RotationPatternsPage() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const { confirm, dialog } = useConfirm()
  const canWrite = user?.permissions.includes('SHIFT_WRITE') ?? false
  const canAssign =
    user?.permissions.includes('SHIFT_ASSIGNMENT_WRITE') ?? false

  const [editing, setEditing] = useState<RotationPattern | null>(null)
  const [draft, setDraft] = useState<PatternDraft>(emptyDraft)
  const [editorOpen, setEditorOpen] = useState(false)
  const [assigning, setAssigning] = useState<RotationPattern | null>(null)
  const [assignEmployeeId, setAssignEmployeeId] = useState('')
  const [assignOffset, setAssignOffset] = useState(0)
  const [assignFrom, setAssignFrom] = useState(TODAY)

  const patternsQuery = useQuery({
    queryKey: ['rotation-patterns'],
    queryFn: fetchRotationPatterns,
  })

  const shiftsQuery = useQuery({
    queryKey: ['shifts', 'rotation-options'],
    queryFn: () => fetchShifts({ page: 0, size: 200, active: true }),
  })

  const employeesQuery = useQuery({
    queryKey: ['employees', 'rotation-options'],
    queryFn: () =>
      fetchEmployees({ page: 0, size: 200, employmentStatus: 'ACTIVE' }),
    enabled: canAssign,
  })

  const shiftOptions = useMemo(
    () =>
      shiftsQuery.data?.content.map((shift) => ({
        value: shift.shiftId,
        label: `${shift.shiftCode} · ${shift.shiftName}`,
        hint: `${shift.startTime.slice(0, 5)} – ${shift.endTime.slice(0, 5)}`,
      })) ?? [],
    [shiftsQuery.data],
  )

  const saveMutation = useMutation({
    mutationFn: () => {
      const payload: RotationPatternRequest = {
        patternCode: draft.patternCode.trim().toUpperCase(),
        patternName: draft.patternName.trim(),
        cycleDays: draft.cycleDays,
        description: draft.description.trim() || null,
        active: draft.active,
        shiftSequence: draft.sequence.map((item) => ({
          shiftId: item.shiftId,
          daysCount: item.daysCount,
        })),
      }
      return editing
        ? updateRotationPattern(editing.rotationPatternId, payload)
        : createRotationPattern(payload)
    },
    onSuccess: () => {
      push({
        tone: 'success',
        title: editing ? 'Rotation pattern updated.' : 'Rotation pattern created.',
      })
      setEditorOpen(false)
      setEditing(null)
      setDraft(emptyDraft)
      queryClient.invalidateQueries({ queryKey: ['rotation-patterns'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to save the rotation pattern.',
        description: apiErrorMessage(error, 'Check the cycle and sequence.'),
      }),
  })

  const deleteMutation = useMutation({
    mutationFn: deleteRotationPattern,
    onSuccess: () => {
      push({ tone: 'success', title: 'Rotation pattern deleted.' })
      queryClient.invalidateQueries({ queryKey: ['rotation-patterns'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to delete the rotation pattern.',
        description: apiErrorMessage(error, 'It may still be assigned.'),
      }),
  })

  const assignMutation = useMutation({
    mutationFn: () =>
      assignRotation({
        employeeId: assignEmployeeId,
        rotationPatternId: assigning?.rotationPatternId ?? '',
        patternOffset: assignOffset,
        effectiveFrom: assignFrom,
      }),
    onSuccess: () => {
      push({ tone: 'success', title: 'Rotation assigned.' })
      setAssigning(null)
      setAssignEmployeeId('')
      queryClient.invalidateQueries({ queryKey: ['rotation-assignments'] })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to assign the rotation.',
        description: apiErrorMessage(error, 'The employee may already have one.'),
      }),
  })

  const openCreate = () => {
    setEditing(null)
    setDraft(emptyDraft)
    setEditorOpen(true)
  }

  const openEdit = (pattern: RotationPattern) => {
    setEditing(pattern)
    setDraft({
      patternCode: pattern.patternCode,
      patternName: pattern.patternName,
      cycleDays: pattern.cycleDays,
      description: pattern.description ?? '',
      active: pattern.active,
      sequence: pattern.shiftSequence.map((item) => ({
        shiftId: item.shiftId,
        daysCount: item.daysCount,
      })),
    })
    setEditorOpen(true)
  }

  const columns: Column<RotationPattern>[] = [
    {
      key: 'code',
      header: 'Code',
      render: (pattern) => (
        <span className="font-mono text-xs">{pattern.patternCode}</span>
      ),
    },
    { key: 'name', header: 'Pattern', render: (pattern) => pattern.patternName },
    {
      key: 'cycle',
      header: 'Cycle',
      render: (pattern) => `${pattern.cycleDays} days`,
    },
    {
      key: 'sequence',
      header: 'Sequence',
      render: (pattern) =>
        pattern.shiftSequence
          .map(
            (item) =>
              `${item.shiftCode ?? 'Shift'} × ${item.daysCount}`,
          )
          .join(' → '),
    },
    {
      key: 'status',
      header: 'Status',
      render: (pattern) => <ActiveBadge active={pattern.active} />,
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (pattern) => (
        <div className="flex justify-end gap-3">
          {canAssign && (
            <button
              type="button"
              className="text-sm font-medium text-brand-navy hover:underline"
              onClick={() => {
                setAssigning(pattern)
                setAssignOffset(0)
              }}
            >
              Assign
            </button>
          )}
          {canWrite && (
            <>
              <button
                type="button"
                className="text-sm font-medium text-brand-navy hover:underline"
                onClick={() => openEdit(pattern)}
              >
                Edit
              </button>
              <button
                type="button"
                className="text-sm font-medium text-red-700 hover:underline"
                onClick={async () => {
                  const ok = await confirm({
                    title: 'Delete rotation pattern?',
                    description:
                      'Assigned patterns cannot be deleted. This cannot be undone.',
                    confirmLabel: 'Delete',
                    tone: 'destructive',
                  })
                  if (ok) {
                    deleteMutation.mutate(pattern.rotationPatternId)
                  }
                }}
              >
                Delete
              </button>
            </>
          )}
        </div>
      ),
    },
  ]

  const sequenceTotal = draft.sequence.reduce(
    (total, item) => total + item.daysCount,
    0,
  )

  return (
    <div className="space-y-4">
      <PageHeader
        title="Shift rotations"
        description="Build repeating shift cycles and assign them to employees. Attendance resolves the shift for each date from the pattern."
        actions={
          canWrite ? (
            <button
              type="button"
              className="inline-flex items-center gap-1 rounded-lg bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/90"
              onClick={openCreate}
            >
              <Plus className="h-4 w-4" aria-hidden /> New pattern
            </button>
          ) : undefined
        }
      />

      <DataTable
        data={patternsQuery.data}
        columns={columns}
        rowKey={(pattern) => pattern.rotationPatternId}
        loading={patternsQuery.isLoading}
        error={patternsQuery.isError ? patternsQuery.error : undefined}
        onRetry={() => patternsQuery.refetch()}
        caption="Rotation patterns"
        empty={{
          title: 'No rotation patterns yet.',
          description:
            'Create a cycle such as two early shifts followed by two late shifts.',
        }}
      />

      <Modal
        open={editorOpen}
        title={editing ? 'Edit rotation pattern' : 'New rotation pattern'}
        size="xl"
        onClose={() => setEditorOpen(false)}
        footer={
          <>
            <button
              type="button"
              className="rounded-lg border border-border-default px-4 py-2 text-sm"
              onClick={() => setEditorOpen(false)}
            >
              Cancel
            </button>
            <button
              type="button"
              className="rounded-lg bg-brand-navy px-4 py-2 text-sm font-medium text-white disabled:opacity-60"
              disabled={
                saveMutation.isPending ||
                sequenceTotal !== draft.cycleDays ||
                draft.sequence.some((item) => !item.shiftId)
              }
              onClick={() => saveMutation.mutate()}
            >
              Save pattern
            </button>
          </>
        }
      >
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField
            label="Code"
            name="patternCode"
            value={draft.patternCode}
            onChange={(event) =>
              setDraft({ ...draft, patternCode: event.target.value })
            }
          />
          <TextField
            label="Name"
            name="patternName"
            value={draft.patternName}
            onChange={(event) =>
              setDraft({ ...draft, patternName: event.target.value })
            }
          />
          <TextField
            label="Cycle days"
            name="cycleDays"
            type="number"
            min={1}
            max={366}
            value={draft.cycleDays}
            onChange={(event) =>
              setDraft({ ...draft, cycleDays: Number(event.target.value) })
            }
          />
          <label className="flex items-center gap-2 self-end text-sm text-text-secondary">
            <input
              type="checkbox"
              checked={draft.active}
              onChange={(event) =>
                setDraft({ ...draft, active: event.target.checked })
              }
            />
            Active
          </label>
        </div>

        <div className="mt-4 space-y-3">
          <p className="text-sm font-medium text-text-secondary">
            Shift sequence
            <span className="ml-2 font-normal text-text-muted">
              {sequenceTotal} of {draft.cycleDays} days assigned
            </span>
          </p>
          {draft.sequence.map((item, index) => (
            <div key={index} className="flex flex-wrap items-end gap-3">
              <div className="min-w-[240px] flex-1">
                <Combobox
                  label={`Shift ${index + 1}`}
                  name={`rotation-shift-${index}`}
                  value={item.shiftId}
                  onChange={(value) =>
                    setDraft({
                      ...draft,
                      sequence: draft.sequence.map((row, position) =>
                        position === index ? { ...row, shiftId: value } : row,
                      ),
                    })
                  }
                  options={shiftOptions}
                  loading={shiftsQuery.isLoading}
                />
              </div>
              <div className="w-28">
                <TextField
                  label="Days"
                  name={`rotation-days-${index}`}
                  type="number"
                  min={1}
                  max={366}
                  value={item.daysCount}
                  onChange={(event) =>
                    setDraft({
                      ...draft,
                      sequence: draft.sequence.map((row, position) =>
                        position === index
                          ? { ...row, daysCount: Number(event.target.value) }
                          : row,
                      ),
                    })
                  }
                />
              </div>
              <button
                type="button"
                aria-label="Remove sequence row"
                className="rounded p-2 text-red-600 hover:bg-red-50"
                disabled={draft.sequence.length === 1}
                onClick={() =>
                  setDraft({
                    ...draft,
                    sequence: draft.sequence.filter(
                      (_, position) => position !== index,
                    ),
                  })
                }
              >
                <Trash2 className="h-4 w-4" />
              </button>
            </div>
          ))}
          <button
            type="button"
            className="text-sm font-medium text-brand-navy hover:underline"
            onClick={() =>
              setDraft({
                ...draft,
                sequence: [...draft.sequence, { shiftId: '', daysCount: 1 }],
              })
            }
          >
            + Add shift to sequence
          </button>
        </div>

        <div className="mt-4">
          <TextAreaField
            label="Description"
            name="rotation-description"
            rows={2}
            value={draft.description}
            onChange={(value) => setDraft({ ...draft, description: value })}
          />
        </div>
      </Modal>

      <Modal
        open={assigning !== null}
        title="Assign rotation"
        description={
          assigning ? `${assigning.patternCode} · ${assigning.patternName}` : ''
        }
        onClose={() => setAssigning(null)}
        footer={
          <>
            <button
              type="button"
              className="rounded-lg border border-border-default px-4 py-2 text-sm"
              onClick={() => setAssigning(null)}
            >
              Cancel
            </button>
            <button
              type="button"
              className="rounded-lg bg-brand-navy px-4 py-2 text-sm font-medium text-white disabled:opacity-60"
              disabled={assignMutation.isPending || !assignEmployeeId || !assignFrom}
              onClick={() => assignMutation.mutate()}
            >
              Assign
            </button>
          </>
        }
      >
        <div className="space-y-4">
          <Combobox
            label="Employee"
            name="rotation-employee"
            value={assignEmployeeId}
            onChange={setAssignEmployeeId}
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
            label="Start on cycle day"
            name="patternOffset"
            type="number"
            min={0}
            max={Math.max((assigning?.cycleDays ?? 1) - 1, 0)}
            value={assignOffset}
            onChange={(event) => setAssignOffset(Number(event.target.value))}
          />
          <TextField
            label="Effective from"
            name="effectiveFrom"
            type="date"
            value={assignFrom}
            onChange={(event) => setAssignFrom(event.target.value)}
          />
        </div>
      </Modal>
      {dialog}
    </div>
  )
}
