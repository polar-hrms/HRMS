export interface OrganizationProfile {
  organizationProfileId: string
  tenantId: string
  legalName: string
  logoUrl: string | null
  website: string | null
  businessEmail: string | null
  contactNumber: string | null
  addressLine1: string | null
  addressLine2: string | null
  city: string | null
  state: string | null
  pinCode: string | null
  country: string | null
  currency: string
  timezone: string
  dateFormat: string
  weekStart: number
  financialYearStartMonth: number
  defaultWorkingDays: number
  employeeCodePrefix: string
  createdAt: string
  updatedAt: string
}

export interface OrganizationProfileUpdate {
  legalName?: string
  logoUrl?: string
  website?: string
  businessEmail?: string
  contactNumber?: string
  addressLine1?: string
  addressLine2?: string
  city?: string
  state?: string
  pinCode?: string
  country?: string
  currency?: string
  timezone: string
  dateFormat: string
  weekStart: number
  financialYearStartMonth: number
  defaultWorkingDays: number
  employeeCodePrefix: string
}

interface OrgMasterBase {
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface Department extends OrgMasterBase {
  departmentId: string
  departmentCode: string
  departmentName: string
  parentDepartmentId: string | null
  parentDepartmentName: string | null
  description: string | null
}

export interface DepartmentRequest {
  departmentCode: string
  departmentName: string
  parentDepartmentId: string | null
  description: string | null
}

export interface Designation extends OrgMasterBase {
  designationId: string
  designationCode: string
  designationName: string
  description: string | null
}

export interface DesignationRequest {
  designationCode: string
  designationName: string
  description: string | null
}

export interface Branch extends OrgMasterBase {
  branchId: string
  branchCode: string
  branchName: string
  addressLine1: string | null
  addressLine2: string | null
  city: string | null
  state: string | null
  pinCode: string | null
  country: string | null
  timezone: string | null
  countryId: string | null
  stateId: string | null
  cityId: string | null
  establishmentTypeId: string | null
  workingConditions: string | null
  exemptionFlags: string | null
}

export interface BranchRequest {
  branchCode: string
  branchName: string
  addressLine1: string | null
  addressLine2: string | null
  city: string | null
  state: string | null
  pinCode: string | null
  country: string | null
  timezone: string | null
  countryId?: string | null
  stateId?: string | null
  cityId?: string | null
  establishmentTypeId?: string | null
  workingConditions?: string | null
  exemptionFlags?: string | null
}

export interface EmployeeCategory {
  employeeCategoryId: string
  categoryCode: string
  categoryName: string
  description: string | null
  isDefault: boolean
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface EstablishmentType {
  establishmentTypeId: string
  typeCode: string
  typeName: string
  description: string | null
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface WorkLocation extends OrgMasterBase {
  workLocationId: string
  branchId: string
  branchName: string
  workLocationCode: string
  workLocationName: string
  addressLine1: string | null
  addressLine2: string | null
  city: string | null
  state: string | null
  pinCode: string | null
  countryId?: string | null
  stateId?: string | null
  cityId?: string | null
  ipAllowlist?: string | null
}

export interface WorkLocationRequest {
  branchId: string
  workLocationCode: string
  workLocationName: string
  addressLine1: string | null
  addressLine2: string | null
  city: string | null
  state: string | null
  pinCode: string | null
  countryId: string | null
  stateId: string | null
  cityId: string | null
  ipAllowlist?: string | null
}

export interface EmploymentType extends OrgMasterBase {
  employmentTypeId: string
  employmentTypeCode: string
  employmentTypeName: string
  description: string | null
  probationPeriodMonths?: number
  autoConfirmEnabled?: boolean
}

export interface EmploymentTypeRequest {
  employmentTypeCode: string
  employmentTypeName: string
  description: string | null
  probationPeriodMonths?: number
  autoConfirmEnabled?: boolean
}

export interface Division extends OrgMasterBase {
  divisionId: string
  divisionCode: string
  divisionName: string
  headEmployeeId: string | null
  headEmployeeName: string | null
  description: string | null
}

export interface DivisionRequest {
  divisionCode: string
  divisionName: string
  headEmployeeId: string | null
  description: string | null
}

export interface Team extends OrgMasterBase {
  teamId: string
  teamCode: string
  teamName: string
  parentTeamId: string | null
  parentTeamName: string | null
  divisionId: string | null
  divisionName: string | null
  departmentId: string | null
  departmentName: string | null
  leadEmployeeId: string | null
  leadEmployeeName: string | null
  memberCount: number
  description: string | null
}

export interface TeamRequest {
  teamCode: string
  teamName: string
  parentTeamId: string | null
  divisionId: string | null
  departmentId: string | null
  leadEmployeeId: string | null
  description: string | null
}

export interface TeamMember {
  teamMemberId: string
  teamId: string
  employeeId: string
  employeeCode: string
  employeeName: string
  role: string
  effectiveFrom: string | null
  effectiveTo: string | null
}

export interface TeamMemberRequest {
  employeeId: string
  role: string
  effectiveFrom?: string
  effectiveTo?: string
}

export interface JobGrade extends OrgMasterBase {
  jobGradeId: string
  gradeCode: string
  gradeName: string
  level: number
  salaryBandMin: number | null
  salaryBandMax: number | null
  currencyId: string | null
  currencyCode: string | null
  description: string | null
}

export interface JobGradeRequest {
  gradeCode: string
  gradeName: string
  level: number
  salaryBandMin: number | null
  salaryBandMax: number | null
  description: string | null
}

export interface CostCenter extends OrgMasterBase {
  costCenterId: string
  costCenterCode: string
  costCenterName: string
  parentCostCenterId: string | null
  parentCostCenterName: string | null
  managerEmployeeId: string | null
  managerEmployeeName: string | null
  description: string | null
}

export interface CostCenterRequest {
  costCenterCode: string
  costCenterName: string
  parentCostCenterId: string | null
  managerEmployeeId: string | null
  description: string | null
}

export interface Position extends OrgMasterBase {
  positionId: string
  positionCode: string
  positionTitle: string
  jobGradeId: string | null
  gradeCode: string | null
  departmentId: string | null
  departmentName: string | null
  workLocationId: string | null
  workLocationName: string | null
  designationId: string | null
  designationName: string | null
  fteBudget: number
  status: string
  incumbentEmployeeId: string | null
  incumbentEmployeeName: string | null
  description: string | null
}

export interface PositionRequest {
  positionCode: string
  positionTitle: string
  jobGradeId: string | null
  departmentId: string | null
  workLocationId: string | null
  designationId: string | null
  fteBudget: number
  status: string
  description: string | null
}

export interface OrgChartNode {
  employeeId: string
  employeeCode: string
  fullName: string
  designationName: string | null
  departmentName: string | null
  reportingManagerId: string | null
  employmentStatus: string
  level: number
  childCount: number
  children: OrgChartNode[]
}
