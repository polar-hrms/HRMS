import type { ReactNode } from 'react'

export type BadgeTone = 'success' | 'warning' | 'error' | 'info' | 'neutral' | 'errorSolid'

const TONE_CLASSES: Record<BadgeTone, string> = {
  success: 'bg-green-100 text-green-800 border border-green-200',
  warning: 'bg-amber-100 text-amber-800 border border-amber-200',
  error: 'bg-red-100 text-red-800 border border-red-200',
  info: 'bg-blue-100 text-blue-800 border border-blue-200',
  neutral: 'bg-slate-100 text-slate-700 border border-slate-200',
  errorSolid: 'bg-[#B91C1C] text-white border border-[#B91C1C]',
}

export function Badge({
  tone = 'neutral',
  className = '',
  children,
}: {
  tone?: BadgeTone
  className?: string
  children: ReactNode
}) {
  return (
    <span
      className={[
        'inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-semibold leading-[0.9rem]',
        TONE_CLASSES[tone],
        className,
      ]
        .filter(Boolean)
        .join(' ')}
    >
      {children}
    </span>
  )
}
