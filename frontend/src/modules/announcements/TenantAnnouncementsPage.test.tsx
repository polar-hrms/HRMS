import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { TenantAnnouncementsPage } from './TenantAnnouncementsPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <TenantAnnouncementsPage />
    </QueryClientProvider>,
  )
}

describe('TenantAnnouncementsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('lists sent platform announcements with sent time in IST', async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: [
        {
          announcementId: 'a1',
          title: 'Scheduled maintenance',
          body: 'The portal is read-only from 02:00 to 03:00 IST.',
          targetPlanCode: null,
          targetStatus: null,
          scheduledAt: null,
          status: 'SENT',
          sentAt: '2026-12-26T18:30:00Z',
          createdAt: '2026-12-26T17:00:00Z',
          deliveries: [],
          personalDataWarning: 'Do not enter personal data.',
        },
      ],
    } as AxiosResponse)

    renderPage()

    expect(await screen.findByRole('heading', { name: 'Announcements' })).toBeInTheDocument()
    expect(await screen.findByText('Scheduled maintenance')).toBeInTheDocument()
    expect(
      screen.getByText('The portal is read-only from 02:00 to 03:00 IST.'),
    ).toBeInTheDocument()
    expect(screen.getByText(/27-12-2026 00:00 IST/)).toBeInTheDocument()
    expect(api.get).toHaveBeenCalledWith('/tenant/announcements')
  })

  it('shows an empty state when no announcements were sent', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [] } as AxiosResponse)

    renderPage()

    expect(await screen.findByText('No announcements yet')).toBeInTheDocument()
  })

  it('shows an error state with retry when the request fails', async () => {
    vi.mocked(api.get).mockRejectedValue(new Error('network unavailable'))

    renderPage()

    expect(await screen.findByRole('alert')).toBeInTheDocument()
  })
})
