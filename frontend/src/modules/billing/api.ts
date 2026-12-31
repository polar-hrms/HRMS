import { api } from '../../services/api'

export interface BillingConfig {
  livePaymentsEnabled: boolean
  razorpayConfigured: boolean
  webhookConfigured: boolean
  gatewayMode: 'RAZORPAY' | 'SIMULATED' | 'NONE'
  simulationEnabled: boolean
  testMode: boolean
  taxEnabled: boolean
  gstRatePercent: number
  sacCode: string
  supplierLegalName: string
  supplierAddress: string
  supplierState: string
  supplierGstin: string
  invoicePrefix: string
  settingsConfirmed: boolean
  bookMode?: 'DEMO' | 'LIVE' | 'UNCLASSIFIED'
  supplierCin?: string | null
  creditNotePrefix?: string
  ownerLiveSwitch?: boolean
  autopayEnabled?: boolean
}

export interface BillingPaymentAttempt {
  attemptId: string
  tenantId?: string
  orderId: string
  gatewayPaymentId: string | null
  reason: string
  status: string
  createdAt: string
}

export interface BillingEvent {
  eventId: string
  eventKey: string
  eventType: string
  tenantId: string | null
  aggregateId: string | null
  bookMode: string
  status: string
  attempts: number
  maxAttempts: number
  lastError: string | null
  nextAttemptAt: string | null
  createdAt: string
  processedAt: string | null
}

export interface BillingAlert {
  alertId: string
  alertType: string
  severity: string
  tenantId: string | null
  message: string
  status: string
  createdAt: string
  acknowledgedBy: string | null
  acknowledgedAt: string | null
}

export interface LedgerAccountRow {
  accountCode: string
  accountName: string
  accountType: string
  debitPaise: number
  creditPaise: number
  netDebitPaise?: number
}

export interface LedgerReport {
  bookMode: string
  generatedAt?: string
  trialBalance: {
    rows?: LedgerAccountRow[]
    accounts?: LedgerAccountRow[]
    totalDebitPaise?: number
    totalCreditPaise?: number
    differencePaise?: number
    balanced?: boolean
  }
  deferredRevenue: { balancePaise?: number; deferredRevenuePaise?: number }
  arAgeing?: Array<Record<string, unknown>>
  mrrMovement?: Record<string, unknown>
  cashPosition?: Record<string, unknown>
}

export interface BillingProfile {
  billingProfileId: string
  tenantId: string
  legalName: string
  address: string
  state: string
  stateCode?: string
  gstin: string | null
  billingEmail?: string | null
  updatedAt: string
}

export interface BillingProfileInput {
  legalName: string
  address: string
  state: string
  gstin?: string
  billingEmail?: string
}

export interface BillingQuote {
  planCode: string
  planName: string
  billingCycle: 'MONTHLY' | 'ANNUAL'
  orderKind: 'NEW' | 'RENEWAL' | 'UPGRADE' | 'DOWNGRADE' | 'CYCLE_CHANGE'
  downgradeScheduled: boolean
  effectiveDate: string | null
  periodStart: string
  periodEnd: string
  baseAmountPaise: number
  prorationCreditPaise: number
  taxablePaise: number
  taxRateBp: number
  cgstPaise: number
  sgstPaise: number
  igstPaise: number
  totalPaise: number
  taxApplied: boolean
  interState: boolean
  documentTitle: string
  currency: string
  livePaymentsEnabled: boolean
  razorpayConfigured: boolean
  gatewayMode: 'RAZORPAY' | 'SIMULATED' | 'NONE'
  testMode: boolean
}

export interface BillingOrder {
  orderId: string | null
  tenantId: string
  planCode: string
  planName: string
  billingCycle: 'MONTHLY' | 'ANNUAL'
  orderKind: string
  periodStart: string | null
  periodEnd: string | null
  baseAmountPaise: number
  prorationCreditPaise: number
  taxablePaise: number
  taxRateBp: number
  cgstPaise: number
  sgstPaise: number
  igstPaise: number
  totalPaise: number
  taxApplied: boolean
  currency: string
  orderStatus: string
  gateway: 'RAZORPAY' | 'SIMULATED' | 'OFFLINE' | 'NONE'
  gatewayOrderId: string | null
  razorpayKeyId: string | null
  downgradeScheduled: boolean
  effectiveDate: string | null
  createdAt: string
  testMode: boolean
}

export interface BillingPayment {
  paymentId: string
  tenantId: string
  orderId: string
  amountPaise: number
  tdsPaise: number
  grossPaise: number
  refundedPaise: number
  currency: string
  paymentStatus: 'CAPTURED' | 'PARTIALLY_REFUNDED' | 'REFUNDED' | 'FAILED'
  gateway: string
  gatewayPaymentId: string | null
  paymentReference: string | null
  paymentDate: string | null
  paidAt: string
  notes: string | null
}

export interface BillingInvoice {
  invoiceId: string
  tenantId: string
  orderId: string
  paymentId: string
  invoiceNumber: string
  financialYear: string
  documentTitle: string
  invoiceDate: string
  supplierLegalName: string
  supplierAddress: string
  supplierState: string
  supplierGstin: string | null
  recipientLegalName: string
  recipientAddress: string
  recipientState: string
  recipientGstin: string | null
  placeOfSupplyState: string
  sacCode: string | null
  planCode: string
  planName: string
  billingCycle: string
  periodStart: string
  periodEnd: string
  baseAmountPaise: number
  prorationCreditPaise: number
  taxablePaise: number
  taxRateBp: number
  cgstPaise: number
  sgstPaise: number
  igstPaise: number
  totalPaise: number
  currency: string
  taxApplied: boolean
  authorisedSignatory: string
  createdAt: string
  testMode: boolean
}

export interface BillingCreditNote {
  creditNoteId: string
  tenantId: string
  invoiceId: string
  paymentId: string
  creditNoteNumber: string
  financialYear: string
  creditNoteDate: string
  reason: string
  amountPaise: number
  taxableReversalPaise: number
  cgstPaise: number
  sgstPaise: number
  igstPaise: number
  totalPaise: number
  currency: string
  createdAt: string
  testMode: boolean
}

export interface PaymentResult {
  payment: BillingPayment
  invoice: BillingInvoice
  activated: boolean
  subscriptionStatus: string
  planCode: string
}

export interface OverdueTenant {
  tenantId: string
  tenantName: string
  tenantSlug: string
  planCode: string
  status: string
  periodEnd: string
  daysOverdue: number
  locked: boolean
}

export interface PlatformBillingSummary {
  generatedAt: string
  tenantCount: number
  trialCount: number
  activeCount: number
  pastDueCount: number
  mrr: number
  currency: string
  distribution?: Record<string, number>
}

export interface OfflinePaymentInput {
  tenantId: string
  planCode: string
  billingCycle: 'MONTHLY' | 'ANNUAL'
  reference: string
  paidOn: string
  amountPaise?: number
  tdsPaise?: number
  notes?: string
}

export interface RefundInput {
  paymentId: string
  amountPaise: number
  reason: string
}

export interface AutopayMandate {
  mandateId: string
  tenantId?: string
  tenantName?: string | null
  tenantSlug?: string | null
  method: 'CARD' | 'UPI'
  status: 'PENDING' | 'CONFIRMED' | 'REJECTED' | 'PAUSED' | 'CANCELLED' | 'EXPIRED'
  maxAmountPaise: number
  frequency: string
  planCode: string
  planName: string
  billingCycle: string
  consentGiven: boolean
  consentText: string
  consentedBy: string | null
  consentedAt: string
  gatewayCustomerId: string | null
  gatewayTokenId: string | null
  expiresAt: string | null
  cancelledAt: string | null
  cancelReason: string | null
  testMode: boolean
  bookMode: string
}

export interface AutopayDebit {
  debitId: string
  tenantId: string
  tenantName?: string | null
  tenantSlug?: string | null
  mandateId: string
  orderId: string | null
  planCode: string
  planName: string
  billingCycle: string
  periodStart: string
  periodEnd: string
  amountPaise: number
  status: string
  noticeSentAt: string | null
  chargeNotBefore: string | null
  noticeCount: number
  gatewayOrderId: string | null
  gatewayPaymentId: string | null
  attemptCount: number
  lastError: string | null
  nextRetryAt: string | null
  testMode: boolean
  bookMode: string
  createdAt: string
}

export interface AutopayStatus {
  enabled: boolean
  featureFlag: boolean
  testModeOnly: boolean
  message: string
  mandate: AutopayMandate | null
  nextDebit: AutopayDebit | null
  debits: AutopayDebit[]
  consentText: string
  cancelInstructions: string
  monthlyThresholdPaise: number
  frequency: string
}

export interface AutopayEnableResult {
  mandateId: string
  mandateStatus: string
  method: 'CARD' | 'UPI'
  maxAmountPaise: number
  frequency: string
  razorpayKeyId: string | null
  gatewayCustomerId: string | null
  gatewayOrderId: string | null
  consentText: string
  cancelInstructions: string
}

export interface ComplianceSignoff {
  signoffId: string
  reviewerName: string
  organisation: string
  reviewDate: string
  versionReviewed: string
  wordingHash: string
  documentFilename: string
  documentContentType: string
  documentSha256: string
  createdBy: string
  createdAt: string
  matchesCurrentWording: boolean
}

export interface ComplianceReviewStatus {
  status: 'NO_SIGNOFF' | 'SIGNED_CURRENT' | 'PENDING_REVIEW'
  currentWordingHash: string
  latestSignoff: ComplianceSignoff | null
  signoffs: ComplianceSignoff[]
}

export interface SignoffInput {
  reviewerName: string
  organisation: string
  reviewDate: string
  versionReviewed: string
  document: File
}

/** Formats integer paise as Indian rupees, for example 149900 -> ₹1,499.00. */
export function formatPaise(paise: number, currency = 'INR'): string {
  const value = Number(paise ?? 0) / 100
  const formatted = value.toLocaleString('en-IN', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })
  return `${currency === 'INR' ? '₹' : currency + ' '}${formatted}`
}

export function formatBillingDate(value: string | null | undefined): string {
  if (!value) {
    return '—'
  }
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return value
  }
  return date.toLocaleDateString('en-IN')
}

export async function fetchBillingConfig(): Promise<BillingConfig> {
  return (await api.get<BillingConfig>('/tenant/billing/config')).data
}

export async function fetchBillingProfile(): Promise<BillingProfile | null> {
  const response = await api.get<BillingProfile | ''>('/tenant/billing/profile')
  return response.data && typeof response.data === 'object' ? response.data : null
}

export async function saveBillingProfile(input: BillingProfileInput): Promise<BillingProfile> {
  const body: BillingProfileInput = {
    legalName: input.legalName.trim(),
    address: input.address.trim(),
    state: input.state.trim(),
  }
  if (input.gstin?.trim()) {
    body.gstin = input.gstin.trim().toUpperCase()
  }
  if (input.billingEmail?.trim()) {
    body.billingEmail = input.billingEmail.trim().toLowerCase()
  }
  return (await api.put<BillingProfile>('/tenant/billing/profile', body)).data
}

export async function fetchBillingQuote(
  planCode: string,
  billingCycle: 'MONTHLY' | 'ANNUAL',
): Promise<BillingQuote> {
  return (
    await api.post<BillingQuote>('/tenant/billing/quote', { planCode, billingCycle })
  ).data
}

export async function createBillingOrder(
  planCode: string,
  billingCycle: 'MONTHLY' | 'ANNUAL',
): Promise<BillingOrder> {
  return (
    await api.post<BillingOrder>('/tenant/billing/orders', { planCode, billingCycle })
  ).data
}

export async function simulateBillingOrder(orderId: string): Promise<PaymentResult> {
  return (await api.post<PaymentResult>(`/tenant/billing/orders/${orderId}/simulate`)).data
}

export async function verifyBillingPayment(
  orderId: string,
  payload: {
    razorpayPaymentId: string
    razorpaySignature: string
    razorpayOrderId?: string
  },
): Promise<PaymentResult> {
  return (await api.post<PaymentResult>(`/tenant/billing/orders/${orderId}/verify`, payload)).data
}

export async function fetchTenantPayments(): Promise<BillingPayment[]> {
  return (await api.get<BillingPayment[]>('/tenant/billing/payments')).data
}

export async function fetchTenantInvoices(): Promise<BillingInvoice[]> {
  return (await api.get<BillingInvoice[]>('/tenant/billing/invoices')).data
}

export async function fetchTenantCreditNotes(): Promise<BillingCreditNote[]> {
  return (await api.get<BillingCreditNote[]>('/tenant/billing/credit-notes')).data
}

export async function downloadTenantInvoicePdf(invoice: BillingInvoice): Promise<void> {
  const response = await api.get<Blob>(`/tenant/billing/invoices/${invoice.invoiceId}/pdf`, {
    responseType: 'blob',
  })
  triggerDownload(response.data, `invoice-${invoice.invoiceNumber}.pdf`)
}

export function triggerDownload(blob: Blob, filename: string) {
  const objectUrl = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = objectUrl
  anchor.download = filename
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  URL.revokeObjectURL(objectUrl)
}

export async function fetchPlatformBillingSummary(): Promise<PlatformBillingSummary> {
  return (await api.get<PlatformBillingSummary>('/platform/billing/summary')).data
}

export async function fetchPlatformPayments(tenantId?: string): Promise<BillingPayment[]> {
  return (
    await api.get<BillingPayment[]>('/platform/billing/payments', {
      params: tenantId ? { tenantId } : undefined,
    })
  ).data
}

export async function fetchPlatformInvoices(tenantId?: string): Promise<BillingInvoice[]> {
  return (
    await api.get<BillingInvoice[]>('/platform/billing/invoices', {
      params: tenantId ? { tenantId } : undefined,
    })
  ).data
}

export async function fetchOverdueTenants(): Promise<OverdueTenant[]> {
  return (await api.get<OverdueTenant[]>('/platform/billing/overdue')).data
}

export async function recordOfflinePayment(
  input: OfflinePaymentInput,
  stepUpToken: string,
): Promise<PaymentResult> {
  const body: Record<string, unknown> = {
    tenantId: input.tenantId,
    planCode: input.planCode.trim().toUpperCase(),
    billingCycle: input.billingCycle,
    reference: input.reference.trim(),
    paidOn: input.paidOn,
    notes: input.notes?.trim() ? input.notes.trim() : undefined,
  }
  if (input.amountPaise !== undefined && !Number.isNaN(input.amountPaise)) {
    body.amountPaise = input.amountPaise
  }
  if (input.tdsPaise !== undefined && !Number.isNaN(input.tdsPaise)) {
    body.tdsPaise = input.tdsPaise
  }
  return (
    await api.post<PaymentResult>('/platform/billing/offline-payments', body, {
      headers: { 'X-Step-Up-Token': stepUpToken },
    })
  ).data
}

export async function refundPlatformPayment(
  input: RefundInput,
  stepUpToken: string,
): Promise<{ payment: BillingPayment; creditNote: BillingCreditNote }> {
  return (
    await api.post('/platform/billing/refunds', input, {
      headers: { 'X-Step-Up-Token': stepUpToken },
    })
  ).data
}

function csvParams(from?: string, to?: string, bookMode?: string) {
  const params: Record<string, string> = {}
  if (from) params.from = from
  if (to) params.to = to
  if (bookMode) params.bookMode = bookMode
  return Object.keys(params).length > 0 ? params : undefined
}

export async function exportGstRegister(
  from?: string,
  to?: string,
  bookMode?: string,
): Promise<Blob> {
  const response = await api.get<Blob>('/platform/billing/gst-register', {
    responseType: 'blob',
    params: csvParams(from, to, bookMode),
  })
  return response.data
}

export async function exportGstr1(from?: string, to?: string, bookMode?: string): Promise<Blob> {
  const response = await api.get<Blob>('/platform/billing/gstr-1', {
    responseType: 'blob',
    params: csvParams(from, to, bookMode),
  })
  return response.data
}

export async function exportGstr3b(from?: string, to?: string, bookMode?: string): Promise<Blob> {
  const response = await api.get<Blob>('/platform/billing/gstr-3b', {
    responseType: 'blob',
    params: csvParams(from, to, bookMode),
  })
  return response.data
}

export async function fetchEInvoiceStatus(): Promise<Record<string, unknown>> {
  return (await api.get<Record<string, unknown>>('/platform/billing/e-invoice/status')).data
}

export async function fetchTenantPaymentAttempts(): Promise<BillingPaymentAttempt[]> {
  return (await api.get<BillingPaymentAttempt[]>('/tenant/billing/payment-attempts')).data
}

export async function fetchPlatformPaymentAttempts(
  tenantId?: string,
): Promise<BillingPaymentAttempt[]> {
  return (
    await api.get<BillingPaymentAttempt[]>('/platform/billing/payment-attempts', {
      params: tenantId ? { tenantId } : undefined,
    })
  ).data
}

export async function cancelTenantSubscription(
  reason: string,
): Promise<Record<string, unknown>> {
  return (await api.post('/tenant/billing/cancel', { reason: reason.trim() })).data
}

export async function cancelPlatformSubscription(
  tenantId: string,
  reason: string,
  stepUpToken: string,
): Promise<Record<string, unknown>> {
  return (
    await api.post(
      `/platform/billing/tenants/${tenantId}/cancel`,
      { reason: reason.trim() },
      { headers: { 'X-Step-Up-Token': stepUpToken } },
    )
  ).data
}

export async function emailTenantInvoice(invoiceId: string): Promise<Record<string, unknown>> {
  return (await api.post(`/tenant/billing/invoices/${invoiceId}/email`, {})).data
}

export async function emailPlatformInvoice(
  invoiceId: string,
  stepUpToken: string,
): Promise<Record<string, unknown>> {
  return (
    await api.post(
      `/platform/billing/invoices/${invoiceId}/email`,
      {},
      { headers: { 'X-Step-Up-Token': stepUpToken } },
    )
  ).data
}

export async function fetchTenantLedger(bookMode?: string): Promise<LedgerReport> {
  return (
    await api.get<LedgerReport>('/tenant/billing/ledger', {
      params: bookMode ? { bookMode } : undefined,
    })
  ).data
}

export async function exportTenantLedger(bookMode?: string): Promise<Blob> {
  return (
    await api.get<Blob>('/tenant/billing/ledger/export', {
      responseType: 'blob',
      params: bookMode ? { bookMode } : undefined,
    })
  ).data
}

export async function fetchPlatformLedger(bookMode?: string): Promise<LedgerReport> {
  return (
    await api.get<LedgerReport>('/platform/billing/ledger', {
      params: bookMode ? { bookMode } : undefined,
    })
  ).data
}

export async function exportPlatformLedger(bookMode?: string): Promise<Blob> {
  return (
    await api.get<Blob>('/platform/billing/ledger/export', {
      responseType: 'blob',
      params: bookMode ? { bookMode } : undefined,
    })
  ).data
}

export async function fetchPlatformEvents(
  status?: string,
  tenantId?: string,
): Promise<BillingEvent[]> {
  const params: Record<string, string> = {}
  if (status) params.status = status
  if (tenantId) params.tenantId = tenantId
  return (
    await api.get<BillingEvent[]>('/platform/billing/events', {
      params: Object.keys(params).length > 0 ? params : undefined,
    })
  ).data
}

export async function replayPlatformEvent(
  eventId: string,
  stepUpToken: string,
): Promise<BillingEvent> {
  return (
    await api.post<BillingEvent>(
      `/platform/billing/events/${eventId}/replay`,
      {},
      { headers: { 'X-Step-Up-Token': stepUpToken } },
    )
  ).data
}

export async function processPlatformEvents(
  stepUpToken: string,
): Promise<{ processed: number }> {
  return (
    await api.post<{ processed: number }>(
      '/platform/billing/events/process',
      {},
      { headers: { 'X-Step-Up-Token': stepUpToken } },
    )
  ).data
}

export async function fetchPlatformAlerts(
  includeAcknowledged = false,
): Promise<BillingAlert[]> {
  return (
    await api.get<BillingAlert[]>('/platform/billing/alerts', {
      params: { includeAcknowledged },
    })
  ).data
}

export async function acknowledgePlatformAlert(
  alertId: string,
  stepUpToken: string,
): Promise<BillingAlert> {
  return (
    await api.post<BillingAlert>(
      `/platform/billing/alerts/${alertId}/ack`,
      {},
      { headers: { 'X-Step-Up-Token': stepUpToken } },
    )
  ).data
}

export async function reconcileBilling(): Promise<{
  razorpayConfigured: boolean
  checked: number
  activated: number
  failed: number
  message: string
}> {
  return (await api.post('/platform/billing/reconcile', {})).data
}

export async function fetchAutopayStatus(): Promise<AutopayStatus> {
  return (await api.get<AutopayStatus>('/tenant/billing/autopay')).data
}

export async function enableAutopay(
  method: 'CARD' | 'UPI',
  consent: boolean,
): Promise<AutopayEnableResult> {
  return (
    await api.post<AutopayEnableResult>('/tenant/billing/autopay/enable', { method, consent })
  ).data
}

export async function cancelAutopay(reason: string): Promise<Record<string, unknown>> {
  return (
    await api.post('/tenant/billing/autopay/cancel', { reason: reason.trim() })
  ).data
}

export async function fetchPlatformMandates(tenantId?: string): Promise<AutopayMandate[]> {
  return (
    await api.get<AutopayMandate[]>('/platform/billing/mandates', {
      params: tenantId ? { tenantId } : undefined,
    })
  ).data
}

export async function fetchPlatformAutopayDebits(
  status?: string,
  tenantId?: string,
): Promise<AutopayDebit[]> {
  const params: Record<string, string> = {}
  if (status) params.status = status
  if (tenantId) params.tenantId = tenantId
  return (
    await api.get<AutopayDebit[]>('/platform/billing/autopay-debits', {
      params: Object.keys(params).length > 0 ? params : undefined,
    })
  ).data
}

export async function refundLateAutopayDebit(
  debitId: string,
): Promise<{ payment: BillingPayment; creditNote: BillingCreditNote }> {
  return (
    await api.post(`/platform/billing/autopay-debits/${debitId}/refund-late`, {})
  ).data
}

export async function fetchComplianceReviewStatus(): Promise<ComplianceReviewStatus> {
  return (await api.get<ComplianceReviewStatus>('/platform/compliance/reviews/status')).data
}

export async function uploadComplianceSignoff(
  input: SignoffInput,
  stepUpToken: string,
): Promise<ComplianceSignoff> {
  const form = new FormData()
  form.append('reviewerName', input.reviewerName.trim())
  form.append('organisation', input.organisation.trim())
  form.append('reviewDate', input.reviewDate)
  form.append('versionReviewed', input.versionReviewed.trim())
  form.append('document', input.document)
  return (
    await api.post<ComplianceSignoff>('/platform/compliance/reviews', form, {
      headers: { 'X-Step-Up-Token': stepUpToken, 'Content-Type': 'multipart/form-data' },
    })
  ).data
}

export async function downloadComplianceDocument(signoff: ComplianceSignoff): Promise<void> {
  const response = await api.get<Blob>(
    `/platform/compliance/reviews/${signoff.signoffId}/document`,
    { responseType: 'blob' },
  )
  triggerDownload(response.data, signoff.documentFilename)
}
