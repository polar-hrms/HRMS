import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../../components/ui/Toast'
import { PersonalDataExportPanel } from './PersonalDataExportPanel'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const exportItem = {
  requestId: 'export-1',
  employeeId: 'employee-1',
  requestedBy: 'user-1',
  requestedForSelf: true,
  format: 'JSON',
  status: 'COMPLETED',
  generatedAt: '2026-01-02T10:00:00Z',
  expiresAt: '2026-01-03T10:00:00Z',
  downloadedAt: null,
  downloadCount: 0,
  expired: false,
  rowCap: 500,
  byteSize: 1024,
  downloadUrl: '/api/v1/me/data-export/export-1/download',
  sectionCounts: { profile: 1 },
}

function renderPanel(employeeId?: string) {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={queryClient}>
        <MemoryRouter>
          <PersonalDataExportPanel employeeId={employeeId} />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('PersonalDataExportPanel', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:export')
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
  })

  it('creates a self export and refreshes the list', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/me/data-export') {
        return Promise.resolve({ data: { exports: [] } } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    vi.mocked(api.post).mockResolvedValue({ data: exportItem } as AxiosResponse)

    renderPanel()

    expect(await screen.findByText(/No export packages yet/)).toBeInTheDocument()
    await user.click(screen.getByTestId('create-data-export'))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/me/data-export?format=JSON')
    })
    expect(await screen.findByText(/The package expires after 24 hours/)).toBeInTheDocument()
  })

  it('lists an HR employee export and downloads it as CSV', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/employees/employee-1/data-export') {
        return Promise.resolve({
          data: {
            exports: [
              {
                ...exportItem,
                requestedForSelf: false,
                downloadUrl:
                  '/api/v1/employees/employee-1/data-export/export-1/download',
              },
            ],
          },
        } as AxiosResponse)
      }
      if (url === '/api/v1/employees/employee-1/data-export/export-1/download') {
        return Promise.resolve({
          data: new Blob(['profile[0].officialEmail,asha@example.com']),
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })

    renderPanel('employee-1')

    expect(await screen.findByText('COMPLETED')).toBeInTheDocument()
    await user.click(screen.getByTestId('download-export-csv-export-1'))

    await waitFor(() => {
      expect(api.get).toHaveBeenCalledWith(
        '/api/v1/employees/employee-1/data-export/export-1/download',
        { responseType: 'blob', params: { format: 'CSV' } },
      )
    })
    expect(URL.createObjectURL).toHaveBeenCalled()
    expect(await screen.findByText('Download started')).toBeInTheDocument()
  })
})
