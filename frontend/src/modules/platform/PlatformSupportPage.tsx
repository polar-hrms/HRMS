import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { stepUpPayload, stepUpPrompt } from './stepUp'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { formatPlatformDateTime } from './format'

interface Announcement {
  announcementId: string
  title: string
  body: string
  targetPlanCode: string | null
  targetStatus: number | null
  scheduledAt: string | null
  status: string
  sentAt: string | null
  createdAt: string
  deliveries?: Array<{ deliveryId: string; tenantId: string; status: string; errorMessage: string | null }>
  personalDataWarning: string
}

interface ContactEntry {
  contactId: string
  tenantId: string
  contactType: string
  subject: string
  notes: string
  contactedAt: string
  personalDataWarning: string
}

interface SupportRequest {
  requestId: string
  referenceNumber: string
  tenantId: string | null
  subject: string
  description: string
  priority: string
  status: string
  createdAt: string
  personalDataWarning: string
}

export function PlatformSupportPage() {
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [annTitle, setAnnTitle] = useState('')
  const [annBody, setAnnBody] = useState('')
  const [annPlan, setAnnPlan] = useState('')
  const [annStatus, setAnnStatus] = useState('')
  const [annSchedule, setAnnSchedule] = useState('')
  const [annPreview, setAnnPreview] = useState(false)

  const [contactTenant, setContactTenant] = useState('')
  const [contactType, setContactType] = useState('CALL')
  const [contactSubject, setContactSubject] = useState('')
  const [contactNotes, setContactNotes] = useState('')

  const [srTenant, setSrTenant] = useState('')
  const [srSubject, setSrSubject] = useState('')
  const [srDescription, setSrDescription] = useState('')
  const [srPriority, setSrPriority] = useState('MEDIUM')

  const announcements = useQuery({
    queryKey: ['platform-announcements'],
    queryFn: async () => (await api.get<Announcement[]>('/platform/announcements')).data,
    retry: false,
  })
  const contactLog = useQuery({
    queryKey: ['platform-contact-log'],
    queryFn: async () => (await api.get<ContactEntry[]>('/platform/contact-log')).data,
    retry: false,
  })
  const requests = useQuery({
    queryKey: ['platform-support-requests'],
    queryFn: async () => (await api.get<SupportRequest[]>('/platform/support-requests')).data,
    retry: false,
  })

  const warning =
    announcements.data?.[0]?.personalDataWarning ??
    'Do not enter employee, attendance, leave, document or other personal data here.'

  const createAnnouncement = useMutation({
    mutationFn: async () =>
      api.post<Announcement>('/platform/announcements', {
        title: annTitle,
        body: annBody,
        targetPlanCode: annPlan || undefined,
        targetStatus: annStatus ? Number(annStatus) : undefined,
        scheduledAt: annSchedule ? new Date(annSchedule).toISOString() : undefined,
        sendNow: !annSchedule,
      }),
    onSuccess: async () => {
      setAnnTitle('')
      setAnnBody('')
      setAnnPlan('')
      setAnnStatus('')
      setAnnSchedule('')
      setAnnPreview(false)
      await queryClient.invalidateQueries({ queryKey: ['platform-announcements'] })
    },
    onError: (err) => setError(apiErrorMessage(err, 'Unable to create announcement.')),
  })

  const sendAnnouncement = useMutation({
    mutationFn: async () => {
      const credential = window.prompt(stepUpPrompt(user, 'send this announcement'))
      if (!credential) throw new Error('Step-up credential is required')
      const step = await api.post<{ stepUpToken: string }>(
        '/auth/step-up',
        stepUpPayload(user, credential),
      )
      return api.post(
        `/platform/announcements/${announcements.data?.[0]?.announcementId ?? ''}/send`,
        {},
        { headers: { 'X-Step-Up-Token': step.data.stepUpToken } },
      )
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['platform-announcements'] })
    },
  })

  const addContact = useMutation({
    mutationFn: async () =>
      api.post<ContactEntry>('/platform/contact-log', {
        tenantId: contactTenant,
        contactType,
        subject: contactSubject,
        notes: contactNotes,
      }),
    onSuccess: async () => {
      setContactSubject('')
      setContactNotes('')
      await queryClient.invalidateQueries({ queryKey: ['platform-contact-log'] })
    },
    onError: (err) => setError(apiErrorMessage(err, 'Unable to save contact log entry.')),
  })

  const createRequest = useMutation({
    mutationFn: async () =>
      api.post<SupportRequest>('/platform/support-requests', {
        tenantId: srTenant || undefined,
        subject: srSubject,
        description: srDescription,
        priority: srPriority,
      }),
    onSuccess: async () => {
      setSrSubject('')
      setSrDescription('')
      await queryClient.invalidateQueries({ queryKey: ['platform-support-requests'] })
    },
    onError: (err) => setError(apiErrorMessage(err, 'Unable to create support request.')),
  })

  return (
    <div className="space-y-4">
      <PageHeader
        title="Support and announcements"
        description="Announcements, tenant contact log and support request queue."
      />
      <div role="note" className="rounded-lg border border-amber-300 bg-amber-50 p-3 text-sm text-amber-900">
        <strong>Personal-data warning:</strong> {warning}
      </div>
      {error && (
        <p role="alert" className="rounded-lg bg-red-50 p-4 text-sm text-red-800">
          {error}
        </p>
      )}

      <Card>
        <h2 className="text-base font-semibold text-text-primary">Announcements</h2>
        <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
          <label className="text-sm font-medium text-text-secondary">
            Title
            <input
              aria-label="Announcement title"
              value={annTitle}
              onChange={(event) => setAnnTitle(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <label className="text-sm font-medium text-text-secondary">
            Target plan (optional)
            <input
              value={annPlan}
              onChange={(event) => setAnnPlan(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
          <label className="text-sm font-medium text-text-secondary">
            Target status (optional)
            <select
              value={annStatus}
              onChange={(event) => setAnnStatus(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            >
              <option value="">All statuses</option>
              <option value="1">Active</option>
              <option value="2">Suspended</option>
            </select>
          </label>
          <label className="text-sm font-medium text-text-secondary">
            Schedule (optional)
            <input
              type="datetime-local"
              value={annSchedule}
              onChange={(event) => setAnnSchedule(event.target.value)}
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
            />
          </label>
        </div>
        <label className="mt-3 block text-sm font-medium text-text-secondary">
          Message
          <textarea
            aria-label="Announcement message"
            value={annBody}
            onChange={(event) => setAnnBody(event.target.value)}
            rows={3}
            className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
          />
        </label>
        <div className="mt-3 flex flex-wrap gap-2">
          <Button variant="secondary" onClick={() => setAnnPreview(true)} disabled={!annTitle || !annBody}>
            Preview announcement
          </Button>
        </div>
        {annPreview && (
          <div className="mt-3 rounded-lg border border-border-default bg-surface-muted p-3 text-sm">
            <p className="font-semibold text-text-primary">{annTitle}</p>
            <p className="mt-1 whitespace-pre-wrap text-text-secondary">{annBody}</p>
            <p className="mt-2 text-xs text-text-muted">
              Targets: {annPlan || 'all plans'} · {annStatus ? `status ${annStatus}` : 'all statuses'} ·{' '}
              {annSchedule ? `scheduled ${formatPlatformDateTime(annSchedule)}` : 'send now'}
            </p>
            <Button
              className="mt-2"
              loading={createAnnouncement.isPending}
              onClick={() => createAnnouncement.mutate()}
            >
              {annSchedule ? 'Schedule announcement' : 'Send announcement'}
            </Button>
          </div>
        )}
        <ul className="mt-4 divide-y divide-border-subtle text-sm">
          {(announcements.data ?? []).map((item) => (
            <li key={item.announcementId} className="py-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-medium text-text-primary">{item.title}</span>
                <Badge tone={item.status === 'SENT' ? 'success' : 'neutral'}>{item.status}</Badge>
              </div>
              <p className="mt-1 text-text-secondary">{item.body}</p>
              <p className="mt-1 text-xs text-text-muted">
                Created {formatPlatformDateTime(item.createdAt)} ·{' '}
                {item.sentAt ? `sent ${formatPlatformDateTime(item.sentAt)}` : 'not sent'}
                {item.deliveries ? ` · deliveries ${item.deliveries.length}` : ''}
              </p>
            </li>
          ))}
        </ul>
        {sendAnnouncement.isError && (
          <p className="mt-2 text-xs text-red-700">Use the announcement create flow to send a selected draft.</p>
        )}
      </Card>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <Card>
          <h2 className="text-base font-semibold text-text-primary">Tenant contact log</h2>
          <div className="mt-3 grid grid-cols-1 gap-3">
            <input
              aria-label="Tenant ID"
              placeholder="Tenant ID"
              value={contactTenant}
              onChange={(event) => setContactTenant(event.target.value)}
              className="rounded-lg border border-border-default px-3 py-2 text-sm"
            />
            <select
              aria-label="Contact type"
              value={contactType}
              onChange={(event) => setContactType(event.target.value)}
              className="rounded-lg border border-border-default px-3 py-2 text-sm"
            >
              {['CALL', 'EMAIL', 'MEETING', 'NOTE'].map((type) => (
                <option key={type}>{type}</option>
              ))}
            </select>
            <input
              aria-label="Contact subject"
              placeholder="Subject"
              value={contactSubject}
              onChange={(event) => setContactSubject(event.target.value)}
              className="rounded-lg border border-border-default px-3 py-2 text-sm"
            />
            <textarea
              aria-label="Contact notes"
              placeholder="Notes (no personal or employee data)"
              value={contactNotes}
              onChange={(event) => setContactNotes(event.target.value)}
              rows={2}
              className="rounded-lg border border-border-default px-3 py-2 text-sm"
            />
            <Button
              disabled={!contactTenant || !contactSubject || !contactNotes}
              loading={addContact.isPending}
              onClick={() => addContact.mutate()}
            >
              Add contact entry
            </Button>
          </div>
          <ul className="mt-4 divide-y divide-border-subtle text-sm">
            {(contactLog.data ?? []).slice(0, 10).map((entry) => (
              <li key={entry.contactId} className="py-2">
                <p className="font-medium text-text-primary">
                  {entry.contactType} · {entry.subject}
                </p>
                <p className="text-text-secondary">{entry.notes}</p>
                <p className="text-xs text-text-muted">
                  Tenant {entry.tenantId.slice(0, 8)}… · {formatPlatformDateTime(entry.contactedAt)}
                </p>
              </li>
            ))}
          </ul>
        </Card>

        <Card>
          <h2 className="text-base font-semibold text-text-primary">Support requests</h2>
          <div className="mt-3 grid grid-cols-1 gap-3">
            <input
              aria-label="Support tenant"
              placeholder="Tenant ID (optional)"
              value={srTenant}
              onChange={(event) => setSrTenant(event.target.value)}
              className="rounded-lg border border-border-default px-3 py-2 text-sm"
            />
            <input
              aria-label="Support subject"
              placeholder="Subject"
              value={srSubject}
              onChange={(event) => setSrSubject(event.target.value)}
              className="rounded-lg border border-border-default px-3 py-2 text-sm"
            />
            <textarea
              aria-label="Support description"
              placeholder="Description (no personal or employee data)"
              value={srDescription}
              onChange={(event) => setSrDescription(event.target.value)}
              rows={2}
              className="rounded-lg border border-border-default px-3 py-2 text-sm"
            />
            <select
              aria-label="Support priority"
              value={srPriority}
              onChange={(event) => setSrPriority(event.target.value)}
              className="rounded-lg border border-border-default px-3 py-2 text-sm"
            >
              {['LOW', 'MEDIUM', 'HIGH', 'URGENT'].map((priority) => (
                <option key={priority}>{priority}</option>
              ))}
            </select>
            <Button
              disabled={!srSubject || !srDescription}
              loading={createRequest.isPending}
              onClick={() => createRequest.mutate()}
            >
              Create support request
            </Button>
          </div>
          <ul className="mt-4 divide-y divide-border-subtle text-sm">
            {(requests.data ?? []).slice(0, 15).map((request) => (
              <li key={request.requestId} className="py-2">
                <div className="flex flex-wrap justify-between gap-2">
                  <span className="font-medium text-text-primary">
                    {request.referenceNumber} · {request.subject}
                  </span>
                  <Badge tone={request.status === 'OPEN' ? 'warning' : 'neutral'}>
                    {request.status}
                  </Badge>
                </div>
                <p className="text-text-secondary">{request.description}</p>
                <p className="text-xs text-text-muted">
                  {request.priority} · {request.tenantId ? `tenant ${request.tenantId.slice(0, 8)}…` : 'platform'} ·{' '}
                  {formatPlatformDateTime(request.createdAt)}
                </p>
              </li>
            ))}
          </ul>
        </Card>
      </div>
    </div>
  )
}
