import { useRef } from 'react'

export interface TabItem {
  id: string
  label: string
  badge?: number
}

export interface TabsProps {
  tabs: TabItem[]
  value: string
  onChange: (id: string) => void
  ariaLabel?: string
}

/**
 * Accessible tabs: `role="tablist"`, roving tabindex, Arrow/Home/End keys.
 * The caller owns the panel content and the URL-synced value (DS-005).
 */
export function Tabs({ tabs, value, onChange, ariaLabel = 'Sections' }: TabsProps) {
  const refs = useRef<Array<HTMLButtonElement | null>>([])

  const focusTab = (index: number) => {
    const bounded = (index + tabs.length) % tabs.length
    const tab = tabs[bounded]
    if (!tab) {
      return
    }
    refs.current[bounded]?.focus()
    onChange(tab.id)
  }

  return (
    <div role="tablist" aria-label={ariaLabel} className="flex flex-wrap gap-1 border-b border-border-default">
      {tabs.map((tab, index) => {
        const selected = tab.id === value
        return (
          <button
            key={tab.id}
            ref={(element) => {
              refs.current[index] = element
            }}
            role="tab"
            id={`tab-${tab.id}`}
            aria-selected={selected}
            aria-controls={`panel-${tab.id}`}
            tabIndex={selected ? 0 : -1}
            onKeyDown={(event) => {
              if (event.key === 'ArrowRight') {
                event.preventDefault()
                focusTab(index + 1)
              } else if (event.key === 'ArrowLeft') {
                event.preventDefault()
                focusTab(index - 1)
              } else if (event.key === 'Home') {
                event.preventDefault()
                focusTab(0)
              } else if (event.key === 'End') {
                event.preventDefault()
                focusTab(tabs.length - 1)
              }
            }}
            onClick={() => onChange(tab.id)}
            className={`-mb-px inline-flex items-center gap-1.5 rounded-t border-b-2 px-2.5 py-1.5 text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-navy ${
              selected
                ? 'border-brand-navy text-brand-navy'
                : 'border-transparent text-text-secondary hover:text-text-primary'
            }`}
          >
            {tab.label}
            {typeof tab.badge === 'number' && tab.badge > 0 && (
              <span className="rounded-full bg-surface-muted px-1.5 text-xs text-text-secondary">
                {tab.badge}
              </span>
            )}
          </button>
        )
      })}
    </div>
  )
}
