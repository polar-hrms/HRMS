import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type {
  LeaveApplyRequest,
  LeaveEncashmentCreateRequest,
  LeaveEncashmentPolicy,
  LeaveEncashmentPolicyRequest,
  LeaveEncashmentRequest,
  LeaveWorkflow,
  LeaveWorkflowStageRequest,
  MaternityPaternityPolicy,
  MaternityPaternityPolicyRequest,
  CompOffAdjustRequest,
  LeaveBalance,
  LeaveBalanceAdjustRequest,
  LeaveBalanceInitializeResponse,
  LeaveBalanceListParams,
  LeaveCancelRequest,
  LeaveDelegation,
  LeaveDelegationRequest,
  LeaveLedgerEntry,
  LeaveListParams,
  LeavePolicy,
  LeavePolicyRequest,
  LeaveRequest,
  LeaveRequestDetail,
  LeaveRequestPreview,
  LeaveReviewRequest,
  LeaveType,
  LeaveTypeRequest,
} from './types'

export async function fetchLeaveTypes(activeOnly = false): Promise<LeaveType[]> {
  const response = await api.get<LeaveType[]>('/leave/types', {
    params: activeOnly ? { activeOnly: true } : undefined,
  })
  return response.data
}

export async function createLeaveType(payload: LeaveTypeRequest): Promise<LeaveType> {
  const response = await api.post<LeaveType>('/leave/types', payload)
  return response.data
}

export async function updateLeaveType(
  leaveTypeId: string,
  payload: LeaveTypeRequest
): Promise<LeaveType> {
  const response = await api.put<LeaveType>(`/leave/types/${leaveTypeId}`, payload)
  return response.data
}

export async function deleteLeaveType(leaveTypeId: string): Promise<void> {
  await api.delete(`/leave/types/${leaveTypeId}`)
}

export async function fetchLeavePolicies(params?: {
  leaveTypeId?: string
  workLocationId?: string
}): Promise<LeavePolicy[]> {
  const response = await api.get<LeavePolicy[]>('/leave/policies', { params })
  return response.data
}

export async function createLeavePolicy(
  payload: LeavePolicyRequest
): Promise<LeavePolicy> {
  const response = await api.post<LeavePolicy>('/leave/policies', payload)
  return response.data
}

export async function updateLeavePolicy(
  leavePolicyId: string,
  payload: LeavePolicyRequest
): Promise<LeavePolicy> {
  const response = await api.put<LeavePolicy>(
    `/leave/policies/${leavePolicyId}`,
    payload
  )
  return response.data
}

export async function deleteLeavePolicy(leavePolicyId: string): Promise<void> {
  await api.delete(`/leave/policies/${leavePolicyId}`)
}

export async function fetchLeaveRequests(
  params: LeaveListParams
): Promise<PageResponse<LeaveRequest>> {
  const response = await api.get<PageResponse<LeaveRequest>>('/leave/requests', {
    params,
  })
  return response.data
}

export async function fetchLeaveRequest(requestId: string): Promise<LeaveRequestDetail> {
  const response = await api.get<LeaveRequestDetail>(`/leave/requests/${requestId}`)
  return response.data
}

export async function previewLeave(params: {
  leaveTypeId: string
  startDate: string
  endDate: string
  halfDay: boolean
  halfDaySide?: string
}): Promise<LeaveRequestPreview> {
  const response = await api.get<LeaveRequestPreview>('/leave/requests/preview', {
    params,
  })
  return response.data
}

export async function applyLeave(payload: LeaveApplyRequest): Promise<LeaveRequestDetail> {
  const response = await api.post<LeaveRequestDetail>('/leave/requests', payload)
  return response.data
}

export async function approveLeave(
  requestId: string,
  payload: LeaveReviewRequest
): Promise<LeaveRequestDetail> {
  const response = await api.post<LeaveRequestDetail>(
    `/leave/requests/${requestId}/approve`,
    payload
  )
  return response.data
}

export async function rejectLeave(
  requestId: string,
  payload: LeaveReviewRequest
): Promise<LeaveRequestDetail> {
  const response = await api.post<LeaveRequestDetail>(
    `/leave/requests/${requestId}/reject`,
    payload
  )
  return response.data
}

export async function cancelLeave(
  requestId: string,
  payload: LeaveCancelRequest
): Promise<LeaveRequestDetail> {
  const response = await api.post<LeaveRequestDetail>(
    `/leave/requests/${requestId}/cancel`,
    payload
  )
  return response.data
}

export async function cancelApprovedLeave(
  requestId: string,
  payload: LeaveCancelRequest
): Promise<LeaveRequestDetail> {
  const response = await api.post<LeaveRequestDetail>(
    `/leave/requests/${requestId}/cancel-approved`,
    payload
  )
  return response.data
}

export async function fetchLeaveDelegations(): Promise<LeaveDelegation[]> {
  const response = await api.get<LeaveDelegation[]>('/leave/delegations')
  return response.data
}

export async function createLeaveDelegation(
  payload: LeaveDelegationRequest
): Promise<LeaveDelegation> {
  const response = await api.post<LeaveDelegation>('/leave/delegations', payload)
  return response.data
}

export async function revokeLeaveDelegation(
  delegationId: string
): Promise<LeaveDelegation> {
  const response = await api.delete<LeaveDelegation>(`/leave/delegations/${delegationId}`)
  return response.data
}

export async function fetchMyLeaveBalances(year: number): Promise<LeaveBalance[]> {
  const response = await api.get<LeaveBalance[]>('/leave/balances/me', {
    params: { year },
  })
  return response.data
}

export async function fetchLeaveBalances(
  params: LeaveBalanceListParams
): Promise<LeaveBalance[]> {
  const response = await api.get<LeaveBalance[]>('/leave/balances', { params })
  return response.data
}

export async function fetchLeaveBalance(
  leaveBalanceId: string
): Promise<LeaveBalance> {
  const response = await api.get<LeaveBalance>(`/leave/balances/${leaveBalanceId}`)
  return response.data
}

export async function fetchLeaveLedger(
  leaveBalanceId: string
): Promise<LeaveLedgerEntry[]> {
  const response = await api.get<LeaveLedgerEntry[]>(
    `/leave/balances/${leaveBalanceId}/ledger`
  )
  return response.data
}

export async function initializeLeaveBalances(
  year: number
): Promise<LeaveBalanceInitializeResponse> {
  const response = await api.post<LeaveBalanceInitializeResponse>(
    '/leave/balances/initialize',
    { year }
  )
  return response.data
}

export async function adjustLeaveBalance(
  leaveBalanceId: string,
  payload: LeaveBalanceAdjustRequest
): Promise<LeaveBalance> {
  const response = await api.post<LeaveBalance>(
    `/leave/balances/${leaveBalanceId}/adjust`,
    payload
  )
  return response.data
}

export async function adjustCompOff(
  employeeId: string,
  payload: CompOffAdjustRequest
): Promise<LeaveBalance> {
  const response = await api.post<LeaveBalance>(
    `/leave/balances/${employeeId}/comp-off`,
    payload
  )
  return response.data
}

export async function fetchLeaveWorkflow(leavePolicyId: string): Promise<LeaveWorkflow> {
  const response = await api.get<LeaveWorkflow>(`/leave/policies/${leavePolicyId}/workflow`)
  return response.data
}

export async function updateLeaveWorkflow(
  leavePolicyId: string,
  payload: { workflowTemplateId?: string | null; stages: LeaveWorkflowStageRequest[] }
): Promise<LeaveWorkflow> {
  const response = await api.put<LeaveWorkflow>(
    `/leave/policies/${leavePolicyId}/workflow`,
    payload
  )
  return response.data
}

export async function fetchEncashmentPolicies(): Promise<LeaveEncashmentPolicy[]> {
  const response = await api.get<LeaveEncashmentPolicy[]>('/leave/encashment/policies')
  return response.data
}

export async function saveEncashmentPolicy(
  payload: LeaveEncashmentPolicyRequest,
  encashmentPolicyId?: string
): Promise<LeaveEncashmentPolicy> {
  const response = encashmentPolicyId
    ? await api.put<LeaveEncashmentPolicy>(
        `/leave/encashment/policies/${encashmentPolicyId}`,
        payload
      )
    : await api.post<LeaveEncashmentPolicy>('/leave/encashment/policies', payload)
  return response.data
}

export async function fetchEncashmentRequests(): Promise<LeaveEncashmentRequest[]> {
  const response = await api.get<LeaveEncashmentRequest[]>('/leave/encashment')
  return response.data
}

export async function createEncashmentRequest(
  payload: LeaveEncashmentCreateRequest
): Promise<LeaveEncashmentRequest> {
  const response = await api.post<LeaveEncashmentRequest>('/leave/encashment', payload)
  return response.data
}

export async function approveEncashment(
  encashmentRequestId: string,
  remarks?: string
): Promise<LeaveEncashmentRequest> {
  const response = await api.post<LeaveEncashmentRequest>(
    `/leave/encashment/${encashmentRequestId}/approve`,
    { remarks: remarks ?? null }
  )
  return response.data
}

export async function rejectEncashment(
  encashmentRequestId: string,
  remarks?: string
): Promise<LeaveEncashmentRequest> {
  const response = await api.post<LeaveEncashmentRequest>(
    `/leave/encashment/${encashmentRequestId}/reject`,
    { remarks: remarks ?? null }
  )
  return response.data
}

export async function fetchMaternityPaternityPolicy(): Promise<MaternityPaternityPolicy | null> {
  const response = await api.get<MaternityPaternityPolicy | null>(
    '/leave/policies/maternity-paternity'
  )
  return response.data
}

export async function updateMaternityPaternityPolicy(
  payload: MaternityPaternityPolicyRequest
): Promise<MaternityPaternityPolicy> {
  const response = await api.put<MaternityPaternityPolicy>(
    '/leave/policies/maternity-paternity',
    payload
  )
  return response.data
}
