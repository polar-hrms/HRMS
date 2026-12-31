import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { TenantBillingPage } from './TenantBillingPage'
import * as billingApi from './api'
import * as platformApi from '../platform/api'

vi.mock('./api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api')>()
  return {
    ...actual,
    fetchBillingConfig: vi.fn(),
    fetchBillingProfile: vi.fn(),
    saveBillingProfile: vi.fn(),
    fetchBillingQuote: vi.fn(),
    createBillingOrder: vi.fn(),
    simulateBillingOrder: vi.fn(),
    verifyBillingPayment: vi.fn(),
    fetchTenantPayments: vi.fn(),
    fetchTenantInvoices: vi.fn(),
    fetchTenantCreditNotes: vi.fn(),
    downloadTenantInvoicePdf: vi.fn(),
    fetchTenantPaymentAttempts: vi.fn(),
    fetchTenantLedger: vi.fn(),
    fetchAutopayStatus: vi.fn(),
    enableAutopay: vi.fn(),
    cancelAutopay: vi.fn(),
    cancelTenantSubscription: vi.fn(),
    emailTenantInvoice: vi.fn(),
    exportTenantLedger: vi.fn(),
  }
})

vi.mock('../platform/api', () => ({
  fetchSubscriptionStatus: vi.fn(),
  fetchTenantPlans: vi.fn(),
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
      <TenantBillingPage />
    </QueryClientProvider>,
  )
}

const quote = {
  planCode: 'STARTER',
  planName: 'Starter',
  billingCycle: 'MONTHLY' as const,
  orderKind: 'NEW' as const,
  downgradeScheduled: false,
  effectiveDate: null,
  periodStart: '2026-12-28',
  periodEnd: '2027-01-28',
  baseAmountPaise: 149900,
  prorationCreditPaise: 0,
  taxablePaise: 149900,
  taxRateBp: 1800,
  cgstPaise: 13491,
  sgstPaise: 13491,
  igstPaise: 0,
  totalPaise: 176882,
  taxApplied: true,
  interState: false,
  documentTitle: 'Tax Invoice',
  currency: 'INR',
  livePaymentsEnabled: false,
  razorpayConfigured: false,
  gatewayMode: 'SIMULATED' as const,
  testMode: false,
}

describe('TenantBillingPage', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(platformApi.fetchSubscriptionStatus).mockResolvedValue({
      locked: true,
      status: 'PAST_DUE',
      subscriptionId: 'sub-1',
      planCode: 'STARTER',
      planName: 'Starter',
      currentPeriodStart: '2026-11-28',
      currentPeriodEnd: '2026-12-28',
      trialEndsAt: null,
      trialDaysRemaining: 0,
      trialExpired: false,
    })
    vi.mocked(platformApi.fetchTenantPlans).mockResolvedValue([
      {
        planId: 'plan-starter',
        code: 'STARTER',
        name: 'Starter',
        description: null,
        monthlyPrice: 1499,
        annualPrice: 14990,
        currencyCode: 'INR',
        trialDays: 14,
        publicPlan: true,
        sortOrder: 1,
        active: true,
        features: [],
      },
    ])
    vi.mocked(billingApi.fetchBillingConfig).mockResolvedValue({
      livePaymentsEnabled: false,
      razorpayConfigured: false,
      webhookConfigured: true,
      gatewayMode: 'SIMULATED',
      simulationEnabled: true,
      testMode: false,
      taxEnabled: true,
      gstRatePercent: 18,
      sacCode: '998314',
      supplierLegalName: 'Polar Technologies Pvt Ltd',
      supplierAddress: '1 Test Street',
      supplierState: 'Karnataka',
      supplierGstin: '29ABCDE1234F1Z5',
      invoicePrefix: 'INV',
      settingsConfirmed: false,
    })
    vi.mocked(billingApi.fetchBillingProfile).mockResolvedValue({
      billingProfileId: 'bp-1',
      tenantId: 'tenant-1',
      legalName: 'Acme Pvt Ltd',
      address: '42 Tenant Road',
      state: 'Karnataka',
      gstin: null,
      updatedAt: '2026-12-01T00:00:00Z',
    })
    vi.mocked(billingApi.fetchTenantPayments).mockResolvedValue([])
    vi.mocked(billingApi.fetchTenantPaymentAttempts).mockResolvedValue([])
    vi.mocked(billingApi.fetchTenantLedger).mockResolvedValue({
      bookMode: 'DEMO',
      trialBalance: {
        accounts: [
          {
            accountCode: '1000',
            accountName: 'Cash',
            accountType: 'ASSET',
            debitPaise: 100000,
            creditPaise: 0,
          },
        ],
        totalDebitPaise: 100000,
        totalCreditPaise: 100000,
        balanced: true,
        differencePaise: 0,
      },
      deferredRevenue: { deferredRevenuePaise: 0 },
    })
    vi.mocked(billingApi.fetchTenantInvoices).mockResolvedValue([
      {
        invoiceId: 'inv-1',
        tenantId: 'tenant-1',
        orderId: 'order-1',
        paymentId: 'pay-1',
        invoiceNumber: 'INV262700000001',
        financialYear: '2026-27',
        documentTitle: 'Tax Invoice',
        invoiceDate: '2026-12-01',
        supplierLegalName: 'Polar Technologies Pvt Ltd',
        supplierAddress: '1 Test Street',
        supplierState: 'Karnataka',
        supplierGstin: '29ABCDE1234F1Z5',
        recipientLegalName: 'Acme Pvt Ltd',
        recipientAddress: '42 Tenant Road',
        recipientState: 'Karnataka',
        recipientGstin: null,
        placeOfSupplyState: 'Karnataka',
        sacCode: '998314',
        planCode: 'STARTER',
        planName: 'Starter',
        billingCycle: 'MONTHLY',
        periodStart: '2026-12-01',
        periodEnd: '2027-01-01',
        baseAmountPaise: 149900,
        prorationCreditPaise: 0,
        taxablePaise: 149900,
        taxRateBp: 1800,
        cgstPaise: 13491,
        sgstPaise: 13491,
        igstPaise: 0,
        totalPaise: 176882,
        currency: 'INR',
        taxApplied: true,
        authorisedSignatory: 'Authorised Signatory',
        createdAt: '2026-12-01T00:00:00Z',
        testMode: false,
      },
    ])
    vi.mocked(billingApi.fetchTenantCreditNotes).mockResolvedValue([])
    vi.mocked(billingApi.fetchAutopayStatus).mockResolvedValue({
      enabled: false,
      featureFlag: false,
      testModeOnly: true,
      message: 'Auto-pay is turned off. Renew manually from this screen.',
      mandate: null,
      nextDebit: null,
      debits: [],
      consentText: 'I agree to monthly automatic debits up to the maximum amount shown.',
      cancelInstructions: 'Cancel auto-pay from Billing.',
      monthlyThresholdPaise: 1500000,
      frequency: 'MONTHLY',
    })
  })

  it('shows plan and renewal date for a locked tenant and lets it pay with a simulated signed payment', async () => {
    vi.mocked(billingApi.fetchBillingQuote).mockResolvedValue(quote)
    vi.mocked(billingApi.createBillingOrder).mockResolvedValue({
      orderId: 'order-2',
      tenantId: 'tenant-1',
      planCode: 'STARTER',
      planName: 'Starter',
      billingCycle: 'MONTHLY',
      orderKind: 'NEW',
      periodStart: '2026-12-28',
      periodEnd: '2027-01-28',
      baseAmountPaise: 149900,
      prorationCreditPaise: 0,
      taxablePaise: 149900,
      taxRateBp: 1800,
      cgstPaise: 13491,
      sgstPaise: 13491,
      igstPaise: 0,
      totalPaise: 176882,
      taxApplied: true,
      currency: 'INR',
      orderStatus: 'PENDING',
      gateway: 'SIMULATED',
      gatewayOrderId: 'order_order-2',
      razorpayKeyId: null,
      downgradeScheduled: false,
      effectiveDate: null,
      createdAt: '2026-12-28T00:00:00Z',
      testMode: false,
    })
    vi.mocked(billingApi.simulateBillingOrder).mockResolvedValue({
      payment: {
        paymentId: 'pay-2',
        tenantId: 'tenant-1',
        orderId: 'order-2',
        amountPaise: 176882,
        tdsPaise: 0,
        grossPaise: 176882,
        refundedPaise: 0,
        currency: 'INR',
        paymentStatus: 'CAPTURED',
        gateway: 'SIMULATED',
        gatewayPaymentId: 'pay_sim_1',
        paymentReference: null,
        paymentDate: null,
        paidAt: '2026-12-28T00:00:00Z',
        notes: null,
      },
      invoice: {
        ...(await billingApi.fetchTenantInvoices().then((rows) => rows[0]!)),
        invoiceId: 'inv-2',
        invoiceNumber: 'INV262700000002',
      },
      activated: true,
      subscriptionStatus: 'ACTIVE',
      planCode: 'STARTER',
    })
    const actor = userEvent.setup()
    renderPage()

    expect(await screen.findByRole('heading', { name: 'Starter' })).toBeInTheDocument()
    expect(await screen.findByText('Renewal date')).toBeInTheDocument()
    expect(screen.getByText(/workspace is locked/)).toBeInTheDocument()
    expect(await screen.findByLabelText('Billing legal name')).toHaveValue('Acme Pvt Ltd')

    await actor.click(screen.getByRole('button', { name: 'Monthly' }))
    expect(await screen.findByText(/Total: ₹1,768.82 · Tax Invoice/)).toBeInTheDocument()
    await actor.click(screen.getByRole('button', { name: 'Pay now' }))

    await waitFor(() => {
      expect(billingApi.createBillingOrder).toHaveBeenCalledWith('STARTER', 'MONTHLY')
      expect(billingApi.simulateBillingOrder).toHaveBeenCalledWith('order-2')
    })
    expect(
      await screen.findByText(/INV262700000002 issued for ₹1,768.82/),
    ).toBeInTheDocument()

    await actor.click(screen.getByRole('button', { name: 'Download PDF' }))
    await waitFor(() =>
      expect(billingApi.downloadTenantInvoicePdf).toHaveBeenCalled(),
    )
    expect(vi.mocked(billingApi.downloadTenantInvoicePdf).mock.calls[0]?.[0]).toMatchObject({
      invoiceNumber: 'INV262700000001',
    })
  })

  it('says clearly when gateway keys are missing and offers offline payment only', async () => {
    vi.mocked(billingApi.fetchBillingConfig).mockResolvedValue({
      livePaymentsEnabled: false,
      razorpayConfigured: false,
      webhookConfigured: false,
      gatewayMode: 'NONE',
      simulationEnabled: false,
      testMode: false,
      taxEnabled: false,
      gstRatePercent: 18,
      sacCode: '',
      supplierLegalName: '',
      supplierAddress: '',
      supplierState: '',
      supplierGstin: '',
      invoicePrefix: 'INV',
      settingsConfirmed: false,
    })
    vi.mocked(billingApi.fetchBillingQuote).mockResolvedValue({
      ...quote,
      gatewayMode: 'NONE',
      razorpayConfigured: false,
      testMode: false,
    })
    const actor = userEvent.setup()
    renderPage()

    expect(
      await screen.findByText(/Payment gateway keys are missing/),
    ).toBeInTheDocument()
    await actor.click(screen.getByRole('button', { name: 'Monthly' }))
    expect(
      await screen.findByText(
        'Online payment is unavailable. Pay by bank transfer; the platform owner records the offline payment.',
      ),
    ).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Pay now' })).not.toBeInTheDocument()
    expect(billingApi.createBillingOrder).not.toHaveBeenCalled()
  })

  it('opens Razorpay Checkout in test mode and verifies the payment to activate the plan', async () => {
    vi.mocked(billingApi.fetchBillingConfig).mockResolvedValue({
      livePaymentsEnabled: false,
      razorpayConfigured: true,
      webhookConfigured: true,
      gatewayMode: 'RAZORPAY',
      simulationEnabled: false,
      testMode: true,
      taxEnabled: false,
      gstRatePercent: 18,
      sacCode: '',
      supplierLegalName: '',
      supplierAddress: '',
      supplierState: '',
      supplierGstin: '',
      invoicePrefix: 'INV',
      settingsConfirmed: false,
    })
    vi.mocked(billingApi.fetchBillingQuote).mockResolvedValue({
      ...quote,
      gatewayMode: 'RAZORPAY',
      razorpayConfigured: true,
      testMode: true,
      taxApplied: false,
      documentTitle: 'TEST Invoice',
    })
    vi.mocked(billingApi.createBillingOrder).mockResolvedValue({
      orderId: 'order-test-1',
      tenantId: 'tenant-1',
      planCode: 'STARTER',
      planName: 'Starter',
      billingCycle: 'MONTHLY',
      orderKind: 'NEW',
      periodStart: '2026-12-28',
      periodEnd: '2027-01-28',
      baseAmountPaise: 149900,
      prorationCreditPaise: 0,
      taxablePaise: 149900,
      taxRateBp: 0,
      cgstPaise: 0,
      sgstPaise: 0,
      igstPaise: 0,
      totalPaise: 149900,
      taxApplied: false,
      currency: 'INR',
      orderStatus: 'PENDING',
      gateway: 'RAZORPAY',
      gatewayOrderId: 'order_stub_1',
      razorpayKeyId: 'rzp_test_stubkey',
      downgradeScheduled: false,
      effectiveDate: null,
      createdAt: '2026-12-28T00:00:00Z',
      testMode: true,
    })
    vi.mocked(billingApi.verifyBillingPayment).mockResolvedValue({
      payment: {
        paymentId: 'pay-test-1',
        tenantId: 'tenant-1',
        orderId: 'order-test-1',
        amountPaise: 149900,
        tdsPaise: 0,
        grossPaise: 149900,
        refundedPaise: 0,
        currency: 'INR',
        paymentStatus: 'CAPTURED',
        gateway: 'RAZORPAY',
        gatewayPaymentId: 'pay_test_1',
        paymentReference: null,
        paymentDate: null,
        paidAt: '2026-12-28T00:00:00Z',
        notes: null,
      },
      invoice: {
        ...(await billingApi.fetchTenantInvoices().then((rows) => rows[0]!)),
        invoiceId: 'inv-test-1',
        invoiceNumber: 'TEST262700000001',
        documentTitle: 'TEST Invoice',
        testMode: true,
      },
      activated: true,
      subscriptionStatus: 'ACTIVE',
      planCode: 'STARTER',
    })
    let options: Record<string, unknown> | undefined
    const open = vi.fn()
    class MockRazorpay {
      constructor(input: Record<string, unknown>) {
        options = input
      }
      open = open
    }
    vi.stubGlobal('Razorpay', MockRazorpay)
    const actor = userEvent.setup()
    renderPage()

    expect(await screen.findByText(/Test mode: Razorpay Checkout uses test keys/))
      .toBeInTheDocument()
    await actor.click(screen.getByRole('button', { name: 'Monthly' }))
    await actor.click(await screen.findByRole('button', { name: 'Pay now' }))

    await waitFor(() => expect(open).toHaveBeenCalled())
    expect(options).toMatchObject({
      key: 'rzp_test_stubkey',
      order_id: 'order_stub_1',
      amount: 149900,
      currency: 'INR',
    })
    const handler = options?.handler as (response: {
      razorpay_payment_id: string
      razorpay_signature: string
      razorpay_order_id?: string
    }) => Promise<void>
    await handler({
      razorpay_payment_id: 'pay_test_1',
      razorpay_signature: 'test_signature',
      razorpay_order_id: 'order_stub_1',
    })
    expect(billingApi.verifyBillingPayment).toHaveBeenCalledWith('order-test-1', {
      razorpayPaymentId: 'pay_test_1',
      razorpaySignature: 'test_signature',
      razorpayOrderId: 'order_stub_1',
    })
    expect(await screen.findByText(/TEST Invoice TEST262700000001 issued/))
      .toBeInTheDocument()
  })

  it('enables UPI auto-pay with explicit consent and opens Razorpay recurring authorisation', async () => {
    vi.mocked(billingApi.fetchAutopayStatus).mockResolvedValue({
      enabled: true,
      featureFlag: true,
      testModeOnly: true,
      message: 'Auto-pay is available.',
      mandate: null,
      nextDebit: null,
      debits: [],
      consentText: 'I agree to monthly automatic debits up to Rs 15000.00 including tax. Cancel at any time.',
      cancelInstructions: 'Cancel auto-pay from Billing; the subscription continues.',
      monthlyThresholdPaise: 1500000,
      frequency: 'MONTHLY',
    })
    vi.mocked(billingApi.enableAutopay).mockResolvedValue({
      mandateId: 'mandate-1',
      mandateStatus: 'PENDING',
      method: 'UPI',
      maxAmountPaise: 149900,
      frequency: 'MONTHLY',
      razorpayKeyId: 'rzp_test_stubkey',
      gatewayCustomerId: 'cust_stub_1',
      gatewayOrderId: 'order_auth_1',
      consentText: 'I agree to monthly automatic debits.',
      cancelInstructions: 'Cancel auto-pay from Billing.',
    })
    let options: Record<string, unknown> | undefined
    const open = vi.fn()
    class MockRazorpay {
      constructor(input: Record<string, unknown>) {
        options = input
      }
      open = open
    }
    vi.stubGlobal('Razorpay', MockRazorpay)
    const actor = userEvent.setup()
    renderPage()

    expect(await screen.findByText('Auto-pay (monthly)')).toBeInTheDocument()
    expect(
      await screen.findByText(/I agree to monthly automatic debits up to Rs 15000.00/),
    ).toBeInTheDocument()
    const enableButton = screen.getByRole('button', { name: 'Enable auto-pay' })
    expect(enableButton).toBeDisabled()
    await actor.click(screen.getByLabelText('Auto-pay consent'))
    expect(enableButton).toBeEnabled()
    await actor.click(enableButton)

    await waitFor(() => expect(open).toHaveBeenCalled())
    expect(billingApi.enableAutopay).toHaveBeenCalledWith('UPI', true)
    expect(options).toMatchObject({
      key: 'rzp_test_stubkey',
      order_id: 'order_auth_1',
      customer_id: 'cust_stub_1',
      recurring: '1',
    })
  })

  it('shows an active mandate with max amount, frequency and cancels auto-pay', async () => {
    vi.mocked(billingApi.fetchAutopayStatus).mockResolvedValue({
      enabled: true,
      featureFlag: true,
      testModeOnly: true,
      message: 'Auto-pay is available.',
      mandate: {
        mandateId: 'mandate-1',
        method: 'CARD',
        status: 'CONFIRMED',
        maxAmountPaise: 149900,
        frequency: 'MONTHLY',
        planCode: 'STARTER',
        planName: 'Starter',
        billingCycle: 'MONTHLY',
        consentGiven: true,
        consentText: 'I agree to monthly automatic debits.',
        consentedBy: 'user-1',
        consentedAt: '2026-12-28T00:00:00Z',
        gatewayCustomerId: 'cust_stub_1',
        gatewayTokenId: 'token_stub_1',
        expiresAt: null,
        cancelledAt: null,
        cancelReason: null,
        testMode: true,
        bookMode: 'DEMO',
      },
      nextDebit: {
        debitId: 'debit-1',
        tenantId: 'tenant-1',
        mandateId: 'mandate-1',
        orderId: null,
        planCode: 'STARTER',
        planName: 'Starter',
        billingCycle: 'MONTHLY',
        periodStart: '2027-01-28',
        periodEnd: '2027-02-28',
        amountPaise: 149900,
        status: 'NOTICE_SENT',
        noticeSentAt: '2027-01-27T00:00:00Z',
        chargeNotBefore: '2027-01-28T00:00:00Z',
        noticeCount: 1,
        gatewayOrderId: null,
        gatewayPaymentId: null,
        attemptCount: 0,
        lastError: null,
        nextRetryAt: null,
        testMode: true,
        bookMode: 'DEMO',
        createdAt: '2027-01-27T00:00:00Z',
      },
      debits: [],
      consentText: 'I agree to monthly automatic debits.',
      cancelInstructions: 'Cancel auto-pay from Billing; the subscription continues.',
      monthlyThresholdPaise: 1500000,
      frequency: 'MONTHLY',
    })
    vi.mocked(billingApi.cancelAutopay).mockResolvedValue({ status: 'CANCELLED' })
    const actor = userEvent.setup()
    renderPage()

    expect(await screen.findByText('₹1,499.00 per charge')).toBeInTheDocument()
    expect(screen.getAllByText('Monthly').length).toBeGreaterThan(0)
    expect(screen.getByText('CONFIRMED')).toBeInTheDocument()
    await actor.type(screen.getByLabelText('Auto-pay cancellation reason'), 'Too costly')
    await actor.click(screen.getByRole('button', { name: 'Cancel auto-pay' }))
    await waitFor(() => expect(billingApi.cancelAutopay).toHaveBeenCalledWith('Too costly'))
  })

  it('saves the billing profile with legal name, state, address and GSTIN', async () => {
    vi.mocked(billingApi.saveBillingProfile).mockResolvedValue({
      billingProfileId: 'bp-1',
      tenantId: 'tenant-1',
      legalName: 'Acme Pvt Ltd',
      address: '42 Tenant Road',
      state: 'Karnataka',
      gstin: '27ABCDE1234F1Z5',
      updatedAt: '2026-12-28T00:00:00Z',
    })
    const actor = userEvent.setup()
    renderPage()
    const legalName = await screen.findByLabelText('Billing legal name')
    await waitFor(() => expect(legalName).toHaveValue('Acme Pvt Ltd'))
    const gstin = screen.getByLabelText('Billing GSTIN')
    await actor.type(gstin, '27abcde1234f1z5')
    await actor.click(screen.getByRole('button', { name: 'Save billing profile' }))
    await waitFor(() => expect(billingApi.saveBillingProfile).toHaveBeenCalled())
    expect(vi.mocked(billingApi.saveBillingProfile).mock.calls[0]?.[0]).toEqual({
      legalName: 'Acme Pvt Ltd',
      address: '42 Tenant Road',
      state: 'Karnataka',
      gstin: '27ABCDE1234F1Z5',
    })
  })
})
