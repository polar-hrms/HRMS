import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PlatformBillingPage } from './PlatformBillingPage'
import { PlatformCompliancePage } from './PlatformCompliancePage'
import { api } from '../../services/api'
import * as billingApi from '../billing/api'

const authState = vi.hoisted(() => ({
  roles: ['PLATFORM_ADMIN', 'PLATFORM_OWNER'] as string[],
  mfaEnabled: true as boolean | undefined,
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
      mfaEnabled: authState.mfaEnabled,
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

vi.mock('../billing/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../billing/api')>()
  return {
    ...actual,
    fetchComplianceReviewStatus: vi.fn(),
    downloadComplianceDocument: vi.fn(),
  }
})

function renderPage(ui: React.ReactElement) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>{ui}</MemoryRouter>
    </QueryClientProvider>,
  )
}

function mockBillingConsoleGets() {
  vi.mocked(api.get).mockImplementation((url: string) => {
    if (url === '/platform/dashboard/billing') {
      return Promise.resolve({
        data: {
          generatedAt: '2026-12-28T10:00:00Z',
          tenantCount: 1,
          trialCount: 0,
          activeCount: 1,
          pastDueCount: 0,
          mrr: 1499,
          currency: 'INR',
          distribution: {},
        },
      } as AxiosResponse)
    }
    if (url === '/platform/subscription-requests') {
      return Promise.resolve({ data: [] } as AxiosResponse)
    }
    if (url === '/platform/billing/summary') {
      return Promise.resolve({
        data: {
          generatedAt: '2026-12-28T10:00:00Z',
          tenantCount: 1,
          trialCount: 0,
          activeCount: 1,
          pastDueCount: 1,
          mrr: 1499,
          currency: 'INR',
        },
      } as AxiosResponse)
    }
    if (url === '/platform/billing/payments') {
      return Promise.resolve({
        data: [
          {
            paymentId: 'pay-1',
            tenantId: 'tenant-1',
            orderId: 'order-1',
            amountPaise: 149900,
            tdsPaise: 0,
            grossPaise: 149900,
            refundedPaise: 0,
            currency: 'INR',
            paymentStatus: 'CAPTURED',
            gateway: 'SIMULATED',
            gatewayPaymentId: 'pay_sim_1',
            paymentReference: null,
            paymentDate: null,
            paidAt: '2026-12-28T10:00:00Z',
            notes: null,
          },
        ],
      } as AxiosResponse)
    }
    if (url === '/platform/billing/invoices') {
      return Promise.resolve({
        data: [
          {
            invoiceId: 'inv-1',
            tenantId: 'tenant-1',
            invoiceNumber: 'INV262700000001',
            invoiceDate: '2026-12-28',
            documentTitle: 'Tax Invoice',
            planCode: 'STARTER',
            totalPaise: 176882,
            financialYear: '2026-27',
          },
        ],
      } as AxiosResponse)
    }
    if (url === '/platform/billing/overdue') {
      return Promise.resolve({
        data: [
          {
            tenantId: 'tenant-1',
            tenantName: 'Acme Pvt Ltd',
            tenantSlug: 'acme',
            planCode: 'STARTER',
            status: 'PAST_DUE',
            periodEnd: '2026-12-20',
            daysOverdue: 2,
            locked: false,
          },
        ],
      } as AxiosResponse)
    }
    if (url === '/platform/tenants') {
      return Promise.resolve({
        data: {
          content: [
            {
              tenantId: 'tenant-1',
              slug: 'acme',
              displayName: 'Acme Pvt Ltd',
            },
          ],
          page: 0,
          size: 100,
          totalElements: 1,
          totalPages: 1,
        },
      } as AxiosResponse)
    }
    if (url === '/platform/billing/ledger') {
      return Promise.resolve({
        data: {
          bookMode: 'DEMO',
          trialBalance: {
            accounts: [],
            totalDebitPaise: 0,
            totalCreditPaise: 0,
            balanced: true,
            differencePaise: 0,
          },
          deferredRevenue: { deferredRevenuePaise: 0 },
        },
      } as AxiosResponse)
    }
    if (url === '/platform/billing/events') {
      return Promise.resolve({ data: [] } as AxiosResponse)
    }
    if (url === '/platform/billing/alerts') {
      return Promise.resolve({ data: [] } as AxiosResponse)
    }
    if (url === '/platform/billing/payment-attempts') {
      return Promise.resolve({ data: [] } as AxiosResponse)
    }
    if (url === '/platform/billing/mandates') {
      return Promise.resolve({
        data: [
          {
            mandateId: 'mandate-1',
            tenantId: 'tenant-1',
            tenantName: 'Acme Pvt Ltd',
            tenantSlug: 'acme',
            method: 'UPI',
            status: 'CONFIRMED',
            maxAmountPaise: 149900,
            frequency: 'MONTHLY',
            planCode: 'STARTER',
            planName: 'Starter',
            billingCycle: 'MONTHLY',
            consentGiven: true,
            consentText: 'I agree.',
            consentedBy: 'user-1',
            consentedAt: '2026-12-28T00:00:00Z',
            gatewayCustomerId: 'cust_stub_1',
            gatewayTokenId: 'token_stub_1',
            cancelReason: null,
            testMode: true,
            bookMode: 'DEMO',
          },
        ],
      } as AxiosResponse)
    }
    if (url === '/platform/billing/autopay-debits') {
      return Promise.resolve({
        data: [
          {
            debitId: 'debit-1',
            tenantId: 'tenant-1',
            tenantName: 'Acme Pvt Ltd',
            tenantSlug: 'acme',
            mandateId: 'mandate-1',
            orderId: 'order-1',
            planCode: 'STARTER',
            planName: 'Starter',
            billingCycle: 'MONTHLY',
            periodStart: '2027-01-28',
            periodEnd: '2027-02-28',
            amountPaise: 149900,
            status: 'LATE_SUCCESS',
            noticeSentAt: '2027-01-27T00:00:00Z',
            chargeNotBefore: '2027-01-28T00:00:00Z',
            noticeCount: 1,
            gatewayOrderId: 'order_stub_1',
            gatewayPaymentId: 'pay_late_1',
            attemptCount: 1,
            lastError: 'Late success after manual payment',
            nextRetryAt: null,
            testMode: true,
            bookMode: 'DEMO',
            createdAt: '2027-01-28T00:00:00Z',
          },
        ],
      } as AxiosResponse)
    }
    if (url === '/platform/billing/e-invoice/status') {
      return Promise.resolve({ data: { enabled: false } } as AxiosResponse)
    }
    if (url === '/platform/compliance/reviews/status') {
      return Promise.resolve({ data: undefined } as AxiosResponse)
    }
    return Promise.reject(new Error(`unexpected GET ${url}`))
  })
}

describe('Platform billing console', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.roles = ['PLATFORM_ADMIN', 'PLATFORM_OWNER']
    mockBillingConsoleGets()
  })

  it('shows MRR, payments, invoices, overdue tenants and records an offline payment with step-up', async () => {
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url === '/auth/step-up') {
        return Promise.resolve({ data: { stepUpToken: 'step-up-1' } } as AxiosResponse)
      }
      return Promise.resolve({
        data: {
          payment: { paymentId: 'pay-2' },
          invoice: { documentTitle: 'Tax Invoice', invoiceNumber: 'INV262700000002' },
        },
      } as AxiosResponse)
    })
    const actor = userEvent.setup()
    renderPage(<PlatformBillingPage />)

    expect(await screen.findByText('MRR (real paid subscriptions)')).toBeInTheDocument()
    expect(await screen.findByText('INV262700000001')).toBeInTheDocument()
    expect(screen.getAllByText('Acme Pvt Ltd').length).toBeGreaterThan(0)
    expect(screen.getByRole('button', { name: 'Export GST register' })).toBeEnabled()

    await actor.selectOptions(
      await screen.findByLabelText('Offline payment tenant'),
      'tenant-1',
    )
    await actor.type(screen.getByLabelText('Offline payment reference'), 'NEFT-REF-001')
    await actor.type(screen.getByLabelText('Billing step-up code'), '123456')
    const recordButton = screen.getByRole('button', { name: 'Record offline payment' })
    await waitFor(() => expect(recordButton).toBeEnabled())
    await actor.click(recordButton)

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/step-up', { code: '123456' })
      expect(api.post).toHaveBeenCalledWith(
        '/platform/billing/offline-payments',
        expect.objectContaining({
          tenantId: 'tenant-1',
          planCode: 'STARTER',
          reference: 'NEFT-REF-001',
        }),
        { headers: { 'X-Step-Up-Token': 'step-up-1' } },
      )
    })
  })

  it('shows auto-pay mandates and failed debits and refunds a reviewed late success', async () => {
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url === '/platform/billing/autopay-debits/debit-1/refund-late') {
        return Promise.resolve({
          data: {
            debitId: 'debit-1',
            payment: { paymentId: 'pay-late-1', paymentStatus: 'REFUNDED' },
            creditNote: { creditNoteNumber: 'CRN262700000009' },
          },
        } as AxiosResponse)
      }
      return Promise.resolve({ data: {} } as AxiosResponse)
    })
    const actor = userEvent.setup()
    renderPage(<PlatformBillingPage />)

    expect(await screen.findByText('Auto-pay mandates')).toBeInTheDocument()
    expect(await screen.findByText('token_stub_1')).toBeInTheDocument()
    expect(screen.getByText('LATE_SUCCESS')).toBeInTheDocument()
    await actor.click(screen.getByRole('button', { name: 'Refund late payment' }))
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        '/platform/billing/autopay-debits/debit-1/refund-late',
        {},
      ),
    )
  })

  it('hides write actions for read-only Auditor role', async () => {
    authState.roles = ['PLATFORM_AUDITOR']
    renderPage(<PlatformBillingPage />)
    expect(await screen.findByText('MRR (real paid subscriptions)')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Record offline payment' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Reconcile missed payments' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Export GST register' })).toBeInTheDocument()
  })
})

describe('Compliance legal review sign-off panel', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.roles = ['PLATFORM_ADMIN', 'PLATFORM_OWNER']
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/platform/privacy/notices') {
        return Promise.resolve({
          data: { platformDefaultVersion: null, effectiveVersion: null, tenantOverride: false, notices: [] },
        } as AxiosResponse)
      }
      if (url === '/platform/privacy/retention') {
        return Promise.resolve({ data: { dryRunDefault: true, categories: [], lastRun: null } } as AxiosResponse)
      }
      if (url === '/platform/compliance/reviews/status') {
        return Promise.resolve({ data: undefined } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    vi.mocked(api.post).mockImplementation((url: string) => {
      if (url === '/auth/step-up') {
        return Promise.resolve({ data: { stepUpToken: 'step-up-1' } } as AxiosResponse)
      }
      return Promise.resolve({ data: {} } as AxiosResponse)
    })
  })

  it('shows the append-only sign-off history and records an Owner sign-off with a document', async () => {
    vi.mocked(billingApi.fetchComplianceReviewStatus).mockResolvedValue({
      status: 'SIGNED_CURRENT',
      currentWordingHash: 'a'.repeat(64),
      latestSignoff: null,
      signoffs: [
        {
          signoffId: 'sign-1',
          reviewerName: 'Adv. A. Counsel',
          organisation: 'Counsel LLP',
          reviewDate: '2026-12-20',
          versionReviewed: 'v1.0',
          wordingHash: 'a'.repeat(64),
          documentFilename: 'signed-review.pdf',
          documentContentType: 'application/pdf',
          documentSha256: 'b'.repeat(64),
          createdBy: 'platform-1',
          createdAt: '2026-12-20T10:00:00Z',
          matchesCurrentWording: true,
        },
      ],
    })
    const actor = userEvent.setup()
    renderPage(<PlatformCompliancePage />)
    expect(await screen.findByText('Signed review recorded for the current wording')).toBeInTheDocument()
    expect(await screen.findByText('Adv. A. Counsel')).toBeInTheDocument()
    expect(screen.getByText('Current')).toBeInTheDocument()

    await actor.type(screen.getByLabelText('Reviewer name'), 'Adv. B. Counsel')
    await actor.type(screen.getByLabelText('Reviewer organisation'), 'Counsel LLP')
    fireEvent.change(screen.getByLabelText('Review date'), { target: { value: '2026-12-28' } })
    await actor.type(screen.getByLabelText('Version reviewed'), 'v1.1')
    const file = new File(['%PDF-1.4 signed'], 'signed-review.pdf', { type: 'application/pdf' })
    fireEvent.change(screen.getByLabelText('Signed review document'), { target: { files: [file] } })
    await actor.type(screen.getByLabelText('Sign-off step-up code'), '123456')
    await actor.click(screen.getByRole('button', { name: 'Record legal review sign-off' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/step-up', { code: '123456' })
      expect(api.post).toHaveBeenCalledWith(
        '/platform/compliance/reviews',
        expect.any(FormData),
        expect.objectContaining({
          headers: expect.objectContaining({ 'X-Step-Up-Token': 'step-up-1' }),
        }),
      )
    })
    expect(vi.mocked(billingApi.fetchComplianceReviewStatus)).toHaveBeenCalled()
  })
})
