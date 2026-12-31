import { Building2 } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Card } from '../../../components/ui/Card'
import { EmptyState } from '../../../components/ui/EmptyState'
import type { DepartmentOverviewItem } from '../types'

/**
 * Department headcount overview. Bars scale to the largest department count
 * and the list is capped by the backend at six tenant departments. A single
 * brand-blue bar is used so length encodes size without implying status colors.
 */
export function DepartmentOverview({
  items,
  canViewDetails,
}: {
  items: DepartmentOverviewItem[] | null
  canViewDetails: boolean
}) {
  const max = Math.max(1, ...(items ?? []).map((item) => item.employeeCount))

  return (
    <Card className="flex h-full min-w-0 flex-col">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="flex items-start gap-2">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-50 text-indigo-600">
            <Building2 className="h-4 w-4" aria-hidden="true" />
          </span>
          <div className="min-w-0">
            <h2 className="text-base font-semibold text-text-primary">Department Overview</h2>
            {items && items.length > 0 && (
              <p className="mt-0.5 text-xs text-text-muted">
                {items.length === 6
                  ? 'Top 6 departments by headcount'
                  : 'Headcount by department'}
              </p>
            )}
          </div>
        </div>
        {canViewDetails && (
          <Link
            to="/dashboard/organization/departments"
            className="rounded-sm text-xs font-medium text-brand-blue hover:underline focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-blue"
          >
            View Details →
          </Link>
        )}
      </div>

      <div className="mt-4">
        {!items ? (
          <EmptyState title="Department overview is not available for your role." />
        ) : items.length === 0 ? (
          <EmptyState title="No departments yet." />
        ) : (
          <ul className="space-y-3">
            {items.map((item) => {
              const width = Math.max(4, Math.round((item.employeeCount / max) * 100))
              return (
                <li key={item.departmentId}>
                  <div className="flex items-baseline justify-between gap-2 text-xs">
                    <span
                      className="min-w-0 truncate font-medium text-text-primary"
                      title={item.departmentName}
                    >
                      {item.departmentName}
                    </span>
                    <span className="shrink-0 text-text-secondary">
                      <span className="font-semibold text-text-primary">{item.employeeCount}</span>{' '}
                      employee{item.employeeCount === 1 ? '' : 's'}
                    </span>
                  </div>
                  <div
                    className="mt-1 h-2 w-full overflow-hidden rounded-full bg-surface-muted"
                    aria-hidden="true"
                  >
                    <div
                      className="h-full rounded-full bg-brand-blue"
                      style={{ width: `${width}%` }}
                    />
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </div>
    </Card>
  )
}
