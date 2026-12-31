import { useMemo, useState } from 'react'
import type { DataTableSort } from '../../components/ui/DataTable'

export interface TableStateOptions<T> {
  /** Text used for the search box. */
  searchText: (row: T) => string
  /** Comparable value for a sortable column key. */
  sortValue: (row: T, field: string) => string | number
  pageSize?: number
}

/**
 * Search, sort and pagination for the global-master tables.
 *
 * Master lists are small (hundreds of rows at most), so filtering and sorting
 * happen in the browser after one fetch. That keeps typing responsive and gives
 * every tab the same behaviour the design system requires.
 */
export function useTableState<T>(rows: T[] | undefined, options: TableStateOptions<T>) {
  const { searchText, sortValue, pageSize = 10 } = options
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(0)
  const [sort, setSort] = useState<{ field: string; direction: 'asc' | 'desc' } | null>(null)

  const filtered = useMemo(() => {
    const term = query.trim().toLowerCase()
    const source = rows ?? []
    return term ? source.filter((row) => searchText(row).toLowerCase().includes(term)) : source
  }, [rows, query, searchText])

  const sorted = useMemo(() => {
    if (!sort) {
      return filtered
    }
    const factor = sort.direction === 'asc' ? 1 : -1
    return [...filtered].sort((left, right) => {
      const a = sortValue(left, sort.field)
      const b = sortValue(right, sort.field)
      if (typeof a === 'number' && typeof b === 'number') {
        return (a - b) * factor
      }
      return String(a).localeCompare(String(b)) * factor
    })
  }, [filtered, sort, sortValue])

  const totalPages = Math.max(Math.ceil(sorted.length / pageSize), 1)
  const currentPage = Math.min(page, totalPages - 1)
  const pageRows = sorted.slice(currentPage * pageSize, currentPage * pageSize + pageSize)

  const dataTableSort: DataTableSort = {
    field: sort?.field ?? '',
    direction: sort?.direction ?? 'asc',
    onChange: (field) => {
      setPage(0)
      setSort((current) =>
        current?.field === field
          ? { field, direction: current.direction === 'asc' ? 'desc' : 'asc' }
          : { field, direction: 'asc' }
      )
    },
  }

  return {
    query,
    setQuery: (value: string) => {
      setQuery(value)
      setPage(0)
    },
    rows: pageRows,
    total: sorted.length,
    sort: dataTableSort,
    pagination: {
      page: currentPage,
      totalPages,
      totalElements: sorted.length,
      onPageChange: setPage,
    },
  }
}
