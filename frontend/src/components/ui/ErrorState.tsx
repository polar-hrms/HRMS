import { isAxiosError } from 'axios'
import { AlertTriangle, RotateCw } from 'lucide-react'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Button } from './Button'

interface ErrorBody {
  code?: string
  message?: string
  correlationId?: string
}

export interface ErrorStateProps {
  error: unknown
  fallback?: string
  onRetry?: () => void
  /** Row-in-table variant: no large padding, no icon column. */
  compact?: boolean
  /**
   * Use `fallback` for a non-API runtime error. Pages that used to render a
   * fixed friendly message before adopting ErrorState set this so a network
   * failure never leaks its internal message into the UI.
   */
  fallbackForUnknownError?: boolean
}

/**
 * One error presentation (FE-006). Shows the server `code` and
 * `correlationId` when present so a support report contains the same id the
 * backend logged (BE-003).
 */
export function ErrorState({
  error,
  fallback = 'Unable to load this data.',
  onRetry,
  compact,
  fallbackForUnknownError = false,
}: ErrorStateProps) {
  const body = isAxiosError(error) ? (error.response?.data as ErrorBody | undefined) : undefined
  const message =
    fallbackForUnknownError && !isAxiosError(error) ? fallback : apiErrorMessage(error, fallback)
  const details = [body?.code, body?.correlationId ? `ref ${body.correlationId}` : undefined]
    .filter(Boolean)
    .join(' · ')

  if (compact) {
    return (
      <div role="alert" className="flex flex-wrap items-center gap-3 py-2 text-sm text-red-700">
        <span>{message}</span>
        {details && <span className="font-mono text-xs text-text-muted">{details}</span>}
        {onRetry && (
          <button type="button" onClick={onRetry} className="font-medium text-brand-blue hover:underline">
            Retry
          </button>
        )}
      </div>
    )
  }

  return (
    <div role="alert" className="rounded-xl border border-red-200 bg-white p-4 shadow-sm">
      <div className="flex gap-3">
        <AlertTriangle className="h-5 w-5 shrink-0 text-red-600" aria-hidden="true" />
        <div className="min-w-0">
          <p className="text-sm font-medium text-red-800">{message}</p>
          {details && <p className="mt-1 font-mono text-xs text-text-muted">{details}</p>}
          {onRetry && (
            <Button variant="secondary" size="sm" className="mt-2" onClick={onRetry}>
              <RotateCw className="h-4 w-4" aria-hidden="true" />
              Retry
            </Button>
          )}
        </div>
      </div>
    </div>
  )
}
