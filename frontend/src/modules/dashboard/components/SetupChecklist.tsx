import { useState } from 'react'
import { CheckCircle2, Circle, X } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Card } from '../../../components/ui/Card'
import type { SetupProgress } from '../types'
import { isSetupComplete, setupStorageKey } from './setupStorage'

const STEPS = [
  {
    key: 'employees',
    title: 'Add your first employees',
    description: 'Every module reports on employee records.',
    to: '/dashboard/employees/new',
  },
  {
    key: 'departments',
    title: 'Create departments',
    description: 'Group employees for reporting and approvals.',
    to: '/dashboard/organization/departments',
  },
  {
    key: 'designations',
    title: 'Add designations',
    description: 'Name the job titles employees hold.',
    to: '/dashboard/organization/designations',
  },
  {
    key: 'workLocations',
    title: 'Add a work location',
    description: 'Attendance and holidays can be scoped to a location.',
    to: '/dashboard/organization/work-locations',
  },
  {
    key: 'leaveTypes',
    title: 'Configure leave types',
    description: 'Define the leave employees can request.',
    to: '/dashboard/leave/types',
  },
  {
    key: 'shifts',
    title: 'Create a shift',
    description: 'Set working hours for attendance tracking.',
    to: '/dashboard/shifts/new',
  },
] as const

/**
 * DASH-005: a new tenant's first screen directs the next four actions instead
 * of showing six zeros. Dismissal is permanent per tenant and the card hides
 * itself once every step is complete.
 */
export function SetupChecklist({
  setup,
  tenantSlug,
}: {
  setup: SetupProgress
  tenantSlug?: string | null
}) {
  const [dismissed, setDismissed] = useState(
    () => window.localStorage.getItem(setupStorageKey(tenantSlug)) === '1'
  )

  if (dismissed || isSetupComplete(setup)) {
    return null
  }

  const dismiss = () => {
    window.localStorage.setItem(setupStorageKey(tenantSlug), '1')
    setDismissed(true)
  }

  return (
    <Card>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-base font-semibold text-text-primary">Set up your workspace</h2>
          <p className="mt-1 text-sm text-text-secondary">
            Six quick steps make the rest of the product useful. You can come back to any of
            them from the sidebar.
          </p>
        </div>
        <button
          type="button"
          onClick={dismiss}
          aria-label="Dismiss setup checklist"
          className="rounded-lg p-1 text-text-muted hover:bg-surface-muted hover:text-text-primary"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      </div>
      <ol className="mt-4 space-y-2">
        {STEPS.map((step) => {
          const done = setup[step.key] > 0
          return (
            <li key={step.key}>
              <Link
                to={step.to}
                className="flex items-start gap-3 rounded-lg border border-border-subtle p-3 hover:bg-surface-hover"
              >
                {done ? (
                  <CheckCircle2
                    className="mt-0.5 h-5 w-5 shrink-0 text-green-600"
                    aria-hidden="true"
                  />
                ) : (
                  <Circle
                    className="mt-0.5 h-5 w-5 shrink-0 text-text-muted"
                    aria-hidden="true"
                  />
                )}
                <span>
                  <span
                    className={`block text-sm font-medium ${
                      done ? 'text-text-muted line-through' : 'text-text-primary'
                    }`}
                  >
                    {step.title}
                  </span>
                  <span className="block text-xs text-text-secondary">
                    {done ? 'Done' : step.description}
                  </span>
                </span>
              </Link>
            </li>
          )
        })}
      </ol>
    </Card>
  )
}
