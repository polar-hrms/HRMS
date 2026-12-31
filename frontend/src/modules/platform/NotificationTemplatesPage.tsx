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
import { fetchNotificationTemplates, type NotificationTemplate } from './api'
import { useTableState } from './useTableState'

const CHANNELS = [
  { value: 'EMAIL', label: 'Email' },
  { value: 'SMS', label: 'SMS' },
  { value: 'PUSH', label: 'Push' },
  { value: 'IN_APP', label: 'In-app' },
]

const CHANNEL_TONES: Record<NotificationTemplate['channel'], 'info' | 'success' | 'warning' | 'neutral'> = {
  EMAIL: 'info',
  SMS: 'warning',
  PUSH: 'success',
  IN_APP: 'neutral',
}

function NotificationTemplateModal({
  template,
  onClose,
}: {
  template: NotificationTemplate | 'new' | null
  onClose: () => void
}) {
  const isCreate = template === 'new'
  const initial = isCreate ? null : template
  const [templateCode, setTemplateCode] = useState(initial?.templateCode ?? '')
  const [channel, setChannel] = useState(initial?.channel ?? 'EMAIL')
  const [locale, setLocale] = useState(initial?.locale ?? 'en')
  const [subject, setSubject] = useState(initial?.subjectTemplate ?? '')
  const [body, setBody] = useState(initial?.bodyTemplate ?? '')
  const [description, setDescription] = useState(initial?.description ?? '')
  const [active, setActive] = useState(initial?.active ?? true)
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const queryClient = useQueryClient()
  const { push } = useToast()

  const saveMutation = useMutation({
    mutationFn: async () => {
      const payload = {
        templateCode: templateCode.trim().toUpperCase(),
        channel,
        locale: locale.trim(),
        subjectTemplate: subject.trim() || null,
        bodyTemplate: body,
        description: description.trim() || null,
        active,
      }
      const response = isCreate
        ? await api.post<NotificationTemplate>('/platform/notification-templates', payload)
        : await api.put<NotificationTemplate>(
            `/platform/notification-templates/${(template as NotificationTemplate).templateId}`,
            payload,
          )
      return response.data
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['platform-notification-templates'] })
      push({
        tone: 'success',
        title: isCreate ? 'Notification template created' : 'Notification template updated',
        description: `${templateCode.trim().toUpperCase()} (${channel}) is ready for use.`,
      })
      onClose()
    },
    onError: (mutationError) => {
      setError(apiErrorMessage(mutationError, 'Unable to save the notification template.'))
    },
  })

  const submit = () => {
    const nextErrors: Record<string, string> = {}
    if (!/^[A-Za-z0-9_]+$/.test(templateCode.trim())) {
      nextErrors.templateCode = 'Template code may contain letters, digits and underscores.'
    }
    if (!body.trim()) {
      nextErrors.body = 'Enter the message body.'
    }
    if (channel === 'EMAIL' && !subject.trim()) {
      nextErrors.subject = 'Email templates need a subject.'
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
      title={isCreate ? 'New notification template' : `Edit ${initial?.templateCode ?? 'template'}`}
      description="Templates use {{placeholder}} variables that the notification worker fills in at send time."
      onClose={onClose}
      size="xl"
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button onClick={submit} loading={saveMutation.isPending}>
            {isCreate ? 'Create template' : 'Save changes'}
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
        <div className="grid gap-4 sm:grid-cols-3">
          <TextField
            label="Template code"
            name="templateCode"
            maxLength={80}
            value={templateCode}
            error={fieldErrors.templateCode}
            disabled={!isCreate}
            hint={!isCreate ? 'Codes identify the template and cannot change.' : undefined}
            onChange={(event) => setTemplateCode(event.target.value.toUpperCase())}
          />
          <SelectField
            label="Channel"
            name="templateChannel"
            value={channel}
            options={CHANNELS}
            onChange={(value) => setChannel(value as NotificationTemplate['channel'])}
          />
          <TextField
            label="Locale"
            name="templateLocale"
            maxLength={10}
            value={locale}
            onChange={(event) => setLocale(event.target.value)}
          />
        </div>
        <TextField
          label="Subject"
          name="templateSubject"
          maxLength={255}
          hint="Used by email templates; other channels ignore it."
          value={subject}
          error={fieldErrors.subject}
          onChange={(event) => setSubject(event.target.value)}
        />
        <TextAreaField
          label="Body"
          name="templateBody"
          rows={9}
          value={body}
          error={fieldErrors.body}
          placeholder={'Hello {{employeeName}},\n\nYour leave request for {{leaveDates}} was {{status}}.'}
          onChange={setBody}
        />
        <TextField
          label="Description"
          name="templateDescription"
          maxLength={255}
          value={description}
          onChange={(event) => setDescription(event.target.value)}
        />
        <label className="flex items-center gap-2 text-sm text-text-secondary">
          <input
            type="checkbox"
            checked={active}
            onChange={(event) => setActive(event.target.checked)}
            className="h-4 w-4 rounded border-border-default text-brand-navy focus:ring-brand-navy"
          />
          Active
        </label>
      </div>
    </Modal>
  )
}

export function NotificationTemplatesPage() {
  const [channel, setChannel] = useState('')
  const [editing, setEditing] = useState<NotificationTemplate | 'new' | null>(null)
  const templatesQuery = useQuery({
    queryKey: ['platform-notification-templates'],
    queryFn: fetchNotificationTemplates,
  })

  const filtered = (templatesQuery.data ?? []).filter(
    (template) => !channel || template.channel === channel,
  )
  const table = useTableState(filtered, {
    searchText: (row) => `${row.templateCode} ${row.subjectTemplate ?? ''} ${row.bodyTemplate} ${row.locale}`,
    sortValue: (row, field) =>
      field === 'channel' ? row.channel : field === 'status' ? (row.active ? 1 : 0) : row.templateCode,
  })

  const columns: Column<NotificationTemplate>[] = [
    {
      key: 'templateCode',
      header: 'Template',
      sortable: true,
      render: (row) => <span className="font-mono text-xs">{row.templateCode}</span>,
    },
    {
      key: 'channel',
      header: 'Channel',
      sortable: true,
      render: (row) => <Badge tone={CHANNEL_TONES[row.channel]}>{row.channel}</Badge>,
    },
    { key: 'locale', header: 'Locale', render: (row) => <span className="text-text-secondary">{row.locale}</span> },
    {
      key: 'subject',
      header: 'Subject',
      render: (row) => (
        <span className="line-clamp-1 max-w-xs text-text-secondary">{row.subjectTemplate ?? '—'}</span>
      ),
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
        title="Notification Templates"
        description="Platform notification copy for email, SMS, push and in-app messages, shared by every tenant."
        actions={
          <Button onClick={() => setEditing('new')}>
            <Plus className="h-4 w-4" aria-hidden="true" />
            New template
          </Button>
        }
      />
      <Card className="space-y-4" padded={false}>
        <div className="grid gap-3 px-5 py-4 sm:grid-cols-2">
          <SearchInput
            label="Search notification templates"
            placeholder="Search by code, subject or body"
            value={table.query}
            onChange={table.setQuery}
            delay={150}
          />
          <SelectField
            label="Channel"
            name="notificationChannelFilter"
            value={channel}
            placeholder="All channels"
            options={CHANNELS}
            onChange={(value) => {
              setChannel(value)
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
            caption="Notification templates"
            sort={table.sort}
            pagination={table.pagination}
            empty={{
              title: table.query || channel ? 'No templates match these filters.' : 'No notification templates yet.',
              description: 'Create a template to control the messages tenants receive.',
            }}
          />
        </div>
      </Card>
      <NotificationTemplateModal
        key={editing === 'new' ? 'new' : (editing?.templateId ?? 'closed')}
        template={editing}
        onClose={() => setEditing(null)}
      />
    </div>
  )
}
