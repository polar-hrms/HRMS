import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import type { AxiosResponse } from 'axios'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { HealthPage } from '../modules/dashboard/HealthPage'
import { api } from '../services/api'

vi.mock('../services/api', () => ({
  api: { get: vi.fn() },
  default: { get: vi.fn() },
}))

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
    },
  })

  return render(
    <QueryClientProvider client={queryClient}>
      <HealthPage />
    </QueryClientProvider>
  )
}

describe('HealthPage', () => {
  beforeEach(() => {
    vi.mocked(api.get).mockReset()
  })

  afterEach(() => {
    vi.clearAllMocks()
  })

  it('shows the health details when the backend responds', async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: { status: 'UP', service: 'polar-hrms' },
    } as AxiosResponse)

    renderPage()

    expect(await screen.findByText('System is healthy')).toBeInTheDocument()
    expect(screen.getByText('up')).toBeInTheDocument()
    expect(screen.getByText('polar-hrms')).toBeInTheDocument()
  })

  it('shows a failure message when the backend is unreachable', async () => {
    vi.mocked(api.get).mockRejectedValue(new Error('Network down'))

    renderPage()

    expect(await screen.findByText('Failed to connect to backend')).toBeInTheDocument()
    expect(screen.getByText('Network down')).toBeInTheDocument()
  })
})
