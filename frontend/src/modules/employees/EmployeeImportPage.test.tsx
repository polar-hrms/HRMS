import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { EmployeeImportPage } from './EmployeeImportPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
  },
}))

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <EmployeeImportPage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('EmployeeImportPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.stubGlobal('URL', {
      ...URL,
      createObjectURL: vi.fn(() => 'blob:import-template'),
      revokeObjectURL: vi.fn(),
    })
  })

  it('uploads a file in commit mode and shows row errors', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockResolvedValue({
      data: {
        importJobId: 'job-1',
        fileName: 'employees.csv',
        fileFormat: 'CSV',
        mode: 'COMMIT',
        status: 'COMPLETED',
        totalRows: 3,
        validRows: 1,
        invalidRows: 2,
        importedRows: 1,
        errorMessage: null,
        startedAt: '2026-12-23T10:00:00Z',
        completedAt: '2026-12-23T10:00:01Z',
        errors: [
          { rowNumber: 3, column: 'officialEmail', message: 'Official email already exists' },
          { rowNumber: 4, column: 'contactNumber', message: 'Invalid mobile number' },
        ],
      },
    } as AxiosResponse)

    renderPage()
    const fileInput = screen.getByLabelText('Employee file')
    fireEvent.change(fileInput, {
      target: {
        files: [new File(['firstName,lastName'], 'employees.csv', { type: 'text/csv' })],
      },
    })
    await user.selectOptions(screen.getByLabelText('Mode'), 'COMMIT')
    await user.click(screen.getByRole('button', { name: 'Run import' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/employees/import?mode=COMMIT',
        expect.any(FormData),
        { headers: { 'Content-Type': 'multipart/form-data' } }
      )
    })
    expect(await screen.findByText('Row errors')).toBeInTheDocument()
    expect(screen.getByText('Official email already exists')).toBeInTheDocument()
    expect(screen.getByText('Invalid mobile number')).toBeInTheDocument()
    expect(screen.getByText('Imported rows')).toBeInTheDocument()
  })

  it('downloads the CSV template', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockResolvedValue({
      data: new Blob(['firstName,lastName'], { type: 'text/csv' }),
    } as AxiosResponse)

    renderPage()
    await user.click(screen.getByRole('button', { name: 'Download CSV template' }))

    await waitFor(() => {
      expect(api.get).toHaveBeenCalledWith('/employees/import/template', {
        params: { format: 'csv' },
        responseType: 'blob',
      })
    })
  })
})
