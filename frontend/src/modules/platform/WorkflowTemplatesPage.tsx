import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Pencil, Plus } from 'lucide-react'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useToast } from '../../components/ui/toastContext'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { SearchInput } from '../../components/ui/SearchInput'
import { SelectField, TextAreaField, TextField } from '../../components/FormFields'
import {
  fetchWorkflowTemplates,
  type WorkflowStepInput,
  type WorkflowTemplate,
} from './api'
import { useTableState } from './useTableState'

const ENTITY_TYPES = [{ value: 'LEAVE_REQUEST', label: 'Leave request' }]

const APPROVER_TYPES = 'MANAGER, SKIP_LEVEL, HR, DESIGNATION, USER_GROUP'

function stepsToJson(steps: WorkflowTemplate['steps']): string {
  return JSON.stringify(
    steps.map((step) => ({
      stepOrder: step.stepOrder,
      stepName: step.stepName,
      approverType: step.approverType,
      approverResolverConfig: step.approverResolverConfig,
      mandatory: step.mandatory,
      escalationHours: step.escalationHours,
    })),
    null,
    2,
  )
}

function parseSteps(value: string): WorkflowStepInput[] {
  const parsed: unknown = JSON.parse(value)
  if (!Array.isArray(parsed) || parsed.length === 0) {
    throw new Error('Steps must be a non-empty JSON array.')
  }
  return parsed.map((raw, index) => {
    if (typeof raw !== 'object' || raw === null) {
      throw new Error(`Step ${index + 1} must be an object.`)
    }
    const step = raw as Record<string, unknown>
    const stepName = typeof step.stepName === 'string' ? step.stepName.trim() : ''
    const approverType = typeof step.approverType === 'string' ? step.approverType.toUpperCase() : ''
    if (!stepName) {
      throw new Error(`Step ${index + 1} needs a stepName.`)
    }
    if (!APPROVER_TYPES.split(', ').includes(approverType)) {
      throw new Error(`Step ${index + 1} approverType must be one of ${APPROVER_TYPES}.`)
    }
    return {
      stepOrder: typeof step.stepOrder === 'number' ? step.stepOrder : index + 1,
      stepName,
      approverType,
      approverResolverConfig:
        typeof step.approverResolverConfig === 'object' && step.approverResolverConfig !== null
          ? (step.approverResolverConfig as Record<string, unknown>)
          : null,
      mandatory: step.mandatory !== false,
      escalationHours: typeof step.escalationHours === 'number' ? step.escalationHours : null,
    }
  })
}

function WorkflowTemplateModal({
  template,
  onClose,
}: {
  template: WorkflowTemplate | 'new' | null
  onClose: () => void
}) {
  const isCreate = template === 'new'
  const initial = isCreate ? null : template
  const [templateCode, setTemplateCode] = useState(initial?.templateCode ?? '')
  const [name, setName] = useState(initial?.name ?? '')
  const [entityType, setEntityType] = useState(initial?.entityType ?? 'LEAVE_REQUEST')
  const [version, setVersion] = useState(String(initial?.version ?? 1))
  const [description, setDescription] = useState(initial?.description ?? '')
  const [defaultTemplate, setDefaultTemplate] = useState(initial?.defaultTemplate ?? false)
  const [active, setActive] = useState(initial?.active ?? true)
  const [steps, setSteps] = useState(
    stepsToJson(
      initial?.steps ?? [
        {
          stepId: '',
          stepOrder: 1,
          stepName: 'Manager approval',
          approverType: 'MANAGER',
          approverResolverConfig: null,
          mandatory: true,
          escalationHours: 24,
          active: true,
        },
      ],
    ),
  )
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const queryClient = useQueryClient()
  const { push } = useToast()

  const saveMutation = useMutation({
    mutationFn: async () => {
      const payload = {
        templateCode: templateCode.trim().toUpperCase(),
        name: name.trim(),
        entityType,
        version: Number(version),
        description: description.trim() || null,
        defaultTemplate,
        active,
        steps: parseSteps(steps),
      }
      const response = isCreate
        ? await api.post<WorkflowTemplate>('/platform/workflow-templates', payload)
        : await api.put<WorkflowTemplate>(
            `/platform/workflow-templates/${(template as WorkflowTemplate).templateId}`,
            payload,
          )
      return response.data
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['platform-workflow-templates'] })
      push({
        tone: 'success',
        title: isCreate ? 'Workflow template created' : 'Workflow template updated',
        description: `${name.trim()} now has ${parseSteps(steps).length} approval step(s).`,
      })
      onClose()
    },
    onError: (mutationError) => {
      setError(apiErrorMessage(mutationError, 'Unable to save the workflow template.'))
    },
  })

  const submit = () => {
    const nextErrors: Record<string, string> = {}
    if (!/^[A-Za-z0-9_]+$/.test(templateCode.trim())) {
      nextErrors.templateCode = 'Template code may contain letters, digits and underscores.'
    }
    if (!name.trim()) {
      nextErrors.name = 'Enter the template name.'
    }
    if (!Number.isInteger(Number(version)) || Number(version) < 1) {
      nextErrors.version = 'Version must be a whole number of one or more.'
    }
    try {
      parseSteps(steps)
    } catch (parseError) {
      nextErrors.steps = parseError instanceof Error ? parseError.message : 'Steps JSON is invalid.'
    }
    setFieldErrors(nextErrors)
    setError(null)
    if (Object.keys(nextErrors).length === 0) {
      saveMutation.mutate()
    }
  }

  return (
    <Modal
      open={template !== null}
      title={isCreate ? 'New workflow template' : `Edit ${initial?.name ?? 'workflow'}`}
      description={`Steps run in order. approverType is one of ${APPROVER_TYPES}; resolver config is optional JSON.`}
      onClose={onClose}
      size="xl"
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button onClick={submit} loading={saveMutation.isPending}>
            {isCreate ? 'Create workflow' : 'Save changes'}
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        {error && (
          <p role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
            {error}
          </p>
        )}
        <div className="grid gap-4 sm:grid-cols-2">
          <TextField
            label="Template code"
            name="workflowCode"
            maxLength={80}
            value={templateCode}
            error={fieldErrors.templateCode}
            disabled={!isCreate}
            hint={!isCreate ? 'Codes identify the template and cannot change.' : undefined}
            onChange={(event) => setTemplateCode(event.target.value.toUpperCase())}
          />
          <TextField
            label="Name"
            name="workflowName"
            maxLength={150}
            value={name}
            error={fieldErrors.name}
            onChange={(event) => setName(event.target.value)}
          />
          <SelectField
            label="Applies to"
            name="workflowEntityType"
            value={entityType}
            options={ENTITY_TYPES}
            onChange={(value) => setEntityType(value as WorkflowTemplate['entityType'])}
          />
          <TextField
            label="Version"
            name="workflowVersion"
            type="number"
            min={1}
            value={version}
            error={fieldErrors.version}
            onChange={(event) => setVersion(event.target.value)}
          />
        </div>
        <TextField
          label="Description"
          name="workflowDescription"
          maxLength={255}
          value={description}
          onChange={(event) => setDescription(event.target.value)}
        />
        <TextAreaField
          label="Steps (JSON)"
          name="workflowSteps"
          rows={14}
          value={steps}
          error={fieldErrors.steps}
          onChange={setSteps}
        />
        <div className="flex flex-wrap gap-4">
          <label className="flex items-center gap-2 text-sm text-text-secondary">
            <input
              type="checkbox"
              checked={defaultTemplate}
              onChange={(event) => setDefaultTemplate(event.target.checked)}
              className="h-4 w-4 rounded border-border-default text-brand-blue focus:ring-brand-blue"
            />
            Default workflow for this entity type
          </label>
          <label className="flex items-center gap-2 text-sm text-text-secondary">
            <input
              type="checkbox"
              checked={active}
              onChange={(event) => setActive(event.target.checked)}
              className="h-4 w-4 rounded border-border-default text-brand-blue focus:ring-brand-blue"
            />
            Active
          </label>
        </div>
      </div>
    </Modal>
  )
}

export function WorkflowTemplatesPage() {
  const [entityType, setEntityType] = useState('')
  const [editing, setEditing] = useState<WorkflowTemplate | 'new' | null>(null)
  const templatesQuery = useQuery({
    queryKey: ['platform-workflow-templates'],
    queryFn: fetchWorkflowTemplates,
  })

  const filtered = (templatesQuery.data ?? []).filter(
    (template) =>
      template.entityType === 'LEAVE_REQUEST' && (!entityType || template.entityType === entityType),
  )
  const table = useTableState(filtered, {
    searchText: (row) => `${row.templateCode} ${row.name} ${row.description ?? ''}`,
    sortValue: (row, field) => {
      switch (field) {
        case 'entityType':
          return row.entityType
        case 'version':
          return row.version
        case 'steps':
          return row.steps.length
        case 'status':
          return row.active ? 1 : 0
        default:
          return row.name
      }
    },
  })

  const columns: Column<WorkflowTemplate>[] = [
    {
      key: 'code',
      header: 'Template',
      render: (row) => (
        <div>
          <p className="font-medium text-text-primary">{row.name}</p>
          <p className="font-mono text-xs text-text-muted">{row.templateCode}</p>
        </div>
      ),
    },
    {
      key: 'entityType',
      header: 'Applies to',
      sortable: true,
      render: () => <span className="text-text-secondary">Leave request</span>,
    },
    {
      key: 'version',
      header: 'Version',
      sortable: true,
      render: (row) => <span className="tabular-nums">v{row.version}</span>,
    },
    {
      key: 'steps',
      header: 'Steps',
      sortable: true,
      render: (row) => (
        <span className="text-text-secondary">
          {row.steps.length} step{row.steps.length === 1 ? '' : 's'}
        </span>
      ),
    },
    {
      key: 'default',
      header: 'Default',
      render: (row) =>
        row.defaultTemplate ? <Badge tone="info">Default</Badge> : <span className="text-text-muted">—</span>,
    },
    {
      key: 'status',
      header: 'Status',
      sortable: true,
      render: (row) => (
        <Badge tone={row.active ? 'success' : 'neutral'}>{row.active ? 'Active' : 'Inactive'}</Badge>
      ),
    },
    {
      key: 'actions',
      header: 'Actions',
      align: 'right',
      render: (row) => (
        <Button variant="ghost" size="sm" onClick={() => setEditing(row)} aria-label={`Edit ${row.name}`}>
          <Pencil className="h-4 w-4" aria-hidden="true" />
          Edit
        </Button>
      ),
    },
  ]

  return (
    <div className="space-y-4">
      <PageHeader
        title="Workflow Templates"
        description="Multi-step approval chains for leave requests."
        actions={
          <Button onClick={() => setEditing('new')}>
            <Plus className="h-4 w-4" aria-hidden="true" />
            New workflow
          </Button>
        }
      />
      <Card className="space-y-4" padded={false}>
        <div className="grid gap-3 px-5 py-4 sm:grid-cols-2">
          <SearchInput
            label="Search workflow templates"
            placeholder="Search by name or code"
            value={table.query}
            onChange={table.setQuery}
            delay={150}
          />
          <SelectField
            label="Applies to"
            name="workflowEntityFilter"
            value={entityType}
            placeholder="All entity types"
            options={ENTITY_TYPES}
            onChange={(value) => {
              setEntityType(value)
              table.setQuery('')
            }}
          />
        </div>
        <div className="px-5 pb-5">
          <DataTable
            data={templatesQuery.isLoading ? undefined : table.rows}
            columns={columns}
            rowKey={(row) => row.templateId}
            loading={templatesQuery.isLoading}
            error={templatesQuery.isError ? templatesQuery.error : undefined}
            onRetry={() => templatesQuery.refetch()}
            caption="Workflow templates"
            sort={table.sort}
            pagination={table.pagination}
            empty={{
              title:
                table.query || entityType
                  ? 'No workflows match these filters.'
                  : 'No workflow templates yet.',
              description: 'Create a workflow to control how approvals are routed.',
            }}
          />
        </div>
      </Card>
      <WorkflowTemplateModal
        key={editing === 'new' ? 'new' : (editing?.templateId ?? 'closed')}
        template={editing}
        onClose={() => setEditing(null)}
      />
    </div>
  )
}
