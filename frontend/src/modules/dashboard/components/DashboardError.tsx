import { isAxiosError } from 'axios'
import { ShieldAlert } from 'lucide-react'
import { Card } from '../../../components/ui/Card'
import { ErrorState } from '../../../components/ui/ErrorState'
import { EmployeeLinkRequired } from './EmployeeLinkRequired'

interface ErrorBody {
  correlationId?: string
}

/**
 * DASH-004: every dashboard distinguishes the three failure modes.
 * 404 → the linking panel; 403 → access denied; anything else → a retryable
 * error with the server code and correlation id.
 */
export function DashboardError({
  error,
  fallback,
  onRetry,
}: {
  error: unknown
  fallback: string
  onRetry?: () => void
}) {
  const status = isAxiosError(error) ? error.response?.status : undefined
  const body = isAxiosError(error)
    ? (error.response?.data as ErrorBody | undefined)
    : undefined

  if (status === 404) {
    return <EmployeeLinkRequired correlationId={body?.correlationId} />
  }

  if (status === 403) {
    return (
      <Card className="border-red-200">
        <div className="flex gap-3">
          <ShieldAlert className="mt-0.5 h-5 w-5 shrink-0 text-red-600" aria-hidden="true" />
          <div>
            <h2 className="text-base font-semibold text-text-primary">Access denied</h2>
            <p className="mt-1 text-sm text-text-secondary">
              Your role does not include access to this dashboard. Ask an administrator to
              review your permissions.
            </p>
          </div>
        </div>
      </Card>
    )
  }

  return <ErrorState error={error} fallback={fallback} onRetry={onRetry} />
}
