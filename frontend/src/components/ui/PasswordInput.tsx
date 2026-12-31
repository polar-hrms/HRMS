import { forwardRef, useState } from 'react'
import type { InputHTMLAttributes, ReactNode } from 'react'
import { Eye, EyeOff } from 'lucide-react'
import { fieldClasses } from './fieldStyles'

export interface PasswordInputProps extends InputHTMLAttributes<HTMLInputElement> {
  hasError?: boolean
  leadingIcon?: ReactNode
}

export const PasswordInput = forwardRef<HTMLInputElement, PasswordInputProps>(
  function PasswordInput(
    { hasError = false, leadingIcon, className = '', disabled, ...props },
    ref,
  ) {
    const [showPassword, setShowPassword] = useState(false)

    return (
      <div className="relative">
        {leadingIcon && (
          <span
            aria-hidden="true"
            className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-text-muted"
          >
            {leadingIcon}
          </span>
        )}
        <input
          {...props}
          ref={ref}
          type={showPassword ? 'text' : 'password'}
          disabled={disabled}
          className={[
            fieldClasses(hasError),
            leadingIcon ? 'pl-10' : '',
            'pr-10',
            className,
          ]
            .filter(Boolean)
            .join(' ')}
        />
        <button
          type="button"
          onClick={() => setShowPassword((visible) => !visible)}
          disabled={disabled}
          aria-label="Toggle password visibility"
          aria-pressed={showPassword}
          className="absolute right-3 top-1/2 -translate-y-1/2 text-text-muted transition-colors hover:text-text-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-navy disabled:cursor-not-allowed disabled:opacity-60"
        >
          {showPassword ? (
            <EyeOff size={18} aria-hidden="true" />
          ) : (
            <Eye size={18} aria-hidden="true" />
          )}
        </button>
      </div>
    )
  }
)
