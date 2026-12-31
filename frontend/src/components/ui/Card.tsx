import type { ComponentPropsWithoutRef, ElementType, ReactNode } from 'react'

type CardOwnProps = {
  padded?: boolean
  children?: ReactNode
  className?: string
}

export type CardProps<T extends ElementType = 'div'> = CardOwnProps & {
  /** Preserve the semantics of a form or landmark section. */
  as?: T
} & Omit<ComponentPropsWithoutRef<T>, keyof CardOwnProps | 'as'>

export const cardClassName =
  'rounded-xl border border-border-default bg-surface-white shadow-sm'

export function Card<T extends ElementType = 'div'>({
  as,
  padded = true,
  className = '',
  children,
  ...props
}: CardProps<T>) {
  const Component = (as ?? 'div') as ElementType
  return (
    <Component
      className={[cardClassName, padded ? 'p-4' : '', className]
        .filter(Boolean)
        .join(' ')}
      {...props}
    >
      {children}
    </Component>
  )
}

export function CardHeader({
  title,
  description,
  action,
}: {
  title: string
  description?: string
  action?: ReactNode
}) {
  return (
    <div className="flex flex-col gap-2 sm:flex-row sm:items-start sm:justify-between">
      <div>
        <h2 className="text-base font-semibold text-text-primary">{title}</h2>
        {description && <p className="mt-1 text-sm text-text-secondary">{description}</p>}
      </div>
      {action}
    </div>
  )
}
