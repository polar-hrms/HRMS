import type { AttendanceStatus, RegularizationStatus } from './types'

export const STATUS_LABELS: Record<AttendanceStatus, string> = {
  PRESENT: 'Present',
  ABSENT: 'Absent',
  HALF_DAY: 'Half day',
  WEEKLY_OFF: 'Weekly off',
  HOLIDAY: 'Holiday',
  ON_LEAVE: 'On leave',
  WORK_FROM_HOME: 'Work from home',
  NOT_MARKED: 'Not marked',
}

export const STATUS_CLASSES: Record<AttendanceStatus, string> = {
  PRESENT: 'bg-green-100 text-green-800',
  ABSENT: 'bg-red-100 text-red-800',
  HALF_DAY: 'bg-amber-100 text-amber-800',
  WEEKLY_OFF: 'bg-surface-muted text-text-secondary',
  HOLIDAY: 'bg-blue-100 text-blue-800',
  ON_LEAVE: 'bg-purple-100 text-purple-800',
  WORK_FROM_HOME: 'bg-brand-navy/10 text-brand-navy',
  NOT_MARKED: 'bg-surface-muted text-text-secondary',
}

export const REGULARIZATION_STATUS_CLASSES: Record<RegularizationStatus, string> = {
  PENDING: 'bg-amber-100 text-amber-800',
  APPROVED: 'bg-green-100 text-green-800',
  REJECTED: 'bg-red-100 text-red-800',
  CANCELLED: 'bg-surface-muted text-text-secondary',
}

export function statusLabel(status: string): string {
  return STATUS_LABELS[status as AttendanceStatus] ?? status.replaceAll('_', ' ')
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
  const parsed = new Date(value)
  if (Number.isNaN(parsed.getTime())) {
    return value
  }
  const date = `${String(parsed.getDate()).padStart(2, '0')}-${String(
    parsed.getMonth() + 1
  ).padStart(2, '0')}-${parsed.getFullYear()}`
  const time = `${String(parsed.getHours()).padStart(2, '0')}:${String(
    parsed.getMinutes()
  ).padStart(2, '0')}`
  return `${date} ${time}`
}

export function formatTime(value: string | null | undefined): string {
  if (!value) {
    return '-'
  }
  const parsed = new Date(value)
  if (Number.isNaN(parsed.getTime())) {
    return value
  }
  return `${String(parsed.getHours()).padStart(2, '0')}:${String(
    parsed.getMinutes()
  ).padStart(2, '0')}`
}

export function formatMinutes(value: number | null | undefined): string {
  if (value === null || value === undefined) {
    return '-'
  }
  const hours = Math.floor(value / 60)
  const minutes = value % 60
  if (hours === 0) {
    return `${minutes}m`
  }
  return `${hours}h ${String(minutes).padStart(2, '0')}m`
}

export function todayIsoDate(): string {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(
    now.getDate()
  ).padStart(2, '0')}`
}

export function currentMonthValue(): string {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
}

export function monthRange(month: string): { from: string; to: string } {
  const [yearText, monthText] = month.split('-')
  const year = Number(yearText)
  const monthNumber = Number(monthText)
  const lastDay = new Date(year, monthNumber, 0).getDate()
  return {
    from: `${yearText}-${monthText}-01`,
    to: `${yearText}-${monthText}-${String(lastDay).padStart(2, '0')}`,
  }
}

export function yearRange(year: number): { from: string; to: string } {
  return { from: `${year}-01-01`, to: `${year}-12-31` }
}

export function toDateTimeInput(value: string | null): string {
  if (!value) {
    return ''
  }
  const parsed = new Date(value)
  if (Number.isNaN(parsed.getTime())) {
    return ''
  }
  return `${parsed.getFullYear()}-${String(parsed.getMonth() + 1).padStart(2, '0')}-${String(
    parsed.getDate()
  ).padStart(2, '0')}T${String(parsed.getHours()).padStart(2, '0')}:${String(
    parsed.getMinutes()
  ).padStart(2, '0')}`
}

export const MONTH_OPTIONS = [
  { value: 1, label: 'January' },
  { value: 2, label: 'February' },
  { value: 3, label: 'March' },
  { value: 4, label: 'April' },
  { value: 5, label: 'May' },
  { value: 6, label: 'June' },
  { value: 7, label: 'July' },
  { value: 8, label: 'August' },
  { value: 9, label: 'September' },
  { value: 10, label: 'October' },
  { value: 11, label: 'November' },
  { value: 12, label: 'December' },
]
