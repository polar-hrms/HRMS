import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type {
  Address,
  AddressRequest,
  Contact,
  ContactRequest,
  EmployeeBulkUpdateRequest,
  EmployeeBulkUpdateResponse,
  EmployeeDetail,
  EmployeeImportJob,
  EmployeeDocument,
  EmployeeDocumentRequest,
  EmployeeHistoryEntry,
  EmployeeListParams,
  EmployeeRequest,
  EmployeeSummary,
  EmploymentStatus,
  BankAccount,
  BankAccountRequest,
  ClearanceItem,
  Education,
  EducationRequest,
  ExitProcess,
  ExitRequest,
  FamilyMember,
  FamilyMemberRequest,
  LifecycleEvent,
  LifecycleEventRequest,
  StatutoryId,
  StatutoryIdRequest,
} from '../../types/employee'

export async function fetchEmployees(
  params: EmployeeListParams
): Promise<PageResponse<EmployeeSummary>> {
  const response = await api.get<PageResponse<EmployeeSummary>>('/employees', { params })
  return response.data
}

export async function fetchEmployee(employeeId: string): Promise<EmployeeDetail> {
  const response = await api.get<EmployeeDetail>(`/employees/${employeeId}`)
  return response.data
}

export async function fetchMyProfile(): Promise<EmployeeDetail> {
  const response = await api.get<EmployeeDetail>('/employees/me')
  return response.data
}

export async function fetchMyTeam(): Promise<EmployeeSummary[]> {
  const response = await api.get<EmployeeSummary[]>('/employees/me/team')
  return response.data
}

export async function createEmployee(payload: EmployeeRequest): Promise<EmployeeDetail> {
  const response = await api.post<EmployeeDetail>('/employees', payload)
  return response.data
}

export async function updateEmployee(
  employeeId: string,
  payload: EmployeeRequest
): Promise<EmployeeDetail> {
  const response = await api.put<EmployeeDetail>(`/employees/${employeeId}`, payload)
  return response.data
}

export async function updateEmployeeStatus(
  employeeId: string,
  employmentStatus: EmploymentStatus
): Promise<EmployeeDetail> {
  const response = await api.patch<EmployeeDetail>(`/employees/${employeeId}/status`, {
    employmentStatus,
  })
  return response.data
}

export async function deleteEmployee(employeeId: string): Promise<void> {
  await api.delete(`/employees/${employeeId}`)
}

export interface EmployeeProvisionResult {
  tenantUserId: string
  email: string
  onboardingEmailSent: boolean
}

export async function provisionEmployeeUser(
  employeeId: string
): Promise<EmployeeProvisionResult> {
  const response = await api.post<EmployeeProvisionResult>(
    `/employees/${employeeId}/provision-user`
  )
  return response.data
}

export async function deprovisionEmployeeUser(employeeId: string): Promise<void> {
  await api.post(`/employees/${employeeId}/deprovision-user`)
}

export async function fetchEmployeeHistory(
  employeeId: string
): Promise<EmployeeHistoryEntry[]> {
  const response = await api.get<EmployeeHistoryEntry[]>(`/employees/${employeeId}/history`)
  return response.data
}

export async function fetchAddresses(employeeId: string): Promise<Address[]> {
  const response = await api.get<Address[]>(`/employees/${employeeId}/addresses`)
  return response.data
}

export async function createAddress(
  employeeId: string,
  payload: AddressRequest
): Promise<Address> {
  const response = await api.post<Address>(`/employees/${employeeId}/addresses`, payload)
  return response.data
}

export async function updateAddress(
  employeeId: string,
  addressId: string,
  payload: AddressRequest
): Promise<Address> {
  const response = await api.put<Address>(
    `/employees/${employeeId}/addresses/${addressId}`,
    payload
  )
  return response.data
}

export async function deleteAddress(employeeId: string, addressId: string): Promise<void> {
  await api.delete(`/employees/${employeeId}/addresses/${addressId}`)
}

export async function fetchContacts(employeeId: string): Promise<Contact[]> {
  const response = await api.get<Contact[]>(`/employees/${employeeId}/contacts`)
  return response.data
}

export async function createContact(
  employeeId: string,
  payload: ContactRequest
): Promise<Contact> {
  const response = await api.post<Contact>(`/employees/${employeeId}/contacts`, payload)
  return response.data
}

export async function updateContact(
  employeeId: string,
  contactId: string,
  payload: ContactRequest
): Promise<Contact> {
  const response = await api.put<Contact>(
    `/employees/${employeeId}/contacts/${contactId}`,
    payload
  )
  return response.data
}

export async function deleteContact(employeeId: string, contactId: string): Promise<void> {
  await api.delete(`/employees/${employeeId}/contacts/${contactId}`)
}

export async function fetchDocuments(employeeId: string): Promise<EmployeeDocument[]> {
  const response = await api.get<EmployeeDocument[]>(`/employees/${employeeId}/documents`)
  return response.data
}

export async function createDocument(
  employeeId: string,
  payload: EmployeeDocumentRequest
): Promise<EmployeeDocument> {
  const response = await api.post<EmployeeDocument>(
    `/employees/${employeeId}/documents`,
    payload
  )
  return response.data
}

export async function updateDocument(
  employeeId: string,
  documentId: string,
  payload: EmployeeDocumentRequest
): Promise<EmployeeDocument> {
  const response = await api.put<EmployeeDocument>(
    `/employees/${employeeId}/documents/${documentId}`,
    payload
  )
  return response.data
}

export async function deleteDocument(
  employeeId: string,
  documentId: string
): Promise<void> {
  await api.delete(`/employees/${employeeId}/documents/${documentId}`)
}

export async function uploadDocumentFile(
  employeeId: string,
  documentId: string,
  file: File
): Promise<import('../../types/employee').EmployeeDocumentFile> {
  const formData = new FormData()
  formData.append('file', file)
  const response = await api.post<import('../../types/employee').EmployeeDocumentFile>(
    `/employees/${employeeId}/documents/${documentId}/file`,
    formData
  )
  return response.data
}

export async function downloadDocumentFile(
  employeeId: string,
  documentId: string
): Promise<Blob> {
  const response = await api.get<Blob>(
    `/employees/${employeeId}/documents/${documentId}/file`,
    { responseType: 'blob' }
  )
  return response.data
}

export async function deleteDocumentFile(
  employeeId: string,
  documentId: string
): Promise<void> {
  await api.delete(`/employees/${employeeId}/documents/${documentId}/file`)
}

export async function fetchEducation(employeeId: string): Promise<Education[]> {
  const response = await api.get<Education[]>(`/employees/${employeeId}/education`)
  return response.data
}

export async function createEducation(
  employeeId: string,
  payload: EducationRequest
): Promise<Education> {
  const response = await api.post<Education>(`/employees/${employeeId}/education`, payload)
  return response.data
}

export async function updateEducation(
  employeeId: string,
  educationId: string,
  payload: EducationRequest
): Promise<Education> {
  const response = await api.put<Education>(
    `/employees/${employeeId}/education/${educationId}`,
    payload
  )
  return response.data
}

export async function deleteEducation(
  employeeId: string,
  educationId: string
): Promise<void> {
  await api.delete(`/employees/${employeeId}/education/${educationId}`)
}

export async function fetchFamily(employeeId: string): Promise<FamilyMember[]> {
  const response = await api.get<FamilyMember[]>(`/employees/${employeeId}/family`)
  return response.data
}

export async function createFamilyMember(
  employeeId: string,
  payload: FamilyMemberRequest
): Promise<FamilyMember> {
  const response = await api.post<FamilyMember>(`/employees/${employeeId}/family`, payload)
  return response.data
}

export async function updateFamilyMember(
  employeeId: string,
  familyMemberId: string,
  payload: FamilyMemberRequest
): Promise<FamilyMember> {
  const response = await api.put<FamilyMember>(
    `/employees/${employeeId}/family/${familyMemberId}`,
    payload
  )
  return response.data
}

export async function deleteFamilyMember(
  employeeId: string,
  familyMemberId: string
): Promise<void> {
  await api.delete(`/employees/${employeeId}/family/${familyMemberId}`)
}

export async function fetchBankAccounts(employeeId: string): Promise<BankAccount[]> {
  const response = await api.get<BankAccount[]>(`/employees/${employeeId}/bank-accounts`)
  return response.data
}

export async function createBankAccount(
  employeeId: string,
  payload: BankAccountRequest
): Promise<BankAccount> {
  const response = await api.post<BankAccount>(
    `/employees/${employeeId}/bank-accounts`,
    payload
  )
  return response.data
}

export async function updateBankAccount(
  employeeId: string,
  bankAccountId: string,
  payload: BankAccountRequest
): Promise<BankAccount> {
  const response = await api.put<BankAccount>(
    `/employees/${employeeId}/bank-accounts/${bankAccountId}`,
    payload
  )
  return response.data
}

export async function verifyBankAccount(
  employeeId: string,
  bankAccountId: string
): Promise<BankAccount> {
  const response = await api.post<BankAccount>(
    `/employees/${employeeId}/bank-accounts/${bankAccountId}/verify`
  )
  return response.data
}

export async function deleteBankAccount(
  employeeId: string,
  bankAccountId: string
): Promise<void> {
  await api.delete(`/employees/${employeeId}/bank-accounts/${bankAccountId}`)
}

export async function fetchStatutoryIds(employeeId: string): Promise<StatutoryId[]> {
  const response = await api.get<StatutoryId[]>(`/employees/${employeeId}/statutory-ids`)
  return response.data
}

export async function createStatutoryId(
  employeeId: string,
  payload: StatutoryIdRequest
): Promise<StatutoryId> {
  const response = await api.post<StatutoryId>(
    `/employees/${employeeId}/statutory-ids`,
    payload
  )
  return response.data
}

export async function updateStatutoryId(
  employeeId: string,
  statutoryIdId: string,
  payload: StatutoryIdRequest
): Promise<StatutoryId> {
  const response = await api.put<StatutoryId>(
    `/employees/${employeeId}/statutory-ids/${statutoryIdId}`,
    payload
  )
  return response.data
}

export async function verifyStatutoryId(
  employeeId: string,
  statutoryIdId: string
): Promise<StatutoryId> {
  const response = await api.post<StatutoryId>(
    `/employees/${employeeId}/statutory-ids/${statutoryIdId}/verify`
  )
  return response.data
}

export async function deleteStatutoryId(
  employeeId: string,
  statutoryIdId: string
): Promise<void> {
  await api.delete(`/employees/${employeeId}/statutory-ids/${statutoryIdId}`)
}

export async function fetchLifecycleEvents(employeeId: string): Promise<LifecycleEvent[]> {
  const response = await api.get<LifecycleEvent[]>(
    `/employees/${employeeId}/lifecycle-events`
  )
  return response.data
}

export async function recordLifecycleEvent(
  employeeId: string,
  payload: LifecycleEventRequest
): Promise<LifecycleEvent> {
  const response = await api.post<LifecycleEvent>(
    `/employees/${employeeId}/lifecycle-events`,
    payload
  )
  return response.data
}

export async function recordProbationReview(
  employeeId: string,
  payload: { effectiveDate?: string; remarks?: string }
): Promise<LifecycleEvent> {
  const response = await api.post<LifecycleEvent>(
    `/employees/${employeeId}/probation-review`,
    payload
  )
  return response.data
}

export async function fetchExitProcess(employeeId: string): Promise<ExitProcess | null> {
  try {
    const response = await api.get<ExitProcess>(`/employees/${employeeId}/exit`)
    return response.data
  } catch (error) {
    if (typeof error === 'object' && error !== null && 'response' in error) {
      const status = (error as { response?: { status?: number } }).response?.status
      if (status === 404) {
        return null
      }
    }
    throw error
  }
}

export async function initiateExit(
  employeeId: string,
  payload: ExitRequest
): Promise<ExitProcess> {
  const response = await api.post<ExitProcess>(`/employees/${employeeId}/exit`, payload)
  return response.data
}

export async function updateClearanceItem(
  employeeId: string,
  clearanceItemId: string,
  payload: { status: string; remarks?: string }
): Promise<ClearanceItem> {
  const response = await api.put<ClearanceItem>(
    `/employees/${employeeId}/exit/clearance/${clearanceItemId}`,
    payload
  )
  return response.data
}

export async function runEmployeeImport(
  file: File,
  mode: 'VALIDATE_ONLY' | 'COMMIT'
): Promise<EmployeeImportJob> {
  const formData = new FormData()
  formData.append('file', file)
  const response = await api.post<EmployeeImportJob>(
    `/employees/import?mode=${mode}`,
    formData,
    { headers: { 'Content-Type': 'multipart/form-data' } }
  )
  return response.data
}

export async function downloadEmployeeImportTemplate(
  format: 'csv' | 'xlsx'
): Promise<Blob> {
  const response = await api.get<Blob>('/employees/import/template', {
    params: { format },
    responseType: 'blob',
  })
  return response.data
}

export async function downloadEmployeeImportErrors(jobId: string): Promise<Blob> {
  const response = await api.get<Blob>(`/employees/import/${jobId}/errors`, {
    responseType: 'blob',
  })
  return response.data
}

export async function bulkUpdateEmployees(
  payload: EmployeeBulkUpdateRequest
): Promise<EmployeeBulkUpdateResponse> {
  const response = await api.post<EmployeeBulkUpdateResponse>(
    '/employees/bulk-update',
    payload
  )
  return response.data
}

export async function uploadEmployeePhoto(
  employeeId: string,
  file: File
): Promise<{ fileId: string; profilePhotoUrl: string; contentType: string; sizeBytes: number }> {
  const formData = new FormData()
  formData.append('file', file)
  const response = await api.post<{
    fileId: string
    profilePhotoUrl: string
    contentType: string
    sizeBytes: number
  }>(`/employees/${employeeId}/photo`, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
  return response.data
}
