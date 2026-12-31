export type EmploymentStatus = 'ACTIVE' | 'INACTIVE' | 'ON_NOTICE' | 'TERMINATED'

export type EmployeeHistoryChangeType =
  | 'EMPLOYMENT_STATUS'
  | 'DEPARTMENT'
  | 'DESIGNATION'
  | 'REPORTING_MANAGER'
  | 'WORK_LOCATION'
  | 'EMPLOYMENT_TYPE'

export interface EmployeeHistoryEntry {
  employeeHistoryId: string
  employeeId: string
  changeType: EmployeeHistoryChangeType
  oldValue: Record<string, unknown> | null
  newValue: Record<string, unknown> | null
  effectiveFrom: string
  changedBy: string
  changeReason: string | null
}

export interface EmployeeSummary {
  employeeId: string
  employeeCode: string
  firstName: string
  middleName: string | null
  lastName: string
  officialEmail: string
  dateOfJoining: string
  departmentId: string | null
  departmentName: string | null
  designationId: string | null
  designationName: string | null
  workLocationId: string | null
  workLocationName: string | null
  branchId: string | null
  branchName: string | null
  reportingManagerId: string | null
  reportingManagerName: string | null
  employmentStatus: EmploymentStatus
  profilePhotoUrl: string | null
  active: boolean
  createdAt: string
  updatedAt: string
  employeeCategoryId?: string | null
  employeeCategoryCode?: string | null
  employeeCategoryName?: string | null
}

export interface EmployeeDetail extends EmployeeSummary {
  tenantUserId: string | null
  provisioned: boolean
  dateOfBirth: string | null
  gender: string | null
  genderId: string | null
  genderCode: string | null
  genderName: string | null
  maritalStatusId: string | null
  maritalStatusCode: string | null
  maritalStatusName: string | null
  personalEmail: string | null
  contactNumber: string | null
  employmentTypeId: string | null
  employmentTypeName: string | null
  qualification: string | null
  workExperienceYears: number | null
  probationEndDate?: string | null
  confirmationDate?: string | null
  customFields?: Record<string, string>
}

export interface EmployeeRequest {
  employeeCode?: string
  firstName: string
  middleName?: string
  lastName: string
  dateOfBirth?: string
  gender?: string
  genderId?: string
  maritalStatusId?: string
  personalEmail?: string
  officialEmail: string
  contactNumber?: string
  dateOfJoining: string
  departmentId?: string
  designationId?: string
  reportingManagerId?: string
  employmentTypeId?: string
  workLocationId?: string
  qualification?: string
  workExperienceYears?: number
  profilePhotoUrl?: string
  employeeCategoryId?: string
  customFields?: Record<string, string>
}

export interface Address {
  employeeAddressId: string
  employeeId: string
  addressType: 'CURRENT' | 'PERMANENT'
  addressLine1: string
  addressLine2: string | null
  city: string
  state: string
  pinCode: string | null
  country: string | null
  createdAt: string
  updatedAt: string
}

export interface AddressRequest {
  addressType: 'CURRENT' | 'PERMANENT'
  addressLine1: string
  addressLine2?: string
  city: string
  state: string
  pinCode?: string
  country?: string
}

export interface Contact {
  employeeContactId: string
  employeeId: string
  contactType: 'PERSONAL_EMAIL' | 'PERSONAL_PHONE' | 'EMERGENCY'
  contactValue: string
  contactName: string | null
  relationship: string | null
  createdAt: string
  updatedAt: string
}

export interface ContactRequest {
  contactType: 'PERSONAL_EMAIL' | 'PERSONAL_PHONE' | 'EMERGENCY'
  contactValue: string
  contactName?: string
  relationship?: string
}

export interface EmployeeDocumentFile {
  fileId: string
  fileName: string
  contentType: string
  sizeBytes: number
  sha256: string
  uploadedAt: string
  downloadUrl: string
}

export interface EmployeeDocument {
  employeeDocumentId: string
  employeeId: string
  documentType: string
  documentCategoryId: string | null
  documentCategoryCode: string | null
  documentCategoryName: string | null
  documentName: string
  documentUrl: string
  issuedDate: string | null
  expiryDate: string | null
  createdAt: string
  updatedAt: string
  file?: EmployeeDocumentFile | null
}

export interface EmployeeDocumentRequest {
  documentType?: string
  documentCategoryId?: string
  documentName: string
  documentUrl: string
  issuedDate?: string
  expiryDate?: string
}

export const EMPLOYMENT_STATUSES: EmploymentStatus[] = [
  'ACTIVE',
  'INACTIVE',
  'ON_NOTICE',
  'TERMINATED',
]

export interface EmployeeListParams {
  page: number
  size: number
  q?: string
  departmentId?: string
  designationId?: string
  branchId?: string
  employmentStatus?: string
  reportingManagerId?: string
  sort?: string
  direction?: 'asc' | 'desc'
}

export interface Education {
  educationId: string
  employeeId: string
  degree: string
  institution: string | null
  fieldOfStudy: string | null
  startDate: string | null
  endDate: string | null
  gradeOrCgpa: string | null
  highest: boolean
  createdAt: string
  updatedAt: string
}

export interface EducationRequest {
  degree: string
  institution?: string
  fieldOfStudy?: string
  startDate?: string
  endDate?: string
  gradeOrCgpa?: string
  highest: boolean
}

export interface FamilyMember {
  familyMemberId: string
  employeeId: string
  relation: string
  fullName: string
  dateOfBirth: string | null
  genderId: string | null
  maritalStatusId: string | null
  nominee: boolean
  dependent: boolean
  contactNumber: string | null
  idType: string | null
  maskedIdValue: string | null
  nominationDetails: Record<string, number> | null
  verificationStatus: string
  createdAt: string
  updatedAt: string
}

export interface FamilyMemberRequest {
  relation: string
  fullName: string
  dateOfBirth?: string
  genderId?: string
  maritalStatusId?: string
  nominee: boolean
  dependent: boolean
  contactNumber?: string
  idType?: string
  idValue?: string
  nominationDetails?: Record<string, number>
}

export interface BankAccount {
  bankAccountId: string
  employeeId: string
  accountHolderName: string
  maskedAccountNumber: string
  accountNumber: string | null
  ifsc: string
  bankName: string
  branch: string | null
  accountType: string
  primary: boolean
  verified: boolean
  verifiedAt: string | null
  createdAt: string
  updatedAt: string
}

export interface BankAccountRequest {
  accountHolderName: string
  /** Omit on edit to keep the existing encrypted number. */
  accountNumber?: string
  ifsc: string
  bankName: string
  branch?: string
  accountType: string
  primary: boolean
}

export interface StatutoryId {
  statutoryIdId: string
  employeeId: string
  idType: string
  idValue: string | null
  maskedValue: string
  revealed: boolean
  verificationStatus: string
  verifiedAt: string | null
  source: string | null
  createdAt: string
  updatedAt: string
}

export interface StatutoryIdRequest {
  idType: string
  idValue: string
  source?: string
}

export interface LifecycleEvent {
  lifecycleEventId: string
  employeeId: string
  eventType: string
  effectiveDate: string
  oldValues: Record<string, unknown> | null
  newValues: Record<string, unknown> | null
  initiatedBy: string | null
  approvedBy: string | null
  approvedAt: string | null
  workflowInstanceId: string | null
  remarks: string | null
  createdAt: string
}

export interface LifecycleEventRequest {
  eventType: string
  effectiveDate: string
  oldValues?: Record<string, unknown>
  newValues?: Record<string, unknown>
  remarks?: string
}

export interface ClearanceItem {
  clearanceItemId: string
  category: string
  itemName: string
  status: string
  clearedBy: string | null
  clearedAt: string | null
  remarks: string | null
}

export interface ExitProcess {
  exitProcessId: string
  employeeId: string
  resignationDate: string
  lastWorkingDay: string
  exitType: string
  noticePeriodDays: number | null
  clearanceStatus: string
  finalSettlementStatus: string
  exitInterviewNotes: string | null
  pendingClearanceCount: number
  clearanceItems: ClearanceItem[]
  createdAt: string
  updatedAt: string
}

export interface ExitRequest {
  resignationDate: string
  lastWorkingDay: string
  exitType: string
  noticePeriodDays?: number
  exitInterviewNotes?: string
  clearanceItems?: string[]
}

export interface EmployeeImportRowError {
  rowNumber: number
  column: string | null
  message: string
}

export interface EmployeeImportJob {
  importJobId: string
  fileName: string
  fileFormat: 'CSV' | 'XLSX'
  mode: 'VALIDATE_ONLY' | 'COMMIT'
  status: 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED'
  totalRows: number
  validRows: number
  invalidRows: number
  importedRows: number
  errorMessage: string | null
  startedAt: string | null
  completedAt: string | null
  errors: EmployeeImportRowError[]
}

export interface EmployeeBulkUpdateRequest {
  employeeIds: string[]
  departmentId?: string
  reportingManagerId?: string
  workLocationId?: string
  employeeCategoryId?: string
  shiftId?: string
  effectiveFrom?: string
  changeReason?: string
}

export interface EmployeeBulkUpdateResponse {
  requested: number
  updated: number
  failed: number
  failures: Array<{ employeeId: string; message: string }>
}
