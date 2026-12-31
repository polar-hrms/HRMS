import { api } from '../../services/api'

export type ChangeRequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED'

export interface EmployeeChangeRequest {
  changeRequestId: string
  employeeId: string
  employeeCode: string
  employeeName: string
  requestedBy: string
  fieldName: string
  oldValue: string | null
  newValue: string
  reason: string | null
  supportingDocumentId: string | null
  status: ChangeRequestStatus
  reviewedBy: string | null
  reviewedAt: string | null
  reviewRemarks: string | null
  createdAt: string
  updatedAt: string
}

export interface ChangeRequestCreate {
  fieldName: string
  newValue: string
  reason?: string
  supportingDocumentId?: string
}

export async function submitChangeRequest(
  employeeId: string,
  payload: ChangeRequestCreate
): Promise<EmployeeChangeRequest> {
  const response = await api.post<EmployeeChangeRequest>(
    `/employees/${employeeId}/change-requests`,
    payload
  )
  return response.data
}

export async function fetchEmployeeChangeRequests(
  employeeId: string
): Promise<EmployeeChangeRequest[]> {
  const response = await api.get<EmployeeChangeRequest[]>(
    `/employees/${employeeId}/change-requests`
  )
  return response.data
}

export async function fetchChangeRequestQueue(
  status?: ChangeRequestStatus
): Promise<EmployeeChangeRequest[]> {
  const response = await api.get<EmployeeChangeRequest[]>('/employee-change-requests', {
    params: status ? { status } : undefined,
  })
  return response.data
}

export async function approveChangeRequest(
  requestId: string,
  remarks?: string
): Promise<EmployeeChangeRequest> {
  const response = await api.post<EmployeeChangeRequest>(
    `/employee-change-requests/${requestId}/approve`,
    { remarks }
  )
  return response.data
}

export async function rejectChangeRequest(
  requestId: string,
  remarks?: string
): Promise<EmployeeChangeRequest> {
  const response = await api.post<EmployeeChangeRequest>(
    `/employee-change-requests/${requestId}/reject`,
    { remarks }
  )
  return response.data
}
