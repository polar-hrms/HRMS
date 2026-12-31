import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type {
  CurrentShift,
  MyShift,
  Shift,
  ShiftAssignment,
  ShiftAssignmentRequest,
  RotationAssignment,
  RotationAssignmentRequest,
  RotationPattern,
  RotationPatternRequest,
  ShiftListParams,
  ShiftRequest,
  ShiftSwap,
} from './types'

export async function fetchShifts(params: ShiftListParams): Promise<PageResponse<Shift>> {
  const response = await api.get<PageResponse<Shift>>('/shifts', { params })
  return response.data
}

export async function fetchShift(shiftId: string): Promise<Shift> {
  const response = await api.get<Shift>(`/shifts/${shiftId}`)
  return response.data
}

export async function createShift(payload: ShiftRequest): Promise<Shift> {
  const response = await api.post<Shift>('/shifts', payload)
  return response.data
}

export async function updateShift(shiftId: string, payload: ShiftRequest): Promise<Shift> {
  const response = await api.put<Shift>(`/shifts/${shiftId}`, payload)
  return response.data
}

export async function updateShiftStatus(shiftId: string, active: boolean): Promise<Shift> {
  const response = await api.patch<Shift>(`/shifts/${shiftId}/status`, {
    status: active ? 'ACTIVE' : 'INACTIVE',
  })
  return response.data
}

export async function deleteShift(shiftId: string): Promise<void> {
  await api.delete(`/shifts/${shiftId}`)
}

export async function fetchShiftAssignments(shiftId: string): Promise<ShiftAssignment[]> {
  const response = await api.get<ShiftAssignment[]>(`/shifts/${shiftId}/assignments`)
  return response.data
}

export async function fetchEmployeeShiftAssignments(
  employeeId: string
): Promise<ShiftAssignment[]> {
  const response = await api.get<ShiftAssignment[]>(
    `/employees/${employeeId}/shift-assignments`
  )
  return response.data
}

export async function fetchEmployeeCurrentShift(
  employeeId: string,
  asOf?: string
): Promise<CurrentShift | null> {
  const response = await api.get<CurrentShift>(
    `/employees/${employeeId}/shift-assignments/current`,
    { params: asOf ? { asOf } : undefined }
  )
  if (response.status === 204 || !response.data) {
    return null
  }
  return response.data
}

export async function assignShift(
  employeeId: string,
  payload: ShiftAssignmentRequest
): Promise<ShiftAssignment> {
  const response = await api.post<ShiftAssignment>(
    `/employees/${employeeId}/shift-assignments`,
    payload
  )
  return response.data
}

export async function endShiftAssignment(
  employeeId: string,
  assignmentId: string,
  effectiveTo: string
): Promise<ShiftAssignment> {
  const response = await api.patch<ShiftAssignment>(
    `/employees/${employeeId}/shift-assignments/${assignmentId}/end`,
    { effectiveTo }
  )
  return response.data
}

export async function fetchMyShift(): Promise<MyShift> {
  const response = await api.get<MyShift>('/shifts/me')
  return response.data
}

export async function fetchRotationPatterns(): Promise<RotationPattern[]> {
  const response = await api.get<RotationPattern[]>('/shifts/rotation-patterns')
  return response.data
}

export async function createRotationPattern(
  payload: RotationPatternRequest
): Promise<RotationPattern> {
  const response = await api.post<RotationPattern>('/shifts/rotation-patterns', payload)
  return response.data
}

export async function updateRotationPattern(
  rotationPatternId: string,
  payload: RotationPatternRequest
): Promise<RotationPattern> {
  const response = await api.put<RotationPattern>(
    `/shifts/rotation-patterns/${rotationPatternId}`,
    payload
  )
  return response.data
}

export async function deleteRotationPattern(rotationPatternId: string): Promise<void> {
  await api.delete(`/shifts/rotation-patterns/${rotationPatternId}`)
}

export async function fetchRotationAssignments(
  employeeId: string
): Promise<RotationAssignment[]> {
  const response = await api.get<RotationAssignment[]>(
    '/shifts/rotation-assignments',
    { params: { employeeId } }
  )
  return response.data
}

export async function assignRotation(
  payload: RotationAssignmentRequest
): Promise<RotationAssignment> {
  const response = await api.post<RotationAssignment>(
    '/shifts/rotation-assignments',
    payload
  )
  return response.data
}

export async function fetchShiftSwaps(status?: string): Promise<ShiftSwap[]> {
  const response = await api.get<ShiftSwap[]>('/shifts/swap', {
    params: status ? { status } : undefined,
  })
  return response.data
}

export async function createShiftSwap(payload: {
  targetEmployeeId: string
  swapDate: string
  reason: string
}): Promise<ShiftSwap> {
  const response = await api.post<ShiftSwap>('/shifts/swap', payload)
  return response.data
}

export async function reviewShiftSwap(
  swapRequestId: string,
  action: 'approve' | 'reject',
  remarks?: string
): Promise<ShiftSwap> {
  const response = await api.post<ShiftSwap>(
    `/shifts/swap/${swapRequestId}/${action}`,
    { remarks: remarks ?? null }
  )
  return response.data
}

export async function recordShiftSwapConsent(
  swapRequestId: string,
  action: 'accept' | 'decline',
  remarks?: string
): Promise<ShiftSwap> {
  const response = await api.post<ShiftSwap>(
    `/shifts/swap/${swapRequestId}/${action}`,
    { remarks: remarks ?? null }
  )
  return response.data
}

export async function cancelShiftSwap(
  swapRequestId: string,
  remarks?: string
): Promise<ShiftSwap> {
  const response = await api.post<ShiftSwap>(
    `/shifts/swap/${swapRequestId}/cancel`,
    { remarks: remarks ?? null }
  )
  return response.data
}

export interface ShiftRosterEntry {
  employeeId: string
  employeeCode: string
  employeeName: string
  departmentId: string | null
  departmentName: string | null
  workLocationId: string | null
  workLocationName: string | null
  date: string
  shiftId: string | null
  shiftCode: string | null
  shiftName: string | null
  startTime: string | null
  endTime: string | null
  overnight: boolean
  source: string
  leaveTypeCode: string | null
  leaveTypeName: string | null
  holidayName: string | null
}

export interface ShiftRosterResponse {
  from: string
  to: string
  days: number
  entries: ShiftRosterEntry[]
}

export interface BulkAssignRequest {
  shiftId: string
  effectiveFrom: string
  effectiveTo?: string
  changeReason?: string
  employeeIds?: string[]
  departmentId?: string
  workLocationId?: string
  teamId?: string
}

export interface BulkAssignResponse {
  requested: number
  applied: number
  errors: Array<{
    employeeId: string | null
    employeeCode: string | null
    errorCode: string
    message: string
  }>
}

export async function fetchShiftRoster(params: {
  from: string
  to: string
  employeeId?: string
  departmentId?: string
  workLocationId?: string
  teamId?: string
}): Promise<ShiftRosterResponse> {
  const response = await api.get<ShiftRosterResponse>('/shifts/roster', { params })
  return response.data
}

export async function bulkAssignShifts(
  payload: BulkAssignRequest
): Promise<BulkAssignResponse> {
  const response = await api.post<BulkAssignResponse>('/shifts/assignments/bulk', payload)
  return response.data
}
