import type { ReactNode } from 'react'

export interface PageHeaderProps {
  title: string
  description?: string
  actions?: ReactNode
  /** Small contextual line, e.g. "As of 14:32" or the tenant date. */
  meta?: ReactNode
}

/**
 * The single page-header structure for every route (DS-002). Title and
 * description on the left, actions on the right; the row stacks on mobile.
 */
export function PageHeader({ title, description, actions, meta }: PageHeaderProps) {
  return (
    <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
      <div className="min-w-0">
        <h1 className="text-2xl font-semibold text-text-primary">{title}</h1>
        {description && <p className="mt-1 text-sm text-text-secondary">{description}</p>}
        {meta && <div className="mt-1.5 text-xs text-text-muted">{meta}</div>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  )
}
