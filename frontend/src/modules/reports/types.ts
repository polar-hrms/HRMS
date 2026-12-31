export interface ReportColumn {
  key: string
  label: string
  type: string
}

export interface ReportCatalogueItem {
  code: string
  title: string
  description: string
  category: string
}

export interface ReportResponse {
  code: string
  title: string
  description: string
  from: string
  to: string
  columns: ReportColumn[]
  content: Record<string, unknown>[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface ReportSchedule {
  scheduleId: string
  reportCode: string
  format: string
  frequency: string
  recipients: string[]
  nextRunAt: string
  lastRunAt?: string | null
  lastStatus?: string | null
  active: boolean
  createdAt: string
}

export interface ReportScheduleRequest {
  reportCode: string
  format: string
  frequency: string
  recipients: string[]
  nextRunAt?: string | null
}

export interface ReportQuery {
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
