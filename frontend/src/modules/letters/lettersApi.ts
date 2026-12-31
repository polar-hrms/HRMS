import { api } from '../../services/api'

export type LetterType = 'OFFER' | 'EXPERIENCE' | 'RELIEVING' | 'GENERAL'
export type LetterStatus = 'GENERATED' | 'SENT' | 'ACKNOWLEDGED'

export interface LetterTemplate {
  templateId: string
  name: string
  letterType: LetterType
  subject: string
  bodyTemplate: string
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface LetterTemplateRequest {
  name: string
  letterType: LetterType
  subject: string
  bodyTemplate: string
  active?: boolean
}

export interface EmployeeLetter {
  letterId: string
  employeeId: string
  templateId: string | null
  title: string
  letterType: LetterType
  renderedBody: string
  status: LetterStatus
  generatedBy: string
  generatedAt: string
  sentAt: string | null
  acknowledgedBy: string | null
  acknowledgedAt: string | null
  employeeDocumentId: string | null
  fileId: string | null
  downloadUrl: string
}

export async function fetchLetterTemplates(): Promise<LetterTemplate[]> {
  const response = await api.get<LetterTemplate[]>('/org/letter-templates')
  return response.data
}

export async function createLetterTemplate(
  payload: LetterTemplateRequest
): Promise<LetterTemplate> {
  const response = await api.post<LetterTemplate>('/org/letter-templates', payload)
  return response.data
}

export async function deleteLetterTemplate(templateId: string): Promise<void> {
  await api.delete(`/org/letter-templates/${templateId}`)
}

export async function fetchEmployeeLetters(employeeId: string): Promise<EmployeeLetter[]> {
  const response = await api.get<EmployeeLetter[]>(`/employees/${employeeId}/letters`)
  return response.data
}

export async function generateLetter(
  employeeId: string,
  payload: { templateId: string; title?: string }
): Promise<EmployeeLetter> {
  const response = await api.post<EmployeeLetter>(`/employees/${employeeId}/letters`, payload)
  return response.data
}

export async function sendLetter(
  employeeId: string,
  letterId: string
): Promise<EmployeeLetter> {
  const response = await api.post<EmployeeLetter>(
    `/employees/${employeeId}/letters/${letterId}/send`
  )
  return response.data
}

export async function acknowledgeLetter(
  employeeId: string,
  letterId: string
): Promise<EmployeeLetter> {
  const response = await api.post<EmployeeLetter>(
    `/employees/${employeeId}/letters/${letterId}/acknowledge`
  )
  return response.data
}

export async function downloadLetterFile(
  employeeId: string,
  letterId: string
): Promise<Blob> {
  const response = await api.get<Blob>(
    `/employees/${employeeId}/letters/${letterId}/file`,
    { responseType: 'blob' }
  )
  return response.data
}
