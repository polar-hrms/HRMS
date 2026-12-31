import { Button } from './ui/Button'

interface PaginationProps {
  page: number
  totalPages: number
  totalElements: number
  entityLabel?: string
  onPageChange: (page: number) => void
}

export function Pagination({
  page,
  totalPages,
  totalElements,
  entityLabel = 'records',
  onPageChange,
}: PaginationProps) {
  return (
    <div className="flex flex-col gap-3 text-sm text-text-secondary sm:flex-row sm:items-center sm:justify-between">
      <span>
        Page {page + 1} of {Math.max(totalPages, 1)} · {totalElements} {entityLabel}
      </span>
      <div className="flex gap-2">
        <Button
          type="button"
          variant="secondary"
          size="sm"
          onClick={() => onPageChange(Math.max(page - 1, 0))}
          disabled={page === 0}
        >
          Previous
        </Button>
        <Button
          type="button"
          variant="secondary"
          size="sm"
          onClick={() => onPageChange(page + 1)}
          disabled={page + 1 >= totalPages}
        >
          Next
        </Button>
      </div>
    </div>
  )
}
