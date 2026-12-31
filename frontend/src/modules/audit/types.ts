import type { PageResponse } from '../../types/auth'

export interface AuditEvent {
  auditId: string
  tenantId: string | null
  actorUserId: string | null
  actorType: 'USER' | 'SYSTEM' | 'PLATFORM_ADMIN'
  actorName?: string | null
  action: string
  entityType: string | null
  entityId: string | null
  requestId: string | null
  ipAddress: string | null
  userAgent: string | null
  safeMetadata: Record<string, unknown> | null
  occurredAt: string
}

export interface AuditEventFilters {
  action?: string
  entityType?: string
  entityId?: string
  actorUserId?: string
  tenantId?: string
  q?: string
  from?: string
  to?: string
  page: number
  size: number
}

export type AuditEventPage = PageResponse<AuditEvent>
