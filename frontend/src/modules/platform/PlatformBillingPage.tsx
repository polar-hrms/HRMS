import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { api } from '../../services/api'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { StatCard } from '../../components/ui/StatCard'
import { useToast } from '../../components/ui/toastContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import { isPlatformOwner } from '../../auth/platformRoles'
import type { SubscriptionRequest } from './api'
import { stepUpFieldLabel, stepUpPayload, stepUpRequirement } from './stepUp'
import {
  acknowledgePlatformAlert,
  cancelPlatformSubscription,
  exportGstRegister,
  exportGstr1,
  exportGstr3b,
  exportPlatformLedger,
  fetchEInvoiceStatus,
  fetchOverdueTenants,
  fetchPlatformAlerts,
  fetchPlatformAutopayDebits,
  fetchPlatformBillingSummary,
  fetchPlatformEvents,
  fetchPlatformInvoices,
  fetchPlatformLedger,
  fetchPlatformMandates,
  fetchPlatformPaymentAttempts,
  fetchPlatformPayments,
  formatBillingDate,
  formatPaise,
  processPlatformEvents,
  reconcileBilling,
  recordOfflinePayment,
  refundLateAutopayDebit,
  refundPlatformPayment,
  replayPlatformEvent,
  triggerDownload,
  type AutopayDebit,
  type AutopayMandate,
  type BillingAlert,
  type BillingEvent,
  type BillingInvoice,
  type BillingPayment,
  type BillingPaymentAttempt,
  type LedgerReport,
  type OverdueTenant,
} from '../billing/api'
import type { PageResponse } from './api'
import type { PlatformTenantSummary } from '../../types/auth'

const INITIAL_PAID_ON = new Date().toISOString().slice(0, 10)

interface BillingSummary {
  generatedAt: string
  tenantCount: number
  activeTenantCount?: number
  suspendedTenantCount?: number
  trialCount: number
  activeCount: number
  pastDueCount: number
  mrr: number
  currency: string
  byStatus?: Record<string, number>
  byPlan?: Record<string, number>
}

export function PlatformBillingPage() {
  const query = useQuery({
    queryKey: ['platform-billing'],
    queryFn: async () => (await api.get<BillingSummary>('/platform/dashboard/billing')).data,
    retry: false,
  })

  return (
    <div className="space-y-4">
      <PageHeader
        title="Billing overview"
        description="Subscription counts, MRR, status split and plan distribution across tenants."
      />
      {query.isLoading && <Card>Loading billing summary…</Card>}
      {query.isError && (
        <p role="alert" className="rounded-lg bg-red-50 p-4 text-sm text-red-800">
          Unable to load billing summary.
        </p>
      )}
      {query.data && (
        <>
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <StatCard label="Tenants" value={query.data.tenantCount} />
            <StatCard label="Active subscriptions" value={query.data.activeCount} />
            <StatCard label="Trial subscriptions" value={query.data.trialCount} />
            <StatCard
              label="Past due"
              value={query.data.pastDueCount}
              tone={query.data.pastDueCount > 0 ? 'danger' : undefined}
            />
            <StatCard
              label="Suspended tenants"
              value={query.data.suspendedTenantCount ?? 0}
              tone={(query.data.suspendedTenantCount ?? 0) > 0 ? 'danger' : undefined}
            />
            <StatCard
              label="MRR"
              value={`${query.data.currency} ${Number(query.data.mrr ?? 0).toLocaleString('en-IN')}`}
            />
          </div>

          <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
            <Card>
              <h2 className="text-base font-semibold text-text-primary">By status</h2>
              <ul className="mt-3 space-y-1 text-sm">
                {Object.entries(query.data.byStatus ?? {}).map(([status, count]) => (
                  <li key={status} className="flex justify-between">
                    <span className="text-text-secondary">{status}</span>
                    <span className="font-medium text-text-primary">{count}</span>
                  </li>
                ))}
              </ul>
            </Card>
            <Card>
              <h2 className="text-base font-semibold text-text-primary">By plan</h2>
              <ul className="mt-3 space-y-1 text-sm">
                {Object.entries(query.data.byPlan ?? {}).map(([plan, count]) => (
                  <li key={plan} className="flex justify-between">
                    <span className="text-text-secondary">{plan}</span>
                    <span className="font-medium text-text-primary">{count}</span>
                  </li>
                ))}
              </ul>
              <Link
                to="/dashboard/platform/plans"
                className="mt-3 inline-block text-sm font-medium text-brand-blue hover:underline"
              >
                Manage subscription plans
              </Link>
            </Card>
          </div>
        </>
      )}
      <PlatformBillingConsole />
      <PendingSubscriptionRequests />
    </div>
  )
}

interface PendingAction {
  requestId: string
  action: 'approve' | 'reject'
  tenantLabel: string
  planLabel: string
}

/**
 * Part A platform billing console: real payments, offline bank-transfer entry
 * with TDS, invoices, refunds with step-up and credit note, overdue tenants,
 * GST register export, reconciliation and MRR from real paid subscriptions.
 */
function PlatformBillingConsole() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const canWrite =
    isPlatformOwner(user) || (user?.roles.includes('PLATFORM_BILLING') ?? false)
  const canReadBilling =
    canWrite || (user?.roles.includes('PLATFORM_AUDITOR') ?? false)
  const [credential, setCredential] = useState('')
  const [offline, setOffline] = useState({
    tenantId: '',
    planCode: 'STARTER',
    billingCycle: 'MONTHLY' as 'MONTHLY' | 'ANNUAL',
    reference: '',
    paidOn: INITIAL_PAID_ON,
    amountRupees: '',
    tdsRupees: '',
    notes: '',
  })
  const [refund, setRefund] = useState({ paymentId: '', amountRupees: '', reason: '' })
  const [cancelForm, setCancelForm] = useState({ tenantId: '', reason: '' })
  const [reconcileMessage, setReconcileMessage] = useState<string | null>(null)

  const summaryQuery = useQuery({
    queryKey: ['platform-billing-console-summary'],
    queryFn: fetchPlatformBillingSummary,
    enabled: canReadBilling,
    retry: false,
  })
  const paymentsQuery = useQuery({
    queryKey: ['platform-billing-console-payments'],
    queryFn: () => fetchPlatformPayments(),
    enabled: canReadBilling,
    retry: false,
  })
  const invoicesQuery = useQuery({
    queryKey: ['platform-billing-console-invoices'],
    queryFn: () => fetchPlatformInvoices(),
    enabled: canReadBilling,
    retry: false,
  })
  const overdueQuery = useQuery({
    queryKey: ['platform-billing-console-overdue'],
    queryFn: fetchOverdueTenants,
    enabled: canReadBilling,
    retry: false,
  })
  const tenantsQuery = useQuery({
    queryKey: ['platform-billing-console-tenants'],
    queryFn: async () =>
      (
        await api.get<PageResponse<PlatformTenantSummary>>('/platform/tenants', {
          params: { page: 0, size: 100 },
        })
      ).data,
    enabled: canWrite,
    retry: false,
  })
  const ledgerQuery = useQuery({
    queryKey: ['platform-billing-console-ledger'],
    queryFn: () => fetchPlatformLedger(),
    enabled: canReadBilling,
    retry: false,
  })
  const eventsQuery = useQuery({
    queryKey: ['platform-billing-console-events'],
    queryFn: () => fetchPlatformEvents(),
    enabled: canReadBilling,
    retry: false,
  })
  const alertsQuery = useQuery({
    queryKey: ['platform-billing-console-alerts'],
    queryFn: () => fetchPlatformAlerts(),
    enabled: canReadBilling,
    retry: false,
  })
  const attemptsQuery = useQuery({
    queryKey: ['platform-billing-console-attempts'],
    queryFn: () => fetchPlatformPaymentAttempts(),
    enabled: canReadBilling,
    retry: false,
  })
  const mandatesQuery = useQuery({
    queryKey: ['platform-billing-console-mandates'],
    queryFn: () => fetchPlatformMandates(),
    enabled: canReadBilling,
    retry: false,
  })
  const autopayDebitsQuery = useQuery({
    queryKey: ['platform-billing-console-autopay-debits'],
    queryFn: () => fetchPlatformAutopayDebits(),
    enabled: canReadBilling,
    retry: false,
  })
  const eInvoiceQuery = useQuery({
    queryKey: ['platform-billing-console-einvoice'],
    queryFn: fetchEInvoiceStatus,
    enabled: canReadBilling,
    retry: false,
  })

  const invalidate = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['platform-billing'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-summary'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-payments'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-invoices'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-overdue'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-ledger'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-events'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-alerts'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-attempts'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-mandates'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-billing-console-autopay-debits'] }),
      queryClient.invalidateQueries({ queryKey: ['platform-subscription-requests', 'PENDING'] }),
    ])
  }

  const stepUp = async () => {
    if (!credential.trim()) {
      throw new Error(stepUpRequirement(user))
    }
    const response = await api.post<{ stepUpToken: string }>(
      '/auth/step-up',
      stepUpPayload(user, credential),
    )
    return response.data.stepUpToken
  }

  const offlineMutation = useMutation({
    mutationFn: async () => {
      const token = await stepUp()
      return recordOfflinePayment(
        {
          tenantId: offline.tenantId,
          planCode: offline.planCode,
          billingCycle: offline.billingCycle,
          reference: offline.reference,
          paidOn: offline.paidOn,
          amountPaise: offline.amountRupees.trim()
            ? Math.round(Number(offline.amountRupees) * 100) : undefined,
          tdsPaise: offline.tdsRupees.trim()
            ? Math.round(Number(offline.tdsRupees) * 100) : undefined,
          notes: offline.notes,
        },
        token,
      )
    },
    onSuccess: async (result) => {
      push({
        tone: 'success',
        title: `Offline payment recorded. ${result.invoice.documentTitle} ${result.invoice.invoiceNumber} issued.`,
      })
      setCredential('')
      setOffline((prev) => ({ ...prev, reference: '', amountRupees: '', tdsRupees: '', notes: '' }))
      await invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to record the offline payment',
        description: apiErrorMessage(error, 'Check the reference, amount and TDS.'),
      }),
  })

  const refundMutation = useMutation({
    mutationFn: async () => {
      const token = await stepUp()
      return refundPlatformPayment(
        {
          paymentId: refund.paymentId,
          amountPaise: Math.round(Number(refund.amountRupees) * 100),
          reason: refund.reason.trim(),
        },
        token,
      )
    },
    onSuccess: async (result) => {
      push({
        tone: 'success',
        title: `Refund recorded with credit note ${result.creditNote.creditNoteNumber}.`,
      })
      setCredential('')
      setRefund({ paymentId: '', amountRupees: '', reason: '' })
      await invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to record the refund',
        description: apiErrorMessage(error, 'Check the payment, amount and reason.'),
      }),
  })

  const refundLateMutation = useMutation({
    mutationFn: (debitId: string) => refundLateAutopayDebit(debitId),
    onSuccess: async (result) => {
      push({
        tone: 'success',
        title: `Late auto-pay payment refunded with credit note ${result.creditNote.creditNoteNumber}.`,
      })
      await invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to refund the late auto-pay payment',
        description: apiErrorMessage(error, 'Only a reviewed late success can be refunded.'),
      }),
  })

  const exportMutation = useMutation({
    mutationFn: () => exportGstRegister(),
    onSuccess: (blob) => {
      triggerDownload(blob, 'gst-register.csv')
      push({ tone: 'success', title: 'GST register exported.' })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to export the GST register',
        description: apiErrorMessage(error, 'The GST register could not be exported.'),
      }),
  })

  const reconcileMutation = useMutation({
    mutationFn: reconcileBilling,
    onSuccess: async (result) => {
      setReconcileMessage(result.message)
      await invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to reconcile payments',
        description: apiErrorMessage(error, 'Reconciliation did not complete.'),
      }),
  })

  const gstr1Mutation = useMutation({
    mutationFn: () => exportGstr1(),
    onSuccess: (blob) => {
      triggerDownload(blob, 'gstr-1-summary.csv')
      push({ tone: 'success', title: 'GSTR-1 summary exported (DEMO marked).' })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to export GSTR-1 summary',
        description: apiErrorMessage(error, 'The GSTR-1 summary could not be exported.'),
      }),
  })

  const gstr3bMutation = useMutation({
    mutationFn: () => exportGstr3b(),
    onSuccess: (blob) => {
      triggerDownload(blob, 'gstr-3b-summary.csv')
      push({ tone: 'success', title: 'GSTR-3B summary exported (DEMO marked).' })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to export GSTR-3B summary',
        description: apiErrorMessage(error, 'The GSTR-3B summary could not be exported.'),
      }),
  })

  const ledgerExportMutation = useMutation({
    mutationFn: () => exportPlatformLedger(),
    onSuccess: (blob) => {
      triggerDownload(blob, 'platform-ledger.csv')
      push({ tone: 'success', title: 'Ledger exported.' })
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to export the ledger',
        description: apiErrorMessage(error, 'The ledger could not be exported.'),
      }),
  })

  const replayMutation = useMutation({
    mutationFn: async (eventId: string) => {
      const token = await stepUp()
      return replayPlatformEvent(eventId, token)
    },
    onSuccess: async () => {
      push({ tone: 'success', title: 'Event queued for replay.' })
      await invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to replay the event',
        description: apiErrorMessage(error, 'Enter the step-up code and try again.'),
      }),
  })

  const processEventsMutation = useMutation({
    mutationFn: async () => {
      const token = await stepUp()
      return processPlatformEvents(token)
    },
    onSuccess: async (result) => {
      push({ tone: 'success', title: `Processed ${result.processed} due billing events.` })
      await invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to process billing events',
        description: apiErrorMessage(error, 'Enter the step-up code and try again.'),
      }),
  })

  const alertAckMutation = useMutation({
    mutationFn: async (alertId: string) => {
      const token = await stepUp()
      return acknowledgePlatformAlert(alertId, token)
    },
    onSuccess: async () => {
      push({ tone: 'success', title: 'Alert acknowledged.' })
      await invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to acknowledge the alert',
        description: apiErrorMessage(error, 'Enter the step-up code and try again.'),
      }),
  })

  const cancelMutation = useMutation({
    mutationFn: async () => {
      const token = await stepUp()
      return cancelPlatformSubscription(cancelForm.tenantId, cancelForm.reason, token)
    },
    onSuccess: async () => {
      push({
        tone: 'success',
        title: 'Subscription cancellation scheduled for the end of the paid period.',
      })
      setCancelForm({ tenantId: '', reason: '' })
      await invalidate()
    },
    onError: (error) =>
      push({
        tone: 'error',
        title: 'Unable to cancel the subscription',
        description: apiErrorMessage(error, 'Check the tenant, reason and step-up code.'),
      }),
  })

  if (!canReadBilling) {
    return null
  }

  const summary = summaryQuery.data
  const payments = Array.isArray(paymentsQuery.data) ? paymentsQuery.data : []
  const invoices = Array.isArray(invoicesQuery.data) ? invoicesQuery.data : []
  const overdue = Array.isArray(overdueQuery.data) ? overdueQuery.data : []
  const tenants = Array.isArray(tenantsQuery.data?.content) ? tenantsQuery.data.content : []
  const refundable = payments.filter(
    (payment) => payment.amountPaise - payment.refundedPaise > 0,
  )
  const ledger: LedgerReport | undefined = ledgerQuery.data
  const ledgerAccounts = ledger?.trialBalance?.accounts ?? ledger?.trialBalance?.rows ?? []
  const events = Array.isArray(eventsQuery.data) ? eventsQuery.data : []
  const alerts = Array.isArray(alertsQuery.data) ? alertsQuery.data : []
  const attempts = Array.isArray(attemptsQuery.data) ? attemptsQuery.data : []
  const mandates = Array.isArray(mandatesQuery.data) ? mandatesQuery.data : []
  const autopayDebits = Array.isArray(autopayDebitsQuery.data) ? autopayDebitsQuery.data : []
  const attentionDebits = autopayDebits.filter((debit) =>
    ['FAILED', 'NEEDS_CONSENT', 'LATE_SUCCESS', 'CHARGING'].includes(debit.status),
  )

  return (
    <Card className="space-y-4" padded={false}>
      <div className="flex flex-wrap items-start justify-between gap-2 border-b border-border-subtle px-5 py-4">
        <div>
          <h2 className="text-base font-semibold text-text-primary">Billing console</h2>
          <p className="mt-1 text-sm text-text-secondary">
            Real paid subscriptions, payments, invoices, refunds, overdue tenants and GST register.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button
            size="sm"
            variant="secondary"
            loading={exportMutation.isPending}
            onClick={() => exportMutation.mutate()}
          >
            Export GST register
          </Button>
          <Button
            size="sm"
            variant="secondary"
            loading={gstr1Mutation.isPending}
            onClick={() => gstr1Mutation.mutate()}
          >
            Export GSTR-1 summary
          </Button>
          <Button
            size="sm"
            variant="secondary"
            loading={gstr3bMutation.isPending}
            onClick={() => gstr3bMutation.mutate()}
          >
            Export GSTR-3B summary
          </Button>
          <Button
            size="sm"
            variant="secondary"
            loading={ledgerExportMutation.isPending}
            onClick={() => ledgerExportMutation.mutate()}
          >
            Export ledger CSV
          </Button>
          {canWrite && (
            <Button
              size="sm"
              variant="secondary"
              loading={reconcileMutation.isPending}
              onClick={() => reconcileMutation.mutate()}
            >
              Reconcile missed payments
            </Button>
          )}
        </div>
      </div>
      <div className="space-y-4 px-5 pb-5">
        {reconcileMessage && (
          <p role="status" className="rounded-lg bg-surface-muted p-3 text-sm text-text-secondary">
            {reconcileMessage}
          </p>
        )}
        {summary && (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            <StatCard
              label="MRR (real paid subscriptions)"
              value={`${summary.currency} ${Number(summary.mrr ?? 0).toLocaleString('en-IN')}`}
            />
            <StatCard label="Active paid/trial subscriptions" value={summary.activeCount} />
            <StatCard
              label="Past due"
              value={summary.pastDueCount}
              tone={summary.pastDueCount > 0 ? 'danger' : undefined}
            />
          </div>
        )}

        {canWrite && (
          <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
            <div className="space-y-2 rounded-lg border border-border-subtle p-3">
              <h3 className="text-sm font-semibold text-text-primary">Record offline payment</h3>
              <p className="text-xs text-text-secondary">
                Bank transfer with reference, date, amount and any TDS. Step-up is required.
              </p>
              <label className="block text-xs font-medium text-text-secondary">
                Tenant
                <select
                  aria-label="Offline payment tenant"
                  value={offline.tenantId}
                  onChange={(event) =>
                    setOffline((prev) => ({ ...prev, tenantId: event.target.value }))
                  }
                  className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
                >
                  <option value="">Select a tenant</option>
                  {tenants.map((tenant) => (
                    <option key={tenant.tenantId} value={tenant.tenantId}>
                      {tenant.displayName} ({tenant.slug})
                    </option>
                  ))}
                </select>
              </label>
              <div className="grid grid-cols-2 gap-2">
                <label className="block text-xs font-medium text-text-secondary">
                  Plan code
                  <input
                    aria-label="Offline plan code"
                    value={offline.planCode}
                    onChange={(event) =>
                      setOffline((prev) => ({ ...prev, planCode: event.target.value }))
                    }
                    className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                  />
                </label>
                <label className="block text-xs font-medium text-text-secondary">
                  Billing cycle
                  <select
                    aria-label="Offline billing cycle"
                    value={offline.billingCycle}
                    onChange={(event) =>
                      setOffline((prev) => ({
                        ...prev,
                        billingCycle: event.target.value as 'MONTHLY' | 'ANNUAL',
                      }))
                    }
                    className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
                  >
                    <option value="MONTHLY">Monthly</option>
                    <option value="ANNUAL">Annual</option>
                  </select>
                </label>
                <label className="block text-xs font-medium text-text-secondary">
                  Bank reference
                  <input
                    aria-label="Offline payment reference"
                    value={offline.reference}
                    onChange={(event) =>
                      setOffline((prev) => ({ ...prev, reference: event.target.value }))
                    }
                    className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                  />
                </label>
                <label className="block text-xs font-medium text-text-secondary">
                  Payment date
                  <input
                    type="date"
                    aria-label="Offline payment date"
                    value={offline.paidOn}
                    onChange={(event) =>
                      setOffline((prev) => ({ ...prev, paidOn: event.target.value }))
                    }
                    className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                  />
                </label>
                <label className="block text-xs font-medium text-text-secondary">
                  Amount received (₹, optional)
                  <input
                    type="number"
                    min={0}
                    step="0.01"
                    aria-label="Offline amount received"
                    value={offline.amountRupees}
                    onChange={(event) =>
                      setOffline((prev) => ({ ...prev, amountRupees: event.target.value }))
                    }
                    className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                  />
                </label>
                <label className="block text-xs font-medium text-text-secondary">
                  TDS deducted (₹, optional)
                  <input
                    type="number"
                    min={0}
                    step="0.01"
                    aria-label="Offline TDS deducted"
                    value={offline.tdsRupees}
                    onChange={(event) =>
                      setOffline((prev) => ({ ...prev, tdsRupees: event.target.value }))
                    }
                    className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                  />
                </label>
              </div>
              <label className="block text-xs font-medium text-text-secondary">
                Notes (optional)
                <input
                  aria-label="Offline payment notes"
                  value={offline.notes}
                  onChange={(event) =>
                    setOffline((prev) => ({ ...prev, notes: event.target.value }))
                  }
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                />
              </label>
            </div>

            <div className="space-y-2 rounded-lg border border-border-subtle p-3">
              <h3 className="text-sm font-semibold text-text-primary">Refund payment</h3>
              <p className="text-xs text-text-secondary">
                Owner or Billing only. Step-up and a reason are required; a credit note is issued.
              </p>
              <label className="block text-xs font-medium text-text-secondary">
                Payment
                <select
                  aria-label="Refund payment"
                  value={refund.paymentId}
                  onChange={(event) =>
                    setRefund((prev) => ({ ...prev, paymentId: event.target.value }))
                  }
                  className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
                >
                  <option value="">Select a payment</option>
                  {refundable.map((payment) => (
                    <option key={payment.paymentId} value={payment.paymentId}>
                      {payment.paymentId.slice(0, 8)} · {formatPaise(payment.amountPaise)} ·{' '}
                      {payment.paymentStatus}
                    </option>
                  ))}
                </select>
              </label>
              <label className="block text-xs font-medium text-text-secondary">
                Refund amount (₹)
                <input
                  type="number"
                  min={0}
                  step="0.01"
                  aria-label="Refund amount"
                  value={refund.amountRupees}
                  onChange={(event) =>
                    setRefund((prev) => ({ ...prev, amountRupees: event.target.value }))
                  }
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                />
              </label>
              <label className="block text-xs font-medium text-text-secondary">
                Reason
                <textarea
                  aria-label="Refund reason"
                  rows={2}
                  value={refund.reason}
                  onChange={(event) =>
                    setRefund((prev) => ({ ...prev, reason: event.target.value }))
                  }
                  className="mt-1 block w-full rounded-lg border border-border-default px-3 py-2 text-sm"
                />
              </label>
            </div>
          </div>
        )}

        {canWrite && (
          <div className="space-y-2 rounded-lg bg-surface-muted p-3">
            <div>
              <span className="block text-xs font-medium text-text-secondary">
                {stepUpFieldLabel(user)}
              </span>
              <input
                type="password"
                aria-label="Billing step-up code"
                value={credential}
                onChange={(event) => setCredential(event.target.value)}
                autoComplete="one-time-code"
                className="mt-1 block w-full max-w-sm rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
              />
            </div>
            <div className="flex flex-wrap gap-2">
              <Button
                size="sm"
                loading={offlineMutation.isPending}
                disabled={
                  !offline.tenantId || !offline.reference.trim() || !credential.trim()
                }
                onClick={() => offlineMutation.mutate()}
              >
                Record offline payment
              </Button>
              <Button
                size="sm"
                variant="secondary"
                loading={refundMutation.isPending}
                disabled={
                  !refund.paymentId || !refund.reason.trim() || !refund.amountRupees.trim()
                  || !credential.trim()
                }
                onClick={() => refundMutation.mutate()}
              >
                Record refund
              </Button>
            </div>
          </div>
        )}

        <div>
          <h3 className="text-sm font-semibold text-text-primary">Overdue tenants</h3>
          {overdueQuery.isError && (
            <p role="alert" className="mt-1 text-sm text-red-700">
              Unable to load overdue tenants.
            </p>
          )}
          {overdue.length === 0 ? (
            <p className="mt-1 text-sm text-text-secondary">No overdue tenants.</p>
          ) : (
            <div className="mt-2 overflow-x-auto">
              <table className="min-w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                    <th className="py-2 pr-4">Tenant</th>
                    <th className="py-2 pr-4">Plan</th>
                    <th className="py-2 pr-4">Status</th>
                    <th className="py-2 pr-4">Period end</th>
                    <th className="py-2 pr-4">Days overdue</th>
                    <th className="py-2 pr-4">Locked</th>
                  </tr>
                </thead>
                <tbody>
                  {overdue.map((tenant: OverdueTenant) => (
                    <tr key={tenant.tenantId} className="border-b border-border-default/60">
                      <td className="py-2 pr-4">{tenant.tenantName}</td>
                      <td className="py-2 pr-4">{tenant.planCode}</td>
                      <td className="py-2 pr-4">{tenant.status}</td>
                      <td className="py-2 pr-4">{formatBillingDate(tenant.periodEnd)}</td>
                      <td className="py-2 pr-4 tabular-nums">{tenant.daysOverdue}</td>
                      <td className="py-2 pr-4">{tenant.locked ? 'Yes' : 'No (grace)'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div>
          <h3 className="text-sm font-semibold text-text-primary">Payments</h3>
          {paymentsQuery.isError && (
            <p role="alert" className="mt-1 text-sm text-red-700">
              Unable to load payments.
            </p>
          )}
          {payments.length === 0 ? (
            <p className="mt-1 text-sm text-text-secondary">No payments recorded yet.</p>
          ) : (
            <div className="mt-2 overflow-x-auto">
              <table className="min-w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                    <th className="py-2 pr-4">Paid</th>
                    <th className="py-2 pr-4">Gateway</th>
                    <th className="py-2 pr-4">Reference</th>
                    <th className="py-2 pr-4">Amount</th>
                    <th className="py-2 pr-4">TDS</th>
                    <th className="py-2 pr-4">Refunded</th>
                    <th className="py-2 pr-4">Status</th>
                  </tr>
                </thead>
                <tbody>
                  {payments.map((payment: BillingPayment) => (
                    <tr key={payment.paymentId} className="border-b border-border-default/60">
                      <td className="py-2 pr-4">{formatBillingDate(payment.paidAt)}</td>
                      <td className="py-2 pr-4">{payment.gateway}</td>
                      <td className="py-2 pr-4 font-mono text-xs">
                        {payment.paymentReference ?? payment.gatewayPaymentId ?? '—'}
                      </td>
                      <td className="py-2 pr-4 tabular-nums">
                        {formatPaise(payment.amountPaise)}
                      </td>
                      <td className="py-2 pr-4 tabular-nums">{formatPaise(payment.tdsPaise)}</td>
                      <td className="py-2 pr-4 tabular-nums">
                        {formatPaise(payment.refundedPaise)}
                      </td>
                      <td className="py-2 pr-4">{payment.paymentStatus}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div>
          <h3 className="text-sm font-semibold text-text-primary">Invoices</h3>
          {invoicesQuery.isError && (
            <p role="alert" className="mt-1 text-sm text-red-700">
              Unable to load invoices.
            </p>
          )}
          {invoices.length === 0 ? (
            <p className="mt-1 text-sm text-text-secondary">No invoices issued yet.</p>
          ) : (
            <div className="mt-2 overflow-x-auto">
              <table className="min-w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                    <th className="py-2 pr-4">Invoice</th>
                    <th className="py-2 pr-4">Date</th>
                    <th className="py-2 pr-4">Document</th>
                    <th className="py-2 pr-4">Plan</th>
                    <th className="py-2 pr-4">Total</th>
                    <th className="py-2 pr-4">FY</th>
                  </tr>
                </thead>
                <tbody>
                  {invoices.map((invoice: BillingInvoice) => (
                    <tr key={invoice.invoiceId} className="border-b border-border-default/60">
                      <td className="py-2 pr-4 font-mono text-xs">{invoice.invoiceNumber}</td>
                      <td className="py-2 pr-4">{formatBillingDate(invoice.invoiceDate)}</td>
                      <td className="py-2 pr-4">{invoice.documentTitle}</td>
                      <td className="py-2 pr-4">{invoice.planCode}</td>
                      <td className="py-2 pr-4 tabular-nums">
                        {formatPaise(invoice.totalPaise)}
                      </td>
                      <td className="py-2 pr-4">{invoice.financialYear}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div>
          <h3 className="text-sm font-semibold text-text-primary">Ledger (system of record)</h3>
          {ledgerQuery.isError && (
            <p role="alert" className="mt-1 text-sm text-red-700">
              Unable to load the ledger.
            </p>
          )}
          {ledger && (
            <div className="mt-2 space-y-2 text-sm">
              <p className="text-text-secondary">
                Book: {ledger.bookMode} · Trial balance difference:{' '}
                {formatPaise(ledger.trialBalance?.differencePaise ?? 0)} · Deferred revenue:{' '}
                {formatPaise(ledger.deferredRevenue?.deferredRevenuePaise ?? 0)}
              </p>
              {ledgerAccounts.length > 0 && (
                <div className="overflow-x-auto">
                  <table className="min-w-full text-left text-sm">
                    <thead>
                      <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                        <th className="py-2 pr-4">Code</th>
                        <th className="py-2 pr-4">Account</th>
                        <th className="py-2 pr-4">Debit</th>
                        <th className="py-2 pr-4">Credit</th>
                      </tr>
                    </thead>
                    <tbody>
                      {ledgerAccounts.map((account) => (
                        <tr key={account.accountCode} className="border-b border-border-default/60">
                          <td className="py-2 pr-4 font-mono text-xs">{account.accountCode}</td>
                          <td className="py-2 pr-4">{account.accountName}</td>
                          <td className="py-2 pr-4 tabular-nums">
                            {formatPaise(account.debitPaise)}
                          </td>
                          <td className="py-2 pr-4 tabular-nums">
                            {formatPaise(account.creditPaise)}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          )}
        </div>

        <div>
          <h3 className="text-sm font-semibold text-text-primary">Billing alerts</h3>
          {alerts.length === 0 ? (
            <p className="mt-1 text-sm text-text-secondary">No open billing alerts.</p>
          ) : (
            <ul className="mt-2 space-y-2 text-sm">
              {alerts.map((alert: BillingAlert) => (
                <li
                  key={alert.alertId}
                  className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border-subtle p-2"
                >
                  <span>
                    <Badge tone={alert.severity === 'CRITICAL' ? 'error' : 'warning'}>
                      {alert.severity}
                    </Badge>{' '}
                    {alert.alertType}: {alert.message}
                  </span>
                  {canWrite && alert.status === 'OPEN' && (
                    <Button
                      size="sm"
                      variant="secondary"
                      loading={alertAckMutation.isPending}
                      disabled={!credential.trim()}
                      onClick={() => alertAckMutation.mutate(alert.alertId)}
                    >
                      Acknowledge alert
                    </Button>
                  )}
                </li>
              ))}
            </ul>
          )}
        </div>

        <div>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h3 className="text-sm font-semibold text-text-primary">Event queue</h3>
            {canWrite && (
              <Button
                size="sm"
                variant="secondary"
                loading={processEventsMutation.isPending}
                disabled={!credential.trim()}
                onClick={() => processEventsMutation.mutate()}
              >
                Process due events
              </Button>
            )}
          </div>
          {events.length === 0 ? (
            <p className="mt-1 text-sm text-text-secondary">No billing events recorded.</p>
          ) : (
            <div className="mt-2 overflow-x-auto">
              <table className="min-w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                    <th className="py-2 pr-4">Type</th>
                    <th className="py-2 pr-4">Status</th>
                    <th className="py-2 pr-4">Attempts</th>
                    <th className="py-2 pr-4">Last error</th>
                    <th className="py-2 pr-4">Action</th>
                  </tr>
                </thead>
                <tbody>
                  {events.map((event: BillingEvent) => (
                    <tr key={event.eventId} className="border-b border-border-default/60">
                      <td className="py-2 pr-4">{event.eventType}</td>
                      <td className="py-2 pr-4">{event.status}</td>
                      <td className="py-2 pr-4 tabular-nums">
                        {event.attempts}/{event.maxAttempts}
                      </td>
                      <td className="py-2 pr-4 text-xs">{event.lastError ?? '—'}</td>
                      <td className="py-2 pr-4">
                        {canWrite && (event.status === 'FAILED' || event.status === 'DEAD') && (
                          <Button
                            size="sm"
                            variant="secondary"
                            loading={replayMutation.isPending}
                            disabled={!credential.trim()}
                            onClick={() => replayMutation.mutate(event.eventId)}
                          >
                            Replay event
                          </Button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div>
          <h3 className="text-sm font-semibold text-text-primary">Failed payment attempts</h3>
          {attempts.length === 0 ? (
            <p className="mt-1 text-sm text-text-secondary">No failed payment attempts.</p>
          ) : (
            <ul className="mt-2 space-y-1 text-sm text-text-secondary">
              {attempts.map((attempt: BillingPaymentAttempt) => (
                <li key={attempt.attemptId}>
                  {formatBillingDate(attempt.createdAt)} · {attempt.reason} · {attempt.status}
                </li>
              ))}
            </ul>
          )}
        </div>

        <div>
          <h3 className="text-sm font-semibold text-text-primary">Auto-pay mandates</h3>
          {mandatesQuery.isError && (
            <p role="alert" className="mt-1 text-sm text-red-700">
              Unable to load auto-pay mandates.
            </p>
          )}
          {mandates.length === 0 ? (
            <p className="mt-1 text-sm text-text-secondary">No auto-pay mandates.</p>
          ) : (
            <div className="mt-2 overflow-x-auto">
              <table className="min-w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                    <th className="py-2 pr-4">Tenant</th>
                    <th className="py-2 pr-4">Method</th>
                    <th className="py-2 pr-4">Status</th>
                    <th className="py-2 pr-4">Plan</th>
                    <th className="py-2 pr-4">Max debit</th>
                    <th className="py-2 pr-4">Consent</th>
                    <th className="py-2 pr-4">Gateway token</th>
                    <th className="py-2 pr-4">Reason</th>
                  </tr>
                </thead>
                <tbody>
                  {mandates.map((mandate: AutopayMandate) => (
                    <tr key={mandate.mandateId} className="border-b border-border-default/60">
                      <td className="py-2 pr-4">
                        {mandate.tenantName ?? mandate.tenantSlug ?? mandate.tenantId ?? '—'}
                      </td>
                      <td className="py-2 pr-4">{mandate.method}</td>
                      <td className="py-2 pr-4">{mandate.status}</td>
                      <td className="py-2 pr-4">{mandate.planCode}</td>
                      <td className="py-2 pr-4 tabular-nums">
                        {formatPaise(mandate.maxAmountPaise)} / {mandate.frequency.toLowerCase()}
                      </td>
                      <td className="py-2 pr-4">
                        {formatBillingDate(mandate.consentedAt)}
                      </td>
                      <td className="py-2 pr-4 font-mono text-xs">
                        {mandate.gatewayTokenId ?? '—'}
                      </td>
                      <td className="py-2 pr-4 text-xs">{mandate.cancelReason ?? '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div>
          <h3 className="text-sm font-semibold text-text-primary">Failed auto-pay debits</h3>
          {autopayDebitsQuery.isError && (
            <p role="alert" className="mt-1 text-sm text-red-700">
              Unable to load auto-pay debits.
            </p>
          )}
          {attentionDebits.length === 0 ? (
            <p className="mt-1 text-sm text-text-secondary">No failed auto-pay debits.</p>
          ) : (
            <div className="mt-2 overflow-x-auto">
              <table className="min-w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-border-default text-xs uppercase text-text-muted">
                    <th className="py-2 pr-4">Tenant</th>
                    <th className="py-2 pr-4">Plan</th>
                    <th className="py-2 pr-4">Period</th>
                    <th className="py-2 pr-4">Amount</th>
                    <th className="py-2 pr-4">Status</th>
                    <th className="py-2 pr-4">Attempts</th>
                    <th className="py-2 pr-4">Last error</th>
                    <th className="py-2 pr-4">Action</th>
                  </tr>
                </thead>
                <tbody>
                  {attentionDebits.map((debit: AutopayDebit) => (
                    <tr key={debit.debitId} className="border-b border-border-default/60">
                      <td className="py-2 pr-4">
                        {debit.tenantName ?? debit.tenantSlug ?? debit.tenantId}
                      </td>
                      <td className="py-2 pr-4">{debit.planCode}</td>
                      <td className="py-2 pr-4 text-xs">
                        {formatBillingDate(debit.periodStart)} to {formatBillingDate(debit.periodEnd)}
                      </td>
                      <td className="py-2 pr-4 tabular-nums">{formatPaise(debit.amountPaise)}</td>
                      <td className="py-2 pr-4">{debit.status}</td>
                      <td className="py-2 pr-4 tabular-nums">{debit.attemptCount}</td>
                      <td className="py-2 pr-4 text-xs">{debit.lastError ?? '—'}</td>
                      <td className="py-2 pr-4">
                        {canWrite && debit.status === 'LATE_SUCCESS' && (
                          <Button
                            size="sm"
                            variant="secondary"
                            loading={refundLateMutation.isPending}
                            onClick={() => refundLateMutation.mutate(debit.debitId)}
                          >
                            Refund late payment
                          </Button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <p className="mt-2 text-xs text-text-secondary">
                Refunds use a credit note after owner review. A late success happens when an
                automatic debit captures after the tenant already paid manually.
              </p>
            </div>
          )}
        </div>

        <div className="rounded-lg bg-surface-muted p-3 text-sm text-text-secondary">
          <h3 className="text-sm font-semibold text-text-primary">E-invoicing</h3>
          <p className="mt-1">
            Extension point only. E-invoicing is{' '}
            {eInvoiceQuery.data?.enabled === true ? 'enabled' : 'disabled'} in this build.
          </p>
        </div>

        {canWrite && (
          <div className="space-y-2 rounded-lg border border-border-subtle p-3">
            <h3 className="text-sm font-semibold text-text-primary">Cancel tenant subscription</h3>
            <p className="text-xs text-text-secondary">
              Cancellation applies at the end of the paid period. No automatic refund applies;
              use a credit note for a goodwill refund. Step-up is required.
            </p>
            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
              <label className="block text-xs font-medium text-text-secondary">
                Tenant
                <select
                  aria-label="Cancel subscription tenant"
                  value={cancelForm.tenantId}
                  onChange={(event) =>
                    setCancelForm((prev) => ({ ...prev, tenantId: event.target.value }))
                  }
                  className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
                >
                  <option value="">Select a tenant</option>
                  {tenants.map((tenant) => (
                    <option key={tenant.tenantId} value={tenant.tenantId}>
                      {tenant.displayName} ({tenant.slug})
                    </option>
                  ))}
                </select>
              </label>
              <label className="block text-xs font-medium text-text-secondary">
                Cancellation reason
                <input
                  aria-label="Platform cancellation reason"
                  value={cancelForm.reason}
                  onChange={(event) =>
                    setCancelForm((prev) => ({ ...prev, reason: event.target.value }))
                  }
                  maxLength={500}
                  className="mt-1 block w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm"
                />
              </label>
            </div>
            <Button
              size="sm"
              loading={cancelMutation.isPending}
              disabled={
                !cancelForm.tenantId || !cancelForm.reason.trim() || !credential.trim()
              }
              onClick={() => cancelMutation.mutate()}
            >
              Schedule cancellation
            </Button>
          </div>
        )}
      </div>
    </Card>
  )
}

/**
 * Task 2: platform Owner/Billing pending-request queue. Approval activates the
 * paid plan after offline payment; no payment gateway or invoice is involved.
 */
function PendingSubscriptionRequests() {
  const { user } = useAuth()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [active, setActive] = useState<PendingAction | null>(null)
  const [note, setNote] = useState('')
  const [credential, setCredential] = useState('')
  const canDecide =
    isPlatformOwner(user) || (user?.roles.includes('PLATFORM_BILLING') ?? false)

  const requestsQuery = useQuery({
    queryKey: ['platform-subscription-requests', 'PENDING'],
    queryFn: async () =>
      (
        await api.get<SubscriptionRequest[]>('/platform/subscription-requests', {
          params: { status: 'PENDING' },
        })
      ).data,
    retry: false,
  })

  const decisionMutation = useMutation({
    mutationFn: async () => {
      if (!active) {
        throw new Error('Select a request first')
      }
      if (!credential.trim()) {
        throw new Error(stepUpRequirement(user))
      }
      const stepUp = await api.post<{ stepUpToken: string }>(
        '/auth/step-up',
        stepUpPayload(user, credential),
      )
      return api.post(
        `/platform/subscription-requests/${active.requestId}/${active.action}`,
        { note: note.trim() ? note.trim() : undefined },
        { headers: { 'X-Step-Up-Token': stepUp.data.stepUpToken } },
      )
    },
    onSuccess: async () => {
      const label = active?.tenantLabel ?? 'Tenant'
      const action = active?.action === 'approve' ? 'approved' : 'rejected'
      push({ tone: 'success', title: `Subscription request ${action} for ${label}.` })
      setActive(null)
      setNote('')
      setCredential('')
      await queryClient.invalidateQueries({
        queryKey: ['platform-subscription-requests', 'PENDING'],
      })
      await queryClient.invalidateQueries({ queryKey: ['platform-billing'] })
    },
    onError: (error) => {
      push({
        tone: 'error',
        title: 'Unable to decide the subscription request',
        description: apiErrorMessage(error, 'Unable to update the subscription request.'),
      })
    },
  })

  const requests = Array.isArray(requestsQuery.data) ? requestsQuery.data : []

  return (
    <Card className="space-y-4" padded={false}>
      <div className="border-b border-border-subtle px-5 py-4">
        <h2 className="text-base font-semibold text-text-primary">Pending subscription requests</h2>
        <p className="mt-1 text-sm text-text-secondary">
          Tenant administrators request a paid plan here. Approve after offline payment is
          received; rejection leaves the tenant locked.
        </p>
      </div>
      <div className="space-y-3 px-5 pb-5">
        {requestsQuery.isLoading && (
          <p className="text-sm text-text-secondary">Loading pending requests…</p>
        )}
        {requestsQuery.isError && (
          <p role="alert" className="text-sm text-red-700">
            Unable to load pending subscription requests.
          </p>
        )}
        {requestsQuery.isSuccess && requests.length === 0 && (
          <p className="text-sm text-text-secondary">No pending subscription requests.</p>
        )}
        {requests.length > 0 && (
          <ul className="space-y-3">
            {requests.map((request) => {
              const tenantLabel = request.tenantName ?? request.tenantSlug ?? request.tenantId
              const planLabel = request.planName ?? request.planCode ?? 'Plan'
              const isActive = active?.requestId === request.requestId
              return (
                <li
                  key={request.requestId}
                  className="rounded-lg border border-border-subtle p-3 text-sm"
                >
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div>
                      <p className="font-medium text-text-primary">{tenantLabel}</p>
                      <p className="text-text-secondary">
                        {planLabel}
                        {request.planCode ? ` (${request.planCode})` : ''}
                        {request.note ? ` · ${request.note}` : ''}
                      </p>
                      <p className="mt-0.5 text-xs text-text-muted">
                        Requested {new Date(request.createdAt).toLocaleString('en-IN')}
                      </p>
                    </div>
                    <Badge tone="warning">PENDING</Badge>
                  </div>

                  {canDecide && !isActive && (
                    <div className="mt-3 flex flex-wrap gap-2">
                      <Button
                        size="sm"
                        onClick={() => {
                          setActive({
                            requestId: request.requestId,
                            action: 'approve',
                            tenantLabel,
                            planLabel,
                          })
                          setNote('')
                          setCredential('')
                        }}
                      >
                        Approve
                      </Button>
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={() => {
                          setActive({
                            requestId: request.requestId,
                            action: 'reject',
                            tenantLabel,
                            planLabel,
                          })
                          setNote('')
                          setCredential('')
                        }}
                      >
                        Reject
                      </Button>
                    </div>
                  )}

                  {canDecide && isActive && (
                    <div className="mt-3 space-y-2 rounded-lg bg-surface-muted p-3">
                      <p className="text-xs font-medium text-text-secondary">
                        {active.action === 'approve'
                          ? `Approve ${planLabel} for ${tenantLabel}`
                          : `Reject the ${planLabel} request for ${tenantLabel}`}
                      </p>
                      <label className="block space-y-1 text-xs font-medium text-text-secondary">
                        <span>Decision note (optional)</span>
                        <input
                          type="text"
                          aria-label="Decision note (optional)"
                          value={note}
                          onChange={(event) => setNote(event.target.value)}
                          maxLength={500}
                          className="w-full rounded-md border border-border-subtle bg-surface px-3 py-2 text-sm text-text-primary"
                        />
                      </label>
                      <label className="block space-y-1 text-xs font-medium text-text-secondary">
                        <span>{stepUpFieldLabel(user)}</span>
                        <input
                          type="password"
                          aria-label={stepUpFieldLabel(user)}
                          value={credential}
                          onChange={(event) => setCredential(event.target.value)}
                          autoComplete="one-time-code"
                          className="w-full rounded-md border border-border-subtle bg-surface px-3 py-2 text-sm text-text-primary"
                        />
                      </label>
                      <div className="flex flex-wrap gap-2">
                        <Button
                          size="sm"
                          onClick={() => decisionMutation.mutate()}
                          disabled={!credential.trim() || decisionMutation.isPending}
                        >
                          {decisionMutation.isPending
                            ? 'Submitting…'
                            : `Confirm ${active.action}`}
                        </Button>
                        <Button
                          size="sm"
                          variant="secondary"
                          onClick={() => {
                            setActive(null)
                            setNote('')
                            setCredential('')
                          }}
                        >
                          Cancel
                        </Button>
                      </div>
                    </div>
                  )}
                </li>
              )
            })}
          </ul>
        )}
      </div>
    </Card>
  )
}
