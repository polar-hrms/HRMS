import type { ReactNode } from 'react'
import { ArrowDown, ArrowUp, ChevronsUpDown } from 'lucide-react'
import { EmptyState, type EmptyStateProps } from './EmptyState'
import { ErrorState } from './ErrorState'
import { SkeletonTable } from './Skeleton'
import { Pagination } from '../Pagination'

export interface Column<T> {
  key: string
  header: string
  render: (row: T) => ReactNode
  sortable?: boolean
  align?: 'left' | 'right'
  width?: string
}

export interface DataTableSort {
  field: string
  direction: 'asc' | 'desc'
  onChange: (field: string) => void
}

export interface DataTablePagination {
  page: number
  totalPages: number
  totalElements: number
  onPageChange: (page: number) => void
}

export interface DataTableProps<T> {
  data: T[] | undefined
  columns: Column<T>[]
  rowKey: (row: T) => string
  loading?: boolean
  error?: unknown
  onRetry?: () => void
  empty?: Omit<EmptyStateProps, 'action'> & { action?: EmptyStateProps['action'] }
  pagination?: DataTablePagination
  sort?: DataTableSort
  onRowClick?: (row: T) => void
  caption?: string
}

/**
 * The single table implementation (FE-003): loading skeleton, empty state,
 * error state, sorting headers and pagination all live here, so every list
 * route behaves the same way.
 */
export function DataTable<T>({
  data,
  columns,
  rowKey,
  loading = false,
  error,
  onRetry,
  empty,
  pagination,
  sort,
  onRowClick,
  caption,
}: DataTableProps<T>) {
  if (loading) {
    return <SkeletonTable rows={6} columns={columns.length} />
  }

  if (error) {
    return <ErrorState error={error} onRetry={onRetry} fallback="Unable to load this list." />
  }

  if (!data || data.length === 0) {
    return (
      <EmptyState
        title={empty?.title ?? 'Nothing here yet'}
        description={empty?.description}
        icon={empty?.icon}
        action={empty?.action}
        tone={empty?.tone}
      />
    )
  }

  return (
    <div className="space-y-3">
      <div
        role="region"
        aria-label={caption ?? 'Data table'}
        tabIndex={0}
        className="overflow-x-auto rounded-xl border border-border-default bg-white shadow-sm"
      >
        <table>
          {caption && <caption className="sr-only">{caption}</caption>}
          <thead>
            <tr>
              {columns.map((column) => {
                const isSorted = sort?.field === column.key
                const ariaSort = isSorted
                  ? sort.direction === 'asc'
                    ? 'ascending'
                    : 'descending'
                  : undefined
                return (
                  <th
                    key={column.key}
                    scope="col"
                    aria-sort={ariaSort}
                    style={column.width ? { width: column.width } : undefined}
                    className={column.align === 'right' ? 'text-right' : undefined}
                  >
                    {column.sortable && sort ? (
                      <button
                        type="button"
                        onClick={() => sort.onChange(column.key)}
                        className="inline-flex items-center gap-1 font-semibold uppercase tracking-wide text-text-muted hover:text-text-primary"
                      >
                        {column.header}
                        {isSorted ? (
                          sort.direction === 'asc' ? (
                            <ArrowUp className="h-3.5 w-3.5" aria-hidden="true" />
                          ) : (
                            <ArrowDown className="h-3.5 w-3.5" aria-hidden="true" />
                          )
                        ) : (
                          <ChevronsUpDown className="h-3.5 w-3.5" aria-hidden="true" />
                        )}
                      </button>
                    ) : (
                      column.header
                    )}
                  </th>
                )
              })}
            </tr>
          </thead>
          <tbody>
            {data.map((row) => (
              <tr
                key={rowKey(row)}
                onClick={onRowClick ? () => onRowClick(row) : undefined}
                className={onRowClick ? 'cursor-pointer' : undefined}
              >
                {columns.map((column) => (
                  <td
                    key={column.key}
                    className={column.align === 'right' ? 'text-right' : undefined}
                  >
                    {column.render(row)}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {pagination && pagination.totalPages > 1 && <Pagination {...pagination} />}
    </div>
  )
}
