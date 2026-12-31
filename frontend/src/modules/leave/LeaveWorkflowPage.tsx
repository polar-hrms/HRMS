import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, Plus, Trash2 } from 'lucide-react'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState } from '../../components/ui/ErrorState'
import { SkeletonPage } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import { SelectField, TextField } from '../../components/FormFields'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { fetchLeaveWorkflow, updateLeaveWorkflow } from './api'
import {
  LEAVE_APPROVER_TYPES,
  type LeaveApproverType,
  type LeaveWorkflowStage,
  type LeaveWorkflowStageRequest,
} from './types'

interface EditableStage {
  key: string
  stageOrder: number
  stageName: string
  approverType: LeaveApproverType
  isMandatory: boolean
  escalationHours: string
  autoApproveOnEscalation: boolean
}

function toEditable(stages: LeaveWorkflowStage[]): EditableStage[] {
  return stages.map((stage) => ({
    key: stage.stageId,
    stageOrder: stage.stageOrder,
    stageName: stage.stageName,
    approverType: stage.approverType,
    isMandatory: stage.isMandatory,
    escalationHours:
      stage.escalationHours === null ? '' : String(stage.escalationHours),
    autoApproveOnEscalation: stage.autoApproveOnEscalation,
  }))
}

interface StageEntry {
  stage: EditableStage
  index: number
}

interface StageGroup {
  order: number
  entries: StageEntry[]
}

function groupStages(stages: EditableStage[]): StageGroup[] {
  const ordered = stages
    .map((stage, index) => ({ stage, index }))
    .sort(
      (left, right) =>
        left.stage.stageOrder - right.stage.stageOrder || left.index - right.index,
    )

  return ordered.reduce<StageGroup[]>((groups, entry) => {
    const current = groups[groups.length - 1]
    if (current && current.order === entry.stage.stageOrder) {
      current.entries.push(entry)
    } else {
      groups.push({ order: entry.stage.stageOrder, entries: [entry] })
    }
    return groups
  }, [])
}

function WorkflowEditor({
  leavePolicyId,
  initialStages,
  canWrite,
}: {
  leavePolicyId: string
  initialStages: LeaveWorkflowStage[]
  canWrite: boolean
}) {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [stages, setStages] = useState<EditableStage[]>(() =>
    toEditable(initialStages),
  )

  const saveMutation = useMutation({
    mutationFn: () => {
      const payload: LeaveWorkflowStageRequest[] = stages.map((stage) => ({
        stageOrder: stage.stageOrder,
        stageName: stage.stageName.trim(),
        approverType: stage.approverType,
        approverConfig: {},
        isMandatory: stage.isMandatory,
        escalationHours: stage.escalationHours
          ? Number(stage.escalationHours)
          : null,
        autoApproveOnEscalation: stage.autoApproveOnEscalation,
      }))
      return updateLeaveWorkflow(leavePolicyId, { stages: payload })
    },
    onSuccess: () => {
      push({ tone: 'success', title: 'Approval workflow saved.' })
      queryClient.invalidateQueries({
        queryKey: ['leave-workflow', leavePolicyId],
      })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to save the workflow.',
        description: apiErrorMessage(error, 'Check the stage names and order.'),
      }),
  })

  const updateStage = (index: number, patch: Partial<EditableStage>) => {
    setStages((current) =>
      current.map((stage, position) =>
        position === index ? { ...stage, ...patch } : stage,
      ),
    )
  }

  const moveGroup = (order: number, direction: -1 | 1) => {
    setStages((current) => {
      const orders = [...new Set(current.map((stage) => stage.stageOrder))].sort(
        (left, right) => left - right,
      )
      const position = orders.indexOf(order)
      const targetOrder = orders[position + direction]
      if (targetOrder === undefined) {
        return current
      }
      return current.map((stage) => {
        if (stage.stageOrder === order) {
          return { ...stage, stageOrder: targetOrder }
        }
        if (stage.stageOrder === targetOrder) {
          return { ...stage, stageOrder: order }
        }
        return stage
      })
    })
  }

  const addStage = () => {
    setStages((current) => [
      ...current,
      {
        key: `new-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        stageOrder:
          current.reduce((highest, stage) => Math.max(highest, stage.stageOrder), 0) +
          1,
        stageName: '',
        approverType: 'MANAGER',
        isMandatory: true,
        escalationHours: '48',
        autoApproveOnEscalation: false,
      },
    ])
  }

  const removeStage = (index: number) => {
    setStages((current) =>
      current.filter((_, position) => position !== index),
    )
  }

  const groups = groupStages(stages)
  const hasBlankName = stages.some((stage) => !stage.stageName.trim())

  return (
    <Card>
      <CardHeader
        title="Approval stages"
        description="Stages are evaluated top to bottom. Stages that share an order number run in parallel; every mandatory stage must approve before the next step begins."
        action={
          canWrite ? (
            <button
              type="button"
              className="inline-flex items-center gap-1 rounded-lg border border-border-default px-3 py-2 text-sm"
              onClick={addStage}
            >
              <Plus className="h-4 w-4" aria-hidden /> Add stage
            </button>
          ) : undefined
        }
      />

      <div className="mt-4 space-y-4">
        {groups.length === 0 && (
          <div className="rounded-lg border border-dashed border-border-default p-4 text-center">
            <p className="text-sm font-medium text-text-primary">
              No approval stages yet.
            </p>
            <p className="mt-1 text-sm text-text-muted">
              Add the first stage to define who approves this leave type.
            </p>
          </div>
        )}

        {groups.map((group, groupIndex) => (
          <section
            key={group.order}
            aria-label={`Step ${groupIndex + 1}`}
            className="overflow-hidden rounded-xl border border-border-default bg-white"
          >
            <div className="flex flex-wrap items-center gap-3 border-b border-border-subtle bg-surface-bg px-4 py-3">
              <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-brand-navy text-xs font-semibold text-white">
                {groupIndex + 1}
              </span>
              <div className="min-w-0">
                <h3 className="text-sm font-semibold text-text-primary">
                  Step {groupIndex + 1}
                </h3>
                <p className="text-xs text-text-muted">
                  {group.entries.length > 1
                    ? `${group.entries.length} approvers run in parallel`
                    : group.entries[0]?.stage.stageName.trim() ||
                      'Name this stage below'}
                </p>
              </div>
              {canWrite && (
                <div className="ml-auto flex items-center gap-1">
                  <button
                    type="button"
                    aria-label={`Move step ${groupIndex + 1} up`}
                    className="rounded p-1.5 hover:bg-surface-muted disabled:opacity-40"
                    disabled={groupIndex === 0}
                    onClick={() => moveGroup(group.order, -1)}
                  >
                    <ArrowUp className="h-4 w-4" />
                  </button>
                  <button
                    type="button"
                    aria-label={`Move step ${groupIndex + 1} down`}
                    className="rounded p-1.5 hover:bg-surface-muted disabled:opacity-40"
                    disabled={groupIndex === groups.length - 1}
                    onClick={() => moveGroup(group.order, 1)}
                  >
                    <ArrowDown className="h-4 w-4" />
                  </button>
                </div>
              )}
            </div>

            <div className="divide-y divide-border-subtle">
              {group.entries.map(({ stage, index }) => (
                <div key={stage.key} className="p-4">
                  <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
                    <div className="lg:col-span-3">
                      <TextField
                        label="Stage name"
                        name={`stage-name-${index}`}
                        value={stage.stageName}
                        disabled={!canWrite}
                        placeholder="e.g. Reporting manager"
                        onChange={(event) =>
                          updateStage(index, { stageName: event.target.value })
                        }
                      />
                    </div>
                    <SelectField
                      label="Approver"
                      name={`stage-approver-${index}`}
                      value={stage.approverType}
                      disabled={!canWrite}
                      onChange={(value) =>
                        updateStage(index, {
                          approverType: value as LeaveApproverType,
                        })
                      }
                      options={LEAVE_APPROVER_TYPES.map((type) => ({
                        value: type.value,
                        label: type.label,
                      }))}
                    />
                    <TextField
                      label="Order"
                      name={`stage-order-${index}`}
                      type="number"
                      min={1}
                      max={20}
                      value={stage.stageOrder}
                      disabled={!canWrite}
                      hint="Same number = parallel"
                      onChange={(event) =>
                        updateStage(index, {
                          stageOrder: Number(event.target.value),
                        })
                      }
                    />
                    <TextField
                      label="Escalate after (hours)"
                      name={`stage-escalation-${index}`}
                      type="number"
                      min={1}
                      max={720}
                      value={stage.escalationHours}
                      disabled={!canWrite}
                      placeholder="No escalation"
                      onChange={(event) =>
                        updateStage(index, {
                          escalationHours: event.target.value,
                        })
                      }
                    />
                  </div>
                  <div className="mt-3 flex flex-wrap items-center gap-4 text-sm text-text-secondary">
                    <label className="flex items-center gap-2">
                      <input
                        type="checkbox"
                        checked={stage.isMandatory}
                        disabled={!canWrite}
                        onChange={(event) =>
                          updateStage(index, {
                            isMandatory: event.target.checked,
                          })
                        }
                      />
                      Mandatory
                    </label>
                    <label className="flex items-center gap-2">
                      <input
                        type="checkbox"
                        checked={stage.autoApproveOnEscalation}
                        disabled={!canWrite}
                        onChange={(event) =>
                          updateStage(index, {
                            autoApproveOnEscalation: event.target.checked,
                          })
                        }
                      />
                      Auto-approve after escalation
                    </label>
                    {canWrite && (
                      <button
                        type="button"
                        aria-label={`Remove ${stage.stageName || 'stage'}`}
                        className="ml-auto flex items-center gap-1 rounded p-1 text-sm text-red-600 hover:bg-red-50"
                        onClick={() => removeStage(index)}
                      >
                        <Trash2 className="h-4 w-4" />
                        Remove
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          </section>
        ))}
      </div>

      {canWrite && (
        <div className="mt-5 flex items-center justify-end gap-3">
          {hasBlankName && (
            <p className="text-sm text-red-600">
              Every stage needs a name before saving.
            </p>
          )}
          <button
            type="button"
            className="rounded-lg bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/90 disabled:opacity-60"
            disabled={
              saveMutation.isPending || stages.length === 0 || hasBlankName
            }
            onClick={() => saveMutation.mutate()}
          >
            Save workflow
          </button>
        </div>
      )}
    </Card>
  )
}

export function LeaveWorkflowPage() {
  const { leavePolicyId = '' } = useParams<{ leavePolicyId: string }>()
  const { user } = useAuth()
  const canWrite = user?.permissions.includes('LEAVE_POLICY_WRITE') ?? false

  const workflowQuery = useQuery({
    queryKey: ['leave-workflow', leavePolicyId],
    queryFn: () => fetchLeaveWorkflow(leavePolicyId),
    enabled: Boolean(leavePolicyId),
  })

  if (workflowQuery.isLoading) {
    return <SkeletonPage />
  }

  if (workflowQuery.isError || !workflowQuery.data) {
    return (
      <div className="space-y-3">
        <ErrorState
          error={workflowQuery.error}
          fallback="Unable to load the workflow."
          onRetry={() => workflowQuery.refetch()}
        />
        <Link
          to="/dashboard/leave/policies"
          className="inline-block text-sm text-brand-navy hover:underline"
        >
          Back to leave policies
        </Link>
      </div>
    )
  }

  const workflow = workflowQuery.data

  return (
    <div className="space-y-4">
      <PageHeader
        title="Leave approval workflow"
        description={
          workflow.workflowTemplateCode
            ? `Template ${workflow.workflowTemplateCode} · version ${workflow.version}`
            : 'Define the approval stages for this leave policy.'
        }
        actions={
          <Link
            to="/dashboard/leave/policies"
            className="rounded-lg border border-border-default px-4 py-2 text-sm"
          >
            Back to policies
          </Link>
        }
      />

      <WorkflowEditor
        key={`${workflow.workflowId}-${workflow.version}`}
        leavePolicyId={workflow.leavePolicyId}
        initialStages={workflow.stages}
        canWrite={canWrite}
      />
    </div>
  )
}
