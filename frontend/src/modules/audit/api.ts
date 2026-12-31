import { api } from '../../services/api'
import type { AuditEventFilters, AuditEventPage } from './types'

function params(filters: AuditEventFilters) {
  return {
    action: filters.action?.trim() || undefined,
    entityType: filters.entityType?.trim() || undefined,
    entityId: filters.entityId?.trim() || undefined,
    actorUserId: filters.actorUserId?.trim() || undefined,
    tenantId: filters.tenantId?.trim() || undefined,
    q: filters.q?.trim() || undefined,
    from: filters.from || undefined,
    to: filters.to || undefined,
    page: filters.page,
    size: filters.size,
  }
}

export async function fetchAuditEvents(
  filters: AuditEventFilters
): Promise<AuditEventPage> {
  const response = await api.get<AuditEventPage>('/audit/events', {
    params: params(filters),
  })
  return response.data
}

export async function downloadAuditEvents(filters: AuditEventFilters): Promise<Blob> {
  const response = await api.get<Blob>('/audit/events/export', {
    params: {
      action: filters.action?.trim() || undefined,
      entityType: filters.entityType?.trim() || undefined,
      entityId: filters.entityId?.trim() || undefined,
      from: filters.from || undefined,
      to: filters.to || undefined,
    },
    responseType: 'blob',
  })
  return response.data
}

export async function fetchPlatformAuditEvents(
  filters: AuditEventFilters
): Promise<AuditEventPage> {
  const response = await api.get<AuditEventPage>('/platform/audit/events', {
    params: params(filters),
  })
  return response.data
}

export async function downloadPlatformAuditEvents(filters: AuditEventFilters): Promise<Blob> {
  const response = await api.get<Blob>('/platform/audit/events/export', {
    params: {
      action: filters.action?.trim() || undefined,
      entityType: filters.entityType?.trim() || undefined,
      entityId: filters.entityId?.trim() || undefined,
      actorUserId: filters.actorUserId?.trim() || undefined,
      tenantId: filters.tenantId?.trim() || undefined,
      q: filters.q?.trim() || undefined,
      from: filters.from || undefined,
      to: filters.to || undefined,
    },
    responseType: 'blob',
  })
  return response.data
}
