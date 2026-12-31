import { useState, type ChangeEvent, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import type { EmployeeImportJob } from '../../types/employee'
import {
  downloadEmployeeImportErrors,
  downloadEmployeeImportTemplate,
  runEmployeeImport,
} from './api'

function saveBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  URL.revokeObjectURL(url)
}

export function EmployeeImportPage() {
  const [file, setFile] = useState<File | null>(null)
  const [mode, setMode] = useState<'VALIDATE_ONLY' | 'COMMIT'>('VALIDATE_ONLY')
  const [job, setJob] = useState<EmployeeImportJob | null>(null)
  const [error, setError] = useState<string | null>(null)

  const importMutation = useMutation({
    mutationFn: () => {
      if (!file) {
        return Promise.reject(new Error('Choose a CSV or XLSX file first.'))
      }
      return runEmployeeImport(file, mode)
    },
    onSuccess: (created) => {
      setError(null)
      setJob(created)
    },
    onError: (cause) => {
      setError(apiErrorMessage(cause, 'Unable to process the import file.'))
    },
  })

  const templateMutation = useMutation({
    mutationFn: (format: 'csv' | 'xlsx') => downloadEmployeeImportTemplate(format),
    onSuccess: (blob, format) => {
      saveBlob(blob, `employee-import-template.${format}`)
      setError(null)
    },
    onError: (cause) => {
      setError(apiErrorMessage(cause, 'Unable to download the template.'))
    },
  })

  const errorsMutation = useMutation({
    mutationFn: () => {
      if (!job) {
        return Promise.reject(new Error('No import result is selected.'))
      }
      return downloadEmployeeImportErrors(job.importJobId)
    },
    onSuccess: (blob) => {
      saveBlob(blob, 'employee-import-errors.csv')
      setError(null)
    },
    onError: (cause) => {
      setError(apiErrorMessage(cause, 'Unable to download the error report.'))
    },
  })

  function handleFile(event: ChangeEvent<HTMLInputElement>) {
    setFile(event.target.files?.[0] ?? null)
    setJob(null)
    setError(null)
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    importMutation.mutate()
  }

  return (
    <div className="space-y-4">
      <PageHeader
        title="Import employees"
        description="Upload a CSV or XLSX file to validate rows or create employees in bulk."
        actions={
          <Link
            to="/dashboard/employees"
            className="inline-flex items-center justify-center rounded-lg border border-border-default bg-white px-4 py-2 text-sm font-medium text-text-primary hover:bg-surface-hover"
          >
            Back to employees
          </Link>
        }
      />

      {error && (
        <p role="alert" className="text-sm text-red-700">
          {error}
        </p>
      )}

      <Card>
        <CardHeader
          title="Template and upload"
          description="Download the template, fill one employee per row, then validate before importing. A file can contain up to 2,000 rows."
        />
        <div className="mt-4 flex flex-wrap gap-2">
          <Button
            variant="secondary"
            loading={templateMutation.isPending}
            onClick={() => templateMutation.mutate('csv')}
          >
            Download CSV template
          </Button>
          <Button
            variant="secondary"
            loading={templateMutation.isPending}
            onClick={() => templateMutation.mutate('xlsx')}
          >
            Download XLSX template
          </Button>
        </div>
        <form className="mt-4 space-y-4" onSubmit={handleSubmit}>
          <div>
            <label
              htmlFor="employee-import-file"
              className="block text-sm font-medium text-text-secondary"
            >
              Employee file
            </label>
            <input
              id="employee-import-file"
              type="file"
              accept=".csv,.xlsx"
              onChange={handleFile}
              className="mt-1 block w-full text-sm text-text-primary"
            />
          </div>
          <div className="sm:w-64">
            <label
              htmlFor="employee-import-mode"
              className="block text-sm font-medium text-text-secondary"
            >
              Mode
            </label>
            <select
              id="employee-import-mode"
              value={mode}
              onChange={(event) =>
                setMode(event.target.value as 'VALIDATE_ONLY' | 'COMMIT')
              }
              className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm text-text-primary shadow-sm"
            >
              <option value="VALIDATE_ONLY">Validate only</option>
              <option value="COMMIT">Commit import</option>
            </select>
          </div>
          <Button type="submit" loading={importMutation.isPending} disabled={!file}>
            Run import
          </Button>
        </form>
      </Card>

      {job && (
        <Card>
          <CardHeader
            title="Import result"
            description={
              job.mode === 'VALIDATE_ONLY'
                ? 'Validation finished. No employees were created.'
                : 'Valid rows were imported. Invalid rows were skipped.'
            }
          />
          <dl className="mt-4 grid grid-cols-2 gap-3 text-sm sm:grid-cols-5">
            <div>
              <dt className="text-text-muted">Status</dt>
              <dd className="font-medium text-text-primary">{job.status}</dd>
            </div>
            <div>
              <dt className="text-text-muted">Total rows</dt>
              <dd className="font-medium text-text-primary">{job.totalRows}</dd>
            </div>
            <div>
              <dt className="text-text-muted">Valid rows</dt>
              <dd className="font-medium text-text-primary">{job.validRows}</dd>
            </div>
            <div>
              <dt className="text-text-muted">Invalid rows</dt>
              <dd className="font-medium text-text-primary">{job.invalidRows}</dd>
            </div>
            <div>
              <dt className="text-text-muted">Imported rows</dt>
              <dd className="font-medium text-text-primary">{job.importedRows}</dd>
            </div>
          </dl>
          {job.errorMessage && (
            <p className="mt-3 text-sm text-red-700">{job.errorMessage}</p>
          )}
          {job.errors.length > 0 && (
            <div className="mt-4 space-y-3">
              <div className="flex items-center justify-between gap-3">
                <h3 className="text-sm font-semibold text-text-primary">
                  Row errors
                </h3>
                <Button
                  variant="secondary"
                  size="sm"
                  loading={errorsMutation.isPending}
                  onClick={() => errorsMutation.mutate()}
                >
                  Download error report
                </Button>
              </div>
              <div className="overflow-x-auto">
                <table
                  aria-label="Import errors"
                  className="min-w-full divide-y divide-border-default text-left text-sm"
                >
                  <thead>
                    <tr className="text-text-muted">
                      <th scope="col" className="py-2 pr-4 font-medium">
                        Row
                      </th>
                      <th scope="col" className="py-2 pr-4 font-medium">
                        Column
                      </th>
                      <th scope="col" className="py-2 font-medium">
                        Message
                      </th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border-default">
                    {job.errors.map((rowError, index) => (
                      <tr key={`${rowError.rowNumber}-${rowError.column}-${index}`}>
                        <td className="py-2 pr-4">{rowError.rowNumber}</td>
                        <td className="py-2 pr-4">{rowError.column ?? 'Row'}</td>
                        <td className="py-2">{rowError.message}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}
        </Card>
      )}
    </div>
  )
}
