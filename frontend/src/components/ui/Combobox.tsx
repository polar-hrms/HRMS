import { useEffect, useId, useMemo, useRef, useState } from 'react'
import { Check, ChevronDown, Search } from 'lucide-react'
import { fieldClasses } from './fieldStyles'

export interface ComboboxOption {
  value: string
  label: string
  /** Secondary line, e.g. a PIN code or ISO code. */
  hint?: string
}

export interface ComboboxProps {
  label: string
  name: string
  value: string
  onChange: (value: string) => void
  options: ComboboxOption[]
  placeholder?: string
  disabled?: boolean
  error?: string
  hint?: string
  /** Shown while the option list is still loading. */
  loading?: boolean
}

/**
 * Searchable single-select (DS-007). Used instead of native `<select>` where a
 * list can be long (countries, states, cities, timezones) so users can filter by
 * typing. Keyboard: Enter/Space/ArrowDown opens, Arrow keys move, Enter selects,
 * Escape closes and returns focus to the trigger.
 */
export function Combobox({
  label,
  name,
  value,
  onChange,
  options,
  placeholder = 'Select an option',
  disabled = false,
  error,
  hint,
  loading = false,
}: ComboboxProps) {
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const [activeIndex, setActiveIndex] = useState(0)
  const containerRef = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const searchRef = useRef<HTMLInputElement>(null)
  const listId = useId()
  const id = `field-${name}`

  const selected = options.find((option) => option.value === value)
  const filtered = useMemo(() => {
    const term = query.trim().toLowerCase()
    if (!term) {
      return options
    }
    return options.filter(
      (option) =>
        option.label.toLowerCase().includes(term) ||
        (option.hint?.toLowerCase().includes(term) ?? false)
    )
  }, [options, query])

  const close = () => {
    setOpen(false)
    setQuery('')
    setActiveIndex(0)
  }

  useEffect(() => {
    if (!open) {
      return
    }
    searchRef.current?.focus()
    // Pointer outside the combobox closes it; the state reset happens in the
    // handler so no effect sets state during render.
    const onPointerDown = (event: MouseEvent) => {
      if (!containerRef.current?.contains(event.target as Node)) {
        setOpen(false)
        setQuery('')
        setActiveIndex(0)
      }
    }
    document.addEventListener('mousedown', onPointerDown)
    return () => document.removeEventListener('mousedown', onPointerDown)
  }, [open])

  const commit = (option: ComboboxOption | undefined) => {
    if (!option) {
      return
    }
    onChange(option.value)
    close()
    triggerRef.current?.focus()
  }

  return (
    <div ref={containerRef}>
      <label htmlFor={id} className="mb-1 block text-sm font-medium text-text-secondary">
        {label}
      </label>
      <div className="relative">
        <button
          ref={triggerRef}
          id={id}
          type="button"
          role="combobox"
          name={name}
          aria-expanded={open}
          aria-controls={listId}
          aria-haspopup="listbox"
          aria-invalid={error ? true : undefined}
          disabled={disabled}
          onClick={() => {
            if (open) {
              close()
            } else {
              setQuery('')
              setActiveIndex(0)
              setOpen(true)
            }
          }}
          onKeyDown={(event) => {
            if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
              event.preventDefault()
              setQuery('')
              setActiveIndex(0)
              setOpen(true)
            }
          }}
          className={`${fieldClasses(Boolean(error))} flex items-center justify-between gap-2 text-left disabled:cursor-not-allowed disabled:bg-surface-bg`}
        >
          <span className={selected ? 'truncate' : 'truncate text-text-muted'}>
            {selected ? selected.label : placeholder}
          </span>
          <ChevronDown className="h-4 w-4 shrink-0 text-text-muted" aria-hidden="true" />
        </button>

        {open && (
          <div className="absolute z-40 mt-1 w-full rounded-lg border border-border-default bg-surface-white shadow-lg">
            <div className="relative border-b border-border-subtle p-2">
              <Search
                className="pointer-events-none absolute left-4 top-1/2 h-4 w-4 -translate-y-1/2 text-text-muted"
                aria-hidden="true"
              />
              <input
                ref={searchRef}
                type="text"
                aria-label={`Search ${label.toLowerCase()}`}
                placeholder={`Search ${label.toLowerCase()}`}
                value={query}
                onChange={(event) => {
                  setQuery(event.target.value)
                  setActiveIndex(0)
                }}
                onKeyDown={(event) => {
                  if (event.key === 'Escape') {
                    event.preventDefault()
                    close()
                    triggerRef.current?.focus()
                  } else if (event.key === 'ArrowDown') {
                    event.preventDefault()
                    setActiveIndex((index) => Math.min(index + 1, filtered.length - 1))
                  } else if (event.key === 'ArrowUp') {
                    event.preventDefault()
                    setActiveIndex((index) => Math.max(index - 1, 0))
                  } else if (event.key === 'Enter') {
                    event.preventDefault()
                    commit(filtered[activeIndex])
                  }
                }}
                className="w-full rounded-md border border-border-default py-1.5 pl-8 pr-2 text-sm focus:border-transparent focus:outline-none focus:ring-2 focus:ring-brand-blue"
              />
            </div>
            <ul id={listId} role="listbox" aria-label={label} className="max-h-60 overflow-y-auto py-1">
              {loading && <li className="px-3 py-2 text-sm text-text-muted">Loading…</li>}
              {!loading && filtered.length === 0 && (
                <li className="px-3 py-2 text-sm text-text-muted">No matches</li>
              )}
              {!loading &&
                filtered.map((option, index) => {
                  const isSelected = option.value === value
                  return (
                    <li key={option.value} role="none">
                      <button
                        type="button"
                        role="option"
                        aria-selected={isSelected}
                        onClick={() => commit(option)}
                        onMouseEnter={() => setActiveIndex(index)}
                        className={`flex w-full items-center justify-between gap-2 px-3 py-1.5 text-left text-sm ${
                          index === activeIndex ? 'bg-surface-hover' : ''
                        } ${isSelected ? 'font-medium text-text-primary' : 'text-text-secondary'}`}
                      >
                        <span className="truncate">
                          {option.label}
                          {option.hint && (
                            <span className="ml-2 font-mono text-xs text-text-muted">{option.hint}</span>
                          )}
                        </span>
                        {isSelected && <Check className="h-4 w-4 shrink-0 text-brand-blue" aria-hidden="true" />}
                      </button>
                    </li>
                  )
                })}
            </ul>
          </div>
        )}
      </div>
      {hint && !error && <p className="mt-1.5 text-xs text-text-muted">{hint}</p>}
      {error && (
        <p role="alert" className="mt-1.5 text-sm text-red-600">
          {error}
        </p>
      )}
    </div>
  )
}
