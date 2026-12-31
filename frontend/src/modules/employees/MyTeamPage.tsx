import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { RequirePermission } from '../../components/RequirePermission'
import { StatusBadge } from '../../components/StatusBadge'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { PageHeader } from '../../components/ui/PageHeader'
import type { EmployeeSummary } from '../../types/employee'
import { fetchMyTeam } from './api'

export function MyTeamPage() {
  const teamQuery = useQuery({
    queryKey: ['employees', 'me', 'team'],
    queryFn: fetchMyTeam,
    retry: false,
  })

  const columns: Column<EmployeeSummary>[] = [
    {
      key: 'employee',
      header: 'Employee',
      render: (employee) => (
        <div>
          <div className="font-medium text-text-primary">
            {[employee.firstName, employee.middleName, employee.lastName]
              .filter(Boolean)
              .join(' ')}
          </div>
          <div className="font-mono text-xs text-text-muted">
            {employee.employeeCode} · {employee.officialEmail}
          </div>
        </div>
      ),
    },
    {
      key: 'designation',
      header: 'Designation',
      render: (employee) => employee.designationName ?? '—',
    },
    {
      key: 'status',
      header: 'Status',
      render: (employee) => <StatusBadge status={employee.employmentStatus} />,
    },
    {
      key: 'actions',
      header: 'Actions',
      align: 'right',
      render: (employee) => (
        <Link
          to={`/dashboard/employees/${employee.employeeId}`}
          className="rounded-lg bg-brand-navy/5 px-2 py-1 text-xs font-medium text-brand-navy hover:bg-brand-navy/10"
        >
          View
        </Link>
      ),
    },
  ]

  return (
    <RequirePermission permission="EMPLOYEE_READ_TEAM">
      <div className="space-y-4">
        <PageHeader title="My Team" description="Employees who report directly to you." />

        <DataTable
          data={teamQuery.data}
          columns={columns}
          rowKey={(employee) => employee.employeeId}
          loading={teamQuery.isLoading}
          error={teamQuery.isError ? teamQuery.error : undefined}
          onRetry={() => teamQuery.refetch()}
          caption="Direct reports"
          empty={{ title: 'No direct reports.' }}
        />
      </div>
    </RequirePermission>
  )
}
