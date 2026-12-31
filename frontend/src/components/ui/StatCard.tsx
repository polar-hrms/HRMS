import type { LucideIcon } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Skeleton } from './Skeleton'

export type StatCardTone = 'default' | 'positive' | 'warning' | 'danger'

const TONE_CLASSES: Record<StatCardTone, string> = {
  default: 'text-text-primary',
  positive: 'text-green-700',
  warning: 'text-amber-700',
  danger: 'text-red-700',
}

export interface StatCardProps {
  label: string
  value: number | string
  hint?: string
  tone?: StatCardTone
  icon?: LucideIcon
  /** When set the whole card becomes a link to the filtered view. */
  to?: string
  loading?: boolean
}

export function StatCard({
  label,
  value,
  hint,
  tone = 'default',
  icon: Icon,
  to,
  loading = false,
}: StatCardProps) {
  const content = (
    <>
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm text-text-muted">{label}</p>
        {Icon && <Icon className="h-4 w-4 text-text-muted" aria-hidden="true" />}
      </div>
      {loading ? (
        <Skeleton className="mt-2 h-7 w-12" />
      ) : (
        <p className={`mt-1 text-[18px] font-bold leading-tight ${TONE_CLASSES[tone]}`}>{value}</p>
      )}
      {hint && <p className="mt-1 text-xs text-text-muted">{hint}</p>}
    </>
  )

  if (to) {
    return (
      <Link
        to={to}
        className="block rounded-xl border border-border-default bg-white p-4 shadow-sm transition-colors hover:bg-surface-hover"
      >
        {content}
      </Link>
    )
  }

  return (
    <div className="rounded-xl border border-border-default bg-white p-4 shadow-sm">{content}</div>
  )
}
