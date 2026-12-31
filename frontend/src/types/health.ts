export interface HealthResponse {
  status: string
  service: string
}
export interface PlatformComponentHealth {
  status: string
  detail: string
}

export interface PlatformHealthDetails extends HealthResponse {
  version?: string
  generatedAt?: string
  components?: Record<string, PlatformComponentHealth>
  scheduler?: { enabled: boolean; last24h?: unknown[] }
  mailOutbox?: { pending?: number; failed?: number; sent?: number }
  failedJobs?: Array<{
    jobRunId: string
    tenantId?: string | null
    jobName: string
    status: string
    startedAt: string
    errorMessage?: string | null
  }>
  openIncidents?: number
  alerts?: string[]
}
