import { Fragment, useEffect, useRef, useState, type ReactNode } from 'react'

export interface MenuItem {
  label: string
  onSelect: () => void
  destructive?: boolean
  icon?: ReactNode
  /** Extra classes for this row, e.g. a different destructive shade. */
  className?: string
  /** Draws a hairline divider above this item, grouping the menu into sections. */
  separatorBefore?: boolean
}

export interface MenuProps {
  /** Accessible name for the trigger button, e.g. "Account menu". */
  label: string
  trigger: ReactNode
  items: MenuItem[]
  align?: 'left' | 'right'
  /** Which way the panel opens. Use `top` when the trigger sits at the viewport bottom. */
  placement?: 'bottom' | 'top'
  /** Extra classes for the trigger, e.g. to restyle it on a dark surface. */
  triggerClassName?: string
  /** Extra classes for the panel, e.g. `w-72` for a menu with a user details header. */
  panelClassName?: string
  /** Optional block above the items, e.g. account details; it is not focusable. */
  header?: ReactNode
}

/**
 * Accessible menu: `role="menu"`, Arrow/Home/End navigation, Escape closes and
 * returns focus to the trigger, outside click closes. Used by the header
 * account menu (NAV-002).
 */
export function Menu({
  label,
  trigger,
  items,
  align = 'right',
  placement = 'bottom',
  triggerClassName,
  panelClassName,
  header,
}: MenuProps) {
  const [open, setOpen] = useState(false)
  const containerRef = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const itemRefs = useRef<Array<HTMLButtonElement | null>>([])

  useEffect(() => {
    if (!open) {
      return
    }
    const onPointerDown = (event: MouseEvent) => {
      if (!containerRef.current?.contains(event.target as Node)) {
        setOpen(false)
      }
    }
    document.addEventListener('mousedown', onPointerDown)
    itemRefs.current[0]?.focus()
    return () => document.removeEventListener('mousedown', onPointerDown)
  }, [open])

  const close = () => {
    setOpen(false)
    triggerRef.current?.focus()
  }

  const focusItem = (index: number) => {
    const bounded = (index + items.length) % items.length
    itemRefs.current[bounded]?.focus()
  }

  const triggerClasses = [
    'flex items-center gap-2 rounded-lg p-1 text-left hover:bg-surface-hover',
    triggerClassName,
  ]
    .filter(Boolean)
    .join(' ')

  const panelClasses = [
    'absolute z-50 overflow-hidden rounded-lg border border-border-default bg-white py-0.5 shadow-lg',
    panelClassName ?? 'w-52',
    placement === 'top' ? 'bottom-full mb-1.5' : 'top-full mt-1.5',
    align === 'right' ? 'right-0' : 'left-0',
  ].join(' ')

  return (
    <div ref={containerRef} className="relative">
      <button
        ref={triggerRef}
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((value) => !value)}
        className={triggerClasses}
      >
        {trigger}
        <span className="sr-only">{label}</span>
      </button>
      {open && (
        <div
          role="menu"
          aria-label={label}
          className={panelClasses}
          onKeyDown={(event) => {
            if (event.key === 'Escape') {
              event.preventDefault()
              close()
            } else if (event.key === 'ArrowDown') {
              event.preventDefault()
              const current = itemRefs.current.findIndex((item) => item === document.activeElement)
              focusItem(current + 1)
            } else if (event.key === 'ArrowUp') {
              event.preventDefault()
              const current = itemRefs.current.findIndex((item) => item === document.activeElement)
              focusItem(current - 1)
            } else if (event.key === 'Home') {
              event.preventDefault()
              focusItem(0)
            } else if (event.key === 'End') {
              event.preventDefault()
              focusItem(items.length - 1)
            }
          }}
        >
          {header}
          {items.map((item, index) => (
            <Fragment key={item.label}>
              {item.separatorBefore && index > 0 && (
                <div className="my-0.5 border-t border-border-subtle" aria-hidden="true" />
              )}
              <button
                ref={(element) => {
                  itemRefs.current[index] = element
                }}
                type="button"
                role="menuitem"
                tabIndex={-1}
                onClick={() => {
                  item.onSelect()
                  close()
                }}
                className={`flex w-full items-center gap-2 px-3 py-1.5 text-left text-sm hover:bg-surface-hover focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-blue ${
                  item.destructive ? 'text-red-700' : 'text-text-primary'
                } ${item.className ?? ''}`}
              >
                {item.icon}
                {item.label}
              </button>
            </Fragment>
          ))}
        </div>
      )}
    </div>
  )
}
