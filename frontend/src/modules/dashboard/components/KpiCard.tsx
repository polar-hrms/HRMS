import type { LucideIcon } from 'lucide-react'
import { Link } from 'react-router-dom'

export type KpiTone = 'navy' | 'green' | 'amber' | 'violet' | 'orange'

const TONE_CLASSES: Record<KpiTone, { icon: string; accent: string }> = {
  navy: { icon: 'bg-brand-navy/10 text-brand-navy', accent: 'bg-brand-navy' },
  green: { icon: 'bg-emerald-50 text-emerald-600', accent: 'bg-emerald-500' },
  amber: { icon: 'bg-amber-50 text-amber-600', accent: 'bg-amber-500' },
  violet: { icon: 'bg-violet-50 text-violet-600', accent: 'bg-violet-500' },
  orange: { icon: 'bg-brand-orange/10 text-brand-orange-strong', accent: 'bg-brand-orange' },
}

export interface KpiCardProps {
  label: string
  value: number | string | null
  icon: LucideIcon
  tone: KpiTone
  hint?: string
  to?: string
}

/**
 * One workforce KPI. Values come straight from the dashboard payload; when a
 * section is not permitted the card shows an em dash instead of a fake zero.
 */
export function KpiCard({ label, value, icon: Icon, tone, hint, to }: KpiCardProps) {
  const toneClasses = TONE_CLASSES[tone]
  const content = (
    <>
      <div className="flex items-start justify-between gap-2">
        <p className="text-[12px] font-medium leading-snug text-text-secondary">{label}</p>
        <span
          className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full ${toneClasses.icon}`}
        >
          <Icon className="h-3.5 w-3.5" strokeWidth={2} aria-hidden="true" />
        </span>
      </div>
      <p className="mt-1.5 text-[20px] font-bold leading-none tracking-tight text-text-primary">
        {value === null ? '—' : value}
      </p>
      <div className="mt-2 flex items-center gap-2">
        <span className={`h-1 w-6 rounded-full ${toneClasses.accent}`} aria-hidden="true" />
        {hint && <span className="text-xs leading-snug text-text-muted">{hint}</span>}
      </div>
    </>
  )

  const className =
    'flex h-full min-h-[78px] flex-col justify-between rounded-xl border border-border-default bg-surface-white p-4 shadow-sm transition-colors'

  if (to) {
    return (
      <Link
        to={to}
        className={`${className} hover:border-brand-navy/30 hover:bg-surface-hover focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy`}
      >
        {content}
      </Link>
    )
  }

  return <div className={className}>{content}</div>
}
