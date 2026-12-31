import { useId, type InputHTMLAttributes, type ReactNode } from 'react'
import { fieldClasses } from './ui/fieldStyles'

interface FieldShellProps {
  label: string
  htmlFor: string
  error?: string
  children: ReactNode
}

function FieldShell({ label, htmlFor, error, children }: FieldShellProps) {
  return (
    <div>
      <label htmlFor={htmlFor} className="mb-1 block text-sm font-medium text-text-secondary">
        {label}
      </label>
      {children}
      {error && (
        <p role="alert" className="mt-1.5 text-sm text-red-600">
          {error}
        </p>
      )}
    </div>
  )
}

interface TextFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'id'> {
  label: string
  error?: string
  hint?: string
}

export function TextField({ label, error, hint, ...props }: TextFieldProps) {
  const generatedId = useId()
  const id = props.name ? `field-${props.name}` : generatedId
  return (
    <FieldShell label={label} htmlFor={id} error={error}>
      <input
        id={id}
        {...props}
        aria-invalid={error ? true : undefined}
        className={fieldClasses(Boolean(error))}
      />
      {hint && !error && <p className="mt-1.5 text-xs text-text-muted">{hint}</p>}
    </FieldShell>
  )
}

interface SelectFieldProps {
  label: string
  name: string
  value: string
  onChange: (value: string) => void
  options: Array<{ value: string; label: string }>
  error?: string
  disabled?: boolean
  placeholder?: string
  hint?: string
}

export function SelectField({
  label,
  name,
  value,
  onChange,
  options,
  error,
  disabled,
  placeholder,
  hint,
}: SelectFieldProps) {
  return (
    <FieldShell label={label} htmlFor={`field-${name}`} error={error}>
      <select
        id={`field-${name}`}
        name={name}
        value={value}
        disabled={disabled}
        aria-invalid={error ? true : undefined}
        onChange={(event) => onChange(event.target.value)}
        className={fieldClasses(Boolean(error))}
      >
        {placeholder !== undefined && <option value="">{placeholder}</option>}
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
      {hint && !error && <p className="mt-1.5 text-xs text-text-muted">{hint}</p>}
    </FieldShell>
  )
}

interface TextAreaFieldProps {
  label: string
  name: string
  value: string
  onChange: (value: string) => void
  error?: string
  rows?: number
  maxLength?: number
  placeholder?: string
}

export function TextAreaField({
  label,
  name,
  value,
  onChange,
  error,
  rows = 3,
  maxLength,
  placeholder,
}: TextAreaFieldProps) {
  return (
    <FieldShell label={label} htmlFor={`field-${name}`} error={error}>
      <textarea
        id={`field-${name}`}
        name={name}
        value={value}
        rows={rows}
        maxLength={maxLength}
        placeholder={placeholder}
        aria-invalid={error ? true : undefined}
        onChange={(event) => onChange(event.target.value)}
        className={fieldClasses(Boolean(error))}
      />
    </FieldShell>
  )
}
