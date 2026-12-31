import { api } from '../../services/api'

export interface ErasureDecision {
  decisionId: string
  actorUserId: string
  decision: 'APPROVED' | 'REJECTED'
  remarks: string | null
  legalHold: boolean
  legalHoldReason: string | null
  decidedAt: string
}

export interface ErasureRequest {
  requestId: string
  employeeId: string
  requestedBy: string
  requestedForSelf: boolean
  reason: string
  status: 'REQUESTED' | 'APPROVED' | 'REJECTED' | 'COMPLETED'
  legalHold: boolean
  legalHoldReason: string | null
  reviewedBy: string | null
  reviewedAt: string | null
  decisionRemarks: string | null
  executedBy: string | null
  executedAt: string | null
  completionReport: Record<string, unknown> | null
  createdAt: string
  decisions: ErasureDecision[]
}

export interface ErasureDryRun {
  requestId: string
  employeeId: string
  anonymisationPlan: Record<string, number>
  retainedExceptions: string[]
}

export async function fetchErasureRequests(): Promise<ErasureRequest[]> {
  const response = await api.get<ErasureRequest[]>('/privacy/erasure-requests')
  return response.data
}

export async function createErasureRequest(input: {
  reason: string
  employeeId?: string
}): Promise<ErasureRequest> {
  const response = await api.post<ErasureRequest>('/privacy/erasure-requests', input)
  return response.data
}

export async function decideErasureRequest(
  requestId: string,
  decision: 'approve' | 'reject',
  body: { remarks?: string; legalHold?: boolean; legalHoldReason?: string },
): Promise<ErasureRequest> {
  const response = await api.post<ErasureRequest>(
    `/privacy/erasure-requests/${requestId}/${decision}`,
    body,
  )
  return response.data
}

export async function executeErasureRequest(requestId: string): Promise<ErasureRequest> {
  const response = await api.post<ErasureRequest>(
    `/privacy/erasure-requests/${requestId}/execute`,
  )
  return response.data
}

export async function dryRunErasureRequest(requestId: string): Promise<ErasureDryRun> {
  const response = await api.get<ErasureDryRun>(
    `/privacy/erasure-requests/${requestId}/dry-run`,
  )
  return response.data
}
