import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { SubscriptionPage } from './SubscriptionPage'
import {
  exportTenantData,
  fetchTenantPlanRequests,
  fetchTenantPlans,
  fetchTenantSubscription,
} from '../platform/api'

vi.mock('../platform/api', () => ({
  fetchTenantSubscription: vi.fn(),
  exportTenantData: vi.fn(),
  fetchTenantPlans: vi.fn(),
  fetchTenantPlanRequests: vi.fn(),
  createTenantPlanRequest: vi.fn(),
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'admin@acme.example',
      fullName: 'Admin',
      roles: ['TENANT_ADMIN'],
      permissions: ['TENANT_SETTINGS_MANAGE'],
      emailVerified: true,
    },
  }),
}))

vi.mock('../../components/ui/toastContext', () => ({
  useToast: () => ({ push: vi.fn() }),
}))

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <SubscriptionPage />
    </QueryClientProvider>
  )
}

describe('SubscriptionPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(fetchTenantPlans).mockResolvedValue([])
    vi.mocked(fetchTenantPlanRequests).mockResolvedValue([])
    vi.mocked(fetchTenantSubscription).mockResolvedValue({
      subscriptionId: 'sub-1',
      tenantId: 'tenant-1',
      planCode: 'FREE',
      planName: 'Free',
      status: 'TRIAL',
      currentPeriodStart: '2026-12-01',
      currentPeriodEnd: '2026-12-15',
      trialEndsAt: '2026-12-15T00:00:00Z',
      trialDaysRemaining: 5,
      usage: [
        {
          featureCode: 'MAX_EMPLOYEES',
          name: 'Employees',
          currentValue: 1,
          limitValue: 10,
          remaining: 9,
          unlimited: false,
          periodStart: '2026-12-01',
          periodEnd: '2026-12-31',
        },
      ],
    })
  })

  it('shows only real plan meters and lets the owner export tenant data', async () => {
    vi.mocked(exportTenantData).mockResolvedValue(new Blob(['{}']))
    Object.assign(URL, {
      createObjectURL: vi.fn().mockReturnValue('blob:tenant'),
      revokeObjectURL: vi.fn(),
    })
    const actor = userEvent.setup()
    renderPage()

    expect(await screen.findByText('Free')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Upgrade plan' })).not.toBeInTheDocument()
    expect(screen.getByText(/platform administrator/i)).toBeInTheDocument()

    await actor.click(screen.getByRole('button', { name: 'Download tenant data' }))
    await waitFor(() => {
      expect(exportTenantData).toHaveBeenCalled()
    })
  })
})
