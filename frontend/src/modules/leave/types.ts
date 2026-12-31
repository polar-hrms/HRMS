export type LeaveRequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED'

export type HalfDaySide = 'MORNING' | 'AFTERNOON'

export type LeaveAccrualFrequency = 'NONE' | 'MONTHLY' | 'QUARTERLY' | 'YEARLY'

export const LEAVE_STATUSES: LeaveRequestStatus[] = [
  'PENDING',
  'APPROVED',
  'REJECTED',
  'CANCELLED',
]

export const ACCRUAL_FREQUENCIES: Array<{
  value: LeaveAccrualFrequency
  label: string
}> = [
  { value: 'NONE', label: 'None (annual entitlement)' },
  { value: 'MONTHLY', label: 'Monthly' },
  { value: 'QUARTERLY', label: 'Quarterly' },
  { value: 'YEARLY', label: 'Yearly' },
]

export const HALF_DAY_SIDES: Array<{ value: HalfDaySide; label: string }> = [
  { value: 'MORNING', label: 'Morning' },
  { value: 'AFTERNOON', label: 'Afternoon' },
]

export interface LeaveType {
  leaveTypeId: string
  leaveTypeCode: string
  leaveTypeName: string
  paid: boolean
  description: string | null
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface LeaveTypeRequest {
  leaveTypeCode: string
  leaveTypeName: string
  paid: boolean
  description?: string | null
  active?: boolean
}

export interface LeavePolicy {
  leavePolicyId: string
  leaveTypeId: string
  leaveTypeCode: string | null
  leaveTypeName: string | null
  leaveCategoryId: string | null
  leaveCategoryCode: string | null
  leaveCategoryName: string | null
  annualEntitlementDays: number
  accrualFrequency: LeaveAccrualFrequency
  carryForwardEnabled: boolean
  maxCarryForwardDays: number | null
  maxConsecutiveDays: number | null
  halfDayAllowed: boolean
  allowsNegativeBalance: boolean
  requiresManagerApproval: boolean
  requiresHrFinalApproval: boolean
  sandwichRuleEnabled: boolean
  applicableWorkLocationId: string | null
  applicableEmployeeCategoryId?: string | null
  applicableEstablishmentTypeId?: string | null
  applicableState?: string | null
  effectiveFrom: string
  effectiveTo: string | null
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface LeavePolicyRequest {
  leaveTypeId: string
  leaveCategoryId?: string | null
  annualEntitlementDays: number
  accrualFrequency: LeaveAccrualFrequency
  carryForwardEnabled: boolean
  maxCarryForwardDays?: number | null
  maxConsecutiveDays?: number | null
  halfDayAllowed: boolean
  allowsNegativeBalance: boolean
  requiresManagerApproval: boolean
  requiresHrFinalApproval: boolean
  sandwichRuleEnabled?: boolean
  applicableWorkLocationId?: string | null
  applicableEmployeeCategoryId?: string | null
  applicableEstablishmentTypeId?: string | null
  applicableState?: string | null
  effectiveFrom: string
  effectiveTo?: string | null
  active?: boolean
}

export interface LeaveRequest {
  leaveRequestId: string
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  leaveTypeId: string
  leaveTypeCode: string | null
  leaveTypeName: string | null
  paid: boolean
  startDate: string
  endDate: string
  halfDay: boolean
  halfDaySide: HalfDaySide | null
  totalDays: number
  status: LeaveRequestStatus
  reason: string
  appliedAt: string
  reviewedBy: string | null
  reviewedAt: string | null
  reviewRemarks: string | null
  cancelledAt: string | null
  cancelledBy: string | null
  cancellationReason: string | null
  createdAt: string
  updatedAt: string
  currentStageOrder: number | null
  currentStageName: string | null
  currentApproverName: string | null
  canReview: boolean
}

export interface LeaveApproval {
  leaveApprovalId: string
  action: 'APPROVED' | 'OVERRIDE' | 'REJECTED' | 'CANCELLED' | 'ESCALATED'
  actedBy: string
  actedAt: string
  remarks: string | null
}

export interface LeaveRequestDetail {
  request: LeaveRequest
  approvals: LeaveApproval[]
}

export interface LeaveApplyRequest {
  leaveTypeId: string
  startDate: string
  endDate: string
  halfDay: boolean
  halfDaySide?: HalfDaySide | null
  reason: string
}

export interface LeaveReviewRequest {
  reviewRemarks?: string | null
}

export interface LeaveCancelRequest {
  cancellationReason?: string | null
}

export interface LeaveDelegation {
  delegationId: string
  delegatorEmployeeId: string
  delegatorName: string | null
  delegateEmployeeId: string
  delegateName: string | null
  permission: string
  startDate: string
  endDate: string
  reason: string | null
  active: boolean
  createdAt: string
}

export interface LeaveDelegationRequest {
  delegateEmployeeId: string
  startDate: string
  endDate: string
  reason?: string | null
}

export interface LeaveRequestPreview {
  leaveTypeId: string
  startDate: string
  endDate: string
  halfDay: boolean
  halfDaySide: HalfDaySide | null
  totalDays: number
  workingDates: string[]
}

export interface LeaveBalance {
  leaveBalanceId: string
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  leaveTypeId: string
  leaveTypeCode: string | null
  leaveTypeName: string | null
  balanceYear: number
  openingDays: number
  accruedDays: number
  usedDays: number
  adjustedDays: number
  carriedForwardDays: number
  balanceDays: number
  updatedAt: string
}

export interface LeaveLedgerEntry {
  leaveLedgerId: string
  employeeId: string
  leaveTypeId: string
  balanceYear: number
  entryType: string
  amountDays: number
  referenceType: string
  referenceId: string | null
  effectiveDate: string
  notes: string | null
  createdAt: string
}

export interface LeaveBalanceInitializeResponse {
  year: number
  created: number
  skipped: number
}

export interface LeaveBalanceAdjustRequest {
  days: number
  reason: string
  effectiveDate?: string | null
}

export interface CompOffAdjustRequest {
  days: number
  reason: string
  effectiveDate?: string | null
  expiryDate?: string | null
}

export interface LeaveListParams {
  page?: number
  size?: number
  status?: string
  employeeId?: string
  leaveTypeId?: string
  from?: string
  to?: string
  sort?: string
  direction?: 'asc' | 'desc'
}

export interface LeaveBalanceListParams {
  year: number
  employeeId?: string
  leaveTypeId?: string
}

export type LeaveApproverType =
  | 'MANAGER'
  | 'SKIP_LEVEL'
  | 'HR'
  | 'DESIGNATION'
  | 'USER_GROUP'

export const LEAVE_APPROVER_TYPES: Array<{
  value: LeaveApproverType
  label: string
}> = [
  { value: 'MANAGER', label: 'Reporting manager' },
  { value: 'SKIP_LEVEL', label: "Manager's manager" },
  { value: 'HR', label: 'HR' },
  { value: 'DESIGNATION', label: 'Designation holder' },
  { value: 'USER_GROUP', label: 'User group' },
]

export interface LeaveWorkflowStage {
  stageId: string
  stageOrder: number
  stageName: string
  approverType: LeaveApproverType
  approverConfig: Record<string, unknown> | null
  isMandatory: boolean
  escalationHours: number | null
  autoApproveOnEscalation: boolean
}

export interface LeaveWorkflow {
  workflowId: string
  leavePolicyId: string
  workflowTemplateId: string | null
  workflowTemplateCode: string | null
  version: number
  stages: LeaveWorkflowStage[]
}

export interface LeaveWorkflowStageRequest {
  stageOrder: number
  stageName: string
  approverType: LeaveApproverType
  approverConfig?: Record<string, unknown> | null
  isMandatory: boolean
  escalationHours?: number | null
  autoApproveOnEscalation: boolean
}

export type EncashmentRate = 'BASIC' | 'GROSS' | 'CUSTOM'
export type EncashmentStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'PROCESSED'

export interface LeaveEncashmentPolicy {
  encashmentPolicyId: string
  leaveTypeId: string
  leaveTypeCode: string | null
  leaveTypeName: string | null
  maxEncashmentPercent: number
  eligibilityMonths: number
  encashmentRate: EncashmentRate
  customRateAmount: number | null
  financialYearApplicability: string | null
  active: boolean
}

export interface LeaveEncashmentPolicyRequest {
  leaveTypeId: string
  maxEncashmentPercent: number
  eligibilityMonths: number
  encashmentRate: EncashmentRate
  customRateAmount?: number | null
  financialYearApplicability?: string | null
  active: boolean
}

export interface LeaveEncashmentRequest {
  encashmentRequestId: string
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  leaveTypeId: string
  leaveTypeCode: string | null
  leaveTypeName: string | null
  balanceYear: number
  daysRequested: number
  encashmentValue: number
  status: EncashmentStatus
  requestedAt: string
  approvedBy: string | null
  approvedAt: string | null
  reviewRemarks: string | null
}

export interface LeaveEncashmentCreateRequest {
  employeeId: string
  leaveTypeId: string
  daysRequested: number
  balanceYear?: number | null
  remarks?: string | null
}

export interface MaternityPaternityPolicy {
  statutoryPolicyId: string
  leaveTypeId: string
  leaveTypeCode: string | null
  leaveTypeName: string | null
  maxWeeks: number
  eligibilityMonths: number
  salaryPercent: number
  requiresMedicalCertificate: boolean
  preDeliveryWeeks: number
  postDeliveryWeeks: number
  active: boolean
}

export interface MaternityPaternityPolicyRequest {
  leaveTypeId: string
  maxWeeks: number
  eligibilityMonths: number
  salaryPercent: number
  requiresMedicalCertificate: boolean
  preDeliveryWeeks: number
  postDeliveryWeeks: number
  active: boolean
}
