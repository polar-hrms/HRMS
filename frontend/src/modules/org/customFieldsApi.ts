import { api } from '../../services/api'

export type CustomFieldType = 'TEXT' | 'NUMBER' | 'DATE' | 'SELECT' | 'BOOLEAN'

export interface CustomFieldDefinition {
  customFieldId: string
  fieldKey: string
  label: string
  fieldType: CustomFieldType
  options: string[]
  sectionName: string | null
  required: boolean
  sortOrder: number
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface CustomFieldRequest {
  fieldKey: string
  label: string
  fieldType: CustomFieldType
  options: string[]
  sectionName?: string
  required: boolean
  sortOrder: number
  active?: boolean
}

export async function fetchCustomFieldDefinitions(): Promise<CustomFieldDefinition[]> {
  const response = await api.get<CustomFieldDefinition[]>('/org/custom-fields')
  return response.data
}

export async function createCustomFieldDefinition(
  payload: CustomFieldRequest
): Promise<CustomFieldDefinition> {
  const response = await api.post<CustomFieldDefinition>('/org/custom-fields', payload)
  return response.data
}

export async function updateCustomFieldDefinition(
  customFieldId: string,
  payload: CustomFieldRequest
): Promise<CustomFieldDefinition> {
  const response = await api.put<CustomFieldDefinition>(
    `/org/custom-fields/${customFieldId}`,
    payload
  )
  return response.data
}

export async function deactivateCustomFieldDefinition(customFieldId: string): Promise<void> {
  await api.delete(`/org/custom-fields/${customFieldId}`)
}
