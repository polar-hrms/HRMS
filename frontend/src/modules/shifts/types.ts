export interface Shift {
  shiftId: string
  shiftCode: string
  shiftName: string
  startTime: string
  endTime: string
  isOvernight: boolean
  breakDurationMinutes: number
  gracePeriodMinutes: number
  workingDays: number[]
  workingDaysSummary: string
  weeklyOffSummary: string
  applicableWorkLocationId: string | null
  applicableWorkLocationName: string | null
  description: string | null
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface ShiftRequest {
  shiftCode: string
  shiftName: string
  startTime: string
  endTime: string
  breakDurationMinutes: number
  gracePeriodMinutes: number
  workingDays: number[]
  applicableWorkLocationId: string | null
  description?: string | null
  active: boolean
}

export interface ShiftListParams {
  page: number
  size: number
  q?: string
  active?: boolean
  applicableWorkLocationId?: string
  sort?: string
  direction?: 'asc' | 'desc'
}

export interface ShiftAssignment {
  shiftAssignmentId: string
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  shiftId: string
  shiftCode: string | null
  shiftName: string | null
  startTime: string | null
  endTime: string | null
  isOvernight: boolean
  effectiveFrom: string
  effectiveTo: string | null
  assignedBy: string
  changeReason: string | null
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface CurrentShift {
  shiftAssignmentId: string | null
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  shiftId: string
  shiftCode: string | null
  shiftName: string | null
  startTime: string | null
  endTime: string | null
  isOvernight: boolean
  effectiveFrom: string | null
  effectiveTo: string | null
  assignedBy: string | null
  changeReason: string | null
  asOfDate: string
  endsAtLocal: string | null
  endsAtNextDay: boolean
  swapApplied?: boolean
  swappedWithEmployeeId?: string | null
  swappedWithName?: string | null
}

export interface MyShift {
  employeeId: string
  employeeCode: string
  employeeName: string
  current: CurrentShift | null
  history: ShiftAssignment[]
}

export interface ShiftAssignmentRequest {
  shiftId: string
  effectiveFrom: string
  effectiveTo?: string | null
  changeReason?: string | null
}

export interface RotationSequenceItem {
  shiftId: string
  shiftCode?: string | null
  shiftName?: string | null
  daysCount: number
}

export interface RotationPattern {
  rotationPatternId: string
  patternCode: string
  patternName: string
  cycleDays: number
  shiftSequence: RotationSequenceItem[]
  description: string | null
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface RotationPatternRequest {
  patternCode: string
  patternName: string
  cycleDays: number
  shiftSequence: Array<{ shiftId: string; daysCount: number }>
  description?: string | null
  active: boolean
}

export interface RotationAssignment {
  rotationAssignmentId: string
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  rotationPatternId: string
  patternCode: string | null
  patternName: string | null
  patternOffset: number
  effectiveFrom: string
  effectiveTo: string | null
  changeReason: string | null
  createdAt: string
}

export interface RotationAssignmentRequest {
  employeeId: string
  rotationPatternId: string
  patternOffset: number
  effectiveFrom: string
  effectiveTo?: string | null
  changeReason?: string | null
}

export type SwapStatus =
  | 'AWAITING_TARGET_CONSENT'
  | 'PENDING'
  | 'APPROVED'
  | 'REJECTED'
  | 'DECLINED'
  | 'CANCELLED'

export type SwapConsentStatus = 'PENDING' | 'ACCEPTED' | 'DECLINED'

export interface ShiftSwap {
  swapRequestId: string
  requesterId: string
  requesterCode: string | null
  requesterName: string | null
  targetEmployeeId: string
  targetCode: string | null
  targetName: string | null
  requesterAssignmentId: string | null
  targetAssignmentId: string | null
  swapDate: string
  reason: string
  status: SwapStatus
  requestedAt: string
  reviewedBy: string | null
  reviewedAt: string | null
  reviewRemarks: string | null
  consentStatus: SwapConsentStatus
  consentRecordedBy: string | null
  consentRecordedAt: string | null
  consentRemarks: string | null
}
