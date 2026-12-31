import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../../components/ui/Toast'
import { RetentionSettingsPage } from './RetentionSettingsPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const settings = {
  dryRunDefault: true,
  lastRun: null,
  categories: [
    {
      category: 'EMPLOYEES',
      platformMinimumDays: 365,
      tenantRetentionDays: null,
      effectiveDays: 365,
      action: 'ANONYMIZE',
      legalHold: false,
      updatedAt: '2026-01-01T00:00:00Z',
    },
    {
      category: 'ATTENDANCE',
      platformMinimumDays: 365,
      tenantRetentionDays: null,
      effectiveDays: 365,
      action: 'DELETE',
      legalHold: false,
      updatedAt: '2026-01-01T00:00:00Z',
    },
  ],
}

function renderPage() {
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
          <RetentionSettingsPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('RetentionSettingsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockResolvedValue({ data: settings } as AxiosResponse)
  })

  it('shows platform minimums and saves tenant overrides', async () => {
    const user = userEvent.setup()
    vi.mocked(api.put).mockResolvedValue({
      data: { ...settings, dryRunDefault: true },
    } as AxiosResponse)

    renderPage()

    expect(await screen.findByText('Employee profiles')).toBeInTheDocument()
    expect(screen.getByText('Dry-run default')).toBeInTheDocument()
    const attendanceDays = screen.getByLabelText('Retention days for ATTENDANCE')
    await user.clear(attendanceDays)
    await user.type(attendanceDays, '400')
    await user.click(screen.getByRole('checkbox', { name: 'Legal hold for ATTENDANCE' }))
    await user.click(screen.getByRole('button', { name: /Save policies/ }))

    await waitFor(() => {
      expect(api.put).toHaveBeenCalledWith('/tenant/settings/retention', {
        categories: {
          EMPLOYEES: { retentionDays: 365, action: 'ANONYMIZE', legalHold: false },
          ATTENDANCE: { retentionDays: 400, action: 'DELETE', legalHold: true },
        },
      })
    })
    expect(await screen.findByText('Retention settings saved')).toBeInTheDocument()
  })

  it('previews candidate counts with dry run', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockResolvedValue({
      data: {
        generatedAt: '2026-01-02T10:00:00Z',
        dryRunDefault: true,
        totalCandidates: 3,
        categories: [
          {
            category: 'ATTENDANCE',
            action: 'DELETE',
            held: false,
            retentionDays: 365,
            cutoff: '2025-01-02T10:00:00Z',
            candidateCount: 3,
          },
        ],
      },
    } as AxiosResponse)

    renderPage()

    await user.click(await screen.findByRole('button', { name: /Dry run/ }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/tenant/settings/retention/dry-run')
    })
    expect(await screen.findByText(/Total candidates: 3/)).toBeInTheDocument()
    expect(screen.getByText(/3 candidate\(s\) older than 365 days/)).toBeInTheDocument()
  })
})
