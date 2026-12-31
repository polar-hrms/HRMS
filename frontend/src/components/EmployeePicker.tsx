import { useEffect, useId, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { fetchEmployees } from '../modules/employees/api'
import type { EmployeeSummary } from '../types/employee'

export interface EmployeePickerProps {
  value: string
  onChange: (employeeId: string, employee?: EmployeeSummary) => void
  label?: string
  placeholder?: string
  error?: string
  disabled?: boolean
  id?: string
  /** Limit results to active employees (the default for operational pickers). */
  activeOnly?: boolean
}

function employeeLabel(employee: EmployeeSummary): string {
  return `${employee.firstName} ${employee.lastName} · ${employee.employeeCode}`
}

/**
 * Searchable employee combobox (FE-004). It queries the server on each
 * debounced keystroke instead of loading a fixed 100-row dropdown, so any
 * employee in a 500-person tenant is reachable. Arrow keys move the active
 * option, Enter selects it and Escape closes the list.
 */
export function EmployeePicker({
  value,
  onChange,
  label = 'Employee',
  placeholder = 'Search by name, code or email',
  error,
  disabled = false,
  id,
  activeOnly = true,
}: EmployeePickerProps) {
  const generatedId = useId()
  const inputId = id ?? generatedId
  const listId = `${inputId}-listbox`
  const wrapperRef = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  const [search, setSearch] = useState('')
  const [debounced, setDebounced] = useState('')
  const [selected, setSelected] = useState<EmployeeSummary | null>(null)
  const [activeIndex, setActiveIndex] = useState(0)

  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(search.trim()), 250)
    return () => window.clearTimeout(timer)
  }, [search])


  useEffect(() => {
    const onPointerDown = (event: MouseEvent) => {
      if (!wrapperRef.current?.contains(event.target as Node)) {
        setOpen(false)
      }
    }
    document.addEventListener('mousedown', onPointerDown)
    return () => document.removeEventListener('mousedown', onPointerDown)
  }, [])

  const employeesQuery = useQuery({
    queryKey: ['employee-picker', debounced, activeOnly],
    queryFn: () =>
      fetchEmployees({
        page: 0,
        size: 20,
        q: debounced || undefined,
        employmentStatus: activeOnly ? 'ACTIVE' : undefined,
      }),
    enabled: open && !disabled,
    staleTime: 30_000,
  })

  const options = employeesQuery.data?.content ?? []
  const inputValue = value && selected ? employeeLabel(selected) : search

  const select = (employee: EmployeeSummary) => {
    setSelected(employee)
    setSearch('')
    setOpen(false)
    onChange(employee.employeeId, employee)
  }

  return (
    <div ref={wrapperRef} className="relative">
      <label htmlFor={inputId} className="block text-sm font-medium text-text-secondary">
        {label}
      </label>
      <div className="relative mt-1">
        <Search
          className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-text-muted"
          aria-hidden="true"
        />
        <input
          id={inputId}
          role="combobox"
          aria-expanded={open}
          aria-controls={listId}
          aria-autocomplete="list"
          aria-activedescendant={
            open && options.length > 0 ? `${listId}-option-${activeIndex}` : undefined
          }
          aria-invalid={error ? true : undefined}
          autoComplete="off"
          disabled={disabled}
          value={inputValue}
          placeholder={placeholder}
          onFocus={() => {
            setOpen(true)
            setActiveIndex(0)
          }}
          onChange={(event) => {
            setSelected(null)
            setSearch(event.target.value)
            setOpen(true)
            setActiveIndex(0)
            if (event.target.value === '') {
              onChange('')
            }
          }}
          onKeyDown={(event) => {
            if (event.key === 'ArrowDown') {
              event.preventDefault()
              setOpen(true)
              setActiveIndex((index) => Math.min(index + 1, Math.max(options.length - 1, 0)))
            } else if (event.key === 'ArrowUp') {
              event.preventDefault()
              setActiveIndex((index) => Math.max(index - 1, 0))
            } else if (event.key === 'Enter' && open && options[activeIndex]) {
              event.preventDefault()
              select(options[activeIndex]!)
            } else if (event.key === 'Escape') {
              setOpen(false)
            }
          }}
          className={`block w-full rounded-lg border px-9 py-2 text-sm text-text-primary shadow-sm focus:outline-none focus:ring-1 ${
            error
              ? 'border-red-400 focus:ring-red-500'
              : 'border-border-default focus:border-transparent focus:ring-brand-navy'
          } ${disabled ? 'bg-surface-muted text-text-muted' : 'bg-white'}`}
        />
      </div>
      {open && !disabled && (
        <ul
          id={listId}
          role="listbox"
          aria-label={`${label} results`}
          className="absolute z-20 mt-1 max-h-64 w-full overflow-y-auto rounded-lg border border-border-default bg-white py-1 shadow-lg"
        >
          {employeesQuery.isLoading && (
            <li className="px-3 py-2 text-sm text-text-muted">Searching…</li>
          )}
          {employeesQuery.isError && (
            <li className="px-3 py-2 text-sm text-red-700">Unable to load employees.</li>
          )}
          {!employeesQuery.isLoading && !employeesQuery.isError && options.length === 0 && (
            <li className="px-3 py-2 text-sm text-text-muted">No employees match.</li>
          )}
          {options.map((employee, index) => (
            <li
              key={employee.employeeId}
              id={`${listId}-option-${index}`}
              role="option"
              aria-selected={employee.employeeId === value}
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => select(employee)}
              onMouseEnter={() => setActiveIndex(index)}
              className={`cursor-pointer px-3 py-2 text-sm ${
                index === activeIndex ? 'bg-surface-hover text-text-primary' : 'text-text-secondary'
              }`}
            >
              {employeeLabel(employee)}
              {employee.departmentName && (
                <span className="ml-1 text-text-muted">· {employee.departmentName}</span>
              )}
            </li>
          ))}
        </ul>
      )}
      {error && <p className="mt-1 text-sm text-red-600">{error}</p>}
    </div>
  )
}
