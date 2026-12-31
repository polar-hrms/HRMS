import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PlanRequestPanel } from './PlanRequestPanel'
import {
  createTenantPlanRequest,
  fetchTenantPlanRequests,
  fetchTenantPlans,
} from '../platform/api'

vi.mock('../platform/api', () => ({
  fetchTenantPlans: vi.fn(),
  fetchTenantPlanRequests: vi.fn(),
  createTenantPlanRequest: vi.fn(),
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      email: 'admin@acme.example',
      roles: ['TENANT_ADMIN'],
      permissions: ['TENANT_SETTINGS_MANAGE'],
    },
  }),
}))

const push = vi.fn()
vi.mock('../../components/ui/toastContext', () => ({
  useToast: () => ({ push }),
}))

const starterPlan = {
  planId: 'plan-1',
  code: 'STARTER',
  name: 'Starter',
  description: 'Growing teams',
  monthlyPrice: 1499,
  annualPrice: 14990,
  currencyCode: 'INR',
  trialDays: 14,
  publicPlan: true,
  sortOrder: 20,
  active: true,
  features: [{ featureCode: 'MAX_EMPLOYEES', name: 'Employees', limitValue: 50, unlimited: false }],
}

function renderPanel() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <PlanRequestPanel />
    </QueryClientProvider>,
  )
}

describe('PlanRequestPanel', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(fetchTenantPlans).mockResolvedValue([starterPlan])
    vi.mocked(fetchTenantPlanRequests).mockResolvedValue([])
    vi.mocked(createTenantPlanRequest).mockResolvedValue({
      requestId: 'req-1',
      tenantId: 'tenant-1',
      tenantName: 'Acme',
      tenantSlug: 'acme',
      planCode: 'STARTER',
      planName: 'Starter',
      status: 'PENDING',
      note: 'Need more seats',
      decisionNote: null,
      decidedBy: null,
      decidedAt: null,
      subscriptionId: null,
      requestedBy: 'user-1',
      createdAt: '2026-12-27T10:00:00Z',
    })
  })

  it('lets a tenant admin choose a paid plan and send a request', async () => {
    const actor = userEvent.setup()
    renderPanel()

    expect(await screen.findByText('Choose a paid plan')).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: /Starter/ })).toBeInTheDocument()
    await actor.selectOptions(screen.getByLabelText('Paid plan'), 'STARTER')
    await actor.type(screen.getByLabelText('Request note (optional)'), 'Need more seats')
    await actor.click(screen.getByRole('button', { name: 'Send plan request' }))

    await waitFor(() => {
      expect(createTenantPlanRequest).toHaveBeenCalledWith('STARTER', 'Need more seats')
    })
    expect(push).toHaveBeenCalledWith(expect.objectContaining({ title: 'Plan request sent' }))
  })

  it('shows the pending request instead of the plan form', async () => {
    vi.mocked(fetchTenantPlanRequests).mockResolvedValue([
      {
        requestId: 'req-1',
        tenantId: 'tenant-1',
        tenantName: 'Acme',
        tenantSlug: 'acme',
        planCode: 'STARTER',
        planName: 'Starter',
        status: 'PENDING',
        note: 'Need more seats',
        decisionNote: null,
        decidedBy: null,
        decidedAt: null,
        subscriptionId: null,
        requestedBy: 'user-1',
        createdAt: '2026-12-27T10:00:00Z',
      },
    ])
    renderPanel()

    expect(await screen.findByText(/Request pending approval: Starter/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Send plan request' })).not.toBeInTheDocument()
  })
})
