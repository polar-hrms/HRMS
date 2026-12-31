import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PlatformTenantsPage } from './PlatformTenantsPage'
import { api } from '../../services/api'

const authState = vi.hoisted(() => ({
  roles: ['PLATFORM_ADMIN'] as string[],
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'platform-1',
      tenantId: null,
      tenantSlug: null,
      email: 'platform@example.com',
      fullName: 'Platform Admin',
      roles: authState.roles,
      permissions: [],
      emailVerified: true,
    },
  }),
}))

vi.mock('../../components/ui/toastContext', () => ({
  useToast: () => ({ push: vi.fn() }),
}))

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    patch: vi.fn(),
    delete: vi.fn(),
  },
}))

const tenant = {
  tenantId: 'tenant-1',
  slug: 'acme',
  displayName: 'Acme Pvt Ltd',
  businessEmail: 'hello@acme.example',
  status: 1,
  createdAt: '2026-11-01T00:00:00Z',
}

function mockTenantsList() {
  vi.mocked(api.get).mockImplementation((url: string) => {
    if (url === '/platform/tenants') {
      return Promise.resolve({
        data: { content: [tenant], page: 0, size: 10, totalElements: 1, totalPages: 1 },
      } as AxiosResponse)
    }
    return Promise.reject(new Error(`unexpected GET ${url}`))
  })
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <PlatformTenantsPage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('PlatformTenantsPage status history', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.roles = ['PLATFORM_ADMIN']
  })

  it('loads and shows the tenant status history on row detail', async () => {
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/platform/tenants') {
        return Promise.resolve({
          data: { content: [tenant], page: 0, size: 10, totalElements: 1, totalPages: 1 },
        } as AxiosResponse)
      }
      if (url === '/platform/tenants/tenant-1/status-history') {
        return Promise.resolve({
          data: [
            {
              statusChangeId: 'change-1',
              tenantId: 'tenant-1',
              fromStatus: 1,
              toStatus: 2,
              changedReason: 'Non-payment',
              changedBy: 'platform-1',
              createdAt: '2026-12-01T10:00:00Z',
            },
          ],
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    const actor = userEvent.setup()
    renderPage()

    expect(await screen.findByText('Acme Pvt Ltd')).toBeInTheDocument()
    await actor.click(screen.getByRole('button', { name: 'History' }))

    expect(await screen.findByText('Status history · Acme Pvt Ltd')).toBeInTheDocument()
    expect(await screen.findByText('Active → Suspended')).toBeInTheDocument()
    expect(screen.getByText('Non-payment')).toBeInTheDocument()
  })

  it('has no employee-data export action and confirms offboarding with reason, typed name and step-up', async () => {
    mockTenantsList()
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url === '/auth/step-up') {
        return Promise.resolve({ data: { stepUpToken: 'step-up-token' } } as AxiosResponse)
      }
      return Promise.resolve({ data: {} } as AxiosResponse)
    })
    const actor = userEvent.setup()
    renderPage()

    expect(await screen.findByText('Acme Pvt Ltd')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /export/i })).not.toBeInTheDocument()

    await actor.click(screen.getByRole('button', { name: 'Offboard' }))
    expect(screen.getByRole('dialog')).toBeInTheDocument()
    await actor.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(api.post).not.toHaveBeenCalled()

    await actor.click(screen.getByRole('button', { name: 'Offboard' }))
    await actor.click(screen.getByRole('button', { name: 'Confirm offboarding' }))
    expect(
      await screen.findByText(/Enter a reason/i)
    ).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()

    await actor.type(screen.getByLabelText(/^Reason/), 'Contract ended')
    await actor.clear(screen.getByLabelText(/Grace days/))
    await actor.type(screen.getByLabelText(/Grace days/), '45')
    await actor.type(screen.getByLabelText(/Type Acme Pvt Ltd to confirm/i), 'Acme Pvt Ltd')
    await actor.type(screen.getByLabelText(/step-up/i), '123456')
    await actor.click(screen.getByRole('button', { name: 'Confirm offboarding' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/step-up', { code: '123456' })
      expect(api.post).toHaveBeenCalledWith(
        '/platform/tenants/tenant-1/offboard',
        {
          reason: 'Contract ended',
          graceDays: 45,
        },
        { headers: { 'X-Step-Up-Token': 'step-up-token' } },
      )
    })
  })

  it('requires a reason, typed tenant name and step-up before suspending', async () => {
    mockTenantsList()
    vi.mocked(api.post).mockResolvedValue({
      data: { stepUpToken: 'step-up-token' },
    } as AxiosResponse)
    vi.mocked(api.patch).mockResolvedValue({ data: {} } as AxiosResponse)
    const actor = userEvent.setup()
    renderPage()

    expect(await screen.findByText('Acme Pvt Ltd')).toBeInTheDocument()
    await actor.click(screen.getByRole('button', { name: 'Suspend' }))

    await actor.type(screen.getByLabelText(/Type Acme Pvt Ltd to confirm/i), 'wrong name')
    await actor.click(screen.getByRole('button', { name: 'Confirm suspend' }))
    expect(await screen.findByText(/Enter a reason/i)).toBeInTheDocument()
    expect(api.patch).not.toHaveBeenCalled()

    await actor.type(screen.getByLabelText(/^Reason/), 'Non-payment')
    await actor.click(screen.getByRole('button', { name: 'Confirm suspend' }))
    expect(
      await screen.findByText(/Type "Acme Pvt Ltd" exactly/i)
    ).toBeInTheDocument()
    expect(api.patch).not.toHaveBeenCalled()

    await actor.clear(screen.getByLabelText(/Type Acme Pvt Ltd to confirm/i))
    await actor.type(screen.getByLabelText(/Type Acme Pvt Ltd to confirm/i), 'Acme Pvt Ltd')
    await actor.click(screen.getByRole('button', { name: 'Confirm suspend' }))
    expect(await screen.findByText(/fresh authenticator or recovery code/i)).toBeInTheDocument()
    expect(api.patch).not.toHaveBeenCalled()

    await actor.type(screen.getByLabelText(/step-up/i), '654321')
    await actor.click(screen.getByRole('button', { name: 'Confirm suspend' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/step-up', { code: '654321' })
      expect(api.patch).toHaveBeenCalledWith(
        '/platform/tenants/tenant-1/status',
        {
          status: 'SUSPENDED',
          reason: 'Non-payment',
        },
        { headers: { 'X-Step-Up-Token': 'step-up-token' } },
      )
    })
  })

  it('denies access to non-platform roles without calling the API', () => {
    authState.roles = ['TENANT_ADMIN']
    renderPage()

    expect(screen.getByText('Access denied')).toBeInTheDocument()
    expect(api.get).not.toHaveBeenCalled()
  })
})
