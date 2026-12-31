import { useMemo, useState } from 'react'
import { TrendingUp } from 'lucide-react'
import { Card } from '../../../components/ui/Card'
import { EmptyState } from '../../../components/ui/EmptyState'
import type { EmployeeTrendPoint } from '../types'
import { formatMonthLabel, formatShortMonth } from './dashboardFormat'

type RangeKey = '3M' | '6M' | '1Y'

const RANGES: { key: RangeKey; label: string; months: number }[] = [
  { key: '3M', label: '3M', months: 3 },
  { key: '6M', label: '6M', months: 6 },
  { key: '1Y', label: '1Y', months: 12 },
]

const CHART_WIDTH = 620
const CHART_HEIGHT = 220
const PADDING = { top: 14, right: 16, bottom: 30, left: 38 }

function niceMax(value: number): number {
  // Round up to a multiple of four so the four grid intervals are whole numbers.
  return Math.max(4, Math.ceil(value / 4) * 4)
}

/**
 * Workforce trend over the last twelve tenant-local months. Total is the
 * cumulative count of employees by joining month; Active is the subset whose
 * current employment status is ACTIVE (historical status transitions are not
 * stored). The range buttons slice that series. Dependency-free SVG with
 * hover/focus tooltips and a text alternative.
 */
export function EmployeeTrendChart({ points }: { points: EmployeeTrendPoint[] | null }) {
  const [range, setRange] = useState<RangeKey>('6M')
  const [activeIndex, setActiveIndex] = useState<number | null>(null)

  const visible = useMemo(() => {
    if (!points || points.length === 0) {
      return []
    }
    const months = RANGES.find((item) => item.key === range)?.months ?? 6
    return points.slice(-months)
  }, [points, range])

  const unavailable = points === null
  const empty =
    !points ||
    points.length === 0 ||
    points.every((point) => point.totalEmployees === 0 && point.activeEmployees === 0)

  const maxValue = niceMax(
    Math.max(1, ...visible.map((point) => Math.max(point.totalEmployees, point.activeEmployees)))
  )
  const plotWidth = CHART_WIDTH - PADDING.left - PADDING.right
  const plotHeight = CHART_HEIGHT - PADDING.top - PADDING.bottom
  const stepX = visible.length > 1 ? plotWidth / (visible.length - 1) : 0
  const xFor = (index: number) =>
    visible.length > 1 ? PADDING.left + index * stepX : PADDING.left + plotWidth / 2
  const yFor = (value: number) => PADDING.top + plotHeight - (value / maxValue) * plotHeight

  const totalPath = visible
    .map((point, index) => `${index === 0 ? 'M' : 'L'} ${xFor(index)} ${yFor(point.totalEmployees)}`)
    .join(' ')
  const activePath = visible
    .map((point, index) => `${index === 0 ? 'M' : 'L'} ${xFor(index)} ${yFor(point.activeEmployees)}`)
    .join(' ')
  const areaPath =
    visible.length > 0
      ? `${totalPath} L ${xFor(visible.length - 1)} ${PADDING.top + plotHeight} L ${xFor(0)} ${
          PADDING.top + plotHeight
        } Z`
      : ''

  const gridValues = [0, 0.25, 0.5, 0.75, 1].map((ratio) => Math.round(maxValue * ratio))
  const labelEvery = visible.length > 6 ? 2 : 1
  const active = activeIndex !== null ? visible[activeIndex] : null
  const summary = unavailable
    ? 'Employee trend is not available for your role.'
    : empty
      ? 'No workforce trend data yet.'
      : `Workforce trend by joining month for the last ${visible.length} months: ${visible
          .map(
            (point) =>
              `${formatMonthLabel(point.month)} ${point.totalEmployees} joined, ${point.activeEmployees} currently active`
          )
          .join('; ')}.`

  return (
    <Card className="flex h-full min-w-0 flex-col">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-brand-navy/10 text-brand-navy">
            <TrendingUp className="h-4 w-4" aria-hidden="true" />
          </span>
          <h2 className="text-base font-semibold text-text-primary">Employee Trend</h2>
        </div>
        {!unavailable && (
          <div
            className="flex items-center gap-1 rounded-lg bg-surface-muted p-0.5"
            role="group"
            aria-label="Employee trend date range"
          >
            {RANGES.map((item) => (
              <button
                key={item.key}
                type="button"
                aria-pressed={range === item.key}
                onClick={() => {
                  setRange(item.key)
                  setActiveIndex(null)
                }}
                className={`rounded-md px-2.5 py-1 text-xs font-medium transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy ${
                  range === item.key
                    ? 'bg-white text-brand-navy shadow-sm'
                    : 'text-text-secondary hover:text-text-primary'
                }`}
              >
                {item.label}
              </button>
            ))}
          </div>
        )}
      </div>

      {!unavailable && (
        <>
          <p className="mt-1 text-xs text-text-muted">
            Cumulative joined employees; Active shows current active status by joining month.
          </p>
          <div className="mt-2 flex flex-wrap items-center gap-4">
            <span className="flex items-center gap-1.5 text-xs text-text-secondary">
              <span className="h-2.5 w-2.5 rounded-full bg-brand-navy" aria-hidden="true" />
              Total joined
            </span>
            <span className="flex items-center gap-1.5 text-xs text-text-secondary">
              <span className="h-2.5 w-2.5 rounded-full bg-emerald-500" aria-hidden="true" />
              Active now
            </span>
          </div>
        </>
      )}

      <div className="relative mt-2 flex-1">
        {unavailable ? (
          <EmptyState title="Employee trend is not available for your role." />
        ) : empty ? (
          <EmptyState title="No workforce trend data yet." />
        ) : (
          <>
            <svg
              viewBox={`0 0 ${CHART_WIDTH} ${CHART_HEIGHT}`}
              className="h-auto w-full overflow-visible"
              role="group"
              aria-label="Employee trend chart"
            >
              {gridValues.map((value) => {
                const y = yFor(value)
                return (
                  <g key={value}>
                    <line
                      x1={PADDING.left}
                      x2={CHART_WIDTH - PADDING.right}
                      y1={y}
                      y2={y}
                      stroke="#E2E8F0"
                      strokeWidth="1"
                    />
                    <text
                      x={PADDING.left - 8}
                      y={y + 3}
                      textAnchor="end"
                      className="fill-slate-400 text-[10px]"
                    >
                      {value}
                    </text>
                  </g>
                )
              })}
              {areaPath && <path d={areaPath} fill="var(--brand-navy)" fillOpacity="0.08" />}
              <path
                d={totalPath}
                fill="none"
                stroke="var(--brand-navy)"
                strokeWidth="2.5"
                strokeLinecap="round"
                strokeLinejoin="round"
                strokeDasharray="6 4"
              />
              <path
                d={activePath}
                fill="none"
                stroke="#10B981"
                strokeWidth="2.5"
                strokeLinecap="round"
                strokeLinejoin="round"
              />
              {visible.map((point, index) => {
                const x = xFor(index)
                const isActive = activeIndex === index
                return (
                  <g key={point.month}>
                    <circle
                      cx={x}
                      cy={yFor(point.totalEmployees)}
                      r={isActive ? 5 : 3.5}
                      fill="var(--brand-navy)"
                      stroke="#fff"
                      strokeWidth="1.5"
                    />
                    <circle
                      cx={x}
                      cy={yFor(point.activeEmployees)}
                      r={isActive ? 5 : 3.5}
                      fill="#10B981"
                      stroke="#fff"
                      strokeWidth="1.5"
                    />
                    {index % labelEvery === 0 && (
                      <text
                        x={x}
                        y={CHART_HEIGHT - 8}
                        textAnchor="middle"
                        className="fill-slate-500 text-[10px]"
                      >
                        {visible.length <= 6
                          ? formatMonthLabel(point.month)
                          : formatShortMonth(point.month)}
                      </text>
                    )}
                    <rect
                      x={x - Math.max(stepX / 2, 12)}
                      y={PADDING.top}
                      width={Math.max(stepX, 24)}
                      height={plotHeight}
                      fill="transparent"
                      tabIndex={0}
                      role="img"
                      aria-label={`${formatMonthLabel(point.month)}: ${point.totalEmployees} joined, ${point.activeEmployees} currently active`}
                      onMouseEnter={() => setActiveIndex(index)}
                      onMouseLeave={() => setActiveIndex(null)}
                      onFocus={() => setActiveIndex(index)}
                      onBlur={() => setActiveIndex(null)}
                      className="cursor-pointer fill-transparent focus-visible:outline focus-visible:outline-2 focus-visible:outline-brand-navy"
                    />
                  </g>
                )
              })}
            </svg>
            {active && activeIndex !== null && (
              <div
                className="pointer-events-none absolute top-2 z-10 w-40 rounded-lg border border-border-default bg-white p-2.5 text-xs shadow-lg"
                style={{
                  left: `${Math.min(Math.max((xFor(activeIndex) / CHART_WIDTH) * 100, 18), 78)}%`,
                  transform: 'translateX(-50%)',
                }}
              >
                <p className="font-semibold text-text-primary">{formatMonthLabel(active.month)}</p>
                <p className="mt-1 flex items-center justify-between gap-3 text-text-secondary">
                  <span className="flex items-center gap-1.5">
                    <span className="h-2 w-2 rounded-full bg-brand-navy" aria-hidden="true" />
                    Total joined
                  </span>
                  <span className="font-semibold text-text-primary">{active.totalEmployees}</span>
                </p>
                <p className="mt-0.5 flex items-center justify-between gap-3 text-text-secondary">
                  <span className="flex items-center gap-1.5">
                    <span className="h-2 w-2 rounded-full bg-emerald-500" aria-hidden="true" />
                    Active now
                  </span>
                  <span className="font-semibold text-text-primary">{active.activeEmployees}</span>
                </p>
              </div>
            )}
            <p className="sr-only">{summary}</p>
          </>
        )}
      </div>
    </Card>
  )
}
