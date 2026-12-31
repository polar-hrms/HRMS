import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PlatformDashboard } from './PlatformDashboard'
import { api } from '../../services/api'
import type { PlatformDashboard as PlatformDashboardData } from './types'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const dashboard: PlatformDashboardData = {
  tenants: { totalTenants: 3, activeTenants: 1, suspendedTenants: 1, inactiveTenants: 1 },
  recentTenants: [
    {
      tenantId: 'tenant-1',
      slug: 'acme',
      displayName: 'Acme Corp',
      status: 1,
      createdAt: '2026-12-01T10:00:00Z',
    },
    {
      tenantId: 'tenant-2',
      slug: 'paused',
      displayName: 'Paused Corp',
      status: 2,
      createdAt: '2026-12-02T10:00:00Z',
    },
  ],
  suspendedTenants: [
    {
      tenantId: 'tenant-2',
      slug: 'paused',
      displayName: 'Paused Corp',
      status: 2,
      createdAt: '2026-12-02T10:00:00Z',
    },
  ],
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <PlatformDashboard />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('PlatformDashboard', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockResolvedValue({ data: dashboard } as AxiosResponse)
  })

  it('renders all four counters including inactive tenants', async () => {
    renderPage()

    expect(await screen.findByText('Total tenants')).toBeInTheDocument()
    expect(screen.getByText('Active tenants')).toBeInTheDocument()
    expect(screen.getAllByText('Suspended tenants').length).toBeGreaterThan(0)
    expect(screen.getByText('Inactive tenants')).toBeInTheDocument()
    expect(api.get).toHaveBeenCalledWith('/dashboard/platform')
  })

  it('links recent and suspended tenants into the registry', async () => {
    renderPage()

    expect(
      await screen.findByRole('link', { name: 'View all tenants' })
    ).toHaveAttribute('href', '/dashboard/platform/tenants')
    const suspendedCard = screen.getByRole('heading', {
      name: 'Suspended tenants',
    }).parentElement
    expect(suspendedCard).not.toBeNull()
    const suspended = within(suspendedCard as HTMLElement).getByRole('link', {
      name: /Paused Corp/,
    })
    expect(suspended).toHaveAttribute(
      'href',
      '/dashboard/platform/tenants?tenant=paused'
    )
    expect(
      within(suspendedCard as HTMLElement).getByText('Review tenant')
    ).toBeInTheDocument()
  })
})
