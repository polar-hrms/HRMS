import { useEffect, useState } from 'react'
import { Search, X } from 'lucide-react'

export interface SearchInputProps {
  value: string
  onChange: (value: string) => void
  placeholder?: string
  label: string
  /** Debounce delay in milliseconds; 0 calls onChange immediately. */
  delay?: number
}

/**
 * Debounced search box with a clear button and an accessible name. Used by
 * list filters and the searchable employee picker (FE-004).
 */
export function SearchInput({
  value,
  onChange,
  placeholder = 'Search…',
  label,
  delay = 300,
}: SearchInputProps) {
  const [draft, setDraft] = useState(value)
  // Adjust state during render when the controlled value changes externally;
  // this is React's recommended alternative to a synchronising effect.
  const [lastValue, setLastValue] = useState(value)
  if (value !== lastValue) {
    setLastValue(value)
    setDraft(value)
  }

  useEffect(() => {
    if (delay === 0) {
      return
    }
    const handle = window.setTimeout(() => {
      if (draft !== value) {
        onChange(draft)
      }
    }, delay)
    return () => window.clearTimeout(handle)
  }, [draft, delay, onChange, value])

  return (
    <div className="relative">
      <Search
        className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-text-muted"
        aria-hidden="true"
      />
      <input
        type="search"
        aria-label={label}
        placeholder={placeholder}
        value={draft}
        onChange={(event) => {
          setDraft(event.target.value)
          if (delay === 0) {
            onChange(event.target.value)
          }
        }}
        className="w-full rounded-lg border border-border-default py-2 pl-9 pr-9 text-sm text-text-primary placeholder:text-text-muted focus:border-transparent focus:outline-none focus:ring-2 focus:ring-brand-navy"
      />
      {draft && (
        <button
          type="button"
          aria-label="Clear search"
          onClick={() => {
            setDraft('')
            onChange('')
          }}
          className="absolute right-2 top-1/2 -translate-y-1/2 rounded p-1 text-text-muted hover:bg-surface-hover"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      )}
    </div>
  )
}
