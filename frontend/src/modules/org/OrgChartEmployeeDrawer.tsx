import { useId, type ReactNode } from 'react'
import { isAxiosError } from 'axios'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { Lock, X } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { Avatar } from '../../components/ui/Avatar'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Drawer } from '../../components/ui/Drawer'
import { ErrorState } from '../../components/ui/ErrorState'
import { SkeletonText } from '../../components/ui/Skeleton'
import { fetchEmployee } from '../employees/api'
import type { OrgChartNode } from '../../types/org'
import { statusPresentation } from './orgChartUtils'

const EMPTY_VALUE = '—'

function display(value: string | null | undefined): string {
  return value && value.trim().length > 0 ? value : EMPTY_VALUE
}

function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="border-b border-border-subtle py-2.5 last:border-b-0">
      <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">
        {label}
      </dt>
      <dd className="mt-0.5 min-w-0 break-words text-sm text-text-primary">
        {children}
      </dd>
    </div>
  )
}

export interface OrgChartEmployeeDrawerProps {
  node: OrgChartNode | null
  managerName: string | null
  directReports: OrgChartNode[]
  onClose: () => void
}

export function OrgChartEmployeeDrawer({
  node,
  managerName,
  directReports,
  onClose,
}: OrgChartEmployeeDrawerProps) {
  const titleId = useId()
  const { user } = useAuth()
  const canViewProfile = user?.permissions.includes('EMPLOYEE_READ') ?? false
  const employeeId = node?.employeeId

  const detailQuery = useQuery({
    queryKey: ['employee', employeeId],
    queryFn: () => fetchEmployee(employeeId as string),
    enabled: Boolean(employeeId),
    retry: false,
  })

  const detail = detailQuery.data
  const errorStatus = isAxiosError(detailQuery.error)
    ? detailQuery.error.response?.status
    : undefined
  const forbidden = detailQuery.isError && errorStatus === 403
  const notFound = detailQuery.isError && errorStatus === 404
  const otherError = detailQuery.isError && !forbidden && !notFound
  const status = node ? statusPresentation(node.employmentStatus) : null

  return (
    <Drawer
      open={Boolean(node)}
      side="right"
      onClose={onClose}
      labelledBy={titleId}
      panelClassName="w-full max-w-md bg-surface-white"
    >
      <div className="flex shrink-0 items-start justify-between gap-3 border-b border-border-default px-4 py-4">
        <div className="flex min-w-0 items-center gap-3">
          <Avatar
            name={node?.fullName ?? ''}
            src={detail?.profilePhotoUrl}
            variant="colorful"
            size="xl"
          />
          <div className="min-w-0">
            <h2
              id={titleId}
              className="truncate text-base font-semibold text-text-primary"
            >
              {node?.fullName ?? 'Employee details'}
            </h2>
            {node && (
              <p className="mt-0.5 font-mono text-xs text-text-muted">
                {node.employeeCode}
              </p>
            )}
            {status && (
              <Badge tone={status.tone} className="mt-1.5">
                {status.label}
              </Badge>
            )}
          </div>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close employee details"
          className="shrink-0 rounded-lg p-1.5 text-text-muted transition-colors hover:bg-surface-muted hover:text-text-primary focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-blue"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      </div>

      <div className="flex-1 overflow-y-auto px-4 py-4">
        {node && (
          <div className="space-y-5">
            <section aria-label="Role and team">
              <h3 className="text-xs font-semibold uppercase tracking-wide text-text-muted">
                Role and team
              </h3>
              <dl className="mt-1">
                <Field label="Designation">
                  {display(detail?.designationName ?? node.designationName)}
                </Field>
                <Field label="Department">
                  {display(detail?.departmentName ?? node.departmentName)}
                </Field>
                <Field label="Reporting Manager">
                  {display(detail?.reportingManagerName ?? managerName)}
                </Field>
                <Field label="Team / Direct reports">
                  {directReports.length === 0 ? (
                    <span className="text-text-muted">{EMPTY_VALUE}</span>
                  ) : (
                    <div>
                      <p>
                        {directReports.length}{' '}
                        {directReports.length === 1
                          ? 'direct report'
                          : 'direct reports'}
                      </p>
                      <ul className="mt-1.5 flex flex-wrap gap-1.5">
                        {directReports.map((report) => (
                          <li
                            key={report.employeeId}
                            className="rounded-full border border-border-default bg-surface-bg px-2 py-0.5 text-xs text-text-secondary"
                          >
                            {report.fullName}
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}
                </Field>
              </dl>
            </section>

            <section aria-label="Contact and employment">
              <h3 className="text-xs font-semibold uppercase tracking-wide text-text-muted">
                Contact and employment
              </h3>
              {detailQuery.isLoading && (
                <div role="status" aria-busy="true" className="mt-3">
                  <SkeletonText lines={4} />
                  <span className="sr-only">Loading contact details…</span>
                </div>
              )}
              {forbidden && (
                <div
                  role="note"
                  className="mt-2 flex items-start gap-2 rounded-lg border border-border-default bg-surface-bg px-3 py-2 text-sm text-text-secondary"
                >
                  <Lock
                    className="mt-0.5 h-4 w-4 shrink-0 text-text-muted"
                    aria-hidden="true"
                  />
                  <span>
                    You do not have permission to view contact details.
                    Organization chart details are still available.
                  </span>
                </div>
              )}
              {notFound && (
                <div
                  role="status"
                  className="mt-2 rounded-lg border border-border-default bg-surface-bg px-3 py-2 text-sm text-text-secondary"
                >
                  Employee record was not found. Some details may be
                  unavailable.
                </div>
              )}
              {otherError && (
                <div className="mt-2">
                  <ErrorState
                    compact
                    error={detailQuery.error}
                    fallback="Unable to load contact details."
                    onRetry={() => detailQuery.refetch()}
                  />
                </div>
              )}
              {detail && (
                <dl className="mt-1">
                  <Field label="Official Email">
                    {display(detail.officialEmail)}
                  </Field>
                  <Field label="Contact Number">
                    {display(detail.contactNumber)}
                  </Field>
                  <Field label="Work Location">
                    {display(detail.workLocationName)}
                  </Field>
                  <Field label="Date of Joining">
                    {display(detail.dateOfJoining)}
                  </Field>
                </dl>
              )}
            </section>
          </div>
        )}
      </div>

      <div className="flex shrink-0 flex-wrap items-center justify-between gap-2 border-t border-border-default px-4 py-3">
        <Button variant="secondary" onClick={onClose}>
          Close
        </Button>
        {canViewProfile && node && (
          <Link
            to={`/dashboard/employees/${node.employeeId}`}
            className="inline-flex items-center justify-center rounded-lg bg-brand-blue px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-blue/90 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-blue focus-visible:ring-offset-2"
          >
            View full profile
          </Link>
        )}
      </div>
    </Drawer>
  )
}
