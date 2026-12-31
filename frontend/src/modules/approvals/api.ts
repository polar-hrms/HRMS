import { api } from '../../services/api'

export interface ApprovalInboxItem {
  type: 'LEAVE' | 'REGULARIZATION' | 'OVERTIME' | 'SHIFT_SWAP'
  recordId: string
  employeeId: string | null
  employeeCode: string | null
  employeeName: string | null
  title: string
  summary: string | null
  fromDate: string | null
  toDate: string | null
  status: string
  submittedAt: string | null
  deepLink: string
}

export interface ApprovalCounts {
  leave: number
  regularization: number
  overtime: number
  shiftSwap: number
  total: number
}

export interface ApprovalInboxResponse {
  items: ApprovalInboxItem[]
  total: number
  page: number
  size: number
  totalPages: number
  counts: ApprovalCounts
}

export async function fetchApprovalInbox(params: {
  type?: string
  page?: number
  size?: number
  sort?: string
  direction?: 'asc' | 'desc'
}): Promise<ApprovalInboxResponse> {
  const response = await api.get<ApprovalInboxResponse>('/approvals/pending', { params })
  return response.data
}
