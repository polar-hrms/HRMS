import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { SessionsSection } from './SessionsSection'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    delete: vi.fn(),
  },
}))

function renderSection() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <SessionsSection />
    </QueryClientProvider>
  )
}

describe('SessionsSection', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockResolvedValue({
      data: [
        {
          sessionId: 's-current',
          userAgent: 'Chrome on Windows',
          ipAddress: '127.0.0.1',
          issuedAt: '2026-12-24T10:00:00Z',
          expiresAt: '2026-12-31T10:00:00Z',
          current: true,
        },
        {
          sessionId: 's-other',
          userAgent: 'Phone browser',
          ipAddress: '127.0.0.2',
          issuedAt: '2026-12-23T10:00:00Z',
          expiresAt: '2026-12-30T10:00:00Z',
          current: false,
        },
      ],
    } as AxiosResponse)
    vi.mocked(api.delete).mockResolvedValue({} as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({} as AxiosResponse)
  })

  it('lists active sessions and revokes a single other device', async () => {
    renderSection()

    expect(await screen.findByText(/Chrome on Windows/)).toBeInTheDocument()
    expect(screen.getByText('Current')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Revoke' }))
    await waitFor(() =>
      expect(api.delete).toHaveBeenCalledWith('/auth/sessions/s-other')
    )
  })

  it('signs out everywhere with revoke-all', async () => {
    renderSection()
    await screen.findByText(/Chrome on Windows/)
    fireEvent.click(screen.getByRole('button', { name: 'Sign out everywhere' }))
    await waitFor(() => expect(api.post).toHaveBeenCalledWith('/auth/sessions/revoke-all'))
  })
})
