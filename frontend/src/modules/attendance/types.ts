export type AttendanceStatus =
  | 'PRESENT'
  | 'ABSENT'
  | 'HALF_DAY'
  | 'WEEKLY_OFF'
  | 'HOLIDAY'
  | 'ON_LEAVE'
  | 'WORK_FROM_HOME'
  | 'NOT_MARKED'

export const ATTENDANCE_STATUSES: AttendanceStatus[] = [
  'PRESENT',
  'ABSENT',
  'HALF_DAY',
  'WEEKLY_OFF',
  'HOLIDAY',
  'ON_LEAVE',
  'WORK_FROM_HOME',
  'NOT_MARKED',
]

export const PRESENCE_STATUSES: AttendanceStatus[] = [
  'PRESENT',
  'HALF_DAY',
  'WORK_FROM_HOME',
]

export interface AttendanceRecord {
  attendanceId: string
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  attendanceDate: string
  status: AttendanceStatus
  shiftId: string | null
  shiftCode: string | null
  shiftName: string | null
  shiftStartTime: string | null
  shiftEndTime: string | null
  shiftOvernight: boolean
  expectedStartAt: string | null
  expectedEndAt: string | null
  checkInAt: string | null
  checkOutAt: string | null
  checkInSource:
    | 'SELF_WEB'
    | 'SELF_MOBILE'
    | 'KIOSK'
    | 'BIOMETRIC'
    | 'API'
    | 'HR_MANUAL'
    | null
  checkOutSource:
    | 'SELF_WEB'
    | 'SELF_MOBILE'
    | 'KIOSK'
    | 'BIOMETRIC'
    | 'API'
    | 'HR_MANUAL'
    | null
  breakMinutes: number
  workedMinutes: number | null
  lateMinutes: number
  earlyDepartureMinutes: number
  remarks: string | null
  createdAt: string
  updatedAt: string
}

export interface AttendanceSummary {
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  from: string
  to: string
  totalDays: number
  expectedWorkingDays: number
  presentDays: number
  workFromHomeDays: number
  halfDays: number
  absentDays: number
  weeklyOffDays: number
  holidayDays: number
  onLeaveDays: number
  upcomingLeaveDays: number
  notMarkedDays: number
  totalWorkedMinutes: number
  lateCount: number
  earlyDepartureCount: number
}

export interface MyAttendance {
  employeeId: string
  employeeCode: string
  employeeName: string
  from: string
  to: string
  records: AttendanceRecord[]
  summary: AttendanceSummary
}

export interface AttendanceHistoryEntry {
  attendanceHistoryId: string
  changeType: string
  oldValue: Record<string, unknown> | null
  newValue: Record<string, unknown> | null
  effectiveFrom: string
  changedBy: string
  changeReason: string | null
}

export interface CompanyAttendanceSummary {
  from: string
  to: string
  totalRecords: number
  present: number
  workFromHome: number
  halfDay: number
  absent: number
  onLeave: number
  notMarked: number
  late: number
}

export interface MusterDay {
  date: string
  status: AttendanceStatus
  locked: boolean
  marked: boolean
  checkInAt: string | null
  checkOutAt: string | null
  workedMinutes: number | null
  lateMinutes: number
  earlyDepartureMinutes: number
}

export interface MusterTotals {
  totalDays: number
  expectedWorkingDays: number
  presentDays: number
  workFromHomeDays: number
  halfDays: number
  absentDays: number
  onLeaveDays: number
  holidayDays: number
  weeklyOffDays: number
  notMarkedDays: number
  lateCount: number
  totalWorkedMinutes: number
}

export interface MusterEmployeeRow {
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  departmentId: string | null
  departmentName: string | null
  workLocationId: string | null
  workLocationName: string | null
  days: MusterDay[]
  totals: MusterTotals
}

export interface AttendanceMusterResponse {
  from: string
  to: string
  dates: string[]
  periodLocked: boolean
  content: MusterEmployeeRow[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface MusterParams {
  from?: string
  to?: string
  branchId?: string
  departmentId?: string
  workLocationId?: string
  shiftId?: string
  status?: string
  q?: string
  page?: number
  size?: number
}

export interface AttendanceListParams {
  page: number
  size: number
  from?: string
  to?: string
  employeeId?: string
  status?: string
  sort?: string
  direction?: 'asc' | 'desc'
}

export interface AttendanceCheckInRequest {
  workFromHome?: boolean
  remarks?: string | null
}

export interface AttendanceCheckOutRequest {
  remarks?: string | null
}

export interface AttendanceManualEntryRequest {
  employeeId: string
  attendanceDate: string
  status: AttendanceStatus
  checkInAt?: string | null
  checkOutAt?: string | null
  remarks?: string | null
}

export interface AttendanceCorrectionRequest {
  status: AttendanceStatus
  checkInAt?: string | null
  checkOutAt?: string | null
  remarks?: string | null
  changeReason: string
}

export interface AttendancePolicy {
  attendancePolicyId: string
  policyName: string
  standardStartTime: string
  standardEndTime: string
  gracePeriodMinutes: number
  earlyDepartureGraceMinutes: number
  halfDayMinimumMinutes: number
  fullDayMinimumMinutes: number
  weeklyOffDays: number[]
  maxRegularizationDaysBack: number
  compOffEnabled: boolean
  compOffExpiryDays: number
  compOffRequiresApproval: boolean
  compOffMinWorkedMinutes: number
  swapMaxPerMonth: number
  swapMinNoticeHours: number
  description: string | null
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface AttendancePolicyRequest {
  policyName: string
  standardStartTime: string
  standardEndTime: string
  gracePeriodMinutes: number
  earlyDepartureGraceMinutes: number
  halfDayMinimumMinutes: number
  fullDayMinimumMinutes: number
  weeklyOffDays: number[]
  maxRegularizationDaysBack: number
  compOffEnabled?: boolean
  compOffExpiryDays?: number
  compOffRequiresApproval?: boolean
  compOffMinWorkedMinutes?: number
  swapMaxPerMonth?: number
  swapMinNoticeHours?: number
  description?: string | null
}

export type AttendanceHolidayType = 'PUBLIC' | 'OPTIONAL' | 'RESTRICTED'

export interface OptionalHolidayItem {
  holidayId: string
  holidayDate: string
  holidayName: string
  holidayType: AttendanceHolidayType
  selected: boolean
}

export interface OptionalHolidayListResponse {
  limit: number
  used: number
  holidays: OptionalHolidayItem[]
}

export interface AttendanceHoliday {
  holidayId: string
  holidayDate: string
  holidayName: string
  applicableWorkLocationId: string | null
  applicableWorkLocationName: string | null
  applicableBranchId: string | null
  applicableBranchName: string | null
  applicableStateId: string | null
  applicableState: string | null
  applicableEstablishmentTypeId: string | null
  applicableEstablishmentTypeName: string | null
    description: string | null
  holidayType: AttendanceHolidayType
  createdAt: string
  updatedAt: string
}
export interface AttendanceHolidayRequest {
  holidayDate: string
  holidayName: string
  applicableWorkLocationId?: string | null
  applicableBranchId?: string | null
  applicableStateId?: string | null
  applicableState?: string | null
  applicableEstablishmentTypeId?: string | null
  description?: string | null
  holidayType?: AttendanceHolidayType
}

export type RegularizationStatus =
  | 'PENDING'
  | 'APPROVED'
  | 'REJECTED'
  | 'CANCELLED'

export interface RegularizationRequest {
  regularizationRequestId: string
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  attendanceDate: string
  requestedCheckInAt: string | null
  requestedCheckOutAt: string | null
  status: RegularizationStatus
  reason: string
  reviewedBy: string | null
  reviewedAt: string | null
  reviewRemarks: string | null
  attendanceId: string | null
  createdAt: string
  updatedAt: string
}

export interface RegularizationCreateRequest {
  attendanceDate: string
  requestedCheckIn?: string | null
  requestedCheckOut?: string | null
  reason: string
}

export interface RegularizationListParams {
  page: number
  size: number
  status?: string
  employeeId?: string
  from?: string
  to?: string
}

export interface RegularizationReviewRequest {
  reviewRemarks?: string | null
}

export interface AttendancePeriodLock {
  periodLockId: string
  year: number
  month: number
  locked: boolean
  lockedAt: string | null
  lockedBy: string | null
  reopenedAt: string | null
  reopenedBy: string | null
  createdAt: string
}

export type OvertimeType = 'WEEKDAY' | 'WEEKEND' | 'HOLIDAY'
export type OvertimeStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface OvertimePolicy {
  overtimePolicyId: string
  policyName: string
  eligibilityEmploymentTypeIds: string[] | null
  dailyCapMinutes: number
  weeklyCapMinutes: number
  monthlyCapMinutes: number
  minimumOtMinutes: number
  weekdayMultiplier: number
  weekendMultiplier: number
  holidayMultiplier: number
  approvalRequired: boolean
  effectiveFrom: string
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface OvertimePolicyRequest {
  policyName: string
  eligibilityEmploymentTypeIds?: string[] | null
  dailyCapMinutes: number
  weeklyCapMinutes: number
  monthlyCapMinutes: number
  minimumOtMinutes: number
  weekdayMultiplier: number
  weekendMultiplier: number
  holidayMultiplier: number
  approvalRequired: boolean
  effectiveFrom: string
}

export interface OvertimeEntry {
  overtimeEntryId: string
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  attendanceDate: string
  otMinutes: number
  otType: OvertimeType
  multiplier: number
  approvalStatus: OvertimeStatus
  approvedBy: string | null
  approvedAt: string | null
  rejectionReason: string | null
  calculatedAt: string
}

export interface MissingPunch {
  missingPunchId: string
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  attendanceDate: string
  expectedCheckInAt: string | null
  expectedCheckOutAt: string | null
  actualCheckInAt: string | null
  actualCheckOutAt: string | null
  gapInMinutes: number | null
  gapOutMinutes: number | null
  punchStatus: 'AUTO_DETECTED' | 'REGULARIZED' | 'IGNORED'
  detectedAt: string
  regularizationRequestId: string | null
  resolvedBy: string | null
  resolvedAt: string | null
}
