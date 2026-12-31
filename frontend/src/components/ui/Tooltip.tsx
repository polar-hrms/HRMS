import { useEffect, useRef, useState, type ReactNode } from 'react'

export interface TooltipProps {
  label: string
  side?: 'right' | 'top'
  /** Milliseconds to wait before showing, so hovering past an icon does not flash it. */
  delay?: number
  children: ReactNode
}

/**
 * Styled tooltip shown on hover and keyboard focus (NAV-005). It is purely
 * supplementary: the trigger must still carry its own accessible name.
 *
 * The right-placed variant uses `position: fixed` coordinates measured from the
 * trigger, because the collapsed sidebar is a scroll container and would clip
 * an absolutely-positioned tooltip.
 */
export function Tooltip({ label, side = 'right', delay = 0, children }: TooltipProps) {
  const [open, setOpen] = useState(false)
  const [position, setPosition] = useState<{ top: number; left: number } | null>(null)
  const triggerRef = useRef<HTMLSpanElement>(null)
  const timerRef = useRef<number | null>(null)

  const clearTimer = () => {
    if (timerRef.current !== null) {
      window.clearTimeout(timerRef.current)
      timerRef.current = null
    }
  }

  useEffect(() => clearTimer, [])

  const reveal = () => {
    const rect = triggerRef.current?.getBoundingClientRect()
    if (rect && side === 'right') {
      setPosition({ top: rect.top + rect.height / 2, left: rect.right + 8 })
    }
    setOpen(true)
  }

  const show = () => {
    clearTimer()
    if (delay <= 0) {
      reveal()
      return
    }
    timerRef.current = window.setTimeout(reveal, delay)
  }

  const hide = () => {
    clearTimer()
    setOpen(false)
  }

  return (
    <span
      ref={triggerRef}
      className="relative flex w-full"
      onMouseEnter={show}
      onMouseLeave={hide}
      onFocus={show}
      onBlur={hide}
    >
      {children}
      <span
        role="tooltip"
        style={side === 'right' && position ? { top: position.top, left: position.left } : undefined}
        className={`pointer-events-none z-[60] whitespace-nowrap rounded bg-brand-sidebar px-2 py-1 text-xs text-white shadow-lg ring-1 ring-white/10 transition-opacity duration-150 ${
          open ? 'opacity-100' : 'opacity-0'
        } ${
          side === 'right'
            ? 'fixed -translate-y-1/2'
            : 'absolute bottom-full left-1/2 mb-2 -translate-x-1/2'
        }`}
      >
        {label}
      </span>
    </span>
  )
}
