import { useEffect, useMemo, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { RefreshCw } from 'lucide-react'
import { api } from '../../services/api'
import { useAuth } from '../../auth/AuthContext'
import type { OrgChartNode } from '../../types/org'
import { RequirePermission } from '../../components/RequirePermission'
import { PageHeader } from '../../components/ui/PageHeader'
import { Card } from '../../components/ui/Card'
import { Button } from '../../components/ui/Button'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { SearchInput } from '../../components/ui/SearchInput'
import { Skeleton } from '../../components/ui/Skeleton'
import { OrgChartBranch } from './OrgChartTree'
import { OrgChartEmployeeDrawer } from './OrgChartEmployeeDrawer'
import {
  collapsibleParentIds,
  countNodes,
  filterTree,
  indexTree,
} from './orgChartUtils'

const STATUS_LEGEND = [
  { label: 'Active', dot: 'bg-green-500' },
  { label: 'On notice', dot: 'bg-amber-500' },
  { label: 'Inactive', dot: 'bg-slate-400' },
  { label: 'Terminated', dot: 'bg-red-500' },
]

export function OrgChartPage() {
  const { user } = useAuth()
  const canRead = user?.permissions.includes('ORG_CHART_READ') ?? false
  const [collapsed, setCollapsed] = useState<Record<string, boolean>>({})
  const [search, setSearch] = useState('')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const scrollRef = useRef<HTMLDivElement>(null)

  const chartQuery = useQuery({
    queryKey: ['org-chart'],
    queryFn: async () => {
      const response = await api.get<OrgChartNode[]>('/org/chart')
      return response.data
    },
    enabled: canRead,
  })

  const roots = useMemo(() => chartQuery.data ?? [], [chartQuery.data])
  const index = useMemo(() => indexTree(roots, search), [roots, search])
  const filtered = useMemo(() => filterTree(roots, search), [roots, search])
  const searching = search.trim().length > 0
  const totalCount = useMemo(() => countNodes(roots), [roots])
  const visibleCount = useMemo(() => countNodes(filtered), [filtered])

  const selectedNode = selectedId ? (index.byId.get(selectedId) ?? null) : null
  const managerName = selectedNode
    ? (index.parentById.get(selectedNode.employeeId)?.fullName ?? null)
    : null
  const directReports = selectedNode?.children ?? []

  useEffect(() => {
    if (!chartQuery.data || !scrollRef.current) {
      return
    }
    const element = scrollRef.current
    const overflow = element.scrollWidth - element.clientWidth
    if (overflow > 0) {
      element.scrollLeft = overflow / 2
    }
  }, [chartQuery.data, search])

  const toggle = (employeeId: string) => {
    setCollapsed((current) => ({ ...current, [employeeId]: !current[employeeId] }))
  }

  const expandAll = () => setCollapsed({})
  const collapseAll = () => setCollapsed(collapsibleParentIds(roots))

  const statusMessage = searching
    ? `Showing results for “${search.trim()}” · ${visibleCount} of ${totalCount} employees, including the reporting line to each match.`
    : 'Use the expand or collapse controls to explore reporting lines. Select a card to view employee details.'

  return (
    <RequirePermission permission="ORG_CHART_READ">
      <div className="min-w-0 space-y-4">
        <PageHeader
          title="Organization Chart"
          description="Explore the reporting hierarchy. Select any employee to view their details."
          meta={chartQuery.data ? `${totalCount} employees in the chart` : undefined}
          actions={
            <Button
              variant="secondary"
              onClick={() => chartQuery.refetch()}
              loading={chartQuery.isFetching}
            >
              <RefreshCw className="mr-1.5 h-4 w-4" aria-hidden="true" />
              Refresh
            </Button>
          }
        />

        {chartQuery.isLoading && (
          <Card padded={false} className="p-4" role="status" aria-busy="true">
            <div className="flex flex-col items-center gap-4">
              <Skeleton className="h-32 w-52 rounded-xl" />
              <div className="flex flex-wrap justify-center gap-4 sm:gap-4">
                <Skeleton className="h-36 w-44 rounded-xl" />
                <Skeleton className="h-36 w-44 rounded-xl" />
                <Skeleton className="h-36 w-44 rounded-xl" />
              </div>
              <span className="sr-only">Loading organization chart…</span>
            </div>
          </Card>
        )}

        {chartQuery.isError && (
          <Card className="p-4" padded={false}>
            <ErrorState
              error={chartQuery.error}
              fallback="Unable to load the organization chart. Try again in a moment."
              onRetry={() => chartQuery.refetch()}
            />
          </Card>
        )}

        {chartQuery.data && chartQuery.data.length === 0 && (
          <Card className="p-4" padded={false}>
            <EmptyState
              title="No reporting lines yet"
              description="Assign a reporting manager to employees and the chart will build itself."
            />
          </Card>
        )}

        {chartQuery.data && chartQuery.data.length > 0 && (
          <>
            <Card className="p-4" padded={false}>
              <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
                <div className="w-full lg:max-w-xs">
                  <SearchInput
                    label="Search the organization chart"
                    placeholder="Search name or employee code"
                    value={search}
                    onChange={setSearch}
                    delay={0}
                  />
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <Button variant="secondary" size="sm" onClick={expandAll}>
                    Expand all
                  </Button>
                  <Button variant="secondary" size="sm" onClick={collapseAll}>
                    Collapse all
                  </Button>
                </div>
              </div>

              <div className="mt-3 flex flex-col gap-2 border-t border-border-subtle pt-3 sm:flex-row sm:items-center sm:justify-between">
                <div className="flex flex-wrap items-center gap-2">
                  <p
                    className="text-xs text-text-muted"
                    aria-live="polite"
                  >
                    {statusMessage}
                  </p>
                  {searching && (
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() => setSearch('')}
                    >
                      Reset search
                    </Button>
                  )}
                </div>
                <div
                  className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-text-muted"
                  aria-label="Employment status legend"
                  role="note"
                >
                  <span className="font-medium text-text-secondary">Status:</span>
                  {STATUS_LEGEND.map((item) => (
                    <span key={item.label} className="inline-flex items-center gap-1.5">
                      <span
                        aria-hidden="true"
                        className={`h-2 w-2 rounded-full ${item.dot}`}
                      />
                      {item.label}
                    </span>
                  ))}
                </div>
              </div>
            </Card>

            {filtered.length === 0 ? (
              <Card className="p-4" padded={false}>
                <EmptyState
                  title="No matching employees"
                  description={`Nobody in the chart matches “${search.trim()}”. Try a different name or employee code.`}
                />
              </Card>
            ) : (
              <Card padded={false} className="overflow-hidden">
                <div
                  ref={scrollRef}
                  className="overflow-x-auto overscroll-x-contain"
                  role="region"
                  aria-label="Organization chart"
                >
                  <div className="flex w-max min-w-full justify-center px-4 py-8 sm:px-8">
                    <ul
                      className="flex items-start justify-center gap-8 sm:gap-12"
                      aria-label="Organization reporting tree"
                    >
                      {filtered.map((root) => (
                        <OrgChartBranch
                          key={root.employeeId}
                          node={root}
                          collapsed={collapsed}
                          forceExpanded={searching}
                          matchedIds={index.matchIds}
                          onToggle={toggle}
                          onSelect={setSelectedId}
                          depth={0}
                        />
                      ))}
                    </ul>
                  </div>
                </div>
              </Card>
            )}
          </>
        )}

        <OrgChartEmployeeDrawer
          node={selectedNode}
          managerName={managerName}
          directReports={directReports}
          onClose={() => setSelectedId(null)}
        />
      </div>
    </RequirePermission>
  )
}
