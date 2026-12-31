import { api } from '../../services/api'

export type OnboardingCategory = 'DOCUMENT' | 'IT' | 'INDUCTION' | 'PROBATION' | 'HR' | 'GENERAL'
export type OnboardingTaskStatus = 'PENDING' | 'COMPLETED' | 'WAIVED'

export interface OnboardingTemplateItem {
  itemId: string
  title: string
  category: OnboardingCategory
  description: string | null
  ownerName: string | null
  defaultOwnerRole: string | null
  dueDaysOffset: number
  sortOrder: number
  active: boolean
}

export interface OnboardingTemplateItemRequest {
  title: string
  category: OnboardingCategory
  description?: string
  ownerName?: string
  defaultOwnerRole?: string
  dueDaysOffset: number
  sortOrder: number
  active?: boolean
}

export interface OnboardingTask {
  taskId: string
  employeeId: string
  templateItemId: string | null
  title: string
  category: OnboardingCategory
  description: string | null
  ownerName: string | null
  ownerUserId: string | null
  dueDate: string | null
  status: OnboardingTaskStatus
  completedBy: string | null
  completedAt: string | null
  remarks: string | null
}

export interface OnboardingResponse {
  employeeId: string
  total: number
  pending: number
  completed: number
  waived: number
  tasks: OnboardingTask[]
}

export async function fetchOnboardingTemplate(): Promise<OnboardingTemplateItem[]> {
  const response = await api.get<OnboardingTemplateItem[]>('/org/onboarding-template')
  return response.data
}

export async function createOnboardingTemplateItem(
  payload: OnboardingTemplateItemRequest
): Promise<OnboardingTemplateItem> {
  const response = await api.post<OnboardingTemplateItem>(
    '/org/onboarding-template/items',
    payload
  )
  return response.data
}

export async function deleteOnboardingTemplateItem(itemId: string): Promise<void> {
  await api.delete(`/org/onboarding-template/items/${itemId}`)
}

export async function fetchEmployeeOnboarding(employeeId: string): Promise<OnboardingResponse> {
  const response = await api.get<OnboardingResponse>(`/employees/${employeeId}/onboarding`)
  return response.data
}

export async function updateOnboardingTask(
  employeeId: string,
  taskId: string,
  status: OnboardingTaskStatus,
  remarks?: string
): Promise<OnboardingTask> {
  const response = await api.put<OnboardingTask>(
    `/employees/${employeeId}/onboarding/tasks/${taskId}`,
    { status, remarks }
  )
  return response.data
}

export async function addOnboardingTask(
  employeeId: string,
  payload: { title: string; category: OnboardingCategory; dueDate?: string }
): Promise<OnboardingTask> {
  const response = await api.post<OnboardingTask>(
    `/employees/${employeeId}/onboarding/tasks`,
    payload
  )
  return response.data
}
