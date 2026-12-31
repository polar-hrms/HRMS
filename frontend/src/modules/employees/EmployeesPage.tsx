import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../services/api'
import { useAuth } from '../../auth/AuthContext'
import { RequirePermission } from '../../components/RequirePermission'
import { StatusBadge } from '../../components/StatusBadge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DataTable, type Column, type DataTableSort } from '../../components/ui/DataTable'
import { Avatar } from '../../components/ui/Avatar'
import { PageHeader } from '../../components/ui/PageHeader'
import type { PageResponse } from '../../types/auth'
import type { Department } from '../../types/org'
import {
  EMPLOYMENT_STATUSES,
  type EmployeeBulkUpdateResponse,
  type EmployeeListParams,
  type EmployeeSummary,
} from '../../types/employee'
import { fetchEmployees } from './api'
import { useCodeSetLabel } from '../platform/codeSetApi'

const PAGE_SIZE = 10

const EMPLOYMENT_STATUS_FALLBACK: Record<string, string> = {
  ACTIVE: 'Active',
  INACTIVE: 'Inactive',
  ON_NOTICE: 'On notice',
  TERMINATED: 'Terminated',
}

export function EmployeesPage() {
  const { user } = useAuth()
  const resolveEmploymentStatusLabel = useCodeSetLabel('EMPLOYMENT_STATUS')
  const employmentStatusLabel = (status: string) =>
    resolveEmploymentStatusLabel(
      status,
      EMPLOYMENT_STATUS_FALLBACK[status] ?? status.replaceAll('_', ' ').toLowerCase(),
    )
  const canWrite = user?.permissions.includes('EMPLOYEE_WRITE') ?? false
  const queryClient = useQueryClient()

  const [selectedIds, setSelectedIds] = useState<string[]>([])
  const [bulkField, setBulkField] = useState<
    'departmentId' | 'workLocationId' | 'employeeCategoryId'
  >('departmentId')
  const [bulkValue, setBulkValue] = useState('')
  const [bulkBusy, setBulkBusy] = useState(false)
  const [bulkMessage, setBulkMessage] = useState<string | null>(null)
  const [bulkError, setBulkError] = useState<string | null>(null)
  const [page, setPage] = useState(0)
  const [search, setSearch] = useState('')
  const [appliedSearch, setAppliedSearch] = useState('')
  const [departmentId, setDepartmentId] = useState('')
  const [employmentStatus, setEmploymentStatus] = useState('')
  const [sort, setSort] = useState<{ field: string; direction: 'asc' | 'desc' }>({
    field: 'name',
    direction: 'asc',
  })

  const departmentsQuery = useQuery({
    queryKey: ['org-departments', 'employee-filter'],
    queryFn: async () => {
      const response = await api.get<PageResponse<Department>>('/org/departments', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
  })

  const params: EmployeeListParams = {
    page,
    size: PAGE_SIZE,
    q: appliedSearch || undefined,
    departmentId: departmentId || undefined,
    employmentStatus: employmentStatus || undefined,
    sort: sort.field,
    direction: sort.direction,
  }

  const employeesQuery = useQuery({
    queryKey: ['employees', params],
    queryFn: () => fetchEmployees(params),
  })

  const workLocationsQuery = useQuery({
    queryKey: ['org-work-locations', 'employee-bulk'],
    enabled: canWrite && selectedIds.length > 0 && bulkField === 'workLocationId',
    queryFn: async () => {
      const response = await api.get<PageResponse<{
        workLocationId: string
        workLocationCode: string
        workLocationName: string
      }>>('/org/work-locations', { params: { page: 0, size: 100 } })
      return response.data
    },
  })

  const categoriesQuery = useQuery({
    queryKey: ['org-employee-categories', 'employee-bulk'],
    enabled: canWrite && selectedIds.length > 0 && bulkField === 'employeeCategoryId',
    queryFn: async () => {
      const response = await api.get<
        Array<{ employeeCategoryId: string; categoryCode: string; categoryName: string }>
      >('/org/employee-categories')
      return response.data
    },
  })

  function toggleSelected(employeeId: string, checked: boolean) {
    setSelectedIds((current) =>
      checked
        ? current.includes(employeeId)
          ? current
          : [...current, employeeId]
        : current.filter((id) => id !== employeeId)
    )
    setBulkMessage(null)
    setBulkError(null)
  }

  async function applyBulkUpdate() {
    if (!bulkValue) {
      setBulkError('Choose a value for the selected employees.')
      return
    }
    setBulkBusy(true)
    setBulkError(null)
    setBulkMessage(null)
    try {
      const response = await api.post<EmployeeBulkUpdateResponse>(
        '/employees/bulk-update',
        { employeeIds: selectedIds, [bulkField]: bulkValue }
      )
      setBulkMessage(
        `${response.data.updated} employee(s) updated; ${response.data.failed} failed.`
      )
      setSelectedIds([])
      setBulkValue('')
      await queryClient.invalidateQueries({ queryKey: ['employees'] })
    } catch {
      setBulkError('Unable to update the selected employees.')
    } finally {
      setBulkBusy(false)
    }
  }

  const sortProps: DataTableSort = {
    field: sort.field,
    direction: sort.direction,
    onChange: (field) => {
      setSort((current) =>
        current.field === field
          ? { field, direction: current.direction === 'asc' ? 'desc' : 'asc' }
          : { field, direction: 'asc' }
      )
      setPage(0)
    },
  }

  const columns: Column<EmployeeSummary>[] = [
    ...(canWrite
      ? [
          {
            key: 'select',
            header: 'Select',
            render: (employee: EmployeeSummary) => (
              <input
                type="checkbox"
                aria-label={`Select ${employee.firstName} ${employee.lastName}`}
                checked={selectedIds.includes(employee.employeeId)}
                onChange={(event) =>
                  toggleSelected(employee.employeeId, event.target.checked)
                }
              />
            ),
          } as Column<EmployeeSummary>,
        ]
      : []),
    {
      key: 'name',
      header: 'Employee',
      sortable: true,
      render: (employee) => (
        <div className="flex items-center gap-3">
          <Avatar
            name={[employee.firstName, employee.middleName, employee.lastName]
              .filter(Boolean)
              .join(' ')}
            src={employee.profilePhotoUrl}
            variant="colorful"
          />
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
        </div>
      ),
    },
    {
      key: 'department',
      header: 'Department',
      sortable: true,
      render: (employee) => employee.departmentName ?? '—',
    },
    {
      key: 'designation',
      header: 'Designation',
      sortable: true,
      render: (employee) => employee.designationName ?? '—',
    },
    {
      key: 'status',
      header: 'Status',
      sortable: true,
      render: (employee) => (
        <StatusBadge
          status={employee.employmentStatus}
          label={employmentStatusLabel(employee.employmentStatus)}
        />
      ),
    },
    {
      key: 'joiningDate',
      header: 'Joined',
      sortable: true,
      render: (employee) => (
        <span className="whitespace-nowrap">
          {new Date(employee.dateOfJoining).toLocaleDateString()}
        </span>
      ),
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
    <RequirePermission permission="EMPLOYEE_READ">
      <div className="space-y-4">
        <PageHeader
          title="Employees"
          description="Directory of everyone employed in this tenant."
          actions={
            canWrite ? (
              <>
                <Link
                  to="/dashboard/employees/import"
                  className="inline-flex items-center justify-center rounded-lg border border-border-default bg-white px-4 py-2 text-sm font-medium text-text-primary transition-colors hover:bg-surface-hover"
                >
                  Import employees
                </Link>
                <Link
                  to="/dashboard/employees/new"
                  className="inline-flex items-center justify-center rounded-lg bg-brand-navy px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-brand-navy/90"
                >
                  New employee
                </Link>
              </>
            ) : undefined
          }
        />

        <Card as="form" padded={false} className="p-4">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
            <div className="flex-1">
              <label
                htmlFor="employee-search"
                className="block text-sm font-medium text-text-secondary"
              >
                Search employees
              </label>
              <input
                id="employee-search"
                value={search}
                maxLength={150}
                placeholder="Name, code, or email"
                onChange={(event) => setSearch(event.target.value)}
                className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm focus:border-transparent focus:outline-none focus:ring-1 focus:ring-brand-navy"
              />
            </div>
            <div className="sm:w-52">
              <label
                htmlFor="employee-department-filter"
                className="block text-sm font-medium text-text-secondary"
              >
                Department
              </label>
              <select
                id="employee-department-filter"
                value={departmentId}
                onChange={(event) => {
                  setDepartmentId(event.target.value)
                  setPage(0)
                }}
                className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
              >
                <option value="">All departments</option>
                {departmentsQuery.data?.content.map((department) => (
                  <option key={department.departmentId} value={department.departmentId}>
                    {department.departmentName}
                  </option>
                ))}
              </select>
            </div>
            <div className="sm:w-44">
              <label
                htmlFor="employee-status-filter"
                className="block text-sm font-medium text-text-secondary"
              >
                Status
              </label>
              <select
                id="employee-status-filter"
                value={employmentStatus}
                onChange={(event) => {
                  setEmploymentStatus(event.target.value)
                  setPage(0)
                }}
                className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
              >
                <option value="">All statuses</option>
                {EMPLOYMENT_STATUSES.map((status) => (
                  <option key={status} value={status}>
                    {status.replaceAll('_', ' ')}
                  </option>
                ))}
              </select>
            </div>
            <Button
              type="submit"
              onClick={(event) => {
                event.preventDefault()
                setAppliedSearch(search.trim())
                setPage(0)
              }}
            >
              Search
            </Button>
          </div>
        </Card>

        {canWrite && selectedIds.length > 0 && (
          <Card className="space-y-3 p-4">
            <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
              <p className="text-sm font-medium text-text-primary">
                {selectedIds.length} employee(s) selected
              </p>
              <label className="text-sm text-text-secondary">
                Field
                <select
                  aria-label="Bulk update field"
                  value={bulkField}
                  onChange={(event) => {
                    setBulkField(
                      event.target.value as
                        | 'departmentId'
                        | 'workLocationId'
                        | 'employeeCategoryId'
                    )
                    setBulkValue('')
                  }}
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary"
                >
                  <option value="departmentId">Department</option>
                  <option value="workLocationId">Work location</option>
                  <option value="employeeCategoryId">Employee category</option>
                </select>
              </label>
              <label className="text-sm text-text-secondary">
                New value
                <select
                  aria-label="Bulk update value"
                  value={bulkValue}
                  onChange={(event) => setBulkValue(event.target.value)}
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary"
                >
                  <option value="">Choose a value</option>
                  {bulkField === 'departmentId' &&
                    departmentsQuery.data?.content.map((department) => (
                      <option key={department.departmentId} value={department.departmentId}>
                        {department.departmentName}
                      </option>
                    ))}
                  {bulkField === 'workLocationId' &&
                    workLocationsQuery.data?.content.map((location) => (
                      <option key={location.workLocationId} value={location.workLocationId}>
                        {location.workLocationName}
                      </option>
                    ))}
                  {bulkField === 'employeeCategoryId' &&
                    categoriesQuery.data?.map((category) => (
                      <option
                        key={category.employeeCategoryId}
                        value={category.employeeCategoryId}
                      >
                        {category.categoryName}
                      </option>
                    ))}
                </select>
              </label>
              <Button loading={bulkBusy} onClick={() => void applyBulkUpdate()}>
                Apply bulk update
              </Button>
            </div>
            {bulkMessage && <p className="text-sm text-green-700">{bulkMessage}</p>}
            {bulkError && (
              <p role="alert" className="text-sm text-red-700">
                {bulkError}
              </p>
            )}
          </Card>
        )}

        <DataTable
          data={employeesQuery.data?.content}
          columns={columns}
          rowKey={(employee) => employee.employeeId}
          loading={employeesQuery.isLoading}
          error={employeesQuery.isError ? employeesQuery.error : undefined}
          onRetry={() => employeesQuery.refetch()}
          sort={sortProps}
          caption="Employees"
          empty={{
            title: 'No employees found.',
            description: 'Adjust the filters or add the first employee.',
          }}
          pagination={
            employeesQuery.data
              ? {
                  page: employeesQuery.data.page,
                  totalPages: employeesQuery.data.totalPages,
                  totalElements: employeesQuery.data.totalElements,
                  onPageChange: setPage,
                }
              : undefined
          }
        />
      </div>
    </RequirePermission>
  )
}

export type { EmployeeSummary }
