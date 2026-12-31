# POLAR HRMS — Tenant Billing and Accounting Audit

Date: 2026-12-30 (updated 2026-12-31; Razorpay TEST end-to-end evidence in §12; G-11 auto-pay in §13)
Scope: money between POLAR (platform owner) and its tenants. Tenants' employee payroll and company accounts are out of scope.
Method: read-only audit. No application file, migration, configuration or data was changed. One temporary integration test (`ScratchAuditIT.java`) was added, run against a disposable PostgreSQL 17 Testcontainer, and removed. `git status` was clean afterwards.

---

## 1. Summary

**Go-live verdict (updated 2026-12-31 after the real Razorpay TEST run in §12 and the G-11 auto-pay work in §13): Ready for DEMO and offline billing on synthetic data; real Razorpay TEST checkout, webhooks, failed-payment retry, partial/full refunds and missed-refund recovery passed end to end; G-11 auto-pay is implemented and covered by local stub/UI tests, but real TEST recurring authorisation is Blocked because recurring methods are not enabled on the Razorpay test account; production old-record scan is Not applicable: concept project, no real customers; real settlement import is unproven because Razorpay TEST returns no settlements; NOT ready for LIVE real-money billing.**

G-01 to G-22 were verified against the code with adversarial and recovery integration tests on disposable Testcontainers PostgreSQL 17, and the real Razorpay TEST flows were run on 2026-12-31 with `rzp_test_` keys only. Refund timeout/retry is safe with a deterministic gateway key and post-call recheck; backfill classifies seeded old-bug records, posts only missing journals and is idempotent; scheduled capture, refund and settlement recovery and crash-lease reclaim are tested with a local Razorpay stub. G-11 auto-pay was added on the same branch with Razorpay token-based recurring payments (not Subscriptions), TEST keys only, feature flag `billing.autopay_enabled` default off, additive V145 migration, RLS, audit events, tenant/platform screens, 24-hour notice timing, one debit per period, failure/retry, late-success credit-note refund after owner review, and plan-change/cancel/offboarding revocation; local stub tests and UI tests pass. The two billing screens were also checked at mobile width (390 x 844) with no page-level horizontal overflow, and the real Checkout flow was run in headless Chrome. Remaining limits: LIVE stays off; production old-record scan is Not applicable: concept project, no real customers; Razorpay TEST `/v1/settlements` returns `count=0`, so actual settlement rows/fee journals are still only covered by the local stub; CA/legal values remain DEMO placeholders; and real G-11 recurring Checkout authorisation/debit is Blocked because recurring methods are not enabled on the test account (see §13).

**Remaining limits before LIVE:**

1. **LIVE is deliberately off.** `billing.mode=DEMO`, `billing.live_enabled=false` and `app.billing.live-enabled=false` were kept off. The 2026-12-31 run used only `rzp_test_` keys in a disposable local stack; live Razorpay keys, live webhooks and real-money refunds are not exercised. Live keys are refused outside `prod` or without the owner live switch and require confirmed real supplier settings.
2. **CA/legal values remain DEMO placeholders.** GST rate, SAC, supplier identity/GSTIN, credit-note wording and window need CA/lawyer confirmation before a real tax invoice is issued.
3. **Auto-pay real TEST authorisation is Blocked on the gateway account.** G-11 is built and covered by local stub and UI tests, but the Razorpay test account has no recurring methods enabled: both real card and UPI mandate orders are created, Checkout shows "No appropriate payment method found", and `GET /v1/methods` has no `recurring` object. Card/UPI Autopay TEST activation is required before real mandate confirmation and recurring debit can be verified (§13). Token-based auto-pay is refused with LIVE keys/mode in this release.
4. **E-invoicing is a disabled provider interface.** IRN/e-invoice filing is not implemented.
5. **Operational state:** the backup/restore drill passed on disposable local data only; the scheduler remains disabled by default, a scheduler-enabled disposable instance ran the real `BILLING_RECONCILE` trigger on 2026-12-31, but no deployed staging scheduler run is verified.
6. **Real settlement data is missing in TEST.** Razorpay TEST `/v1/settlements` returned `count=0`, so no settlement rows or fee journals were imported from real data; §12 records the clean reconcile run and the local stub covers settlement import logic.

Sections 2–8 below are the original baseline audit (before implementation) and are kept as history. Section 9 records the implementation status; section 10 records the independent re-verification, fixes, browser check, backup/restore drill and skipped-test explanation.

---

## 2. Current working

### Flows traced (screen → API → service → DB/job)

| Flow | Current behaviour | Status |
|---|---|---|
| Signup | Tenant registration calls `TenantSubscriptionService.provisionTrial` inside the provisioning transaction; creates a TRIAL row on the default plan with `trial_days` from the plan. | Works (Verified by code) |
| Trial | `evaluateAt` computes trial expiry live in IST on every request; `SubscriptionEnforcementFilter` locks on expiry; `settleLifecycle` records expiry once on the first request after expiry. | Works (Verified by code; existing `SubscriptionEnforcementIT`) |
| First purchase | Tenant saves billing profile → quote (`POST /tenant/billing/quote`) → order (`POST /orders`) → Razorpay Checkout / simulated / verify → payment + immutable invoice + subscription ACTIVE + history + audit + notification. | Works in test/simulated mode (existing `BillingIT`, `BillingTestModeIT`) |
| Renewal | Quote for same plan starts at `currentPeriodEnd`; order paid then `activateSubscription` marks ACTIVE with the new period. No auto-renew, no recurring charge. | Manual only (Verified by code) |
| Upgrade | `computeQuote` detects higher target daily price, computes pro-rata base and credit for remaining days. | Partial / broken for annual→monthly (H2) |
| Downgrade | `createOrder` schedules `scheduled_plan_id` and `scheduled_plan_effective_date = currentPeriodEnd`, returns `SCHEDULED`, no charge. At period end `settleLifecycle` applies the plan and starts a new period. | Broken (H3) |
| Cycle change | Same-plan monthly↔annual is treated as `RENEWAL` starting at period end; no immediate cycle change and no credit for the running period. | Partial (Verified by code) |
| Cancellation | No cancel endpoint or state. Only platform offboarding (suspend/archive/purge) exists; billing is not closed or credited. | Missing (Verified by code) |
| Failed payment | `payment.failed` writes an audit event only; order stays PENDING; no tenant notification, retry or dunning. | Missing (Verified by code) |
| Grace period / lock | ACTIVE after period end → PAST_DUE (recorded once) → 7-day grace → locked with `403 SUBSCRIPTION_REQUIRED`, computed live in the filter. Locked tenants can still reach `/tenant/billing`. | Works (Verified by code; existing `BillingIT`) |
| Reactivation | Locked tenant renews from `/tenant/billing` and pays; `activateSubscription` marks ACTIVE. | Works (Verified by test in `BillingIT.pastDueGraceLockUnlockAndPaidReminders`) |
| Offline payment | Platform owner records bank transfer with reference, paid date, optional TDS; creates PAID order, payment, invoice, activates subscription. Requires step-up. | Works, but always starts today at full price; no upgrade proration (Verified by code/test `BillingIT`) |
| Refund / credit note | Platform owner refunds a payment (step-up required); calls Razorpay refund when configured; updates refunded amount/status; issues immutable credit note with tax reversal. | Works for test/simulated (Verified by code/test) |
| Reconciliation | Manual `POST /platform/billing/reconcile`: checks up to 100 PENDING Razorpay orders, fetches order payments, completes a captured payment. No scheduler. | Partial (Verified by code/test `BillingTestModeIT`) |
| Tenant offboarding | Schedule offboard → grace → archive manifest → purge (disabled by default). Billing rows are kept; no final invoice, credit note, refund or subscription cancellation. | Partial (Verified by code; existing offboarding tests) |
| Platform billing view | Summary counts + MRR snapshot from live plan list prices, excluding TEST; lists payments/invoices/credit notes/overdue; GST register CSV; offline/refund/reconcile. | Partial (Verified by code) |
| Tenant billing view | `/dashboard/settings/billing`: plan/renewal date, profile form, plan cards with quote, pay via Checkout or simulation, payment history, invoices with PDF, credit notes. | Present (Verified by code; frontend tests pass) |

### Diagram — current billing flow

```mermaid
flowchart LR
  T[Tenant admin<br/>TenantBillingPage] -->|quote / order / verify| API[TenantBillingController]
  API --> BS[BillingService]
  BS -->|computeQuote| PR[Pricing]
  BS -->|FOR UPDATE order| ORD[(billing_orders)]
  BS -->|Razorpay order / fetch| RZ[Razorpay API<br/>test keys only]
  RZ -->|webhook signed HMAC| WH[BillingWebhookController]
  WH --> BS
  BS -->|payment, invoice, subscription| PAY[(billing_payments)]
  BS --> INV[(billing_invoices immutable)]
  BS --> SUB[(tenant_subscriptions)]
  BS --> AUD[(audit_events)]
  FILT[SubscriptionEnforcementFilter] -->|evaluate / settle lifecycle| SUB
  JOB[SubscriptionTrialReminderJob<br/>daily cron] -->|reminders only| NOTIF[(notifications)]
  P[PlatformBillingPage] -->|offline, refund, reconcile, GST CSV| PB[PlatformBillingController]
  PB --> BS
  OFF[Offboarding service] --> TEN[(tenant_tenants)]
```

---

## 3. Target real-time design

**Principle:** the billing event log is the source of truth; access, invoices, ledger and dashboards are projections rebuilt from it.

1. **Event capture (outbox):** every gateway webhook, checkout verification, offline payment, refund, plan change and scheduled lifecycle step writes one immutable row in `billing_events` with a unique idempotency key (gateway event id, or internal command id) and the raw payload hash. No business side effects happen before the event row exists.
2. **Exactly-once processing:** a worker claims events with `FOR UPDATE SKIP LOCKED` and a status (`PENDING`, `PROCESSING`, `DONE`, `FAILED`, `DEAD`), with retry count and next-attempt time. Duplicate event IDs are acknowledged without reprocessing. Failed events retry with exponential backoff; after N attempts they raise an alert and appear in a platform "failed events" queue with a retry button.
3. **Command handlers** (pure, transactional, keyed by event id):
   - `PaymentCaptured` → mark order PAID, record payment, post ledger entries, issue invoice (or advance receipt), extend/activate period, emit `SubscriptionActivated`.
   - `PaymentFailed` → record attempt, send tenant notification, start dunning schedule.
   - `RefundProcessed` → credit note, ledger reversal, optional access change.
   - `PlanChanged` → schedule or apply with proration command; never start a period without a covering invoice or prepaid balance.
   - `PeriodEnded` → create renewal invoice/order, PAST_DUE, grace, lock (one idempotent command per period).
4. **Payment gateway abstraction:** live mode (`rzp_live_`) enabled by an explicit owner switch with startup checks; test mode isolated by key prefix and stored `test_mode`; webhook secret and event routing validated against the order's mode. Support recurring mandates (Razorpay subscriptions/mandates) or documented manual renewal for v1.
5. **Source of truth and access:** `tenant_subscriptions` (period + plan) plus the invoice/ledger records. Access evaluation reads live state as today, but lifecycle transitions are also driven by scheduled jobs, so a tenant with no request still moves to PAST_DUE and gets dunned/notified on time.
6. **Ledger model (double-entry, append-only, integer paise):**
   - Tables: `gl_account`, `gl_journal`, `gl_journal_line` (debit/credit, must balance per journal), `gl_period`, `gl_period_close`. Immutable triggers like invoices.
   - Chart: Cash/Bank, Razorpay Clearing, Accounts Receivable, GST Output CGST/SGST/IGST, Deferred Revenue, Revenue – SaaS subscriptions, TDS Receivable, Refunds/Contra Revenue, Gateway Fees, Write-off.
   - Posting rules: invoice → Dr AR / Cr Deferred Revenue + Cr GST Output; payment → Dr Bank or Razorpay Clearing / Cr AR (and TDS Receivable for TDS); daily/monthly recognition → Dr Deferred Revenue / Cr Revenue straight-line over `period_start..period_end`; settlement → Dr Bank + Dr Gateway Fees / Cr Razorpay Clearing; refund → Dr Contra Revenue + Dr GST reversal / Cr Bank.
   - Receivables ageing from unpaid invoices; advance/deferred balance from unrecognised invoice periods; write-offs as explicit journals.
   - Period close locks journals for a month; corrections are new journals (never updates).
7. **Reconciliation:**
   - Scheduled job every 15–30 minutes: compare pending orders/invoices against gateway payments/refunds/settlements; auto-complete captured, auto-mark failed, auto-create refund credit notes for dashboard refunds; alert on unmatched.
   - Daily settlement import from Razorpay (settlement report) matched to payments; fee journal.
   - Missed webhook repair: gateway event/order fetch fallback + replay of `FAILED`/`DEAD` events.
8. **Dashboards:** Tenant sees plan, period, usage, invoices with payment status, payment methods/mandates, pending/failed payment banner, refund/credit notes. Platform owner sees MRR/ARR movement (new, expansion, contraction, churn, reactivation), deferred revenue roll-forward, AR ageing, failed events, dunning queue, GST returns (GSTR-1 invoice/credit-note summary, GSTR-3B output tax), Tally/Zoho export.
9. **Automated notifications and alerts:** payment failed, payment received, invoice issued, renewal due, past due, lock, refund, webhook failure, reconcile mismatch, job failure.

### Diagram — target real-time design

```mermaid
flowchart TB
  GW[Razorpay webhooks<br/>Checkout verify] --> OB[(billing_events outbox)]
  UI[Tenant / Platform UI] -->|commands| CMD[Billing command service]
  CMD --> OB
  SCH[Scheduler:<br/>period end, dunning,<br/>reconcile, recognition] --> OB
  OB --> W[Event worker<br/>claim + retry + DLQ]
  W --> SUB[(subscriptions)]
  W --> INV[(invoices / credit notes)]
  W --> PAY[(payments)]
  W --> GL[(gl_journal + lines<br/>append-only)]
  W --> NOTIF[Notifications]
  W --> DLQ[Failed events queue + alert]
  RECON[Reconcile job<br/>gateway orders / payments / settlements] <--> GW
  RECON --> W
  GL --> REP[Reports: MRR/ARR, deferred revenue,<br/>AR ageing, GST returns, Tally/Zoho export]
  SUB --> FILT[SubscriptionEnforcementFilter]
  GL --> DASH[Tenant and Platform dashboards]
```

---

## 4. Gap register

| ID | Area | Current behaviour | Expected behaviour | Evidence | Label | Business impact | Severity |
|---|---|---|---|---|---|---|---|
| G-01 | Payments / go-live | Only `rzp_test_` keys pass startup; `rzp_live_` refused in every profile; in `prod` test keys and simulation refused → only offline payment works. | Owner-controlled switch enables live keys in prod after supplier/GST settings confirmed; test mode stays in non-prod. | `BillingProperties.java:70-78`, `StartupConfigValidator.java:160-185`, `BillingSettingsService.java:49-61` | Verified by code (existing `StartupConfigValidatorTest`) | No online revenue in production; every sale is manual offline entry. | P0 |
| G-02 | Pricing / upgrade | Annual → higher monthly plan: target price prorated over ~30 days, credit over current annual days; credit capped at base → total 0. Reproduced: 399,900 − 399,900 = 0; 0-paise payment + invoice + activation. | Credit and charge computed on the same remaining window and target cycle, or cycle change only at period end; minimum charge and tax correct; no zero-value invoice for a paid plan. | `BillingService.java:333-365`, `Pricing.java:110-121`; scratch test output `AUDIT_H2 base=399900 credit=399900 total=0` | **Verified by test** | Tenant gets a higher plan free; revenue loss and wrong invoice. | P0 |
| G-03 | Subscriptions / downgrade | Scheduled downgrade applied by `settleLifecycle`: new ACTIVE period (`effective` to +1 month/year) with no payment, invoice or credit note. Reproduced: plan STARTER ACTIVE, period +1 month, payment count unchanged. | Downgrade either takes effect at period end only after renewal payment for the target plan, or moves to a downgraded plan on an explicitly prepaid/covered period; never creates unpaid ACTIVE days. | `TenantSubscriptionService.java:293-341`; scratch test output `AUDIT_H3_ROW={subscription_status=ACTIVE, current_period_end=2027-01-30, plan_code=STARTER} paymentsBefore=1 paymentsAfter=1` | **Verified by test** | Free service period; no invoice for a new period. | P0 |
| G-04 | Accounting | No double-entry ledger, chart of accounts, journals, receivables/ageing, deferred revenue, revenue recognition, gateway fees, settlement matching, write-offs, period close, Tally/Zoho export, MRR/ARR/churn movement. Only orders/payments/invoices/credit notes and a current MRR snapshot. | Double-entry ledger with append-only journals, monthly recognition, ageing, settlement/fees, period close, exports, SaaS metrics. | Search for `ledger\|journal\|accounting\|Tally\|Zoho` under `backend/src/main` finds only leave ledger; `PlatformSubscriptionService.java:716-793` MRR snapshot only | Verified by code | No books, no audit-grade revenue, cannot file returns or reconcile cash. | P0 |
| G-05 | Payments / reconciliation | Manual reconcile endpoint only; no scheduled reconciliation; only PENDING Razorpay orders, first captured payment; a `FAILED` webhook row is never retried (same event id → `DUPLICATE`); no alert; no settlement/refund sync. | Scheduled auto-reconcile for captures, failures, refunds, settlements; retry/DLQ for failed events; alerting. | `BillingService.java:490-610, 1205-1270`, `V139__tenant_billing.sql` (`billing_webhook_events`), `BillingWebhookController.java` | Verified by code | Paid orders can stay PENDING, access delayed; refunds made in Razorpay dashboard are missed. | P0 |
| G-06 | Tax / compliance | No e-invoicing/IRN; GST rate/SAC/supplier details unconfirmed seeds; no GSTR-1/3B export (only flat CSV); place of supply is a free-text state, no State code validation; GSTIN format only, no checksum; credit note time limit not checked. | CA-confirmed GST rate, SAC, supplier details; state code lookup; GSTR-1/3B summary export; e-invoicing evaluated against turnover; credit note within legal window. | `V139__tenant_billing.sql:7-16`, `BillingService.java:130-175, 1130-1205`, `BillingSettingsService.java:37-47` | Verified by code for gaps; **Needs CA/legal confirmation** for rate, SAC, e-invoicing applicability, credit-note time limit (web search unavailable on 2026-12-30) | Non-compliant invoices; filing errors. | P0 |
| G-07 | Plan changes / access | Platform admin plan change, assign subscription, and tenant subscription-request approval activate paid plans immediately (30 days) with no payment or invoice. | Manual plan assignment creates a billing order/invoice (or a documented comp/free mode with reason and ledger entry), and cannot leave an unpaid paid-plan period. | `SubscriptionRequestService.java:268-320`, `PlatformSubscriptionService.java:240-410` | Verified by code | Revenue leakage; access not tied to payment. | P1 |
| G-08 | Limits | `MAX_EMPLOYEES` counts every `is_deleted = FALSE` employee including INACTIVE and TERMINATED; checked only on `EmployeeService.create` and import; rehire/reactivation and restore paths are not checked; branches only on create. | Count only active headcount (statuses that consume a seat) per documented rule; enforce on create, import, rehire/reactivate, and restore; same rule on downgrade guard. | `TenantSubscriptionService.java:411-418, 497-503`, `EmployeeService.java:237`, `EmployeeImportService.java:149`, `BranchService.java:74`, `EmployeeLifecycleService.java:208-215` | Verified by code | Tenants hit limits due to former employees; upgrade pressure / blocked hiring; rehire bypasses limits. | P1 |
| G-09 | Offline payments | Offline payment always starts a new period today at full price; no upgrade credit; a different plan while ACTIVE replaces plan without scheduled/credited change. | Same proration/downgrade rules as online; validate no overlapping paid periods; store bank reference uniquely to prevent duplicate entry. | `BillingService.java:855-950` | Verified by code (existing `BillingIT`) | Tenant pays twice for overlapping days; wrong plan/period. | P1 |
| G-10 | Dunning / failed payments | `payment.failed` only audits; no tenant notification, retry link, dunning schedule or pre-due auto-charge; order stays PENDING forever. | Notify tenant on failure, retry/dunning steps, expire stale orders, cancel attempt and show pay-again state. | `BillingService.java:560-570`; no dunning code in billing module | Verified by code | Silent failures; late collection; manual follow-up. | P1 |
| G-11 | Recurring billing | No mandate/auto-debit; renewal requires tenant to log in and pay manually. | Optional mandate/recurring charge (with RBI pre-debit notification and AFA) or a clearly communicated manual renewal with reminders. | No mandate code in `billing`; `BillingService.java:300-330` | Verified by code; **Needs CA/legal confirmation** for RBI e-mandate rules (web search unavailable, 2026-12-30) | Churn and manual collection workload. | P1 |
| G-12 | Cancellation / offboarding | No cancel flow; offboarding suspends tenant with no billing close, final invoice, credit note or refund; subscription stays in billing summary? (excluded only by tenant status). | Cancel at period end, final invoice/credit note for unused period if chosen, stop reminders, settlement; offboarding closes billing and records reason. | `PlatformOffboardingService.java:84-160`, no cancel endpoint | Verified by code | Unbilled usage, refund disputes, unclear records. | P1 |
| G-13 | Price changes / catalog | Plan price edit changes the price used for all future quotes/renewals immediately; no price versioning, notice or grandfathering; MRR recomputed from current list price. | Versioned prices with effective date and notice; existing subscriptions keep agreed price until renewal/effective date; MRR from actual subscription value. | `PlatformSubscriptionService.java:167-205, 716-790`, `BillingService.java:282-300` | Verified by code | Unexpected renewal price; MRR wrong after price change. | P1 |
| G-14 | Cycle change | Same-plan monthly↔annual only offered as renewal at period end; no mid-period cycle change with proration; annual→monthly on same plan starts at end with no credit. | Explicit cycle change rules: immediate with proration or scheduled at period end, quoted and invoice-backed. | `BillingService.java:331-365` | Verified by code | Confusing quotes; possible under/over charge. | P2 |
| G-15 | Order lifecycle | PENDING orders never expire; no unique constraint on pending duplicate orders for the same intent; gateway order creation happens after DB insert (insert-then-update, no compensation). | Expire stale PENDING orders; idempotency key on order creation; mark/cleanup failed gateway order creation. | `BillingService.java:218-280`, `V139__tenant_billing.sql` | Verified by code | Clutter, accidental double orders, orphan orders. | P1 |
| G-16 | Invoicing details | Credit note number uses fixed `CRN`/`TEST` prefix ignoring configured prefix; address/state free text; no HSN/SAC validation; invoice PDF generated on the fly with no stored file/hash; no billing contact email. | Configurable credit-note prefix; structured address with state code; store immutable PDF hash; email invoice to billing contact. | `BillingService.java:1000-1065`, `InvoicePdfRenderer.java`, `TenantBillingController.java:139-151` | Verified by code | Document inconsistencies, support effort. | P2 |
| G-17 | Refunds | Refund does not record gateway refund id/status async; refund with Razorpay configured but network failure aborts DB update (good) but no idempotency key to gateway; refund does not change access; partial refund tax rounding splits only by ratio. | Idempotent refund with gateway id, webhook status sync, optional access decision, tested rounding. | `BillingService.java:957-1075`, `RazorpayClient.java:118-137` | Verified by code (existing `BillingIT`) | Double refunds / gateway-DB mismatch. | P2 |
| G-18 | Webhook security | Signature checked over raw body with constant-time compare and dedupe (good); no check that webhook mode (test/live) matches order `test_mode`; unsupported events ignored; no payload size limit; no alert on rejected webhooks. | Validate webhook environment against order mode; size cap; alert on repeated invalid signatures. | `BillingService.java:465-520`, `BillingWebhookController.java` | Verified by code | Limited; cross-mode processing if secrets reused. | P2 |
| G-19 | Usage / features | Catalog features `API_ACCESS`, `ADVANCED_REPORTS`, `API_CALLS_PER_MONTH` retired (V113); no seat/usage pricing; only employee and branch caps. | Decide and document paid feature set; if usage billing is sold, meter and invoice it. | `PlatformSubscriptionService.java:110-117`, `V113__retire_unadvertised_plan_features.sql` | Verified by code | Pricing does not match product scope. | P2 |
| G-20 | Dashboard / UX | Tenant billing screen shows no failed/pending payment state, no scheduled downgrade banner (only quote shows it), no mandate management, no invoice payment status (invoices only exist after payment). Platform summary has counts and MRR but no AR/deferred revenue/churn/failed webhook queue; no alerts for failed jobs/webhooks. | Show scheduled change, failed/pending payments, dunning state, credit balance; platform view with ledger-based metrics and event queue. | `TenantBillingPage.tsx`, `PlatformBillingPage.tsx` | Verified by code; UI not visually reviewed | Owner/tenant operate blind between payment and activation. | P2 |
| G-21 | Security / ops | Billing tables have forced RLS and tenant isolation tested; roles/step-up on money actions; secrets env-only; no dedicated billing alerts, no scheduled reconcile, no webhook replay tooling; `billing_webhook_events` has no tenant column (platform table). | Add billing alerts and replay tooling; document backup/retention for billing and ledger. | `V139__tenant_billing.sql` RLS section, `PlatformBillingController.java`, `BillingIT.crossTenantAccessIsBlockedAndRoleMatrixHolds` | Verified by code/test (RLS, roles) | Operational blind spots; slower incident recovery. | P2 |
| G-22 | Reconciliation of sample documents | Amounts are server-set and checked to the paise on capture (amount mismatch rejected); invoice/credit-note tax splits sum exactly in tests; renewal and concurrent numbering tested; offline TDS net + TDS = gross tested. | Continue to guarantee paise-exact invariants in ledger postings. | `BillingIT` (all green), `BillingPricingTest` (all green), `BillingTestModeIT` | Verified by test | None for amounts; gap is ledger absence (G-04). | — (Informational) |

---

## 5. Fix plan

Effort: S ≤ 2 days, M ≤ 1 week, L > 1 week (one senior full-stack + review).

| Gap | Change | Files / tables | Migration & backfill | Tests | Acceptance criteria | Effort | Depends on |
|---|---|---|---|---|---|---|---|
| G-01 | Add `billing.live_enabled` owner setting and `rzp_live_` support; startup allows live keys only in `prod` when switch + supplier settings confirmed; gateway mode picks live/test explicitly; expose mode in config. | `BillingProperties`, `StartupConfigValidator`, `BillingSettingsService`, `RazorpayClient`; `sys_app_settings`, `billing_orders.gateway_mode` | Migration: add `billing.live_enabled=false`; orders keep `test_mode`; backfill no-op | Startup validator tests (live allowed/refused), live-mode stub IT, webhook live/test routing test | Live order creates real Razorpay order; prod refuses live unless switch+settings; test keys refused in prod | M | CA settings G-06 partially |
| G-02 | Rewrite `computeQuote` proration: compute credit from current plan/cycle for remaining days; charge target for the same remaining days at target cycle daily rate (or block cycle change during upgrade and schedule at period end); clamp credit ≤ base; reject paid plan order with total 0 unless truly free; period end aligned to target cycle anniversary. | `BillingService.computeQuote`, `Pricing`; `billing_orders`, `billing_invoices` | No schema change; backfill none (existing 0-total invoices flagged for review) | Reproducing test H2 becomes: PROFESSIONAL monthly annual-upgrade total > 0, equals prorated difference; month-end/leap-year cases | Annual→higher-monthly upgrade charges correct positive amount; no 0-paise invoice for paid plan; unit + IT pass | M | G-02 only |
| G-03 | Replace free-period downgrade with: at period end create renewal order/invoice for target plan; `settleLifecycle` applies new plan only when a PAID order covers the new period or move subscription to PAST_DUE at old period end; remove unconditional period extension. | `TenantSubscriptionService.settleLifecycle`, `BillingService`; `tenant_subscriptions`, add `billing_orders` link for period | No schema change; existing scheduled downgrades re-evaluated | Reproducing test H3 becomes: due downgrade creates invoice/order, no unpaid ACTIVE period; paid downgrade activates target plan | No ACTIVE period without paid or comp'd invoice; test passes | M | G-04 ledger (posting) |
| G-04 | Build `polar_gl` schema: accounts, journals, lines, periods, source links; posting service hooked into payment/invoice/refund/offline/renewal; monthly recognition job; AR ageing query; settlement import + fee journals; period close; SaaS metrics (MRR/ARR/churn movement); CSV/Tally/Zoho export endpoints. | New `billing/ledger` package; `polar_gl.*`; `scheduler` job; platform UI | New migration creates schema, seeds chart of accounts; backfill existing invoices/payments/credit notes into journals; deferred revenue from period starts/ends | Posting balance tests, recognition IT, ageing test, period-close test, export test, trial balance check for BillingIT sample data | Trial balance balances for every sample flow to the paise; deferred revenue roll-forward; revenue recognised monthly; exports open in Tally/Zoho | L | G-02, G-03, G-05 |
| G-05 | Add `billing_events` outbox + worker with retry/backoff/DLQ; scheduled reconcile job (15 min) covering payments, failures, refunds, settlements; replay endpoint; alerts on DLQ, mismatch, invalid webhook burst; reconcile dashboard. | `BillingService`, new event worker + job; `billing_events`, `billing_webhook_events` (add attempts/next_attempt/status), scheduler registration | Migration adds event table and columns; backfill webhook rows into events; failed rows queued | Tests: duplicate webhook, failed-then-retry, crash mid-processing then retry, scheduled reconcile completes captured order, dashboard refund sync, stale order expiry | Any captured payment activates within one reconcile interval without manual action; failed event retried and visible; no duplicate invoice/payment | L | G-01, G-04 |
| G-06 | Collect CA sign-off for rate/SAC/supplier details/state codes/prefix/retention; add state code table validation; GSTR-1/3B summary export; e-invoicing decision (IRN integration or documented exemption); credit note time-window check; document assumptions. | `BillingService`, `BillingSettingsService`, `V139` settings, new report endpoints; docs | Migration: seed state codes if absent; settings confirmation workflow | Export tests for GSTR-1/3B totals vs invoices/credit notes; place-of-supply validation tests | CA signs settings; export totals reconcile to ledger GST output; invalid state/GSTIN rejected | M | G-04 |
| G-07 | Route platform plan change/assign/request-approval through billing: require paid order (or explicit comp flag with reason + ledger entry) before ACTIVE; link invoice to history row. | `PlatformSubscriptionService`, `SubscriptionRequestService`; `tenant_subscriptions`, `billing_orders`, `tenant_subscription_history` | Add `change_source`/`comp_reason`; backfill existing manual changes as comp with audit note | Tests: manual change without payment blocked or creates invoice; comp recorded | No paid-plan ACTIVE period without invoice or audited comp | M | G-04 |
| G-08 | Define billable seat rule (e.g., ACTIVE + ON_NOTICE only); centralize headcount function used by usage, limits, downgrade guard; enforce on create, import, rehire/reactivate, restore; align branch counts. | `TenantSubscriptionService`, `EmployeeService`, `EmployeeImportService`, `EmployeeLifecycleService`, `EmployeeRestore` (if any), `PlatformSubscriptionService` | None | Tests: terminated employees excluded; rehire at limit blocked; import over limit rejected; downgrade guard uses same count | Limits use billable statuses consistently; all paths enforced | S | Open decision 2 |
| G-09 | Apply same quote/proration rules to offline payments; reject overlapping paid periods; unique (gateway, payment_reference) for offline; optional credit note for price difference. | `BillingService.recordOfflinePayment`; `billing_payments` unique index | Migration adds unique partial index on offline reference; handle duplicates | Offline upgrade IT: unused credit applied; duplicate reference rejected | Offline and online totals match for same change; no duplicate offline entry | S | G-02 |
| G-10 | Payment failed handler: record attempt, notify tenant, expose pay-again; dunning steps (day 0 fail, day 3/7 reminders) tied to period end; expire orders after 7 days. | `BillingService`, dunning job, notifications; `billing_payments`/new `billing_payment_attempts`, `billing_orders` | Migration adds attempts table and status columns | Tests: failed webhook creates notification and retry allowed; stale order expired; dunning messages at 7/3/1 days | Tenant always notified of failure; no order pending forever | M | G-05 |
| G-11 | Recurring billing decision: integrate Razorpay subscriptions/mandates with pre-debit notification and AFA, or keep manual renewal with scheduled reminders; store mandate id and status. | `RazorpayClient`, new mandate table, UI; `billing_mandates` | New migration if implemented | Mandate flow tests (stub), pre-debit notification test, failure/dunning link | Recurring charges succeed or fail with notification; rules documented by CA/legal | L | G-01, G-05, legal confirmation |
| G-12 | Add cancel-at-period-end flow (tenant + platform), final invoice/credit note option, stop reminders, close billing on offboarding, keep audit; exclude cancelled from MRR. | `BillingService`, `PlatformOffboardingService`, UI; `tenant_subscriptions.cancelled_at` existing, `billing_credit_notes` | Backfill none | Tests: cancel stops renewal, access ends at period end, credit note for unused days, offboarding closes billing | Cancel and offboarding produce complete, balanced records | M | G-04 |
| G-13 | Add plan price history/version effective date; quote/renewal uses effective price with agreed-price lock; MRR from subscription agreed price (store `subscription_price_paise`). | `SysSubscriptionPlan` history table, `TenantSubscription`; new `sys_plan_prices` | Migration creates price history with current prices effective today; backfill subscription price | Tests: price change does not alter running subscription; MRR reflects stored price | No surprise renewal price; MRR matches invoiced run-rate | M | G-04 |
| G-14 | Implement explicit cycle-change command/quote (immediate with proration or scheduled at end), with invoice-backed periods. | `BillingService.computeQuote`, order kind; `billing_orders` check constraint add `CYCLE_CHANGE` | Constraint update migration | Tests monthly→annual and annual→monthly mid-period | Quote and invoice totals correct; cycle change recorded in history | S | G-02 |
| G-15 | Order expiry + idempotency key on create; handle Razorpay create failure by marking order CANCELLED; add unique pending-order guard. | `BillingService.createOrder`, cleanup job; `billing_orders` add `idempotency_key`, `expires_at` | Migration adds columns and unique index | Tests: repeated create with same key returns same order; gateway failure closes order; expiry job cancels old orders | No orphan or duplicate pending orders | S | G-05 |
| G-16 | Use configured prefix for credit notes (separate `credit_note_prefix`), store PDF hash, structured state codes, email/portal delivery, billing contact. | `BillingService`, `BillingSettingsService`, `InvoicePdfRenderer`, DB; `billing_invoices` add `pdf_sha256` | Migration adds setting + column; backfill none | Tests for serial format, PDF hash stable, email logged | Documents consistent and retrievable after settings change | S | G-06 |
| G-17 | Idempotent gateway refunds with refund id and webhook sync; decide access effect; property tests for partial refund tax split. | `BillingService.refund`, `RazorpayClient`, webhook handler; `billing_credit_notes` add `gateway_refund_id`, `gateway_status` | Migration adds columns | Tests: repeated refund same request returns same result; dashboard refund webhook creates credit note; rounding tests | No double refund; gateway-DB status consistent | M | G-05 |
| G-18 | Webhook mode validation, body size cap, alert on invalid signature burst. | `BillingService.handleWebhook`, config | None | Tests cross-mode rejection, oversize rejection, alert logged | Cross-mode webhook rejected; alert raised | S | G-01 |
| G-19 | Confirm sellable features; implement entitlement checks for whatever is sold (API/report) or remove from pricing docs. | Catalog/UI, enforcement if sold | Possibly data update | Entitlement tests if implemented | Plan promise matches enforced access | S | Open decision 3 |
| G-20 | UI: scheduled change banner, failed/pending payment state + retry, dunning state, credit balance, mandate view; platform: event queue, AR/deferred/churn panels, alerts. | `TenantBillingPage.tsx`, `PlatformBillingPage.tsx`, API DTOs | None | Frontend unit tests + API contract tests | Tenant can see and fix payment problems without support; platform sees failures and money metrics | M | G-04, G-05 |
| G-21 | Billing alerts (webhook failures, DLQ, reconcile mismatch, job failure), webhook replay UI, backup/retention runbook for billing and ledger. | Ops/observability, docs, scheduler | None | Alert trigger tests, replay tests | Failures detected automatically and replayable; runbook signed off | S | G-05 |
| G-22 | Keep server-side amount checks and add ledger equality assertions (invoice total = payment + TDS; credit note ≤ invoice; ledger balances). | Tests and ledger service | None | Extend BillingIT with trial balance assertions | Every sample order/payment/invoice/credit note reconciles to the paise in DB and ledger | S | G-04 |

---

## 6. Delivery phases

### Phase 0 — Before go-live (blocking)
G-01, G-02, G-03, G-04 (minimum: postings for invoice/payment/credit note + deferred revenue + trial balance), G-05 (scheduled reconcile + retry/DLQ), G-06 (CA confirmations and settings; e-invoicing decision documented), G-22.
Rollback: feature flags `billing.live_enabled` (off returns to offline/test), new schema is additive; ledger backfill and event worker are idempotent and can be paused by disabling schedules; no destructive migration.

### Phase 1 — Shortly after go-live
G-07, G-08, G-09, G-10, G-12, G-13, G-14, G-15, G-20 (core tenant/platform states).
Rollback: keep old quote path behind a flag for one release; proration and downgrade changes reversible by flag; new tables additive; data fixes audited.

### Phase 2 — Later improvements
G-11 (recurring mandate — implemented later, see §13), G-16, G-17, G-18, G-19, G-21, full Tally/Zoho export and period close UI, churn/MRR movement reports.
Rollback: mandate integration disabled by flag; export read-only; UI-only changes revert cleanly.

---

## 7. Open decisions

| # | Decision | Options | Recommendation |
|---|---|---|---|
| 1 | Live payment enablement | (a) Enable `rzp_live_` with owner switch after CA sign-off; (b) stay offline-only and debit the "Razorpay" promise from docs/UI. | (a). Offline-only does not meet the real-time goal and adds manual work. |
| 2 | Who counts toward the employee limit | (a) All non-deleted records (today); (b) ACTIVE + ON_NOTICE; (c) ACTIVE only. | (b). Former/terminated staff should not consume a seat, but notice-period staff still use HR service. |
| 3 | Sold feature set / usage pricing | (a) Employee + branch caps only; (b) add metered API calls/reports; (c) seat-based per-employee pricing. | (a) for now and clean the catalog; revisit (c) with sales data. |
| 4 | Downgrade at period end | (a) Renew at downgraded plan (new invoice/payment required at period end); (b) downgrade immediately with credit note for unused days; (c) downgrade at period end without charge (today). | (a). Matches prepaid model and removes free-period risk. |
| 5 | Cycle change mid-period | (a) Allow only at period end; (b) allow immediate with proration. | (b) for upgrades, (a) for downgrades, using one proration engine. |
| 6 | Recurring billing | (a) Razorpay mandates/auto-debit; (b) manual renewal with reminders. | (b) for first release, (a) next. Mandates add RBI pre-debit/AFA complexity and need legal review. |
| 7 | Cancellation refund policy | (a) No refund, access until period end; (b) pro-rata credit note/refund for unused days. | (a) as default with (b) as approved goodwill via existing refund flow. |
| 8 | Price changes for existing tenants | (a) Grandfather until renewal; (b) apply at next renewal; (c) immediate. | (a) until current period end, then (b) with notice. |
| 9 | Comp / manual activation | (a) Disallow paid plan activation without invoice; (b) allow with mandatory reason and ledger comp entry. | (b). Sales comps are real; they must be auditable. |
| 10 | E-invoicing / GST returns | (a) Build IRN + GSTR exports now; (b) manual filing from improved CSV until turnover requires IRN; (c) integrate a GST filing provider. | CA confirms turnover/e-invoicing applicability; build GSTR-1/3B summary export now, IRN only if required. |
| 11 | Accounting system of record | (a) Build in-app ledger and export to Tally/Zoho; (b) post directly into Zoho Books/Tally as system of record. | (a) for SaaS metrics/reconciliation, with export to the accountant's tool. |

Unanswered business decisions recorded as assumptions: supplier GST rate 18%, SAC 998314, supplier state Karnataka (from test seeds, not confirmed); USD not supported; single currency INR; no partial payments except TDS netting; no coupons/add-ons.

---

## 8. Coverage

### Checked
- Phase 1 flows: signup/trial (`TenantSubscriptionService`, `SubscriptionEnforcementFilter`), purchase/quote/order/verify/webhook (`BillingService`, `BillingWebhookController`, `RazorpayClient`), offline payment, refund/credit note, reconciliation, renewal, upgrade, downgrade, cycle change, failed payment, grace/lock/reactivation, offboarding, GST register, MRR summary, migrations V36, V37, V112, V139, V141, billing/subscription/platform frontend modules, tests.
- Hypothesis 1 (only test keys): **Confirmed by code** (`BillingProperties.testModeConfigured/razorpayConfigured`, `StartupConfigValidator.assertBillingSafety`, `BillingSettingsService`). `rzp_live_` refused.
- Hypothesis 2 (annual→higher monthly zero charge): **Confirmed by reproducing test** (scratch IT, real Postgres 17): quote base 399,900, credit 399,900, total 0; order and payment 0 paise; invoice INV262700000003 total 0; plan PROFESSIONAL ACTIVE.
- Hypothesis 3 (scheduled downgrade free ACTIVE period): **Confirmed by reproducing test**: after due date, status ACTIVE, plan STARTER, period 2026-12-30 → 2027-01-30, payments unchanged (1 → 1).
- Hypothesis 4 (employee limit counts former employees): **Confirmed by code**: `countRows("polar_emp.emp_employees")` filters only `is_deleted = FALSE`; statuses INACTIVE/TERMINATED/ON_NOTICE all consume seats; requireCapacity only on create + import; no check on rehire. Not run as an integration test.
- Hypothesis 5 (no accounting ledger): **Confirmed by code**: no accounting/journal/ledger tables in migrations or backend outside leave ledger; no accounting services.
- Amount/tax invariants in sample flows: **Verified by existing tests** (tax splits sum exactly, amount mismatch rejected, TDS net+tax=gross, renewal serials gapless, concurrent numbering unique, immutable invoices).
- Security: RLS forced on billing tables; tenant isolation and role matrix covered by `BillingIT`; secrets env-only and not returned to client (code + tests).

### Not checked / could not verify
- Live Razorpay keys (refused by design and rule forbids live keys): live order creation, live webhook delivery, real refunds, mandates — **Unverified**.
- Dashboard-initiated refunds/settlement reports from Razorpay: no integration exists — **Unverified**.
- Official GST/RBI/Razorpay rule pages: web search was unavailable on 2026-12-30, so GST rate/SAC, e-invoicing threshold, credit-note time limit, and RBI e-mandate/pre-debit rules are marked **Needs CA/legal confirmation**.
- Visual review of billing screens: not performed (UI tests only). No browser/responsive check.
- Production or `backups/`/`tmp/` data: not accessed, per rules.
- Backups, alerts and job-failure recovery in a deployed environment: not exercised (local code/test only).
- `EmployeeLifecycleService` rehire bypass of limits: verified by code reading only, not by test.

### Test results (run 2026-12-30, local, disposable Testcontainers Postgres 17)
- `frontend`: `npx vitest run src/modules/billing/TenantBillingPage.test.tsx src/modules/platform/PlatformBillingConsole.test.tsx` → **2 files, 7 tests passed**.
- `backend`: `mvn -Dtest=ScratchAuditIT,BillingPricingTest test` → **BUILD SUCCESS**, both reproducing tests passed (logs: `AUDIT_H2 base=399900 credit=399900 total=0`, `AUDIT_H3_ROW=... plan_code=STARTER, paymentsBefore=1 paymentsAfter=1`). `ScratchAuditIT.java` and its class file were removed.
- `backend`: `mvn -Dtest=BillingIT,BillingTestModeIT,BillingSimulationDisabledIT,SubscriptionEnforcementIT,SubscriptionPlanChangeIT test` → **22 tests, 0 failures, 0 errors, BUILD SUCCESS**.
- Not run: full backend test suite, full frontend test suite, Playwright/E2E, live gateway checks.

### Deliverable check
- Exactly one report file created: `docs/BILLING_ACCOUNTING_AUDIT.md`.
- No application code, migration, configuration or data changed; temporary test removed; git status clean.

---

## 9. Implementation status (2026-12-30)

All gaps G-01 to G-22 were implemented on branch `feat/billing-accounting-fixes` in six commits. Migrations are additive: V142 (earlier applied checksum) adds the billing/accounting foundation and seeds, V143 adds the `BILLING_RECONCILE` scheduled job, and V144 forward-fixes the earlier V142 omissions (two audit actions, the gateway refund unique key and a re-assertion of the job allowlist). V142 was restored to its earlier applied checksum and was not edited; the change is a forward migration. Issued invoices are never rewritten; refunds create credit notes and reversing journals.

### Gap status (final closure round)

Status values: **Verified** = code and behavior checked with tests on synthetic data; **Deferred** = explicitly deferred by approved rule; **Blocked** = cannot be proven in this environment or needs external/legal/production input.

| Gap | Status | Evidence and remaining caveat |
|---|---|---|
| G-01 | Blocked | `StartupConfigValidatorTest` and `BillingTestModeIT` verify DEMO/test gating and safe refusal; `BillingProperties` and `StartupConfigValidator` limit `rzp_live_` and live checkout to prod + owner switch + confirmed legal values. The 2026-12-31 real gateway run used TEST keys only; live order, live webhook and live refund are not exercised, and LIVE stayed off. |
| G-02 | Verified | `BillingRevenueLeakIT.g02AnnualToHigherMonthlyIsScheduledNotZero...` (annual-to-higher-monthly is scheduled, not zero; positive upgrade total); `BillingAdversarialIT.monthEndProrationUsesRunningPeriod...` (running-period proration). `BillingRevenueLeakIT` also covers cycle changes. |
| G-03 | Verified | `BillingRevenueLeakIT.g03ScheduledDowngradeNeverCreatesFreeActivePeriodAndOverLimitIsBlocked`; `BillingJourneyIT.fullBillingJourneyBalancesAndKeepsTenantsIsolated` (renewal then downgrade). |
| G-04 | Verified | `BillingLedgerIT.trialBalanceBalancesToThePaiseAndBooksAreSeparated`; `BillingJourneyIT`; `BillingBackfillIT.seededOldRecordsBackfillTwiceWithoutDuplicatesAndClassifyOldBugs` (backfill twice, no duplicate journals, balanced); `BillingAdversarialIT.partialRefundsWithTds...`. |
| G-05 | Verified (real TEST + local stub) | `BillingTestModeIT` scheduled/manual reconcile; `BillingRecoveryIT.scheduledRecoveryCoversMissedCaptureRefundSettlementAndCrashMidEvent` (local stub). Real TEST §12: scheduled `BILLING_RECONCILE` ran (job runs `COMPLETED`, zero settlement alerts) and recovered a missed gateway refund (`rfnd_UIXNSoE0E48kSp` → `CRN262700000004`); Razorpay TEST `/v1/settlements` returned `count=0`, so real settlement row import is unproven. |
| G-06 | Blocked | Code and tests verify state codes, GSTIN checksum, credit-note prefix/window, stored PDF hash and DEMO GSTR exports (`BillingIT.taxedPayment...`, `BillingTaxDocumentsIT`). Legal supplier values remain DEMO placeholders, e-invoicing is a disabled provider, and CA/lawyer confirmation plus IRN provider are still required before LIVE. |
| G-07 | Verified | `BillingRevenueLeakIT.g07ManualCompRequiresReasonAndWritesZeroValueOrderAndMemoJournal` (reason required, zero-value order, memo journal, no revenue or tax invoice). |
| G-08 | Verified | `BillingRevenueLeakIT.g08SeatLimitCountsOnlyActiveHeadcountAndBlocksReactivation`; `BillingAdversarialIT` employee status matrix (ACTIVE, ON_NOTICE, probation, leave, INACTIVE, TERMINATED, deleted). |
| G-09 | Verified | `BillingIT.taxedPaymentActivatesOnceIssuesImmutableSerialInvoiceAndPdf` (offline TDS); `BillingRevenueLeakIT.g09OfflinePaymentProratesUpgradeAndRejectsDuplicateReference`; `BillingJourneyIT` (offline TDS and credit note). |
| G-10 | Verified | `BillingLifecycleIT` (failed payment attempt, notification, dunning day 1, 3 and 7); `BillingJourneyIT` (failed payment attempt then retry flow). |
| G-11 | Verified locally (stub + UI); real TEST authorisation Blocked | `BillingAutopayIT` (8 tests: consent, flag off, TEST-only refusal, every mandate state, duplicate/out-of-order webhooks, ₹15,000 boundary, 24-hour notice timing, timeout/unknown outcome, concurrent jobs, failure/retry with new notice, manual-payment race and late-success credit-note refund, cancellation before debit, plan change, above-max consent, tenant isolation, balanced ledger); frontend `TenantBillingPage.test.tsx` and `PlatformBillingConsole.test.tsx`; real Razorpay TEST probe in §13 (card/UPI mandate orders created; Checkout Blocked because recurring methods are not enabled on the test account). |
| G-12 | Verified | `BillingLifecycleIT` (cancellation at period end, no automatic refund, offboarding close); `BillingJourneyIT` (period-end cancellation). |
| G-13 | Verified | `SubscriptionPlanChangeIT` (6 tests: versioned price change, notice days, effective date, notice and MRR); `BillingLifecycleIT` (price-change notice and stored subscription value). |
| G-14 | Verified | `BillingRevenueLeakIT.g02...` (cycle change scheduled); `BillingLifecycleIT` (cycle change charged on renewal). |
| G-15 | Verified | `BillingPaymentsIT.orderIdempotencyReplayAndExpiryJob` (idempotent create, 15-minute expiry job); `BillingAdversarialIT.concurrentOrderCreateWithSameIdempotencyKeyProducesOneOrder`; code read confirms gateway order failure is marked `CANCELLED` and audited without activation. |
| G-16 | Verified | `BillingIT.taxedPayment...` (stored PDF, Rule 46 particulars, serial invoice); `BillingTaxDocumentsIT` (configurable prefix, billing email, tenant/platform invoice email endpoints); `BillingAdversarialIT` cross-tenant PDF returns 404. |
| G-17 | Verified (real TEST + local stub) | `BillingRecoveryIT.refundTimeoutAfterGatewaySuccessAndRetryNeverDoubleRefunds`; `BillingPaymentsIT.refundApiIsIdempotentAndDashboardRefundWebhookCreatesCreditNote`; `BillingAdversarialIT.concurrentRefundApiAndRefundWebhookProduceOneCreditNote`; `BillingAdversarialIT.partialRefundsWithTds...`. Real TEST §12: partial 50,000 then remaining 99,900 to `REFUNDED`; standalone full 149,900; idempotent retries returned the same credit notes; over-refund returned 409; webhook-only refund created `CRN262700000003`; missed refund recovered as `CRN262700000004`. |
| G-18 | Verified | `BillingPaymentsIT.webhookRejectsOversizeWrongModeAndRaisesInvalidBurstAlert`; `BillingAdversarialIT.webhookWithoutNotesCannotCrossBookAfterModeChange`. |
| G-19 | Verified | Code read confirms only employee and branch limits are accepted and other feature codes are rejected with `FEATURE_NOT_SOLD`; `BillingAdversarialIT` plan limits and usage checks use `MAX_EMPLOYEES`; no usage pricing or metering was added. |
| G-20 | Verified | Desktop review in §10; mobile review at 390 x 844 on both `/dashboard/settings/billing` and `/dashboard/platform/billing` (2026-12-30); real Razorpay Checkout run in headless Chrome on 2026-12-31 (§12) showed ACTIVE subscription, captured payment, invoice and balanced ledger. |
| G-21 | Verified | Backup/restore drill in §10; event replay and on-demand processing in `BillingPaymentsIT`; scheduled recovery and crash lease in `BillingRecoveryIT`; step-up and role guards in `BillingAdversarialIT` and `BillingPaymentsIT`. Caveat: no deployed staging scheduler run is verified. |
| G-22 | Verified | `BillingLedgerIT` (`balanced=true`, `differencePaise=0`, DEMO/LIVE books separated, empty LIVE book); `BillingBackfillIT` (balanced after double backfill); `BillingAdversarialIT.partialRefundsWithTds...` (exact tax/taxable reconciliation). |

### Test evidence

- New end-to-end journey: `BillingJourneyIT` — 1 test passed. Covers trial, purchase, failed payment attempt, upgrade, renewal, downgrade, offline TDS, refund with credit note, period-end cancellation, revenue recognition, month close, balanced trial balance to the paise, empty LIVE book and tenant isolation.
- Billing suites passed: `BillingIT` (9), `BillingTestModeIT` (4), `BillingSimulationDisabledIT` (1), `BillingRevenueLeakIT` (5), `BillingLedgerIT` (1), `BillingPaymentsIT` (4), `BillingTaxDocumentsIT` (1), `BillingLifecycleIT` (4), `SubscriptionPlanChangeIT` (6).
- Migration coverage: `EmptyUpgradeIT` migrates an empty database to V144. `V83UpgradeIT` migrates an existing-style V83 database with seeded tenant, user and employee rows to V144 without data loss. `AuditActionUpgradeIT` and `DuplicateEmailUpgradeIT` also reach V144. `V142EarlierUpgradeIT` migrates to the earlier V142 checksum, inserts legacy data, then upgrades to V144 and verifies the data, new audit actions, refund unique index and job allowlist.
- Guard tests updated and passing: `MigrationHeadDocsTest`, `MigrationConstraintGuardTest`, `EnvironmentTemplateGuardTest`, `PersonalDataClassificationTest`, `HealthEndpointIT`, `SchedulerTenantIsolationIT`, `OpenApiContractIT`.
- Frontend: full `npm test -- --run` passed — 97 test files, 423 tests. `npm run build` passed.
- Backend full suite (initial implementation pass): first full run had 562 tests and 8 failures (migration-head expectations, one env template entry, one schema count, one privacy classification, one job count and two year-boundary leave test dates). All causes were fixed. Final full run: `mvn test` passed — 562 tests, 0 failures, 0 errors, 8 skipped, BUILD SUCCESS (45 min, local Testcontainers Postgres 17).
- Final closure round full runs (§11): backend 575 tests, 0 failures, 0 errors, 8 skipped; frontend 97 files, 423 tests; backend and frontend builds passed.
- Not run in the initial implementation pass: live Razorpay keys or live webhook delivery, deployed backup and restore, browser or responsive visual review, GST portal filing, mandate/auto-debit. The subsequent independent re-verification (§10) added the browser review, disposable backup/restore drill and adversarial tests.

### What a CA or lawyer must confirm before LIVE

- GST rate, SAC 998314, place-of-supply and state-code handling, credit-note time window, and invoice/credit-note wording and signatory.
- Real supplier legal name, address, GSTIN, CIN, state, bank details and whether tax invoices are allowed under the chosen registration.
- E-invoicing applicability and IRN provider, GSTR-1/3B fields and filing process, and retention periods for invoices, credit notes, journals, audit events and backups.
- Whether DEMO accounting entries and reports match the accountant's chart of accounts and Tally/Zoho export needs.
- RBI e-mandate, pre-debit notification and AFA requirements if automatic renewal is added later.
- Contract terms for cancellation, no-refund default, goodwill refunds, price-change notice and comp grants.

### Rule compliance

- `billing.mode=LIVE` was never enabled. All tests use DEMO, simulation or test keys only.
- No `.env`, production dump or live key was read. All database tests used disposable Testcontainers Postgres 17 with synthetic data.
- Issued invoices are immutable; corrections use credit notes and reversing journals.
- Existing tests were changed only where a new approved rule changed behaviour: migration head to V144, job count 14 to 15 for `BILLING_RECONCILE`, privacy classification of new tables, schema count 13 to 14 for `polar_gl`, the new env variable, two year-boundary leave test date choices, and a documented `MigrationConstraintGuardTest` exception for the earlier V142 checksum restored without editing.
- Nothing was pushed. The branch `feat/billing-accounting-fixes` was not pushed or deployed.

---

## 10. Independent re-verification (2026-12-30)

Scope: tried to break G-01 to G-22 against the code, not the status table, with code reading and adversarial integration tests on disposable Testcontainers PostgreSQL 17 with synthetic data. LIVE was kept off and no Razorpay keys were used.

### Failures found and fixed (each has a regression test)

| # | Failure found during re-verification | Fix | Test |
|---|---|---|---|
| 1 | Month-end same-cycle upgrade used today's month length (`fullCycleDays(today, cycle)`) instead of the running period length, so base and credit were wrong near month boundaries. | Same-cycle upgrade uses `Pricing.periodDays(currentPeriodStart, currentPeriodEnd)` for both base and credit and clamps remaining days to that period. | `BillingAdversarialIT.monthEndProrationUsesRunningPeriodAndIstLeapYearBoundariesAreExact` (20-day running period; exact base/credit; IST and leap-year checks). |
| 2 | A webhook with no `notes.book_mode` could be accepted after switching DEMO to LIVE, including for a DEMO order. | Before recording the event, the handler reads the order `book_mode` and rejects if order book, incoming notes or current mode disagree; returns `400 WEBHOOK_MODE_REJECTED`, audits, and raises `WEBHOOK_MODE_MISMATCH`. | `BillingAdversarialIT.webhookWithoutNotesCannotCrossBookAfterModeChange` (order stays PENDING, no payment, alert present). |
| 3 | Concurrent order creation with the same idempotency key failed with 500: the unique violation aborted the transaction before the replay lookup ran. | Insert uses `ON CONFLICT (tenant_id, idempotency_key) WHERE idempotency_key IS NOT NULL AND is_deleted = FALSE DO NOTHING`; if no row was inserted, the existing order is read and replay-audited in the same transaction. | `BillingAdversarialIT.concurrentOrderCreateWithSameIdempotencyKeyProducesOneOrder` (both 201, same id, one row, replay audit). |
| 4 | Concurrent refund API calls and two different refund webhook event ids for one gateway refund could race past the idempotency check and create duplicate credit notes/reversals. | API re-checks idempotency after the payment `FOR UPDATE` lock; webhook re-checks `gateway_refund_id` after the same lock; V144 adds the unique partial index `(tenant_id, gateway_refund_id)`. | `BillingAdversarialIT.concurrentRefundApiAndRefundWebhookProduceOneCreditNote` (one credit note, one refunded amount). |
| 5 | Cumulative partial-refund reversal double-counted tax: credit-note taxable + tax exceeded the refunded amount because the tax delta included the taxable delta. | `deltaTax = cumulativeTax - alreadyTax`; taxable and each tax component are the cumulative target minus already credited. | `BillingAdversarialIT.partialRefundsWithTdsRecognizeRevenueAndReconcileToThePaise` (two partial refunds 50,000 + 116,882 with 10,000 TDS; total/tax/taxable exact). |
| 6 | Revenue recognition used `totalDays = end - start + 1`, an off-by-one day count for partial periods. | `totalDays = end - start` in both recognition paths; elapsed days are clamped to the period. | Same TDS test asserts the first-day recognition equals taxable × 1 / real days and the period end recognises the full taxable amount. |
| 7 | AR ageing ignored TDS as paid, and write-off did not subtract paid/credited amounts from the balance. | AR ageing counts `amount_paise + tds_paise`; write-off computes total − written − paid (gross incl. TDS) − credited and rejects no-balance/excess. | Same TDS test: AR outstanding is zero before and after refunds; write-off on the settled invoice returns `409 WRITE_OFF_EXCEEDS_BALANCE`. |
| 8 | Reconciliation could act on non-captured payments and the platform reconcile did not require the gateway amount to equal the order amount. | Tenant job only accepts `captured`; platform reconcile checks captured status, order id and exact gateway amount. | `BillingTestModeIT.reconcileRejectsCapturedPaymentWithWrongAmount` (checked 1, activated 0, order PENDING, no invoice). |
| 9 | Platform Billing screen returned 500 on `/platform/billing/payment-attempts` without a tenant filter: PostgreSQL could not infer the type of `? IS NULL`. Found during the browser check. | SQL casts both parameters (`?::uuid IS NULL OR a.tenant_id = ?::uuid`). | `BillingPaymentsIT.webhookRejectsOversizeWrongModeAndRaisesInvalidBurstAlert` now calls the unfiltered endpoint and asserts 200. |
| 10 | A database that had already applied the earlier V142 checksum lacked the `COMPLIANCE_REVIEW_SIGNED` and `BILLING_PRICE_CHANGE_NOTICE` actions used by code and lacked the gateway-refund unique key. | V142 restored to the earlier applied checksum (not edited); V144 forward-adds the full audit-action allowlist superset, the unique refund index, and re-asserts the V143 job allowlist. | `V142EarlierUpgradeIT` (migrate to V142, insert legacy audit row, upgrade to V144, verify row, actions, index and job constraint); `MigrationConstraintGuardTest` has a documented V142 exception. |

### Adversarial and targeted test evidence

- `BillingAdversarialIT` (8 tests) and `BillingTestModeIT` (5 tests): **13 tests passed** on Testcontainers PostgreSQL 17. Coverage includes concurrent order, payment and webhook races; concurrent refunds; month-end proration; IST 18:30 UTC day flip; Indian FY and leap-day cycle ends; rounding; partial refunds with TDS; AR ageing and write-off guard; all employee statuses against a limit including ON_NOTICE, INACTIVE, TERMINATED and deleted records; tenant isolation for invoices, PDF, payments, credit notes and order simulation; reconcile wrong amount.
- Billing regression suites passed (exit 0): `BillingPaymentsIT`, `BillingIT`, `BillingLedgerIT`, `BillingRevenueLeakIT`; and `BillingJourneyIT`, `BillingTaxDocumentsIT`, `BillingLifecycleIT`, `SubscriptionPlanChangeIT`, `BillingSimulationDisabledIT`, `BillingTestModeIT`, `BillingAdversarialIT`.
- Migration and guard tests passed: `V142EarlierUpgradeIT`, `EmptyUpgradeIT` (to V144), `V83UpgradeIT` (to V144), `AuditActionUpgradeIT` (to V144), `DuplicateEmailUpgradeIT` (to V144), `MigrationHeadDocsTest`, `MigrationConstraintGuardTest`, `PersonalDataClassificationTest`. The first guard run failed on the restored earlier V142 losing `COMPLIANCE_REVIEW_SIGNED`; the documented exception was added and the guard passed.
- `LauncherEnvChecksTest`: 21 tests run, 8 skipped, 0 failures. The 8 skipped tests are exactly the 4 Bash and 4 PowerShell port-check tests; each starts with `Assumptions.assumePortsFree(5173, 8080, 5432)`. During this run all three ports were listening (5432 existing `polar-hrms-postgres` container, 8080 existing dev backend JAR, 5173 existing Vite dev server), so JUnit skips all 8. This is an environment skip, not a billing failure.
- Full backend and full frontend suites were **not** rerun after the final re-verification edits; the targeted suites above and the earlier full-suite baseline are the recorded evidence.

### Browser check (disposable stack, synthetic data)

- A disposable PostgreSQL 17 container (port 55432), a disposable backend (`dev`, port 18080, DEMO mode, simulation only, empty Razorpay keys, `billing.live_enabled=false`) and an isolated Vite server (port 15173) were used. Synthetic demo data: demo tenant, STARTER monthly, billing profile, offline payment ₹1,768.82 (176,882 paise), partial refund ₹100 (10,000 paise).
- Chrome (headless via Playwright) signed in and opened `/dashboard/settings/billing` and `/dashboard/platform/billing`; screenshots were reviewed. Tenant screen showed ACTIVE Starter plan, billing profile, payment `PARTIALLY_REFUNDED`, invoice `INV262700000001`, credit note `CRN262700000001`, and a balanced DEMO ledger. Platform screen showed MRR INR 1,499, payment/invoice/ledger/event-queue/alerts sections.
- First browser pass exposed the 500 on unfiltered payment attempts; after the SQL cast fix, the second pass rendered both screens with no 500. The only console error was the expected `401` from the refresh attempt before login.
- Not covered by the browser check: live keys, Razorpay Checkout, real webhook delivery, mobile/responsive layouts.

### Backup and restore drill (disposable data)

- `database/backup.sh` ran against the disposable PostgreSQL 17 container (port 55432) with synthetic storage root and produced a compressed custom dump plus `storage-*.tar.gz`; `pg_restore --list` and `tar -tzf` succeeded.
- `database/restore.sh` restored into fresh database `polar_hrms_restore` and an empty storage directory. Source and restored counts matched: Flyway **144**, tenants 1, tenant users 25, employees 25, billing orders 1, payments 1, invoices 1, credit notes 1, GL journals 2, GL lines 8, audit events 113, job runs 0, billing events 2, RLS policies **126**, user triggers **16**. The synthetic stored file matched.
- A backend started against `polar_hrms_restore` returned health UP and accepted the synthetic demo login.
- On Git Bash/Windows, `backup.sh` needed POSIX paths for `APP_STORAGE_ROOT`/`BACKUP_DIR` because GNU tar interprets `D:` as a remote host; this is a Windows shell quirk, not a data failure.

### Documentation corrections made with this re-verification

- Migration head updated to V144 in `RELEASE_CHECKLIST.md`, `docs/OPERATIONS.md`, `docs/API_DESIGN.md`, `docs/DEPLOYMENT.md`, `docs/ARCHITECTURE.md`, `docs/MASTER_DEVELOPMENT.md`, `docs/MASTER_ROADMAP.md`, and a V144 section added to `docs/DATABASE_DESIGN.md`.
- Job catalog corrected from fourteen to fifteen types and `BILLING_RECONCILE` added to the `docs/OPERATIONS.md` table; `RELEASE_CHECKLIST.md`, `docs/MASTER_DEVELOPMENT.md` and `docs/MASTER_ROADMAP.md` counts updated.
- Live-key statements corrected: `rzp_live_` is refused outside `prod` or without the owner live switch and requires confirmed real supplier settings in `prod`; LIVE remains off for this release.
- Webhook statements corrected to include `refund.*` sync and book-mode mismatch rejection; `RELEASE_CHECKLIST.md` and `DATABASE_DESIGN.md` describe V143 and V144.

### Residual caveats

- Real-money operations (LIVE keys, live order creation, live webhook delivery, real refunds, mandates) are not verified and were not enabled.
- GST/SAC/legal wording, e-invoicing applicability and contract terms still need CA/lawyer confirmation.
- Scheduler remains disabled by default; no deployed staging scheduler run is verified.
- Full backend/frontend test suites were not rerun after this final round; only the targeted suites, guard tests, browser check and backup/restore drill listed above were run.

---

## 11. Final gap-closure round (2026-12-30, later run)

Scope: closed the remaining audit gaps from §10 and marked every gap in §9. All DB tests used disposable Testcontainers PostgreSQL 17 with synthetic data. LIVE stayed off, no real Razorpay keys were used, no `.env` or production data was read, and nothing was pushed.

### 1. Gateway refund timeout and retry

- Code: refund uses a deterministic gateway idempotency key hashed from `paymentId` and the API `idempotencyKey`, or `cumulative:<refundedAfter>` when no API key is present. After the gateway call, the API rechecks `gateway_refund_id` and returns the existing credit note if a webhook already recorded that gateway refund; the issued invoice is never changed.
- Test: `BillingRecoveryIT.refundTimeoutAfterGatewaySuccessAndRetryNeverDoubleRefunds` simulates a gateway timeout after a successful refund and retries with the same key; it also covers webhook-first then API retry. One gateway refund and one credit note result. `BillingAdversarialIT.concurrentRefundApiAndRefundWebhookProduceOneCreditNote` covers the concurrent race.

### 2. Ledger backfill on seeded old records

- Test: `BillingBackfillIT.seededOldRecordsBackfillTwiceWithoutDuplicatesAndClassifyOldBugs` seeds an old invoice and payment with TDS ₹100 (10,000 paise), a partial refund of ₹500 (50,000 paise) via cloned rows, an old zero-value annual-to-higher-monthly upgrade invoice, an ACTIVE period without a paid or comp order, an old COMP order, and an UNCLASSIFIED legacy row.
- The backfill runs twice. Assertions: no duplicate journals; missing COMP memo journals posted once; seeded invoices, orders and payments are not rewritten; old-bug classification counts and sample IDs are reported; the trial balance stays balanced after both runs.

### 3. Old-bug affected records and correction rule

- Production old-record scan: **Not applicable: concept project, no real customers** (no production access or data copy was used). The classification and correction paths were proven only on seeded disposable data in `BillingBackfillIT`.
- Correction rule verified: backfill and correction only insert missing/reversing journals (including COMP memo journals) and never update invoices, orders or payments. Refunds and goodwill corrections stay credit notes plus reversing journals.
- What cannot be classified: backfill reports `affectedOldBugRecords` (`zeroValueUpgradeInvoices`, `activePeriodsWithoutPaidOrCompOrder`, `unclassified` with sample IDs) and `cannotClassify`; legacy rows that cannot be classified are reported with sample IDs and left unchanged for finance review.
- The production backfill dry-run and finance classification step is Not applicable: concept project, no real customers.

### 4. Scheduled recovery and crash mid-event

- Code: `BillingReconcileJob` now calls `BillingService.reconcileTenantRefunds(tenantId)` after pending-order reconcile; `ScheduledJobTrigger.billingReconcile()` calls `BillingService.reconcileGatewaySettlements()` before tenant jobs; `BillingReconcileJob` is now documented to cover refunds. `BillingEventService` uses `next_attempt_at` as a 5-minute lease, reclaims expired `PROCESSING` rows, and requires a due lease when claiming; an active lease is not stolen.
- Test: `BillingRecoveryIT.scheduledRecoveryCoversMissedCaptureRefundSettlementAndCrashMidEvent` uses a local Razorpay stub HTTP server and `app.scheduler.enabled=true`. It covers a missed capture recovered by the scheduled reconcile, a missed refund recovered by the job, a missed settlement recovered through `ScheduledJobTrigger.billingReconcile()`, and a `PROCESSING` event abandoned before completion reclaimed after lease expiry. `RazorpayClient` gained `fetchPaymentRefunds` and `fetchSettlements` for these paths.
- Limit: the stub proves our schedule and client paths, not the real Razorpay API contract.

### 5. Razorpay TEST mode end-to-end

> **Update 2026-12-31:** This Blocked status is superseded by §12. The real Razorpay TEST run was completed with keys loaded only into process memory; no key values were printed.

- **Blocked (at 2026-12-30).** The shell environment had no `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET` or `RAZORPAY_WEBHOOK_SECRET` set; only their presence was checked, no values were printed and `.env` was not read. Real Razorpay TEST checkout, webhook delivery, failure and refund were therefore not run.
- Local stub tests `BillingTestModeIT` and `BillingRecoveryIT` cover checkout verify, `order.paid`, `payment.failed`, `refund.processed`, refund timeout/retry and reconcile paths, but they are not a substitute for a real TEST-mode run with configured keys.

### 6. Mobile-width check

- Disposable stack: new PostgreSQL 17 container on port 55432, disposable backend on 18080 (`dev`, DEMO mode, simulation only, empty Razorpay keys, `billing.live_enabled=false`), isolated Vite on 15174 with `127.0.0.1` API base. Synthetic demo tenant had a STARTER monthly profile, offline payment ₹1,768.82 (176,882 paise) and partial refund ₹100 (10,000 paise).
- Headless Chrome at 390 x 844 opened `/dashboard/settings/billing` and `/dashboard/platform/billing`; screenshots were reviewed. Both screens had `innerWidth=390`, `scrollWidth=390`, no page-level horizontal overflow, no wide elements outside scroll wrappers, and no 500 responses. The only console error was the expected `401` from the pre-login refresh attempt. Tables and event-queue content scroll inside their wrappers. This was a synthetic DEMO view, not a real Checkout flow.
- Disposable container, backend, Vite processes and temporary files were removed after the check.

### 7. Full suites and builds

- Frontend: `npm test -- --run` passed — 97 test files, 423 tests. `npm run build` passed (exit 0, built in 3.38 s).
- Backend targeted recheck before the full run: `BillingTestModeIT` + `BillingRecoveryIT` passed (exit 0).
- Backend full suite: the first full run (after all code edits) had 14 errors in 7 auth classes with `AbstractPostgresIT.class` missing while `target/test-classes` was rewritten by another compile at 23:23:47. I reran those 7 auth classes alone and they passed (exit 0). A clean full rerun then passed: **575 tests, 0 failures, 0 errors, 8 skipped**, BUILD SUCCESS (exit 0; 00:04 to 00:42). The 8 skipped tests are the `LauncherEnvChecksTest` Bash and PowerShell port-check assumptions because ports 5173, 8080 and 5432 were listening.
- Backend package build after all edits: `mvn -DskipTests package` passed — BUILD SUCCESS (exit 0, 3.93 s).
- All targeted suites, new tests and builds passed. LIVE stayed off, only synthetic data was used, and nothing was pushed.

---

## 12. Real Razorpay TEST mode end-to-end (2026-12-31)

Scope: run real Razorpay TEST mode on `feat/billing-accounting-fixes` with LIVE off. TEST keys were read from untracked `backend/.env` into process memory only; the key ID had the `rzp_test_` prefix, and no key or webhook secret was printed. Disposable stack: PostgreSQL 17 container on `127.0.0.1:55432`, backend on `18080`, Vite on `15175`, headless Chrome. Mode was DEMO, `BILLING_LIVE_ENABLED=false`, `BILLING_SIMULATION_ENABLED=false`, and the web backend had the scheduler disabled. TEST checkout used card `4100280000001007` and the Razorpay mock-bank Success/Failure buttons.

Webhook delivery: temporary webhooks were created through the Razorpay API. URLs on `webhook.site` and two Cloudflare quick tunnels received no requests (and `webhook.site` is on Razorpay's public blocklist). A `localhost.run` tunnel delivered real Razorpay webhooks to the backend. Its free tier later throttled/dropped some requests; this was used to exercise refund reconciliation recovery.

### Result summary

| Flow | Real TEST result |
|---|---|
| Checkout success | Pass. Tenant A paid with real Checkout; `/verify` returned `activated=true`; subscription ACTIVE; invoice, payment and balanced DEMO journal created. Tenant D later paid after a failed attempt; subscription ACTIVE and invoice `INV262700000004` created. |
| Webhook delivery and deduplication | Pass. Real Razorpay events reached the backend: `payment.failed`, `payment.captured`, `order.paid`, `refund.created` and `refund.processed`; all processed or ignored with the expected reason. No duplicate payment, invoice or journal. |
| Failed payment and retry | Pass. Mock-bank Failure on Tenant D order `c8d354a4-9bca-49a1-84ff-4067590274f8` recorded a FAILED attempt for `pay_UIXKFHLk00pJCc` from the real `payment.failed` event. A new Checkout attempt on order `ab7c20b5-a94f-486f-b021-8ec0000e7203` succeeded with `pay_UIXKnjrQcEDZTt`. |
| Partial refund and retry | Pass. Tenant A payment `92275c40-8227-4887-9528-934214608a03` refunded 50,000 paise (`rfnd_UIXEnag9HRlNXL`, `CRN262700000001`), then remaining 99,900 paise (`rfnd_UIXH34AXq7EUYy`, `CRN262700000002`), reaching `REFUNDED` with 149,900 refunded. Replaying the same idempotency keys returned the same credit notes; a 1-paise over-refund returned `409 PAYMENT_ALREADY_REFUNDED`. |
| Standalone full refund | Pass. Tenant D payment `43af0013-84c8-4e39-ab32-ea4f3da40c3e` refunded 149,900 paise in one call (`rfnd_UIXXdu9kS5m1V7`, `CRN262700000005`, gateway `PROCESSED`, payment `REFUNDED`). |
| Webhook-only refund | Pass. A refund created directly in Razorpay on Tenant B payment `fe4acc45-a273-4c69-9def-caa2b49bf3d8` (`rfnd_UIXQotuL8obSx2`, 10,000 paise) was recorded only from the real `refund.created` webhook as `CRN262700000003` with reason `Gateway refund synced: rfnd_UIXQotuL8obSx2`; payment became `PARTIALLY_REFUNDED`. |
| Missed-webhook refund recovery | Pass. A direct Razorpay refund on Tenant B payment `13be1723-3fcd-4aa4-840a-9712eb849116` (`rfnd_UIXNSoE0E48kSp`, 10,000 paise) produced no webhook because the tunnel was down. The scheduled `BILLING_RECONCILE` job fetched the real gateway refund and created `CRN262700000004` with reason `Gateway refund reconciled: rfnd_UIXNSoE0E48kSp`; payment became `PARTIALLY_REFUNDED`. |
| Settlement reconcile | Ran clean but no real data. Direct `GET /v1/settlements?count=5` returned HTTP 200 with `count=0`. A scheduler-enabled disposable backend started with a 10-second billing reconcile cron; `ScheduledJobTrigger.billingReconcile()` ran (`Triggering scheduled job BILLING_RECONCILE` in the log), tenant `sys_job_runs` rows were `COMPLETED`, and there was no `Razorpay settlement lookup failed`, no `Scheduled settlement reconciliation failed`, and zero settlement alerts or imported rows. |
| Ledger | Pass. Final DEMO book: 9 journals, 18 lines, total debit 919,400 paise = total credit 919,400 paise; zero imbalance. No LIVE journal was created. 4 invoices (`INV262700000001` to `INV262700000004`) and 5 credit notes (`CRN262700000001` to `CRN262700000005`) were issued with DEMO titles and `testMode=true`. |

### Webhook event log observed

| Event ID | Event type | Status | Note |
|---|---|---|---|
| `UIXHbgxI1791dR` | `refund.created` | PROCESSED | Tenant A remaining refund |
| `UIXHfxQnr1Q400` | `refund.processed` | PROCESSED | Tenant A remaining refund |
| `UIXKJuZVCJPMZE` | `payment.failed` | IGNORED | Payment failed event; FAILED attempt `0739f026-3f6e-4d16-af15-92c3cae5465b` created for `pay_UIXKFHLk00pJCc` |
| `UIXKt7pdyg1pLb` | `payment.captured` | PROCESSED | Tenant D retry payment `pay_UIXKnjrQcEDZTt`; arrived before `/verify` |
| `UIXKtT2mDbfmCu` | `order.paid` | IGNORED | Order already paid; idempotent after verify/webhook |
| `UIXRNPEfR8kJlS` | `refund.created` | PROCESSED | Webhook-only refund `rfnd_UIXQotuL8obSx2` → `CRN262700000003` |
| `UIXRReB33m8lrQ` | `refund.processed` | PROCESSED | Same refund already recorded; idempotent |

Tenant D `/verify` returned HTTP 200 with `activated=false` because the real `payment.captured` webhook had already paid the order; the response returned the existing payment and invoice. `order.paid` later logged `Order already paid`. This is idempotent behavior, not a failure.

### Failures found and fixes

- No application failure was found in the real TEST run. No code or test was changed for this round; only this audit report was updated.
- No regression tests were added because there was no failure to reproduce.

### Remaining limits and cleanup

- LIVE stayed off; only `rzp_test_` keys were used. No live key, live webhook, real-money refund or live settlement was exercised.
- Razorpay TEST offers no settlement rows (`count=0`), so the real settlement import/fee journal path is not proven with gateway data; local stub tests cover the import code.
- Webhook delivery used a temporary `localhost.run` tunnel. Free-tier throttling caused delayed or lost webhook deliveries; the missed-refund reconcile run above shows recovery, but this is test-environment behavior, not a statement about production delivery.
- Five temporary TEST webhooks remain active in the Razorpay test account because `DELETE /v1/webhooks/{id}` returned HTTP 404 for each. Remove them manually in the Razorpay Dashboard test mode: `UIWrJHbjMOa4ij`, `UIXBSkJ3xPhl2i`, `UIXElBBMvYN5Kc`, `UIXGtU6KdAJTpY`, `UIXQnKIRo09wp7`.
- Disposable backend instances, Vite, tunnel, headless browser and PostgreSQL container were stopped and temporary local files were removed after the run. No existing dev stack on ports 5173, 8080 or 5432 was stopped. Nothing was committed or pushed.

---

## 13. G-11 Auto-Pay (Razorpay TEST mode only, 2026-12-31)

Scope: optional monthly auto-pay using Razorpay token-based recurring payments (customer → authorisation order with token → token confirmation → new order plus `POST /v1/payments/create/recurring` each cycle), not Razorpay Subscriptions. Annual plans stay manual. LIVE stayed off and only `rzp_test_` keys from untracked `backend/.env` were loaded into process memory; no key or secret value was printed. This section records implementation, tests, the real TEST probe, and remaining limits. It is not a legal-compliance claim.

### Official rules checked (2026-12-31)

- RBI, *Digital Payments – E-mandate Framework, 2026* (`RBI/DPSS/2026-27/396`, dated 21 April 2026): https://www.rbi.org.in/Scripts/BS_ViewMasDirections.aspx?id=13374. Issuer pre-transaction notice at least 24 hours before debit; no AFA up to ₹15,000 per transaction; AFA required above ₹15,000; single AFA registration for the mandate; AFA for modification/withdrawal. The prompt's ₹15,000 auto-debit ceiling and 24-hour notice match these threshold rules.
- Razorpay Recurring Payments documentation (verified 2026-12-31): overview/integrate https://razorpay.com/docs/payments/recurring-payments/overview/integrate ; cards/integrate https://razorpay.com/docs/payments/recurring-payments/cards/integrate ; UPI Autopay/integrate https://razorpay.com/docs/payments/recurring-payments/upi/integrate ; tokens https://razorpay.com/docs/api/payments/recurring-payments/upi/tokens ; webhooks https://razorpay.com/docs/api/payments/recurring-payments/custom/webhooks . Only tokens in `confirmed` state may be charged; wait for terminal `payment.captured`/`payment.failed`; UPI coupled-flow debits can take 24–36 hours to reflect because Razorpay sends the pre-debit notification and retries. UPI Autopay requires activation on the merchant account, and recurring is enabled per method, separately for test and live mode.

### Implemented (additive)

- Migration `V145__billing_autopay.sql`: `polar_billing.billing_mandates`, `polar_billing.billing_autopay_debits`, platform setting `billing.autopay_enabled` default `false`, `AUTOPAY` order kind, RLS on both tables, grants, 19 `AUTOPAY_*` audit actions, one non-cancelled debit per `(tenant_id, period_start, period_end)`, DB check `charge_not_before >= notice_sent_at + 24 hours`, max amount capped at ₹15,000 (1,500,000 paise).
- Feature flag: effective only when platform setting `billing.autopay_enabled=true` AND Spring property `app.billing.autopay-enabled=true` (`BILLING_AUTOPAY_ENABLED`, default false) AND TEST keys are configured AND live mode/live keys/simulation are off. Enabling auto-pay in LIVE mode or with live keys returns `409 AUTOPAY_TEST_MODE_ONLY`.
- API: tenant `GET /api/v1/tenant/billing/autopay`, `POST /autopay/enable` (explicit consent required), `POST /autopay/cancel`; platform `GET /api/v1/platform/billing/mandates`, `GET /autopay-debits`, `POST /autopay-debits/{debitId}/refund-late`; webhook routing for `token.*` events.
- Service `BillingAutopayService`: stores only gateway customer/token IDs (never card number/CVV/UPI PIN/VPA); records consent text, actor and timestamp; mandate states `PENDING`, `CONFIRMED`, `REJECTED`, `PAUSED`, `CANCELLED`, `EXPIRED` with duplicate and out-of-order guards; creates one debit notice at least 24 hours before the permitted charge time; refuses charge above ₹15,000 including tax and raises an alert; charges above the consented maximum become `NEEDS_CONSENT`; unknown/timeout charge outcome remains `CHARGING` to block duplicates and reconcile first; activation/invoice/ledger happen only through the existing idempotent captured-payment path; failure marks `FAILED`, notifies and retries after backoff with a new 24-hour notice; manual payment cancels a scheduled debit; a late auto-pay capture after manual payment becomes `LATE_SUCCESS`, raises an alert, and is refunded by credit note only after platform owner review; cancellation stops future debits without cancelling the subscription; plan change and offboarding revoke the mandate.
- Integration: existing 15-minute `BILLING_RECONCILE` job runs auto-pay after pending/refund reconciliation; `BillingService` revokes on upgrade/downgrade/cycle change/cancel and routes token/payment events; `PlatformOffboardingService` revokes on offboarding.
- UI: tenant Billing screen has an Auto-pay card showing availability, consent text with preview maximum and monthly frequency, UPI/Card choice, Razorpay Checkout recurring authorisation, active mandate details, next debit and cancel; platform Billing console lists mandates and failed/review debits, with a `Refund late payment` action for `LATE_SUCCESS` after review.

### Automated test evidence

- Backend `BillingAutopayIT` (8 tests, local PostgreSQL 17 Testcontainer and Razorpay stub): consent required; feature flag off; LIVE refusal; ₹15,000 exact allowed and ₹15,000.01 refused; customer contact/email sent for recurring orders; preview consent amount; all mandate states with duplicate/out-of-order webhooks; unknown token ignored; tenant isolation; 24-hour notice timing (no charge before permitted time); capture/reconcile creates one invoice and balanced ledger; repeat job does not duplicate; timeout/unknown outcome blocks second order then reconciles once; failure + retry with new notice and recovery; manual-payment race detected as `LATE_SUCCESS` then refunded by credit note after review; cancellation before scheduled debit leaves subscription active; plan change revokes mandate; charge above consent maximum requires new consent; two concurrent jobs create one debit.
- Frontend focused tests: `TenantBillingPage.test.tsx`, `PlatformBillingConsole.test.tsx`, `PlatformConsolePages.test.tsx` — 19 tests passed; covers consent gating, UPI recurring Checkout options, active mandate max/frequency/cancel, platform mandate/failed-debit display and late-success refund.
- Frontend full suite and build: `npm test -- --run` passed — 97 files, 426 tests; `npm run build` passed.
- Backend full suite and package: `mvn test` passed — 583 tests, 0 failures, 0 errors, 8 skipped, `BUILD SUCCESS`; `mvn -DskipTests package` passed (`BUILD SUCCESS`; a clean build could not delete the jar while the existing dev backend on port 8080 held it, so clean was not forced). The first full run exposed three repository guard checks plus one privacy-classification check; fixes were to add `BILLING_AUTOPAY_ENABLED` to `backend/.env.example`, update the migration-head assertion to V145, regenerate `docs/audit/openapi.json`, and classify the two new auto-pay tables in `PersonalDataClassificationTest`.

### Real Razorpay TEST probe (2026-12-31)

Setup: disposable PostgreSQL 17 container on `127.0.0.1:55432`, backend on `18080` (DEMO mode, `BILLING_AUTOPAY_ENABLED=true`, `billing.autopay_enabled=true`, LIVE off, TEST keys only), Vite on `15175`, `localhost.run` tunnel for webhooks, headless Chrome through Playwright. Two synthetic tenants were registered and activated with offline DEMO payments, and `current_period_end` was moved to the next day.

| Check | Result |
|---|---|
| Real customer + card/UPI mandate order | Pass after fix. Razorpay customer and both authorisation orders were created. First attempt failed with real gateway `400` "The contact field is required for recurring links"; fixed by sending the tenant contact and business email when creating the customer. |
| Real Checkout authorisation (card and UPI Autopay) | **Blocked.** Checkout opened and correctly displayed "₹1 now, then up to ₹1,499 per month", but showed "No appropriate payment method found" for both card and UPI. `GET /v1/methods` with the TEST key ID returned `card=true` and `upi=true` but no `recurring` object/keys. Per official Razorpay docs, recurring methods must be enabled per method on the account and test/live are activated separately. |
| Webhook subscription for token events | **Blocked / API mismatch.** `POST /v1/webhooks` rejected `token.confirmed`, `token.rejected`, `token.paused`, `token.cancelled`, `token.expired` and `token.authorized` with `Invalid event name/names`; the account event map from `GET /v1/webhooks` also lacks `token.*`. Two temporary webhooks for payment/order/refund events were created (`UIYeI48ImcElO9`, `UIYfsDrMkmx5Je`); `DELETE /v1/webhooks/{id}` returned `404`, so remove them manually in the Razorpay Dashboard test mode. |
| Real mandate confirmation and recurring debit capture | **Blocked** by the Checkout block above; no real token was created and no real recurring debit was attempted. |

### Remaining limits

- Real card and UPI Autopay TEST authorisation/debit are Blocked until Razorpay enables recurring methods on the test account (contact account manager/support). The local stub suite and UI tests pass but do not replace that real gateway run.
- Token webhook events could not be subscribed through `POST /v1/webhooks` on this account even though the official webhook docs list `token.confirmed` and related events. Before production, confirm with Razorpay how token events are enabled for this account (Dashboard/API) and whether `payment.authorized` must be used to recover a missed confirmation; the current `PENDING` mandate path relies on the token webhook, while `CONFIRMED`/`PAUSED` tokens are also reconciled through the token fetch API.
- UPI Autopay coupled-flow debits may remain in `created` for 24–36 hours in test mode; a real capture can only be observed after the account is enabled.
- LIVE keys and LIVE auto-pay remain refused by design in this release; no legal-compliance claim is made.
- Disposable stack and temporary local files were removed after the probe; only the two temporary Razorpay TEST webhooks listed above remain to be removed manually in the Dashboard.

