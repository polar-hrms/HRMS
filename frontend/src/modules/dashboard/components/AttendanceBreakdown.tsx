import {
  CalendarOff,
  CheckCircle2,
  Gift,
  HelpCircle,
  Home,
  Sun,
  Umbrella,
  UserCheck,
  XCircle,
  type LucideIcon,
} from 'lucide-react'
import type { AttendanceCounts } from '../types'

type CountKey = Exclude<keyof AttendanceCounts, 'date'>

const ITEMS: {
  key: CountKey
  label: string
  icon: LucideIcon
  iconClass: string
}[] = [
  {
    key: 'present',
    label: 'Present',
    icon: UserCheck,
    iconClass: 'bg-green-50 text-green-600',
  },
  {
    key: 'workFromHome',
    label: 'Work from Home',
    icon: Home,
    iconClass: 'bg-blue-50 text-blue-600',
  },
  {
    key: 'halfDays',
    label: 'Half Day',
    icon: Sun,
    iconClass: 'bg-amber-50 text-amber-600',
  },
  {
    key: 'absent',
    label: 'Absent',
    icon: XCircle,
    iconClass: 'bg-red-50 text-red-600',
  },
  {
    key: 'onLeave',
    label: 'On Leave',
    icon: Umbrella,
    iconClass: 'bg-blue-50 text-blue-600',
  },
  {
    key: 'weeklyOff',
    label: 'Weekly Off',
    icon: CalendarOff,
    iconClass: 'bg-slate-100 text-slate-600',
  },
  {
    key: 'holiday',
    label: 'Holiday',
    icon: Gift,
    iconClass: 'bg-violet-50 text-violet-600',
  },
  {
    key: 'notMarked',
    label: 'Not Marked',
    icon: HelpCircle,
    iconClass: 'bg-slate-100 text-slate-500',
  },
]

/**
 * One attendance presentation for the admin and manager dashboards
 * (DASH-001, DASH-002). Both screens render the same eight counts from the same
 * payload shape, so the documented parity holds by construction.
 */
export function AttendanceBreakdown({ counts }: { counts: AttendanceCounts }) {
  const marked =
    counts.present +
    counts.halfDays +
    counts.absent +
    counts.onLeave +
    counts.weeklyOff +
    counts.holiday
  const total = marked + counts.notMarked

  return (
    <div className="flex w-full min-w-0 flex-col gap-3 xl:flex-row xl:items-stretch">
      <div className="grid min-w-0 flex-1 grid-cols-2 gap-2 sm:grid-cols-4 xl:grid-cols-8">
        {ITEMS.map((item) => {
          const Icon = item.icon
          const helper =
            item.key === 'present'
              ? `includes ${counts.workFromHome} WFH`
              : item.key === 'workFromHome'
                ? 'subset of present'
                : null
          return (
            <div
              key={item.key}
              className="flex w-full min-w-0 items-center gap-1.5 rounded-lg border border-border-subtle bg-surface-bg/40 px-2 py-1.5"
            >
              <span
                className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-md ${item.iconClass}`}
                aria-hidden="true"
              >
                <Icon className="h-3.5 w-3.5" />
              </span>
              <div className="min-w-0">
                <p className="text-[11px] font-medium leading-tight text-text-secondary">
                  {item.label}
                </p>
                <p className="mt-0.5 text-[16px] font-semibold leading-none text-text-primary">
                  {counts[item.key]}
                </p>
                {helper && (
                  <p className="mt-0.5 text-[10px] leading-none text-text-muted">{helper}</p>
                )}
              </div>
            </div>
          )
        })}
      </div>
      <div className="flex shrink-0 items-center gap-2 rounded-lg border border-green-200 bg-green-50/60 px-2.5 py-1.5 xl:w-[132px]">
        <span
          className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-green-100 text-green-700"
          aria-hidden="true"
        >
          <CheckCircle2 className="h-4 w-4" />
        </span>
        <div className="min-w-0">
          <p className="text-[11px] font-semibold leading-tight text-text-primary">
            {marked} of {total} Accounted
          </p>
          <p className="text-[10px] leading-tight text-text-muted">
            {counts.notMarked} not marked
          </p>
        </div>
      </div>
    </div>
  )
}
