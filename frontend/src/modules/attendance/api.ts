import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type {
  AttendanceMusterResponse,
  MusterParams,
  AttendanceCheckInRequest,
  AttendanceCheckOutRequest,
  AttendanceCorrectionRequest,
  AttendanceHoliday,
  AttendanceHolidayRequest,
  OptionalHolidayListResponse,
  AttendanceHistoryEntry,
  AttendanceListParams,
  AttendanceManualEntryRequest,
  AttendancePeriodLock,
  AttendancePolicy,
  AttendancePolicyRequest,
  AttendanceRecord,
  CompanyAttendanceSummary,
  MissingPunch,
  MyAttendance,
  OvertimeEntry,
  OvertimePolicy,
  OvertimePolicyRequest,
  RegularizationCreateRequest,
  RegularizationListParams,
  RegularizationRequest,
  RegularizationReviewRequest,
} from './types'

export async function fetchMyAttendance(params: {
  from: string
  to: string
}): Promise<MyAttendance> {
  const response = await api.get<MyAttendance>('/attendance/me', { params })
  return response.data
}

export async function checkIn(payload: AttendanceCheckInRequest): Promise<AttendanceRecord> {
  const response = await api.post<AttendanceRecord>('/attendance/check-in', payload)
  return response.data
}

export async function checkOut(payload: AttendanceCheckOutRequest): Promise<AttendanceRecord> {
  const response = await api.post<AttendanceRecord>('/attendance/check-out', payload)
  return response.data
}

export async function fetchAttendanceRecords(
  params: AttendanceListParams
): Promise<PageResponse<AttendanceRecord>> {
  const response = await api.get<PageResponse<AttendanceRecord>>('/attendance', { params })
  return response.data
}

export async function fetchCompanyAttendanceSummary(params: {
  from?: string
  to?: string
}): Promise<CompanyAttendanceSummary> {
  const response = await api.get<CompanyAttendanceSummary>('/attendance/summary/company', {
    params,
  })
  return response.data
}

export async function fetchAttendanceRecord(attendanceId: string): Promise<AttendanceRecord> {
  const response = await api.get<AttendanceRecord>(`/attendance/${attendanceId}`)
  return response.data
}

export async function fetchAttendanceHistory(
  attendanceId: string
): Promise<AttendanceHistoryEntry[]> {
  const response = await api.get<AttendanceHistoryEntry[]>(
    `/attendance/${attendanceId}/history`
  )
  return response.data
}

export async function createAttendanceRecord(
  payload: AttendanceManualEntryRequest
): Promise<AttendanceRecord> {
  const response = await api.post<AttendanceRecord>('/attendance', payload)
  return response.data
}

export async function correctAttendanceRecord(
  attendanceId: string,
  payload: AttendanceCorrectionRequest
): Promise<AttendanceRecord> {
  const response = await api.put<AttendanceRecord>(`/attendance/${attendanceId}`, payload)
  return response.data
}

export async function fetchCurrentPolicy(): Promise<AttendancePolicy> {
  const response = await api.get<AttendancePolicy>('/attendance/policies/current')
  return response.data
}

export async function updateCurrentPolicy(
  payload: AttendancePolicyRequest
): Promise<AttendancePolicy> {
  const response = await api.put<AttendancePolicy>('/attendance/policies/current', payload)
  return response.data
}

export async function fetchHolidays(params: {
  from?: string
  to?: string
  workLocationId?: string
  branchId?: string
  state?: string
  establishmentTypeId?: string
}): Promise<AttendanceHoliday[]> {
  const response = await api.get<AttendanceHoliday[]>('/attendance/holidays', { params })
  return response.data
}

export async function createHoliday(
  payload: AttendanceHolidayRequest
): Promise<AttendanceHoliday> {
  const response = await api.post<AttendanceHoliday>('/attendance/holidays', payload)
  return response.data
}

export async function updateHoliday(
  holidayId: string,
  payload: AttendanceHolidayRequest
): Promise<AttendanceHoliday> {
  const response = await api.put<AttendanceHoliday>(
    `/attendance/holidays/${holidayId}`,
    payload
  )
  return response.data
}

export async function deleteHoliday(holidayId: string): Promise<void> {
  await api.delete(`/attendance/holidays/${holidayId}`)
}

export async function fetchOptionalHolidays(
  year: number
): Promise<OptionalHolidayListResponse> {
  const response = await api.get<OptionalHolidayListResponse>('/attendance/holidays/optional', {
    params: { year },
  })
  return response.data
}

export async function selectOptionalHoliday(
  holidayId: string
): Promise<OptionalHolidayListResponse> {
  const response = await api.post<OptionalHolidayListResponse>(
    `/attendance/holidays/${holidayId}/select`
  )
  return response.data
}

export async function deselectOptionalHoliday(
  holidayId: string
): Promise<OptionalHolidayListResponse> {
  const response = await api.delete<OptionalHolidayListResponse>(
    `/attendance/holidays/${holidayId}/select`
  )
  return response.data
}

export async function fetchMuster(
  params: MusterParams
): Promise<AttendanceMusterResponse> {
  const response = await api.get<AttendanceMusterResponse>('/attendance/muster', { params })
  return response.data
}

export async function downloadMusterExport(
  params: MusterParams & { format: 'csv' | 'xlsx' }
): Promise<Blob> {
  const response = await api.get<Blob>('/attendance/muster/export', {
    params,
    responseType: 'blob',
  })
  return response.data
}

export async function fetchMyRegularizations(): Promise<RegularizationRequest[]> {
  const response = await api.get<RegularizationRequest[]>('/attendance/regularization/me')
  return response.data
}

export async function createRegularization(
  payload: RegularizationCreateRequest
): Promise<RegularizationRequest> {
  const response = await api.post<RegularizationRequest>(
    '/attendance/regularization',
    payload
  )
  return response.data
}

export async function fetchRegularizations(
  params: RegularizationListParams
): Promise<PageResponse<RegularizationRequest>> {
  const response = await api.get<PageResponse<RegularizationRequest>>(
    '/attendance/regularization',
    { params }
  )
  return response.data
}

export async function fetchRegularization(
  requestId: string
): Promise<RegularizationRequest> {
  const response = await api.get<RegularizationRequest>(
    `/attendance/regularization/${requestId}`
  )
  return response.data
}

export async function approveRegularization(
  requestId: string,
  payload: RegularizationReviewRequest
): Promise<RegularizationRequest> {
  const response = await api.post<RegularizationRequest>(
    `/attendance/regularization/${requestId}/approve`,
    payload
  )
  return response.data
}

export async function rejectRegularization(
  requestId: string,
  payload: RegularizationReviewRequest
): Promise<RegularizationRequest> {
  const response = await api.post<RegularizationRequest>(
    `/attendance/regularization/${requestId}/reject`,
    payload
  )
  return response.data
}

export async function cancelRegularization(
  requestId: string
): Promise<RegularizationRequest> {
  const response = await api.post<RegularizationRequest>(
    `/attendance/regularization/${requestId}/cancel`
  )
  return response.data
}

export async function fetchPeriodLocks(year?: number): Promise<AttendancePeriodLock[]> {
  const response = await api.get<AttendancePeriodLock[]>('/attendance/period-locks', {
    params: year ? { year } : undefined,
  })
  return response.data
}

export async function lockPeriod(payload: {
  year: number
  month: number
}): Promise<AttendancePeriodLock> {
  const response = await api.post<AttendancePeriodLock>('/attendance/period-locks', payload)
  return response.data
}

export async function reopenPeriod(periodLockId: string): Promise<AttendancePeriodLock> {
  const response = await api.post<AttendancePeriodLock>(
    `/attendance/period-locks/${periodLockId}/reopen`
  )
  return response.data
}

export async function fetchOvertimePolicy(): Promise<OvertimePolicy | null> {
  const response = await api.get<OvertimePolicy | null>('/attendance/policies/overtime')
  return response.data
}

export async function updateOvertimePolicy(
  payload: OvertimePolicyRequest
): Promise<OvertimePolicy> {
  const response = await api.put<OvertimePolicy>(
    '/attendance/policies/overtime',
    payload
  )
  return response.data
}

export async function fetchOvertimeEntries(params: {
  from?: string
  to?: string
  employeeId?: string
  status?: string
}): Promise<OvertimeEntry[]> {
  const response = await api.get<OvertimeEntry[]>('/attendance/overtime', { params })
  return response.data
}

export async function approveOvertime(
  overtimeEntryId: string,
  remarks?: string
): Promise<OvertimeEntry> {
  const response = await api.post<OvertimeEntry>(
    `/attendance/overtime/${overtimeEntryId}/approve`,
    { remarks: remarks ?? null }
  )
  return response.data
}

export async function rejectOvertime(
  overtimeEntryId: string,
  remarks?: string
): Promise<OvertimeEntry> {
  const response = await api.post<OvertimeEntry>(
    `/attendance/overtime/${overtimeEntryId}/reject`,
    { remarks: remarks ?? null }
  )
  return response.data
}

export async function fetchMissingPunches(params: {
  from?: string
  to?: string
  status?: string
  employeeId?: string
}): Promise<MissingPunch[]> {
  const response = await api.get<MissingPunch[]>('/attendance/missing-punches', {
    params,
  })
  return response.data
}

export async function regularizeMissingPunch(
  missingPunchId: string,
  regularizationRequestId: string,
  notes?: string
): Promise<MissingPunch> {
  const response = await api.post<MissingPunch>(
    `/attendance/missing-punches/${missingPunchId}/regularize`,
    { regularizationRequestId, notes: notes ?? null }
  )
  return response.data
}
