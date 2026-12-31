import { ArrowRight, type LucideIcon } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Card } from '../../../components/ui/Card'
import type { KpiTone } from './KpiCard'

export interface OperationalMetric {
  key: string
  label: string
  value: number | null
  hint: string
  icon: LucideIcon
  tone: KpiTone
  to?: string
}

const TONE_CLASSES: Record<KpiTone, string> = {
  navy: 'bg-brand-navy/10 text-brand-navy',
  green: 'bg-emerald-50 text-emerald-600',
  amber: 'bg-amber-50 text-amber-600',
  violet: 'bg-violet-50 text-violet-600',
  orange: 'bg-brand-orange/10 text-brand-orange-strong',
}

/**
 * Compact secondary strip for HR operational counts (pending overtime, missing
 * punches, probation due, open exits). Values come from the dashboard payload;
 * a row is only actionable when the caller can open the matching route.
 */
export function OperationalMetrics({ items }: { items: OperationalMetric[] }) {
  if (items.length === 0) {
    return null
  }

  return (
    <Card
      padded={false}
      className="min-w-0 overflow-hidden"
      as="section"
      aria-label="HR operational metrics"
    >
      <div className="grid grid-cols-1 divide-y divide-border-subtle sm:grid-cols-2 sm:divide-y-0 lg:grid-cols-4 lg:divide-x lg:divide-border-subtle">
        {items.map((item) => {
          const Icon = item.icon
          const content = (
            <div className="flex h-full items-center gap-2.5 p-3">
              <span
                className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-lg ${TONE_CLASSES[item.tone]}`}
              >
                <Icon className="h-3.5 w-3.5" aria-hidden="true" />
              </span>
              <div className="min-w-0 flex-1">
                <p className="truncate text-xs font-medium text-text-secondary">{item.label}</p>
                <div className="mt-0.5 flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
                  <span className="text-[17px] font-bold leading-none text-text-primary">
                    {item.value === null ? '—' : item.value}
                  </span>
                  <span className="truncate text-[10px] text-text-muted">{item.hint}</span>
                </div>
              </div>
              {item.to && (
                <ArrowRight
                  className="h-3.5 w-3.5 shrink-0 text-text-muted transition-transform group-hover:translate-x-0.5"
                  aria-hidden="true"
                />
              )}
            </div>
          )

          return item.to ? (
            <Link
              key={item.key}
              to={item.to}
              className="group block transition-colors hover:bg-surface-hover focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-brand-navy"
            >
              {content}
            </Link>
          ) : (
            <div key={item.key}>{content}</div>
          )
        })}
      </div>
    </Card>
  )
}
