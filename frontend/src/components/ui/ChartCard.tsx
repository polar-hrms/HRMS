import type { ReactNode } from 'react'
import { Card } from './Card'
import { EmptyState } from './EmptyState'

export interface ChartCardProps {
  title: string
  description?: string
  /** Optional compact icon tile shown before the title. */
  icon?: ReactNode
  action?: ReactNode
  height?: number
  empty?: boolean
  emptyMessage?: string
  /** Text alternative describing the chart for screen readers. */
  summary: string
  className?: string
  children: ReactNode
}

/**
 * Container for the dependency-free CSS/SVG charts (DASH-006). The chart
 * always carries a textual summary so the data is available without vision.
 */
export function ChartCard({
  title,
  description,
  icon,
  action,
  height = 162,
  empty = false,
  emptyMessage = 'No data for this period yet.',
  summary,
  className,
  children,
}: ChartCardProps) {
  return (
    <Card className={className ? `flex h-full min-w-0 flex-col ${className}` : undefined}>
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="flex min-w-0 items-start gap-2">
          {icon}
          <div className="min-w-0">
            <h2 className="text-base font-semibold text-text-primary">{title}</h2>
            {description && <p className="mt-1 text-sm text-text-secondary">{description}</p>}
          </div>
        </div>
        {action}
      </div>
      <div className="mt-3 flex-1" style={{ minHeight: height }}>
        {empty ? <EmptyState title={emptyMessage} /> : children}
      </div>
      {!empty && <p className="sr-only">{summary}</p>}
    </Card>
  )
}
