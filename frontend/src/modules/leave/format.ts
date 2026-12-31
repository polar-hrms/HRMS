import type { LeaveRequestStatus } from './types'

export const LEAVE_STATUS_LABELS: Record<LeaveRequestStatus, string> = {
  PENDING: 'Pending',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  CANCELLED: 'Cancelled',
}

export const LEAVE_STATUS_CLASSES: Record<LeaveRequestStatus, string> = {
  PENDING: 'bg-amber-100 text-amber-800',
  APPROVED: 'bg-green-100 text-green-800',
  REJECTED: 'bg-red-100 text-red-800',
  CANCELLED: 'bg-surface-muted text-text-secondary',
}

export function formatLeaveDate(value: string | null | undefined): string {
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

export function formatLeaveDateTime(value: string | null | undefined): string {
  if (!value) {
    return '-'
  }
  const parsed = new Date(value)
  if (Number.isNaN(parsed.getTime())) {
    return value
  }
  return parsed.toLocaleString('en-IN', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

export function formatDays(value: number | null | undefined): string {
  if (value === null || value === undefined) {
    return '-'
  }
  return Number(value).toFixed(2).replace(/\.00$/, '')
}

export function currentYear(): number {
  return new Date().getFullYear()
}

export function todayIsoDate(): string {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(
    now.getDate()
  ).padStart(2, '0')}`
}
