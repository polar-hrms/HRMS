import { useEffect, useRef, type ReactNode } from 'react'

export interface DrawerProps {
  open: boolean
  onClose: () => void
  side?: 'left' | 'right'
  labelledBy: string
  /** Overrides the panel surface, width and colour (e.g. a white details panel). */
  panelClassName?: string
  children: ReactNode
}

/**
 * Off-canvas panel (NAV-004). Closed means `hidden`, so nothing inside is
 * focusable or exposed to assistive technology. Open traps Tab, closes on
 * Escape/backdrop, locks body scroll and returns focus to the trigger.
 */
export function Drawer({
  open,
  onClose,
  side = 'left',
  labelledBy,
  panelClassName = 'w-72 max-w-[85vw] bg-brand-sidebar',
  children,
}: DrawerProps) {
  const panelRef = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLElement | null>(null)
  const onCloseRef = useRef(onClose)

  useEffect(() => {
    onCloseRef.current = onClose
  }, [onClose])

  useEffect(() => {
    if (!open) {
      return
    }
    triggerRef.current = document.activeElement as HTMLElement | null
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    panelRef.current?.querySelector<HTMLElement>('button, a[href], [tabindex]:not([tabindex="-1"])')?.focus()

    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        onCloseRef.current()
        return
      }
      if (event.key !== 'Tab' || !panelRef.current) {
        return
      }
      const items = Array.from(
        panelRef.current.querySelectorAll<HTMLElement>(
          'a[href], button:not([disabled]), input, select, textarea, [tabindex]:not([tabindex="-1"])'
        )
      ).filter((item) => item.offsetParent !== null)
      if (items.length === 0) {
        return
      }
      const first = items[0]
      const last = items[items.length - 1]
      if (!first || !last) {
        return
      }
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault()
        last.focus()
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault()
        first.focus()
      }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('keydown', onKeyDown)
      document.body.style.overflow = previousOverflow
      triggerRef.current?.focus()
    }
  }, [open])

  return (
    <div className={open ? 'fixed inset-0 z-50' : 'hidden'} aria-hidden={!open}>
      <div className="absolute inset-0 bg-brand-sidebar/60" aria-hidden="true" onClick={onClose} />
      <div
        ref={panelRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={labelledBy}
        className={`absolute inset-y-0 flex flex-col shadow-xl ${panelClassName} ${
          side === 'left' ? 'left-0' : 'right-0'
        }`}
      >
        {children}
      </div>
    </div>
  )
}
