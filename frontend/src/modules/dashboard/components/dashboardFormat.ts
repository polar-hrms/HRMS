/**
 * Date/time helpers for the tenant administration dashboard. Every formatter
 * uses the tenant timezone supplied by the API so the welcome clock and
 * freshness stamp never depend on the browser's default zone.
 */

function safeZone(timezone?: string | null): string | undefined {
  if (!timezone) {
    return undefined
  }
  try {
    new Intl.DateTimeFormat('en-GB', { timeZone: timezone }).format(new Date())
    return timezone
  } catch {
    return undefined
  }
}

/** Time-appropriate greeting using the tenant's local hour. */
export function formatTenantGreeting(date: Date, timezone?: string | null): string {
  let hour = date.getHours()
  try {
    hour = Number(
      new Intl.DateTimeFormat('en-US', {
        hour: 'numeric',
        hourCycle: 'h23',
        timeZone: safeZone(timezone),
      }).format(date)
    )
  } catch {
    hour = date.getHours()
  }
  if (hour < 12) {
    return 'Good morning'
  }
  if (hour < 17) {
    return 'Good afternoon'
  }
  return 'Good evening'
}

export function formatTenantDate(date: Date, timezone?: string | null): string {
  return new Intl.DateTimeFormat('en-GB', {
    weekday: 'short',
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    timeZone: safeZone(timezone),
  }).format(date)
}

export function formatTenantClock(date: Date, timezone?: string | null): string {
  return new Intl.DateTimeFormat('en-US', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: true,
    timeZone: safeZone(timezone),
  })
    .format(date)
    .toUpperCase()
}

export function formatTenantClockSeconds(date: Date, timezone?: string | null): string {
  return new Intl.DateTimeFormat('en-US', {
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: true,
    timeZone: safeZone(timezone),
  })
    .format(date)
    .toUpperCase()
}

export function formatTenantDateTime(date: Date, timezone?: string | null): string {
  const parts = new Intl.DateTimeFormat('en-GB', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    timeZone: safeZone(timezone),
  }).formatToParts(date)
  const value = (type: Intl.DateTimeFormatPartTypes) =>
    parts.find((part) => part.type === type)?.value ?? ''
  return `${formatTenantClock(date, timezone)}, ${value('day')}-${value('month')}-${value('year')}`
}

/**
 * Timestamp for dashboard activity rows. Uses the tenant timezone and the
 * DD-MM-YYYY, 12-hour AM/PM convention from the design system.
 */
export function formatTenantTimestamp(
  value: string | null | undefined,
  timezone?: string | null
): string {
  if (!value) {
    return '-'
  }
  const parsed = new Date(value)
  if (Number.isNaN(parsed.getTime())) {
    return value
  }
  const parts = new Intl.DateTimeFormat('en-GB', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    timeZone: safeZone(timezone),
  }).formatToParts(parsed)
  const valueOf = (type: Intl.DateTimeFormatPartTypes) =>
    parts.find((part) => part.type === type)?.value ?? ''
  return `${valueOf('day')}-${valueOf('month')}-${valueOf('year')}, ${formatTenantClock(parsed, timezone)}`
}

/** `2026-12-01` → `Dec 2026` */
export function formatMonthLabel(isoMonth: string): string {
  const [year, month] = isoMonth.split('-').map(Number)
  if (!year || !month) {
    return isoMonth
  }
  return new Intl.DateTimeFormat('en-US', {
    month: 'short',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(new Date(Date.UTC(year, month - 1, 1)))
}

/** `2026-12-01` → `Dec` */
export function formatShortMonth(isoMonth: string): string {
  const [year, month] = isoMonth.split('-').map(Number)
  if (!year || !month) {
    return isoMonth
  }
  return new Intl.DateTimeFormat('en-US', {
    month: 'short',
    timeZone: 'UTC',
  }).format(new Date(Date.UTC(year, month - 1, 1)))
}

/** `2026-12-22` → `22 Dec 2026` */
export function formatDayMonthYear(isoDate: string): string {
  const [year, month, day] = isoDate.slice(0, 10).split('-').map(Number)
  if (!year || !month || !day) {
    return isoDate
  }
  return new Intl.DateTimeFormat('en-GB', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(new Date(Date.UTC(year, month - 1, day)))
}
