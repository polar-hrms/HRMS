export interface SkeletonProps {
  className?: string
}

/** A single shimmering block. Compose or use the helpers below. */
export function Skeleton({ className = 'h-4 w-full' }: SkeletonProps) {
  return <div className={`animate-pulse rounded bg-surface-muted ${className}`} aria-hidden="true" />
}

export function SkeletonText({ lines = 3 }: { lines?: number }) {
  return (
    <div className="space-y-2" aria-hidden="true">
      {Array.from({ length: lines }).map((_, index) => (
        <Skeleton key={index} className={index === lines - 1 ? 'h-3 w-2/3' : 'h-3 w-full'} />
      ))}
    </div>
  )
}

export function SkeletonTable({ rows = 5, columns }: { rows?: number; columns: number }) {
  return (
    <div className="overflow-hidden rounded-xl border border-border-default bg-white" aria-busy="true">
      <table>
        <thead>
          <tr>
            {Array.from({ length: columns }).map((_, index) => (
              <th key={index} scope="col">
                <Skeleton className="h-3 w-20" />
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {Array.from({ length: rows }).map((_, row) => (
            <tr key={row}>
              {Array.from({ length: columns }).map((_, column) => (
                <td key={column}>
                  <Skeleton className="h-4 w-full" />
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      <span className="sr-only">Loading…</span>
    </div>
  )
}

/**
 * Route-level fallback shown while a lazily loaded page chunk arrives
 * (FE-009). Mirrors PageHeader + stat cards + a table so the shell does not
 * jump when the page renders.
 */
export function SkeletonPage() {
  return (
    <div className="space-y-4" aria-busy="true" role="status">
      <div className="space-y-2">
        <Skeleton className="h-7 w-56" />
        <Skeleton className="h-4 w-80" />
      </div>
      <SkeletonCards count={4} columns={4} />
      <SkeletonTable rows={5} columns={5} />
      <span className="sr-only">Loading page…</span>
    </div>
  )
}

export function SkeletonCards({
  count = 4,
  columns = 4,
}: {
  count?: number
  columns?: 2 | 3 | 4
}) {
  const grid =
    columns === 2
      ? 'sm:grid-cols-2'
      : columns === 3
        ? 'sm:grid-cols-2 lg:grid-cols-3'
        : 'sm:grid-cols-2 lg:grid-cols-4'
  return (
    <div className={`grid grid-cols-1 gap-3 ${grid}`} aria-busy="true">
      {Array.from({ length: count }).map((_, index) => (
        <div key={index} className="rounded-xl border border-border-default bg-white p-4 shadow-sm">
          <Skeleton className="h-3 w-24" />
          <Skeleton className="mt-3 h-7 w-12" />
        </div>
      ))}
      <span className="sr-only">Loading…</span>
    </div>
  )
}
