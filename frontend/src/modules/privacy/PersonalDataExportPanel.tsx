import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Download, FileArchive, FileText } from 'lucide-react'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState } from '../../components/ui/ErrorState'
import { useToast } from '../../components/ui/toastContext'
import {
  createEmployeeDataExport,
  createSelfDataExport,
  downloadDataExport,
  listEmployeeDataExports,
  listSelfDataExports,
} from './privacyApi'

function formatDateTime(value: string) {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return value
  }
  return date.toLocaleString(undefined, {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

function triggerBlobDownload(blob: Blob, fileName: string) {
  const objectUrl = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = objectUrl
  anchor.download = fileName
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  URL.revokeObjectURL(objectUrl)
}

export function PersonalDataExportPanel({ employeeId }: { employeeId?: string }) {
  const { push } = useToast()
  const queryClient = useQueryClient()
  const isSelf = !employeeId
  const queryKey = ['personal-data-export', employeeId ?? 'self']

  const exportsQuery = useQuery({
    queryKey,
    queryFn: async () =>
      isSelf
        ? listSelfDataExports()
        : listEmployeeDataExports(employeeId as string),
    retry: false,
  })

  const createMutation = useMutation({
    mutationFn: async () =>
      isSelf
        ? createSelfDataExport('JSON')
        : createEmployeeDataExport(employeeId as string, 'JSON'),
    onSuccess: () => {
      push({
        tone: 'success',
        title: 'Export package ready',
        description: 'The package expires after 24 hours. Download it from the list.',
      })
      void queryClient.invalidateQueries({ queryKey })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to create export',
        description: apiErrorMessage(error, 'Unable to create the personal data export.'),
      })
    },
  })

  const downloadMutation = useMutation({
    mutationFn: async ({
      url,
      format,
    }: {
      url: string
      format: 'JSON' | 'CSV'
    }) => {
      const blob = await downloadDataExport(url, format)
      triggerBlobDownload(blob, `personal-data-export.${format.toLowerCase()}`)
    },
    onSuccess: () => {
      push({
        tone: 'success',
        title: 'Download started',
        description: 'The download was audited.',
      })
      void queryClient.invalidateQueries({ queryKey })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Download failed',
        description: apiErrorMessage(error, 'Unable to download the export package.'),
      })
    },
  })

  const exports = exportsQuery.data ?? []

  return (
    <Card>
      <CardHeader
        title="Personal data export"
        description={
          isSelf
            ? 'Download a copy of your personal data, consent history and audit references.'
            : 'Generate a permission-filtered personal data package for this employee.'
        }
        action={
          <Button
            onClick={() => createMutation.mutate()}
            loading={createMutation.isPending}
            data-testid="create-data-export"
          >
            <FileArchive className="h-4 w-4" aria-hidden="true" />
            Export personal data
          </Button>
        }
      />
      <div className="space-y-3 px-5 pb-5">
        {exportsQuery.isLoading && <p className="text-sm text-text-muted">Loading exports…</p>}
        {exportsQuery.isError && (
          <ErrorState
            error={exportsQuery.error}
            onRetry={() => {
              void exportsQuery.refetch()
            }}
          />
        )}
        {!exportsQuery.isLoading && !exportsQuery.isError && exports.length === 0 && (
          <p className="text-sm text-text-muted">
            No export packages yet. Sensitive identifiers are always masked; packages expire
            after 24 hours.
          </p>
        )}
        {exports.length > 0 && (
          <ul className="space-y-2">
            {exports.map((item) => (
              <li
                key={item.requestId}
                className="flex flex-col gap-2 rounded-lg border border-border-default p-3 sm:flex-row sm:items-center sm:justify-between"
              >
                <div>
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="text-sm font-medium text-text-primary">
                      {formatDateTime(item.generatedAt)}
                    </span>
                    <Badge tone={item.expired ? 'warning' : 'success'}>
                      {item.expired ? 'Expired' : item.status}
                    </Badge>
                    <Badge tone="neutral">{item.format}</Badge>
                  </div>
                  <p className="mt-1 text-xs text-text-muted">
                    Expires {formatDateTime(item.expiresAt)} · {item.downloadCount} download
                    {item.downloadCount === 1 ? '' : 's'}
                  </p>
                </div>
                <div className="flex flex-wrap gap-2">
                  <Button
                    size="sm"
                    variant="secondary"
                    disabled={item.expired || downloadMutation.isPending}
                    onClick={() =>
                      downloadMutation.mutate({ url: item.downloadUrl, format: 'JSON' })
                    }
                    data-testid={`download-export-json-${item.requestId}`}
                  >
                    <Download className="h-3.5 w-3.5" aria-hidden="true" />
                    JSON
                  </Button>
                  <Button
                    size="sm"
                    variant="secondary"
                    disabled={item.expired || downloadMutation.isPending}
                    onClick={() =>
                      downloadMutation.mutate({ url: item.downloadUrl, format: 'CSV' })
                    }
                    data-testid={`download-export-csv-${item.requestId}`}
                  >
                    <FileText className="h-3.5 w-3.5" aria-hidden="true" />
                    CSV
                  </Button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>
    </Card>
  )
}
