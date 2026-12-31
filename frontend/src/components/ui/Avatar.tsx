export interface AvatarProps {
  name: string
  size?: 'sm' | 'md' | 'lg' | 'xl'
  /** Optional profile photo. Falls back to initials when absent. */
  src?: string | null
  /**
   * `default` keeps the original single initial and brand tint. `colorful`
   * shows up to two initials on a deterministic palette derived from the name,
   * used by the organization chart cards and detail drawer.
   */
  variant?: 'default' | 'colorful'
}

const SIZE_CLASSES: Record<NonNullable<AvatarProps['size']>, string> = {
  sm: 'h-7 w-7 text-xs',
  md: 'h-8 w-8 text-sm',
  lg: 'h-11 w-11 text-sm',
  xl: 'h-16 w-16 text-lg',
}

const COLORFUL_TONES = [
  'bg-brand-navy/10 text-brand-navy',
  'bg-brand-orange/10 text-brand-orange-strong',
  'bg-violet-100 text-violet-700',
  'bg-amber-100 text-amber-800',
  'bg-rose-100 text-rose-700',
  'bg-slate-100 text-slate-700',
]

function initialsFor(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) {
    return '?'
  }
  const first = parts[0] ?? ''
  if (parts.length === 1) {
    return first.slice(0, 2).toUpperCase()
  }
  const last = parts[parts.length - 1] ?? ''
  return `${first.charAt(0)}${last.charAt(0)}`.toUpperCase()
}

function toneFor(name: string): string {
  let hash = 0
  for (let index = 0; index < name.length; index += 1) {
    hash = (hash * 31 + name.charCodeAt(index)) >>> 0
  }
  return COLORFUL_TONES[hash % COLORFUL_TONES.length] ?? 'bg-brand-navy/10 text-brand-navy'
}

/** Initial- or photo-based avatar. The accessible name is always the full name. */
export function Avatar({ name, size = 'md', src, variant = 'default' }: AvatarProps) {
  if (src) {
    return (
      <span
        aria-hidden="true"
        className={`flex shrink-0 overflow-hidden rounded-full bg-surface-muted ${SIZE_CLASSES[size]}`}
      >
        <img src={src} alt="" className="h-full w-full object-cover" />
      </span>
    )
  }
  const initial = name.trim().charAt(0).toUpperCase() || '?'
  const content = variant === 'colorful' ? initialsFor(name) : initial
  const tone =
    variant === 'colorful' ? toneFor(name) : 'bg-brand-navy/10 text-brand-navy'
  return (
    <span
      aria-hidden="true"
      className={`flex shrink-0 items-center justify-center rounded-full font-semibold ${tone} ${SIZE_CLASSES[size]}`}
    >
      {content}
    </span>
  )
}
