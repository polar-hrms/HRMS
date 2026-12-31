export const DAY_OPTIONS = [
  { value: 1, label: 'Monday', short: 'Mon' },
  { value: 2, label: 'Tuesday', short: 'Tue' },
  { value: 3, label: 'Wednesday', short: 'Wed' },
  { value: 4, label: 'Thursday', short: 'Thu' },
  { value: 5, label: 'Friday', short: 'Fri' },
  { value: 6, label: 'Saturday', short: 'Sat' },
  { value: 7, label: 'Sunday', short: 'Sun' },
]

export function formatTime(value: string | null | undefined): string {
  if (!value) {
    return '-'
  }
  const [hourText, minuteText = '00'] = value.split(':')
  const hour = Number(hourText)
  if (Number.isNaN(hour)) {
    return value
  }
  const suffix = hour >= 12 ? 'PM' : 'AM'
  const displayHour = hour % 12 === 0 ? 12 : hour % 12
  return `${String(displayHour).padStart(2, '0')}:${minuteText} ${suffix}`
}

export function formatShiftWindow(shift: {
  startTime: string | null
  endTime: string | null
  isOvernight: boolean
}): string {
  if (!shift.startTime || !shift.endTime) {
    return '-'
  }
  const window = `${formatTime(shift.startTime)} - ${formatTime(shift.endTime)}`
  return shift.isOvernight ? `${window} (next day)` : window
}

export function formatDate(value: string | null | undefined): string {
  if (!value) {
    return '-'
  }
  const datePart = value.slice(0, 10)
  const [year, month, day] = datePart.split('-')
  if (!year || !month || !day) {
    return value
  }
  return `${day}-${month}-${year}`
}

export function formatDateTime(value: string | null | undefined): string {
  if (!value) {
    return '-'
  }
  const timePart = value.length >= 16 ? value.slice(11, 16) : ''
  return timePart ? `${formatDate(value)} ${formatTime(timePart)}` : formatDate(value)
}

export function todayIsoDate(): string {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}
