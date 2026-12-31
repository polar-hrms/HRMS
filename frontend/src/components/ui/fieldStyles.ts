const fieldBaseClasses =
  'w-full rounded-lg border px-3 py-2 text-sm text-text-primary placeholder:text-text-muted transition-shadow focus:border-transparent focus:outline-none focus:ring-2 focus:ring-brand-blue disabled:cursor-not-allowed disabled:bg-surface-muted disabled:text-text-muted'

export function fieldClasses(hasError = false) {
  return `${fieldBaseClasses} ${hasError ? 'border-red-300' : 'border-border-default'}`
}
