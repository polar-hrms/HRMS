import { api } from '../../services/api'
import type {
  ReportCatalogueItem,
  ReportQuery,
  ReportResponse,
  ReportSchedule,
  ReportScheduleRequest,
} from './types'

export async function fetchReportCatalogue(): Promise<ReportCatalogueItem[]> {
  const response = await api.get<ReportCatalogueItem[]>('/reports')
  return response.data
}

export async function fetchReport(
  code: string,
  params: ReportQuery
): Promise<ReportResponse> {
  const response = await api.get<ReportResponse>(`/reports/${code}`, { params })
  return response.data
}

export async function downloadReportExport(
  code: string,
  params: ReportQuery & { format: 'csv' | 'xlsx' }
): Promise<Blob> {
  const response = await api.get<Blob>(`/reports/${code}/export`, {
    params,
    responseType: 'blob',
  })
  return response.data
}

export async function fetchReportSchedules(): Promise<ReportSchedule[]> {
  const response = await api.get<ReportSchedule[]>('/reports/schedules')
  return response.data
}

export async function createReportSchedule(
  payload: ReportScheduleRequest
): Promise<ReportSchedule> {
  const response = await api.post<ReportSchedule>('/reports/schedules', payload)
  return response.data
}

export async function deleteReportSchedule(scheduleId: string): Promise<void> {
  await api.delete(`/reports/schedules/${scheduleId}`)
}

export async function runReportScheduleNow(
  scheduleId: string
): Promise<ReportSchedule> {
  const response = await api.post<ReportSchedule>(
    `/reports/schedules/${scheduleId}/run-now`
  )
  return response.data
}
