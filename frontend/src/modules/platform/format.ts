const IST_TIME_ZONE = 'Asia/Kolkata'

interface DateParts {
  day: string
  month: string
  year: string
  hour: string
  minute: string
}

function istParts(value: string | number | Date | null | undefined): DateParts | null {
  if (value === null || value === undefined || value === '') {
    return null
  }
  const date = value instanceof Date ? value : new Date(value)
  if (Number.isNaN(date.getTime())) {
    return null
  }
  const formatter = new Intl.DateTimeFormat('en-GB', {
    timeZone: IST_TIME_ZONE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  })
  const parts: Record<string, string> = {}
  for (const part of formatter.formatToParts(date)) {
    if (part.type !== 'literal') {
      parts[part.type] = part.value
    }
  }
  return {
    day: parts.day ?? '',
    month: parts.month ?? '',
    year: parts.year ?? '',
    hour: parts.hour ?? '',
    minute: parts.minute ?? '',
  }
}

/** Format a date as DD-MM-YYYY in India Standard Time. */
export function formatPlatformDate(value: string | number | Date | null | undefined): string {
  const parts = istParts(value)
  if (!parts) {
    return '—'
  }
  return `${parts.day}-${parts.month}-${parts.year}`
}

/** Format a timestamp as DD-MM-YYYY HH:mm IST (timezone label included). */
export function formatPlatformDateTime(value: string | number | Date | null | undefined): string {
  const parts = istParts(value)
  if (!parts) {
    return '—'
  }
  return `${parts.day}-${parts.month}-${parts.year} ${parts.hour}:${parts.minute} IST`
}
