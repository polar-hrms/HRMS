import type { ReactNode } from 'react'
import type { LucideIcon } from 'lucide-react'
import { Inbox } from 'lucide-react'
import { Link } from 'react-router-dom'

export interface EmptyStateAction {
  label: string
  to?: string
  onClick?: () => void
}

export interface EmptyStateProps {
  icon?: LucideIcon
  title: string
  description?: string
  action?: EmptyStateAction
  tone?: 'neutral' | 'positive'
  children?: ReactNode
}

/** One empty-state presentation for every list and dashboard section. */
export function EmptyState({
  icon: Icon = Inbox,
  title,
  description,
  action,
  tone = 'neutral',
  children,
}: EmptyStateProps) {
  return (
    <div
      className={`flex flex-col items-center justify-center rounded-lg border border-dashed px-4 py-8 text-center ${
        tone === 'positive'
          ? 'border-green-200 bg-green-50/40'
          : 'border-border-default bg-surface-bg/40'
      }`}
    >
      <Icon
        className={`h-8 w-8 ${tone === 'positive' ? 'text-green-600' : 'text-text-muted'}`}
        aria-hidden="true"
      />
      <p className="mt-2.5 text-sm font-semibold text-text-primary">{title}</p>
      {description && <p className="mt-1 max-w-md text-sm text-text-secondary">{description}</p>}
      {action && (
        <div className="mt-3">
          {action.to ? (
            <Link
              to={action.to}
              className="inline-flex items-center rounded-lg bg-brand-blue px-3 py-1.5 text-sm font-medium text-white hover:bg-brand-blue/90"
            >
              {action.label}
            </Link>
          ) : (
            <button
              type="button"
              onClick={action.onClick}
              className="inline-flex items-center rounded-lg bg-brand-blue px-3 py-1.5 text-sm font-medium text-white hover:bg-brand-blue/90"
            >
              {action.label}
            </button>
          )}
        </div>
      )}
      {children}
    </div>
  )
}
