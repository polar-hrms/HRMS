import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { useAuth } from '../../auth/AuthContext'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { WorkLocation } from '../../types/org'
import { ActiveBadge } from '../../components/StatusBadge'
import { DataTable, type Column, type DataTableSort } from '../../components/ui/DataTable'
import { PageHeader } from '../../components/ui/PageHeader'
import { fetchShifts } from './api'
import { DAY_OPTIONS, formatShiftWindow } from './format'
import type { Shift } from './types'
import { Card } from '../../components/ui/Card'

function dayLabels(days: number[]): string {
  return days
    .map((day) => DAY_OPTIONS.find((option) => option.value === day)?.short)
    .filter((label): label is string => Boolean(label))
    .join(', ')
}

export function ShiftsPage() {
  const { user } = useAuth()
  const canWrite = user?.permissions.includes('SHIFT_WRITE') ?? false
  const canReadLocations =
    user?.permissions.includes('ORG_WORK_LOCATION_READ') ?? false
  const [search, setSearch] = useState('')
  const [query, setQuery] = useState('')
  const [activeFilter, setActiveFilter] = useState<'all' | 'true' | 'false'>('all')
  const [locationFilter, setLocationFilter] = useState('')
  const [page, setPage] = useState(0)
  const [sort, setSort] = useState<{ field: string; direction: 'asc' | 'desc' }>({
    field: 'name',
    direction: 'asc',
  })

  const workLocationsQuery = useQuery({
    queryKey: ['org-work-locations', 'shift-filter'],
    queryFn: async () => {
      const response = await api.get<PageResponse<WorkLocation>>('/org/work-locations', {
        params: { page: 0, size: 100 },
      })
      return response.data
    },
    enabled: canReadLocations,
  })

  const shiftsQuery = useQuery({
    queryKey: ['shifts', { query, activeFilter, locationFilter, page, sort }],
    queryFn: () =>
      fetchShifts({
        page,
        size: 20,
        q: query || undefined,
        active:
          activeFilter === 'all' ? undefined : activeFilter === 'true',
        applicableWorkLocationId: locationFilter || undefined,
        sort: sort.field,
        direction: sort.direction,
      }),
  })

  const handleSearch = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setPage(0)
    setQuery(search.trim())
  }

  const handleActiveFilter = (value: 'all' | 'true' | 'false') => {
    setActiveFilter(value)
    setPage(0)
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

  const columns: Column<Shift>[] = [
    {
      key: 'code',
      header: 'Code',
      sortable: true,
      render: (shift) => <span className="font-mono text-xs">{shift.shiftCode}</span>,
    },
    { key: 'name', header: 'Name', sortable: true, render: (shift) => shift.shiftName },
    {
      key: 'location',
      header: 'Location',
      render: (shift) => shift.applicableWorkLocationName ?? 'All locations',
    },
    {
      key: 'timing',
      header: 'Timing',
      render: (shift) => formatShiftWindow(shift),
    },
    {
      key: 'days',
      header: 'Working days',
      render: (shift) => dayLabels(shift.workingDays),
    },
    {
      key: 'weeklyOff',
      header: 'Weekly off',
      render: (shift) => shift.weeklyOffSummary || '-',
    },
    {
      key: 'status',
      header: 'Status',
      render: (shift) => <ActiveBadge active={shift.active} />,
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (shift) => (
        <Link
          to={`/dashboard/shifts/${shift.shiftId}`}
          className="text-brand-blue hover:underline"
        >
          View
        </Link>
      ),
    },
  ]

  return (
    <div className="space-y-4">
      <PageHeader
        title="Shifts"
        description="Define working hours and weekly patterns used for employee scheduling."
        actions={
          canWrite ? (
            <Link
              to="/dashboard/shifts/new"
              className="inline-flex items-center justify-center rounded-lg bg-brand-blue px-4 py-2 text-sm font-medium text-white hover:bg-brand-blue/90"
            >
              New shift
            </Link>
          ) : undefined
        }
      />

      <Card as="form"
        onSubmit={handleSearch}
        className="p-4 flex flex-col gap-3 sm:flex-row sm:items-end" padded={false}
      >
        <label className="block text-sm font-medium text-text-secondary flex-1">
          Search
          <input
            type="search"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            placeholder="Search by code or name"
            className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm focus:border-transparent focus:outline-none focus:ring-1 focus:ring-brand-blue"
          />
        </label>
        <label className="block text-sm font-medium text-text-secondary sm:w-44">
          Status
          <select
            value={activeFilter}
            onChange={(event) =>
              handleActiveFilter(event.target.value as 'all' | 'true' | 'false')
            }
            className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
          >
            <option value="all">All shifts</option>
            <option value="true">Active only</option>
            <option value="false">Inactive only</option>
          </select>
        </label>
        <label className="block text-sm font-medium text-text-secondary sm:w-52">
          Work location
          <select
            value={locationFilter}
            onChange={(event) => {
              setLocationFilter(event.target.value)
              setPage(0)
            }}
            disabled={!canReadLocations}
            className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
          >
            <option value="">All locations</option>
            {(workLocationsQuery.data?.content ?? []).map((location) => (
              <option key={location.workLocationId} value={location.workLocationId}>
                {location.workLocationName}
              </option>
            ))}
          </select>
        </label>
        <button
          type="submit"
          className="px-4 py-2 text-sm font-medium text-white bg-brand-blue rounded-lg hover:bg-brand-blue/90"
        >
          Apply
        </button>
      </Card>

      <DataTable
        data={shiftsQuery.data?.content}
        columns={columns}
        rowKey={(shift) => shift.shiftId}
        loading={shiftsQuery.isLoading}
        error={shiftsQuery.isError ? shiftsQuery.error : undefined}
        onRetry={() => shiftsQuery.refetch()}
        sort={sortProps}
        caption="Shifts"
        empty={{
          title: 'No shifts found.',
          description: 'Adjust the filters or create the first shift.',
          action: canWrite
            ? { label: 'Create the first shift', to: '/dashboard/shifts/new' }
            : undefined,
        }}
        pagination={
          shiftsQuery.data
            ? {
                page: shiftsQuery.data.page,
                totalPages: shiftsQuery.data.totalPages,
                totalElements: shiftsQuery.data.totalElements,
                onPageChange: setPage,
              }
            : undefined
        }
      />
    </div>
  )
}
