# Legal Review Pack — PADM-018 (Breach Notification and Legal Compliance)

**Status: BLOCKED — awaiting counsel.** This pack prepares the review; it is not
legal advice and it does not record legal approval. PADM-018 stays `BLOCKED` in
`docs/audit/PLATFORM_ADMIN_AUDIT.md` until the platform Owner uploads a real
signed review in **Platform → Compliance → Legal review sign-off** and the
audit report is updated after that review.

Prepared from official government sources checked on **28 December 2026**. A
reviewer must re-check the sources before relying on this pack.

## 1. Duties checked against official sources

### 1.1 CERT-In Directions (cyber incidents and ICT logs)

- **Source:** CERT-In Directions No. 20(3)/2022-CERT-In dated **28 April 2022**
  under section 70B(6) of the Information Technology Act, 2000
  (`cert-in.org.in/PDF/CERT-In_Directions_70B_28.04.2022.pdf`; PIB release
  PRID=1820904; CERT-In FAQs). **Effective:** 60 days after issue (June 2022).
- **Duties:**
  - Report listed cyber incidents to CERT-In **within 6 hours of noticing** or
    of coming to the attention of the service provider.
  - Maintain ICT logs securely **within India for a rolling period of 180 days**.
- **How the app implements it:**
  - Breach Register stores `detectedAt`, `certInDueAt` (detected + 6 h) and
    `certInReportedAt` independently of the DPDP clocks
    (`BreachRegisterService`, `V133`, `V140`). Evidence export shows the
    CERT-In timeline and notice text; deadlines raise escalation reminders
    (`BREACH_DEADLINE_REMINDER`).
  - ICT/audit retention floors are managed through Privacy retention settings
    (`compliance.log_retention_years`, retention categories). The 180-day
    log-in-India requirement is an operational hosting control.
- **Evidence:** `BreachRegisterIT` (6-hour `certInDueAt`), audit action
  `BREACH_EVIDENCE_EXPORTED`, `docs/OPERATIONS.md` § Data retention schedule
  and § Personal-data breach response runbook.

### 1.2 DPDP Act 2023 and DPDP Rules 2025 (personal-data breach)

- **Source:** Digital Personal Data Protection Rules, 2025, **G.S.R. 846(E)**,
  notified **13 November 2025** (`meity.gov.in`; Lok Sabha Q2761). **Rule 7
  comes into force on 13 May 2027** (18 months after notification).
- **Duties under Rule 7 (when in force):**
  - Intimate the Data Protection Board and each affected Data Principal
    **without delay**.
  - Send a detailed report to the Board **within 72 hours**.
- **How the app implements it:**
  - `compliance.breach_board_notification_hours = 0` (without delay) and
    `compliance.breach_detailed_report_days = 3` (72 hours) — corrected in
    `V140` from the unsourced old defaults (72 h board / 30 days detailed).
    `compliance.clock_source` records
    `OFFICIAL_SOURCES_VERIFIED_2026-12-28_PENDING_COUNSEL`.
  - Breach incident fields: `boardNotificationDeadline` (= `detectedAt`),
    `detailedReportDeadline` (= detected + 72 h), `dpdpInitialNotifiedAt`,
    `dpdpDetailedReportedAt`, `notifiedAffectedAt`. Status transitions and
    reminders are audited; evidence export includes the checked legal notice.
  - `BreachNotificationProperties` and `application.yml` defaults match (0 h
    board, 72 h detailed).
- **Evidence:** `V140__compliance_review_signoff.sql`, `BreachRegisterIT`
  (deadlines, notices, clocks), `PlatformSettingsService` validation.

### 1.3 GST invoices, credit notes and e-invoicing (Part A billing)

- **Owner decisions:** library prices exclude GST; default 18% for a CA to
  confirm; if no supplier GSTIN is set, charge no tax and do not label the
  document "Tax Invoice"; the CA confirms whether turnover requires
  e-invoicing (IRN). E-invoicing is **not built**.
- **How the app implements it:**
  - Integer paise; server sets every amount; CGST+SGST for intra-state and
    IGST for inter-state by place of supply; immutable invoices and credit
    notes with gapless FY serials (≤ 16 characters); CGST Rule 46 particulars
    and authorised signature field; PDF download.
  - Billing settings (`billing.gst_rate_percent`, `billing.sac_code`,
    `billing.supplier_*`, `billing.invoice_prefix`,
    `billing.settings_confirmed`) are platform settings; live payments stay
    disabled until confirmed.
- **Evidence:** `BillingPricingTest`, `BillingIT` (tax split, rounding, IST/FY
  boundaries, serials, immutability, credit notes, GST register),
  `docs/DATABASE_DESIGN.md` § V139, `docs/API_DESIGN.md` § Billing endpoints.

## 2. Breach notice templates (for counsel to review)

### 2.1 CERT-In incident report (initial, within 6 hours)

> Subject: Cyber incident report — [organisation], [incident reference]
>
> We report a cyber incident affecting [system/service] noticed on [date/time
> IST] at [location]. Summary: [what happened, affected systems, data types,
> estimated scale]. Immediate containment steps: [steps]. Contact: [name,
> designation, phone, email]. We will share further details as the
> investigation progresses.

### 2.2 DPDP intimation to the Data Protection Board (without delay)

> To: Data Protection Board of India
>
> Intimation under Rule 7 of the DPDP Rules, 2025 — [organisation].
> Incident reference [reference]; detected [date/time IST]. Nature of breach:
> [description]. Categories and approximate number of Data Principals
> affected: [details]. Likely consequences: [details]. Measures taken and
> planned: [details]. Contact: [name, designation, phone, email]. A detailed
> report will follow within 72 hours.

### 2.3 DPDP intimation to affected Data Principals (without delay)

> Dear [Data Principal],
>
> We are writing to inform you of a personal-data breach that may affect your
> data. What happened: [description]. When: [date/time]. Data involved:
> [categories]. Steps we have taken: [containment/remediation]. What you can
> do: [guidance]. For questions: [contact]. We have notified the Data
> Protection Board of India.

### 2.4 DPDP detailed report to the Board (within 72 hours)

> This is the detailed report following our intimation of [date] for incident
> [reference]. It sets out the full facts, root cause, categories and number of
> Data Principals affected, consequences, remediation and preventive measures,
> and the report of the Data Protection Officer or person responsible.

## 3. Retention periods

| Record | Retention | Source / status |
| --- | --- | --- |
| Invoices, credit notes, payment records | Statutory period — **CA to confirm** (commonly 8 years under GST / tax rules) | Owner decision: records survive tenant offboarding, erasure and purge |
| ICT logs | Rolling **180 days**, stored in India | CERT-In Directions (28 Apr 2022) |
| Audit events | Per audit retention setting; append-only (`AuditRetentionJob` exemptions) | Operational / counsel to confirm |
| Breach incident register and evidence | Retained; evidence export exempted from purge | PADM-018 |
| Legal review sign-off records and signed documents | Append-only; retained permanently | PADM-018 |

The per-category retention floors in Privacy settings are configuration
defaults pending counsel confirmation; they are not legal advice.

## 4. Open questions for counsel

1. Confirm whether the CERT-In Directions apply to the platform as a service
   provider and whether the 180-day in-India log requirement applies to all
   logs or a defined subset.
2. Confirm the DPDP Rule 7 "without delay" standard for intimation and the
   detailed report contents; confirm the 13 May 2027 commencement.
3. Confirm whether the platform or each tenant is the Data Fiduciary for
   tenant HR data, and each party's breach-notification responsibility.
4. Confirm the GST rate, SAC code, place-of-supply rule, invoice particulars,
   supplier legal name/address/GSTIN/state, invoice prefix and the statutory
   retention period for invoices and payment records.
5. Confirm whether e-invoicing (IRN) applies by turnover and the date it
   becomes mandatory.
6. Confirm the retention periods below for audit events, breach records and
   billing records, and whether any legal hold process is needed.
7. Confirm the wording of the breach notice templates in section 2.

## 5. Sign-off block (left blank — Owner records the real signed review in the app)

The Owner-only record in **Platform → Compliance → Legal review sign-off**
stores: reviewer name, organisation, review date, version reviewed, the
uploaded signed document and a hash of the reviewed wording and breach clocks.
The record is append-only, audited (`COMPLIANCE_REVIEW_SIGNED`) and any later
change to the reviewed wording or clocks returns it to **pending review**.

- Reviewer name: ______________________________
- Organisation: ______________________________
- Review date: ______________________________
- Version reviewed: ______________________________
- Signature: ______________________________
- Uploaded signed document: ______________________________ (in app)

**No legal sign-off is given by this pack or by the code. PADM-018 remains
BLOCKED until the Owner records a real signed review.**
