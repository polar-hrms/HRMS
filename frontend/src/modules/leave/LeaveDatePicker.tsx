import { useMemo, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { fetchCurrentPolicy, fetchHolidays } from '../attendance/api'
import { formatLeaveDate, todayIsoDate } from './format'

interface LeaveDatePickerProps {
  startDate?: string
  endDate?: string
  onPickStart: (date: string) => void
  onPickEnd: (date: string) => void
}

const WEEKDAY_LABELS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun']

function isoDate(year: number, monthIndex: number, day: number): string {
  return `${year}-${String(monthIndex + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`
}

function parseInitialMonth(startDate?: string): Date {
  const base = startDate ? new Date(`${startDate}T00:00:00`) : new Date()
  const usable = Number.isNaN(base.getTime()) ? new Date() : base
  return new Date(usable.getFullYear(), usable.getMonth(), 1)
}

export function LeaveDatePicker({
  startDate,
  endDate,
  onPickStart,
  onPickEnd,
}: LeaveDatePickerProps) {
  const [monthCursor, setMonthCursor] = useState(() => parseInitialMonth(startDate))
  const [pickTarget, setPickTarget] = useState<'start' | 'end'>('start')

  const year = monthCursor.getFullYear()
  const monthIndex = monthCursor.getMonth()
  const from = isoDate(year, monthIndex, 1)
  const to = isoDate(year, monthIndex, new Date(year, monthIndex + 1, 0).getDate())

  const holidaysQuery = useQuery({
    queryKey: ['leave-calendar-holidays', from, to],
    queryFn: () => fetchHolidays({ from, to }),
    retry: false,
  })
  const policyQuery = useQuery({
    queryKey: ['leave-calendar-policy'],
    queryFn: fetchCurrentPolicy,
    retry: false,
  })

  const holidayRows = holidaysQuery.data
  const holidayByDate = useMemo(() => {
    const map = new Map<string, string>()
    if (Array.isArray(holidayRows)) {
      holidayRows.forEach((holiday) =>
        map.set(holiday.holidayDate.slice(0, 10), holiday.holidayName)
      )
    }
    return map
  }, [holidayRows])
  const weeklyOffDays = Array.isArray(policyQuery.data?.weeklyOffDays)
    ? policyQuery.data.weeklyOffDays
    : [6, 7]

  const firstWeekday = (new Date(year, monthIndex, 1).getDay() + 6) % 7
  const daysInMonth = new Date(year, monthIndex + 1, 0).getDate()
  const totalCells = Math.ceil((firstWeekday + daysInMonth) / 7) * 7
  const today = todayIsoDate()
  const monthLabel = monthCursor.toLocaleString('en-IN', { month: 'long', year: 'numeric' })

  const pick = (date: string) => {
    if (pickTarget === 'start') {
      onPickStart(date)
    } else {
      onPickEnd(date)
    }
  }

  return (
    <div className="rounded-lg border border-border-default p-3 sm:col-span-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-1">
          <button
            type="button"
            aria-label="Previous month"
            onClick={() => setMonthCursor(new Date(year, monthIndex - 1, 1))}
            className="rounded px-2 py-1 text-sm text-text-secondary hover:bg-surface-muted"
          >
            ‹
          </button>
          <span className="min-w-36 text-center text-sm font-semibold text-text-primary">
            {monthLabel}
          </span>
          <button
            type="button"
            aria-label="Next month"
            onClick={() => setMonthCursor(new Date(year, monthIndex + 1, 1))}
            className="rounded px-2 py-1 text-sm text-text-secondary hover:bg-surface-muted"
          >
            ›
          </button>
        </div>
        <div className="flex items-center gap-1 text-xs" role="group" aria-label="Date to pick">
          <button
            type="button"
            aria-pressed={pickTarget === 'start'}
            onClick={() => setPickTarget('start')}
            className={`rounded px-2 py-1 font-medium ${
              pickTarget === 'start'
                ? 'bg-brand-blue text-white'
                : 'bg-surface-muted text-text-secondary'
            }`}
          >
            Start
          </button>
          <button
            type="button"
            aria-pressed={pickTarget === 'end'}
            onClick={() => setPickTarget('end')}
            className={`rounded px-2 py-1 font-medium ${
              pickTarget === 'end'
                ? 'bg-brand-blue text-white'
                : 'bg-surface-muted text-text-secondary'
            }`}
          >
            End
          </button>
        </div>
      </div>

      <div className="mt-2 flex flex-wrap gap-3 text-xs text-text-secondary">
        <span className="inline-flex items-center gap-1">
          <span className="h-2 w-2 rounded-full bg-red-500" /> Holiday
        </span>
        <span className="inline-flex items-center gap-1">
          <span className="h-2 w-2 rounded-full bg-amber-400" /> Weekly off
        </span>
      </div>

      <div className="mt-2 grid grid-cols-7 gap-1 text-center text-[11px] font-medium uppercase text-text-muted">
        {WEEKDAY_LABELS.map((label) => (
          <span key={label}>{label}</span>
        ))}
      </div>
      <div className="mt-1 grid grid-cols-7 gap-1">
        {Array.from({ length: totalCells }).map((_, index) => {
          const day = index - firstWeekday + 1
          if (day < 1 || day > daysInMonth) {
            return <span key={`blank-${index}`} aria-hidden="true" />
          }
          const date = isoDate(year, monthIndex, day)
          const holidayName = holidayByDate.get(date)
          const weekday = new Date(year, monthIndex, day).getDay()
          const isoWeekday = weekday === 0 ? 7 : weekday
          const isWeeklyOff = weeklyOffDays.includes(isoWeekday)
          const inRange =
            Boolean(startDate) &&
            Boolean(endDate) &&
            date >= (startDate ?? '') &&
            date <= (endDate ?? '')
          const isSelected = date === startDate || date === endDate
          const marker = holidayName
            ? `${holidayName} (Holiday)`
            : isWeeklyOff
              ? 'Weekly off'
              : ''
          const visiblePrefix = holidayName
            ? `${day} Holiday`
            : isWeeklyOff
              ? `${day} Weekly off`
              : `${day}`
          const label = marker
            ? `${visiblePrefix} — ${formatLeaveDate(date)} ${marker}`
            : `${visiblePrefix} — ${formatLeaveDate(date)}`
          return (
            <button
              key={date}
              type="button"
              aria-label={label}
              aria-pressed={isSelected}
              title={label}
              onClick={() => pick(date)}
              className={`flex min-h-12 flex-col items-center justify-center rounded border px-1 py-1 text-xs transition-colors ${
                holidayName
                  ? 'border-red-200 bg-red-50 text-red-800 hover:bg-red-100'
                  : isWeeklyOff
                    ? 'border-amber-200 bg-amber-50 text-amber-800 hover:bg-amber-100'
                    : 'border-transparent text-text-primary hover:bg-surface-muted'
              } ${inRange ? 'ring-1 ring-brand-blue/40' : ''} ${
                isSelected ? 'ring-2 ring-brand-blue' : ''
              } ${date === today ? 'font-bold' : ''}`}
            >
              <span>{day}</span>{' '}
              {holidayName && <span className="w-full truncate text-[9px]">Holiday</span>}
              {!holidayName && isWeeklyOff && (
                <span className="w-full truncate text-[9px]">Weekly off</span>
              )}
            </button>
          )
        })}
      </div>
    </div>
  )
}
