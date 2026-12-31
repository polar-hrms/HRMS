import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Pencil, RotateCcw } from 'lucide-react'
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

const CHANNELS = [
  { value: 'EMAIL', label: 'Email' },
  { value: 'SMS', label: 'SMS' },
  { value: 'PUSH', label: 'Push' },
  { value: 'IN_APP', label: 'In-app' },
]

const SAMPLE_PLACEHOLDERS: Record<string, string> = {
  employeeName: 'Aarav Sharma',
  approverName: 'Priya Nair',
  startDate: '05 Jan 2027',
  endDate: '07 Jan 2027',
  attendanceDate: '12 Dec 2026',
  reason: 'Family commitment',
  status: 'Approved',
  leaveDates: '05 Jan 2027 - 07 Jan 2027',
  name: 'Aarav Sharma',
  link: 'https://app.polar.local/verify-email',
  expiry: '24 hours',
}

export interface TenantNotificationTemplate {
  templateId: string | null
  sysTemplateId: string
  templateCode: string
  channel: 'EMAIL' | 'SMS' | 'PUSH' | 'IN_APP'
  locale: string
  description: string | null
  platformSubjectTemplate: string | null
  platformBodyTemplate: string
  subjectTemplate: string | null
  bodyTemplate: string
  overridden: boolean
  active: boolean
  updatedAt: string
}

async function fetchOverrides(): Promise<TenantNotificationTemplate[]> {
  const response = await api.get<TenantNotificationTemplate[]>('/tenant/notifications/templates')
  return response.data
}

function preview(template: string): string {
  return template.replace(/\{\{\s*([A-Za-z0-9_]+)\s*\}\}/g, (match, key: string) => {
    return SAMPLE_PLACEHOLDERS[key] ?? match
  })
}

function NotificationOverrideModal({
  template,
  onClose,
}: {
  template: TenantNotificationTemplate | null
  onClose: () => void
}) {
  const [subject, setSubject] = useState(template?.subjectTemplate ?? '')
  const [body, setBody] = useState(template?.bodyTemplate ?? '')
  const [active, setActive] = useState(template?.active ?? true)
  const [error, setError] = useState<string | null>(null)
  const queryClient = useQueryClient()
  const { push } = useToast()

  const saveMutation = useMutation({
    mutationFn: async () => {
      if (!template) {
        return null
      }
      const payload = {
        sysTemplateId: template.sysTemplateId,
        subjectTemplate: subject.trim() || null,
        bodyTemplate: body.trim() || null,
        active,
      }
      const response = template.overridden
        ? await api.put<TenantNotificationTemplate>(
            `/tenant/notifications/templates/${template.sysTemplateId}`,
            payload,
          )
        : await api.post<TenantNotificationTemplate>('/tenant/notifications/templates', payload)
      return response.data
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['tenant-notification-templates'] })
      push({ tone: 'success', title: 'Notification override saved' })
      onClose()
    },
    onError: (mutationError) => {
      setError(apiErrorMessage(mutationError, 'Unable to save the notification override.'))
    },
  })

  if (!template) {
    return null
  }

  const reset = () => {
    setSubject('')
    setBody('')
    setActive(true)
    setError(null)
    saveMutation.mutate()
  }

  return (
    <Modal
      open
      title={`Override ${template.templateCode}`}
      description="Tenant copy is used before the platform default. Leave a field empty to inherit the platform value."
      onClose={onClose}
      size="xl"
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant="secondary"
            onClick={reset}
            loading={saveMutation.isPending}
            disabled={!template.overridden}
          >
            <RotateCcw className="h-4 w-4" aria-hidden="true" />
            Reset to platform
          </Button>
          <Button onClick={() => saveMutation.mutate()} loading={saveMutation.isPending}>
            Save override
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
        <div className="grid gap-3 rounded-lg border border-border-default bg-surface-muted p-4 sm:grid-cols-3">
          <p className="text-sm text-text-secondary">
            Channel <span className="font-medium text-text-primary">{template.channel}</span>
          </p>
          <p className="text-sm text-text-secondary">
            Locale <span className="font-medium text-text-primary">{template.locale}</span>
          </p>
          <p className="text-sm text-text-secondary">
            Platform updated{' '}
            <span className="font-medium text-text-primary">
              {template.updatedAt ? new Date(template.updatedAt).toLocaleDateString() : '—'}
            </span>
          </p>
        </div>
        <TextField
          label="Subject"
          name="tenantNotificationSubject"
          maxLength={255}
          value={subject}
          placeholder={template.platformSubjectTemplate ?? 'Inherit the platform subject'}
          onChange={(event) => setSubject(event.target.value)}
        />
        <>
          <TextAreaField
            label="Body"
            name="tenantNotificationBody"
            rows={8}
            value={body}
            placeholder={template.platformBodyTemplate}
            onChange={setBody}
          />
          <p className="mt-1 text-xs text-text-muted">
            Use {'{{employeeName}}'} style placeholders. The preview below uses sample values.
          </p>
        </>
        <label className="flex items-center gap-2 text-sm text-text-secondary">
          <input
            type="checkbox"
            checked={active}
            onChange={(event) => setActive(event.target.checked)}
            className="h-4 w-4 rounded border-border-default text-brand-navy focus:ring-brand-navy"
          />
          Use this override (unchecking falls back to the platform template)
        </label>
        <div className="rounded-lg border border-border-default p-4">
          <p className="text-xs font-semibold uppercase tracking-wide text-text-muted">Preview</p>
          <p className="mt-2 text-sm font-medium text-text-primary">
            {preview(subject || template.platformSubjectTemplate || template.templateCode)}
          </p>
          <p className="mt-2 whitespace-pre-wrap text-sm text-text-secondary">
            {preview(body || template.platformBodyTemplate)}
          </p>
        </div>
      </div>
    </Modal>
  )
}

export function TenantNotificationTemplatesPage() {
  const [channel, setChannel] = useState('')
  const [query, setQuery] = useState('')
  const [editing, setEditing] = useState<TenantNotificationTemplate | null>(null)
  const templatesQuery = useQuery({
    queryKey: ['tenant-notification-templates'],
    queryFn: fetchOverrides,
  })

  const rows = useMemo(() => {
    const needle = query.trim().toLowerCase()
    return (templatesQuery.data ?? []).filter((template) => {
      if (channel && template.channel !== channel) {
        return false
      }
      if (!needle) {
        return true
      }
      return `${template.templateCode} ${template.description ?? ''} ${template.subjectTemplate ?? ''} ${template.bodyTemplate}`
        .toLowerCase()
        .includes(needle)
    })
  }, [channel, query, templatesQuery.data])

  const columns: Column<TenantNotificationTemplate>[] = [
    {
      key: 'templateCode',
      header: 'Template',
      sortable: true,
      render: (row) => (
        <div>
          <p className="font-mono text-xs text-text-primary">{row.templateCode}</p>
          <p className="mt-1 line-clamp-1 max-w-sm text-xs text-text-muted">
            {row.description ?? 'No description'}
          </p>
        </div>
      ),
    },
    {
      key: 'channel',
      header: 'Channel',
      render: (row) => <Badge tone="info">{row.channel}</Badge>,
    },
    {
      key: 'locale',
      header: 'Locale',
      render: (row) => <span className="text-text-secondary">{row.locale}</span>,
    },
    {
      key: 'copy',
      header: 'Tenant copy',
      render: (row) =>
        row.overridden ? (
          <Badge tone={row.active ? 'success' : 'warning'}>
            {row.active ? 'Overridden' : 'Disabled'}
          </Badge>
        ) : (
          <Badge tone="neutral">Inherited</Badge>
        ),
    },
    {
      key: 'subject',
      header: 'Subject',
      render: (row) => (
        <span className="line-clamp-1 max-w-xs text-text-secondary">
          {row.subjectTemplate ?? row.platformSubjectTemplate ?? '—'}
        </span>
      ),
    },
    {
      key: 'actions',
      header: 'Actions',
      align: 'right',
      render: (row) => (
        <Button
          variant="ghost"
          size="sm"
          onClick={() => setEditing(row)}
          aria-label={`Edit ${row.templateCode}`}
        >
          <Pencil className="h-4 w-4" aria-hidden="true" />
          Edit
        </Button>
      ),
    },
  ]

  return (
    <div className="space-y-4">
      <PageHeader
        title="Notification Overrides"
        description="Customize the platform notification copy for your workspace. Empty fields inherit the platform default."
      />
      <Card className="space-y-4" padded={false}>
        <div className="grid gap-3 px-5 py-4 sm:grid-cols-2">
          <SearchInput
            label="Search notification overrides"
            placeholder="Search by code, subject or body"
            value={query}
            onChange={setQuery}
            delay={150}
          />
          <SelectField
            label="Channel"
            name="tenantNotificationChannelFilter"
            value={channel}
            placeholder="All channels"
            options={CHANNELS}
            onChange={setChannel}
          />
        </div>
        <div className="px-5 pb-5">
          <DataTable
            data={templatesQuery.isLoading ? undefined : rows}
            columns={columns}
            rowKey={(row) => row.sysTemplateId}
            loading={templatesQuery.isLoading}
            error={templatesQuery.isError ? templatesQuery.error : undefined}
            onRetry={() => templatesQuery.refetch()}
            caption="Tenant notification template overrides"
            empty={{
              title: query || channel ? 'No templates match these filters.' : 'No templates available.',
              description: 'Platform templates will appear here when they are published.',
            }}
          />
        </div>
      </Card>
      <NotificationOverrideModal
        key={editing?.sysTemplateId ?? 'closed'}
        template={editing}
        onClose={() => setEditing(null)}
      />
    </div>
  )
}
