import { AlertTriangle, BellRing, CheckCircle2, Info } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Card } from '../../../components/ui/Card'
import { EmptyState } from '../../../components/ui/EmptyState'

export interface HrAlert {
  id: string
  severity: 'warning' | 'info'
  message: string
  to?: string
}

const SEVERITY_STYLES: Record<
  HrAlert['severity'],
  { icon: typeof AlertTriangle; className: string }
> = {
  warning: { icon: AlertTriangle, className: 'bg-amber-50 text-amber-600' },
  info: { icon: Info, className: 'bg-brand-navy/10 text-brand-navy' },
}

/**
 * Compact operational alert panel built only from fields already returned by
 * the admin dashboard API. It introduces no new alert rules or endpoints; when
 * the payload has no permitted sections it shows an unavailable state, and
 * when every permitted count is zero it shows an explicit all-clear state.
 */
export function HrAlertsPanel({
  alerts,
  className,
}: {
  alerts: HrAlert[] | null
  className?: string
}) {
  return (
    <Card className={`flex h-full min-w-0 flex-col ${className ?? ''}`}>
      <div className="flex items-center gap-2">
        <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-amber-50 text-amber-600">
          <BellRing className="h-4 w-4" aria-hidden="true" />
        </span>
        <h2 className="text-base font-semibold text-text-primary">HR Alerts</h2>
      </div>

      <div className="mt-3 flex-1">
        {alerts === null ? (
          <EmptyState title="HR alerts are not available for your role." />
        ) : alerts.length === 0 ? (
          <div className="flex items-start gap-2 rounded-lg border border-emerald-100 bg-emerald-50/60 p-2.5">
            <CheckCircle2
              className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600"
              aria-hidden="true"
            />
            <p className="text-sm text-text-secondary">
              No pending HR alerts right now.
            </p>
          </div>
        ) : (
          <ul className="space-y-1.5">
            {alerts.map((alert) => {
              const style = SEVERITY_STYLES[alert.severity]
              const Icon = style.icon
              const content = (
                <div className="flex items-start gap-2 rounded-lg py-1.5">
                  <span
                    className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-md ${style.className}`}
                  >
                    <Icon className="h-3.5 w-3.5" aria-hidden="true" />
                  </span>
                  <span className="min-w-0 flex-1 text-xs leading-snug text-text-primary">
                    {alert.message}
                  </span>
                </div>
              )
              return (
                <li key={alert.id}>
                  {alert.to ? (
                    <Link
                      to={alert.to}
                      className="block rounded-lg transition-colors hover:bg-surface-hover focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-brand-navy"
                    >
                      {content}
                    </Link>
                  ) : (
                    content
                  )}
                </li>
              )
            })}
          </ul>
        )}
      </div>
    </Card>
  )
}
