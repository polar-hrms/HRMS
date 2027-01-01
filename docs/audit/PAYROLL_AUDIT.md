# Payroll Processing and Salary Calculation Audit (India)

**Status:** Audit and design only. No application code, migration or database change is included in this change.
**Date:** 2027-01-01
**Owner decision:** Payroll processing and salary calculation are in scope. All other exclusions in README §1.3 stay.
**Working branch:** `payroll-module-integration` (renamed locally from `feat/isolation-2026-12-31`; upstream tracking removed; no push).
**Baseline:** commit `f6e452d`; latest applied migration `V146__polar_employee_code_prefix_default.sql`.
**Rule used for conflicts:** where docs and code disagree, the code is treated as current behaviour and the disagreement is reported in §2.3.

---

## 1. Proposed scope-change diffs (NOT APPLIED)

These are proposed edits for owner approval. Only this audit file is committed in this step.

### 1.1 `README.md`

```diff
@@ §1.1 Introduction
 4. Leave Management
 5. Shift Management
+6. Payroll Processing and Salary Calculation (India)
 
@@ §1.3 Initial Product Boundaries
 The first release will NOT include:
 
-- Payroll processing.
-- Salary calculations.
 - Recruitment and applicant tracking.
 ...
-These features must not be introduced into the initial development scope.
+Payroll processing and salary calculation are in scope through the approved payroll
+module (Phase 17, `docs/MASTER_DEVELOPMENT.md`). The remaining exclusions above stay
+in force and must not be introduced into the initial development scope.

@@ §7.2 Employee Information (before "Scope Amendments")
-Aadhaar, PAN, bank information and other highly sensitive identifiers are outside the initial scope.
+Bank and statutory identifier fields are optional and governed by the scope
+amendment below.

@@ §7.2 Scope Amendments (owner decisions, 2026-12-25)
-- Job grades, cost centres and positions are optional organisation reference data beyond the 1.0 scope. They are not linked to employees or payroll (GAP-M3-05).
+- Job grades, cost centres and positions are optional organisation reference data.
+  Job grades may be referenced by payroll salary structures as an optional band
+  reference; they do not set salary automatically. Existing designation and
+  position references remain organisation data.

@@ §12.4 Indian Labour Compliance
 The initial release is an HR operations system, not a statutory compliance certification engine.
+Payroll statutory calculations are configurable, effective-dated and state-aware.
+Each rule version records its official source and CA sign-off; the product does not
+replace legal advice.

@@ §24 Development Rules
-4. Do not add payroll.
+4. Add payroll and salary calculation only through the approved payroll module and
+   its design (README §1.3, Phase 17). Other modules must not implement salary rules;
+   they expose attendance, leave, shift and HR inputs through documented contracts.
```

### 1.2 `docs/SECURITY.md`

```diff
@@ Phase 7 Status
-Phase 7 does not add payroll, loss-of-pay, encashment, accrual or carry-forward batch
-execution, multi-stage approval, comp-off, CSV import, or a duplicate holiday
-calendar.
+Phase 7 did not add salary processing or loss-of-pay calculation. Payroll is a
+separate module (Phase 17) that consumes approved leave and attendance inputs through
+a documented contract. Later phases added encashment, carry-forward/accrual jobs,
+multi-stage approval, comp-off and CSV import; this paragraph records Phase 7 history
+only.

@@ Personal Employee Data
-- Aadhaar, PAN, bank details, and file uploads are deliberately out of scope;
-  employee documents store metadata and an external URL only.
+- Aadhaar, PAN, UAN and bank details are optional encrypted/masked fields with
+  restricted permissions and read auditing (Phase 12, V45, V46). Employee document
+  files are stored per tenant from V111. Payroll must not widen these permissions or
+  return plaintext values except through a dedicated, audited bank-file path.

@@ Leave and Attendance Integration
-- Leave does not implement payroll, loss-of-pay, encashment, accrual or
-  carry-forward batch execution, expiry, comp-off, multi-stage approval, CSV
-  import, or a duplicate holiday calendar.
+- Leave does not calculate salary or loss of pay and does not pay encashment.
+  Payroll consumes approved leave, unpaid leave days, encashment approvals and
+  comp-off balances through the payroll module. Leave keeps one holiday calendar.

@@ Security Rules (new rule 25)
+25. Payroll: every `polar_pay` table uses forced RLS. Salary data is masked in lists,
+    excluded from logs and audit metadata, encrypted where required, and readable
+    only with payroll permissions. Managers see no salaries by default. Finalized
+    runs are immutable; reproduction uses saved inputs and rule versions.
```

### 1.3 `docs/ARCHITECTURE.md`

```diff
@@ Backend Package Layout (after Phase 9 paragraph)
-No further business modules are
-planned for the initial release; the out-of-scope items in README §1.3 remain
-out of scope.
+Phase 17 adds the `pay` module and `polar_pay` schema for payroll and salary
+calculation. The remaining out-of-scope items in README §1.3 stay out of scope.

@@ Decisions (D-44)
-44. **Accrual and carry-forward are configured, not executed (D-44).** Policies
-    store accrual frequency, carry-forward limits, and negative-balance flags,
-    but Phase 7 runs no accrual batch, carry-forward, expiry, encashment, or
-    loss-of-pay calculation. Yearly initialization writes an opening entitlement
-    only.
+44. **Accrual and carry-forward are configured, not executed (D-44).** Phase 7
+    stored accrual frequency, carry-forward limits and negative-balance flags and
+    ran no batch or loss-of-pay calculation. Phase 13 added accrual, carry-forward
+    and encashment jobs. Loss of pay is calculated only by the payroll module from
+    saved attendance and leave inputs.

@@ Decisions (new D-65)
+65. **Payroll is a separate, immutable-ledger module (D-65).** `polar_pay` owns
+    salary structures, assignments, runs, payslips, bank files and statutory
+    outputs. Rules are versioned, effective-dated and state-aware. Finalized runs
+    are immutable and reproducible from saved inputs and rule versions. Payroll
+    never reuses `polar_billing`.
```

### 1.4 `docs/DESIGN_SYSTEM.md`

```diff
@@ Module-specific rules (line 1718)
-Do not introduce payroll or salary processing into the initial product scope.
+Payroll screens follow this design system. Salary values are masked in lists and
+shown only to users with payroll permissions. Employees see only their own payslips;
+managers see no salaries by default. Sensitive values are never placed in page titles,
+notifications or URLs.
```

### 1.5 `docs/API_DESIGN.md`

```diff
@@ Leave Encashment (line 2854)
-Encashment approval records the leave value only. Payroll payout and salary
-calculations remain out of scope.
+Encashment approval records the leave value only and does not pay salary. Payroll
+consumes approved encashment days/value through the payroll module and calculates
+BASIC/GROSS/CUSTOM components from the saved salary structure and rule versions.
```

Add a future payroll API section (after approval; not implemented now) covering `/api/v1/payroll/**`; see §4.5.

### 1.6 `docs/audit/GAP_AUDIT_AND_FIX_PLAN.md`

```diff
@@ §1.5 Scope classification rule applied
-- **C** — excluded by README §1.3, §7.2, §8.3 or §24 (payroll/final settlement,
-  biometrics/GPS/facial recognition, advanced BI/custom report builder, invoicing/payments).
+- **C** — excluded by README §1.3, §7.2, §8.3 or §24 (biometrics/GPS/facial recognition,
+  advanced BI/custom report builder, invoicing/payments). Payroll and salary
+  calculation moved into scope by owner decision on 2027-01-01; see
+  `docs/audit/PAYROLL_AUDIT.md`.

@@ GAP-M4-09
-**GAP-M4-09 | class C | MEDIUM | old ID: WF-EMP-009**
+**GAP-M4-09 | IN SCOPE — DESIGN | HIGH | old ID: WF-EMP-009**
...
-- Fix: Roadmap option only — requires PRD change for payroll/final settlement; then integrate with payroll engine or provider and reuse leave encashment/asset clearance data. Do not implement before approval.
+- Fix: Implement full-and-final settlement in the approved payroll module; reuse
+  leave encashment, clearance data and the immutable payroll run ledger. Scope
+  change approved; design in `docs/audit/PAYROLL_AUDIT.md`.

@@ Closure ledger
-| GAP-M4-09 | CONFIRMED | Still DEFERRED; README scope amendment noted, no payroll code added | — |
+| GAP-M4-09 | IN SCOPE | Scope change approved 2027-01-01; design only, no payroll code yet | `docs/audit/PAYROLL_AUDIT.md` |
```

### 1.7 `docs/MASTER_DEVELOPMENT.md`

```diff
@@ 1. Source of truth / Current state
-**Current state (2026-12-30).** Branch `feat/billing-accounting-fixes`; latest migration
+**Current state (2027-01-01).** Branch `payroll-module-integration`; latest migration
 **V146** ...
+Owner decision 2027-01-01: payroll processing and salary calculation are in scope.
+Phase 17 is in design (`audit/PAYROLL_AUDIT.md`); no payroll code or migration is
+written yet. All other README §1.3 exclusions stay.

@@ 2. Phase summary
 | Gap remediation | Employee photo, ... | V123–V127 | Done; see §3 and audit §9 |
+| 17 | Payroll processing and salary calculation (India) | V147+ (planned) | Design — pending owner and CA approval; see `audit/PAYROLL_AUDIT.md` |

@@ 3. Phase detail (new entry)
+**Phase 17 — Payroll processing and salary calculation (India) (DESIGN ONLY, 2027-01-01).**
+Owner decision moves payroll and salary calculation into scope; all other README
+§1.3 exclusions stay. The audit and design are in `audit/PAYROLL_AUDIT.md`. Proposed
+work covers configurable effective-dated state-aware statutory rules, salary
+structures and assignments, attendance/leave inputs, immutable runs, maker-checker
+approval and lock, payslips, bank files, statutory registers (PF/EPS/EDLI, ESI,
+PT, LWF, TDS Form 130/138), loans/advances, arrears, reversals, full-and-final
+settlement, opening balances, reports and scheduler hooks. No code, migration or
+database change has been made yet.
```

### 1.8 `docs/MASTER_ROADMAP.md`

```diff
@@ Current State
-| Branch | `feat/frontend-design-overhaul` |
-| Latest product phase | Phase 16 — Tenant admin auto-provisioning and RBAC UI |
+| Branch | `payroll-module-integration` (local; not pushed) |
+| Latest product phase | Phase 16 delivered; Phase 17 (Payroll, India) in design |
 | Migrations | V1–V146 |
+| Next phase | Phase 17 — Payroll processing and salary calculation (India); V147+ planned; see `audit/PAYROLL_AUDIT.md` |

@@ Phase Progress
 | Gap remediation | ... | V84–V146 | ... |
+| 17 | Payroll Processing & Salary Calculation (India) | V147+ (planned) | Design — owner/CA approval pending | Configurable India payroll rules, salary structures/assignments, immutable runs, payslips, bank files, statutory outputs, FnF, loans, reports |

@@ Deferred / Owner Actions
+- **Payroll scope change (2027-01-01):** owner approved payroll and salary
+  calculation; design approval and CA validation are pending before implementation.
```

### 1.9 `docs/DATABASE_DESIGN.md`

```diff
@@ Naming Conventions / Schemas
-Examples: `POLAR_SYS`, `POLAR_TENANT`, `POLAR_AUTH`, `POLAR_IAM`, `POLAR_ORG`,
-`POLAR_EMP`, `POLAR_ATT`, `POLAR_LEV`, `POLAR_SHIFT`, `POLAR_AUDIT`,
+Examples: `POLAR_SYS`, `POLAR_TENANT`, `POLAR_AUTH`, `POLAR_IAM`, `POLAR_ORG`,
+`POLAR_EMP`, `POLAR_ATT`, `POLAR_LEV`, `POLAR_SHIFT`, `POLAR_AUDIT`, `POLAR_PAY`,
 `POLAR_NOTIF` ...
```

Add a new section after V146: `## Payroll (planned, V147+)` with the tables, RLS, immutable-run triggers and migration order in §4.4.

### 1.10 Other proposed docs updates

- `docs/OPERATIONS.md`: add the future payroll jobs to the job catalogue when they are implemented; state that scheduler remains off by default (D-64) and payroll runs can be started manually before scheduler enablement.
- `docs/audit/BILLING_ACCOUNTING_AUDIT.md` line 4: change wording to “Scope: money between POLAR and its tenants. Tenants' employee payroll is a separate product module (`polar_pay`); company accounts remain out of scope of this billing audit.” This is a clarification, not a payroll exclusion.
- `README.md` §27 documentation index: add `audit/PAYROLL_AUDIT.md` once the design is approved.

---

## 2. Audit of existing inputs

Legend: **Ready** = usable now without schema change (may need read adapter); **Partial** = data exists but has a payroll gap; **Missing** = no implementation.

### 2.1 Readiness table

| # | Input | Status | Evidence and gap |
|---|---|---|---|
| 2.1.1 | Employee identity and joining | **Ready** | `Employee.java:27,54,64` (`employeeCode`, `officialEmail`, `dateOfJoining`); `V10__create_emp_module.sql:17,29,31,34` (`emp_employees`, `date_of_joining`, `designation_id`, `work_location_id`). No salary fields present. |
| 2.1.2 | Exit, last working day, status | **Ready** | Status values and check in `V10__create_emp_module.sql:35,59-60` (`ACTIVE`, `INACTIVE`, `ON_NOTICE`, `TERMINATED`); `Employee.java:85`; exit process `EmployeeExitProcess.java:28,31,37,43` (`resignationDate`, `lastWorkingDay`, `noticePeriodDays`, `finalSettlementStatus`); exit completion sets `TERMINATED` and `finalSettlementStatus=COMPLETED` in `EmployeeExitService.java:171-205`. `finalSettlementStatus` is only a checklist/status field; no dues calculation. |
| 2.1.3 | Work state / payroll state | **Partial** | Employee has `work_location_id` (`Employee.java:79`); work location has `state`/`state_id` (`WorkLocation.java:37-38,47`); branch has `state`/`state_id` (`Branch.java:34-35,50`); org profile has `state`/`state_id` (`OrganizationProfile.java:43-44,55-56`). No employee-level payroll state override or effective-dated transfer/state history; bank/statutory state resolution must be defined. |
| 2.1.4 | Employee category and establishment type | **Ready** (master/assignment); **Partial** (rule linkage) | `V105__labour_code_config.sql:5-28,35-58` creates `org_employee_categories` and `org_establishment_types`; `V105__labour_code_config.sql:102-122` adds branch `establishment_type_id`, `working_conditions`, `exemption_flags` and employee `employee_category_id`; `Employee.java:82`; `Branch.java:55-62`. No payroll statutory rule consumes these fields yet. |
| 2.1.5 | Bank account for salary payment | **Partial** | `EmployeeBankAccount.java:27,30,32,44-48`: encrypted account number (`account_number_encrypted`), masked value, IFSC, bank, branch, primary/verified flags; `V45__create_emp_bank_accounts.sql:7-20` per-tenant DEK and `:45-105` table/RLS. Encryption/masking service `EmployeeBankAccountService.java:62,93,98,127,134,142,153`. Gap: plaintext is never returned by the normal API (`SECURITY.md` §Phase 12; `EmployeeBankAccountService.java:62-76`), so an audited bank-file decryption path is needed; no effective-dated bank history; no bank-file/NACH/RTGS output. |
| 2.1.6 | PAN, UAN, Aadhaar and other statutory IDs | **Partial** | `V46__create_emp_statutory_ids.sql:10-56,73-74`: encrypted value, masked value, verification status, forced RLS; types are `PAN`, `AADHAAR`, `UAN`, `PASSPORT`, `DRIVING_LICENSE`, `VOTER_ID` (`V46:42`). Service whitelist `EmployeeStatutoryIdService.java:40` and validation `:224`; permissions `V41__create_org_divisions_teams.sql:201-202,233-234` (`EMPLOYEE_BANK_READ`, `EMPLOYEE_STATUTORY_READ` only for tenant admin/HR admin). **Gap:** ESIC number is offered in the UI (`EmployeeRecordPanels.tsx:56-60`) but backend whitelist/DB constraint do not accept `ESIC`; no PF establishment code/PF member ID/ESIC employer code fields. |
| 2.1.7 | Job grade salary bands | **Partial** | `JobGrade.java:26-36`: `level`, `salaryBandMin`, `salaryBandMax`, `currencyId`; `V42__create_org_job_grades_positions.sql:9-15,40-44`. Bands are plain numeric ranges; no components, effective dates, currency enforcement or payroll use. Indirect links exist: `V51__org_grade_cost_center_sync.sql:7-15` adds `job_grade_id` to designations, and `V42:119,155-156` links positions; `Employee.java` has `designation_id` but no `job_grade_id`. |
| 2.1.8 | Attendance records and calculations | **Ready** (input) | `AttendanceRecord.java:56,104,107,110`: status, worked minutes, late/early minutes; `AttendancePolicy.java:46-96`: grace, half-day/full-day thresholds, weekly offs, comp-off settings; `AttendanceCalculationService` computes daily attendance. Period locks `AttendancePeriodLock.java:26-44` (`lockYear`, `lockMonth`, `locked`, `lockedAt`, `reopenedAt`); `AttendancePeriodLockService.java:61,82,94` audits lock/reopen and `isLocked`. Locks are manual month-level; HR corrections remain possible while locked. |
| 2.1.9 | Regularization and missing punches | **Ready** (input) | `AttendanceRegularizationRequest.java:21-24` statuses (`PENDING`, `APPROVED`, `REJECTED`, `CANCELLED`); `AttendanceRegularizationService.java:212,264,310` approve/reject/cancel; approved correction preserves history. `MissingPunch.java:18-20,24-66`: `AUTO_DETECTED`, `REGULARIZED`, `IGNORED`, expected/actual stamps and gap minutes; missing-punch detection job exists. |
| 2.1.10 | Shifts, working days and overtime | **Partial** | `Shift.java:36-51` shift start/end, break, grace, work-location/department scope; `Shift.java:112` overnight derivation; `V14–V16` shift assignments/rotation; `OvertimePolicy.java:40-68` caps, minimum OT, weekday/weekend/holiday multipliers, effective date; `OvertimeEntry.java:44-53` minutes, type, multiplier, approval status. Overtime is stored/approved in minutes and multiplier only, not converted to salary; `OvertimeCalculationJob` exists. |
| 2.1.11 | Leave, holidays and paid/unpaid classification | **Partial** | `LeaveType.java:29-30` (`is_paid`); `LeavePolicy.java:39-79` entitlement, accrual frequency, carry-forward, half-day, sandwich rule and scope by location/category/establishment/state; `V65` comp-off; `V70:165` maps a “LOSS OF PAY” leave name to `UNPAID` but no salary calculation. Approved leave syncs attendance via `LeaveAttendanceSyncService` and ledger is append-only (`LeaveLedger.java:21-34`). Holidays are owned by attendance through `HolidayProvider`; leave requests are single calendar year. **Gap:** paid/unpaid is a classification only; no loss-of-pay amount. |
| 2.1.12 | Loss of pay (D-44) | **Missing** | No LOP calculation exists. Only unpaid leave classification and `LeaveType.paid` exist (`LeaveType.java:29-30`); `grep` for LOP/salary deduction finds only the V70 name mapping. `docs/ARCHITECTURE.md:1071-1075` D-44 explicitly says no loss-of-pay calculation. |
| 2.1.13 | Leave encashment | **Partial** | `LeaveEncashmentPolicy.java:17-19,29,35,38`: `RATE_BASIC`, `RATE_GROSS`, `RATE_CUSTOM`, max percent, eligibility months, custom rate amount; `LeaveEncashmentRequest.java:40-43` days and encashment value; approval posts `ENCASHMENT` ledger (`LeaveLedger.java:29`) and audits. `LeaveEncashmentService.java:292-309`: only `CUSTOM` computes `customRateAmount × days`; `BASIC`/`GROSS` produce `0.00` because no salary structure exists; no payroll payout. `docs/API_DESIGN.md:2850-2855` confirms payout is not implemented. |
| 2.1.14 | Comp-off | **Partial** | `V65__att_comp_off_config.sql:10-20` settings `comp_off_enabled`, expiry days, approval required, minimum worked minutes; `V126__manual_comp_off.sql:8-14,249` manual adjustment template/action; `AttendancePolicy.java:77-87`; comp-off posts leave-ledger accrual/manual adjustments. No salary payout or payroll conversion. |
| 2.1.15 | Maternity/paternity salary percentage | **Partial** | `MaternityPaternityPolicy.java:25-40`: `maxWeeks`, `eligibilityMonths`, `salaryPercent`, `requiresMedicalCertificate`, `preDeliveryWeeks`, `postDeliveryWeeks`; API/DTO store and return it (`MaternityPaternityPolicyService.java:72,81,127`). No payroll calculation uses `salaryPercent`; no statutory eligibility/benefit payment engine. |
| 2.1.16 | Labour-code configuration | **Partial** | Masters: `V105__labour_code_config.sql:5-58`: employee categories and establishment types seeded with PERMANENT/PROBATION/CONTRACT and FACTORY/SHOP/OFFICE; branch working conditions/exemption flags (`V105:102-105`; `Branch.java:58-62`); employee category (`Employee.java:82`); leave policy scope (`LeavePolicy.java:72-79`). `LabourCodeConfigController.java:34-76` permissions `ORG_PROFILE_READ/WRITE`, `TENANT_SETTINGS_MANAGE`; `LabourCodeConfigService.java:50-160` CRUD. **Gap:** no payroll law/rule configuration, no effective-dated state PT/LWF/minimum-wage/bonus/gratuity/PF/ESI/TDS rule tables. |
| 2.1.17 | Approval workflows | **Partial** | Leave workflow engine and stages exist (`V61__create_lev_approval_workflows.sql`, `LeaveWorkflowService`), notifications for workflow events (`V109`), and an approval inbox for `LEAVE`, `REGULARIZATION`, `OVERTIME`, `SHIFT_SWAP` (`ApprovalInboxService.java:40,97-100,134,168,199,235`). No payroll run approval, maker-checker, lock or reversal approval. |
| 2.1.18 | PDF generation | **Partial** | Letter templates generate a PDF through `SimplePdfGenerator` (`LetterService.java:34`, `LetterController.java:118`, `SimplePdfGenerator.java:1-60`); platform billing invoices have `InvoicePdfRenderer` (`BillingService.java:1225,1745`). Standard reports export CSV/XLSX through `ExportService` (`ReportService.java:378-391`). No payslip PDF, Form 130 PDF, bank file or statutory PDF/excel output. |
| 2.1.19 | Notifications | **Partial** | `polar_notif` inbox/outbox and templates exist (V85, V109, V126, etc.); `WorkflowNotifier` sends in-app/email. Template families include leave, overtime, regularization, missing punch, shift, onboarding, exit, letters, billing. No payroll/run/payslip/statutory templates. |
| 2.1.20 | Audit log | **Partial** | Append-only `polar_audit.audit_events`, forced RLS, sanitised metadata filter includes `salary` (`AuditService.java:42,71`); workflow and read-audit events exist. Current `ck_audit_events_action` (latest V145) has no `PAYROLL_*` actions. Payroll needs new actions and access auditing; existing salary filter is a good base, but payroll-specific keys (gross, net, deductions, PF, ESI, TDS, payslip, bank file) must be filtered too. |
| 2.1.21 | Scheduler | **Partial** | `JobRun.java:25-39` defines 15 jobs (`AUTO_ABSENT_MARKER` … `BILLING_RECONCILE`); `V143__billing_reconcile_job_name.sql:5-25` allowlists them; `Scheduler` job runner and manual trigger exist; scheduler disabled by default (D-64). No payroll job. |
| 2.1.22 | Reports | **Partial** | `ReportService.java:100-204` has 9 reports: `HEADCOUNT`, `JOINING_LEAVING`, `ATTENDANCE_REGISTER`, `LEAVE_UTILISATION`, `OVERTIME`, `REGULARIZATION`, `SHIFT_ROSTER`, `DOCUMENT_EXPIRY`, `AUDIT`. Export service supports CSV/XLSX with formula protection. No payroll/statutory reports. |
| 2.1.23 | Offboarding and data purge | **Partial** | `PlatformOffboardingService.java:83-124,142,201-225`: schedule with grace days, archive/export, purge requires archived and `PURGE_DISABLED` guard (`:204`); `DataRetentionService.java:241-330` purges/ anonymises `EMPLOYEES`, `ATTENDANCE`, `LEAVE_REQUESTS`, `EMPLOYEE_DOCUMENTS`; `PersonalDataErasureService.java:42,317-332` preserves bank/statutory records with masked identifiers. No payroll retention category, legal hold, payroll archive manifest or payroll purge guard. |
| 2.1.24 | Platform billing separation | **Ready as separate boundary** | `README.md:479` defines `polar_billing` as SaaS subscription billing (plans, invoices, GST, TDS on platform sales, Razorpay); `docs/audit/BILLING_ACCOUNTING_AUDIT.md:4` limits its scope to platform-to-tenant money; migrations V139–V145 are `polar_billing`. Payroll must use `polar_pay` and must not post employee salary into `polar_billing`. |

### 2.2 Security and reuse assessment

- **Ready to reuse:** forced RLS pattern (`ENABLE` + `FORCE`, `app.tenant_id`, `polar_runtime` `NOBYPASSRLS`, see `docs/DATABASE_DESIGN.md:165-177` and `docs/SECURITY.md:563-594`); envelope encryption (`Security/encryption/EncryptionService`, per-tenant DEK `emp_tenant_data_keys`, V45); permission checker (`@PreAuthorize` with permission codes); audit service; notification outbox; export service; PDF primitives; scheduler job runner; `HolidayProvider` and tenant transaction helper.
- **Partial:** employee bank/statutory data is encrypted and masked, but normal APIs intentionally never reveal plaintext. A payroll bank-file path needs a dedicated decryption permission, purpose binding, no-return-to-browser rule, short-lived file, hash and audit event.
- **Missing:** payroll-specific permissions, maker-checker rules, salary masking policy, payroll field encryption/at-rest file encryption, payroll access audit actions, log redaction keys, payroll retention/legal hold.

### 2.3 Docs vs code disagreements (trust the code; fix docs separately)

1. **ESIC statutory ID mismatch (real gap):** UI offers `ESIC` (`frontend/src/modules/employees/EmployeeRecordPanels.tsx:56-60`), but backend whitelist `EmployeeStatutoryIdService.java:40` and DB `V46__create_emp_statutory_ids.sql:42` omit `ESIC`. A user selecting ESIC receives a validation error.
2. **`README.md:476` vs code:** says job grades/cost centres/positions are “not linked to employees or payroll”. Code links job grades to designations (`V51:7-15`) and positions (`V42:119,155-156`); employees link to designations (`V10:31`). No direct employee grade link and no payroll link.
3. **`README.md:7.2` first paragraph** says Aadhaar/PAN/bank data are outside initial scope, while the same section’s 2026-12-25 amendment and V45/V46/V111 implement encrypted/masked bank, statutory IDs and document files. The earlier sentence is stale.
4. **`docs/SECURITY.md:373-375`** says Aadhaar/PAN/bank/file uploads are out of scope and documents store metadata only; code has encrypted bank/statutory fields and document files (V45/V46/V111). Stale.
5. **`docs/SECURITY.md:153-154,509-510`** say leave does not implement encashment, carry-forward, comp-off, multi-stage approval, etc.; Phase 13/V56–V70 and later code implement them. Historical Phase 7 paragraph and current Leave section are stale.
6. **`docs/API_DESIGN.md:2854`** says payroll payout/salary are out of scope; code keeps `RATE_BASIC`, `RATE_GROSS`, `RATE_CUSTOM` (`LeaveEncashmentPolicy.java:17-19`) and computes only `CUSTOM` (`LeaveEncashmentService.java:292-301`), so BASIC/GROSS silently produce `0.00`. This is both a doc mismatch and a payroll integration gap.
7. **`docs/API_DESIGN.md:2854` and leave API** imply encashment is leave-only; code does not pay salary, which is correct today, but the policy UI exposes salary-based rate options that cannot calculate.
8. **`docs/audit/GAP_AUDIT_AND_FIX_PLAN.md:79,647-651,1705`** classify payroll/final settlement as class C/excluded/deferred; owner decision 2027-01-01 overrides this.
9. **`docs/MASTER_DEVELOPMENT.md:20`** and **`docs/MASTER_ROADMAP.md:10-20`** have stale branch/phase state (`feat/billing-accounting-fixes`, `feat/frontend-design-overhaul`); the actual working branch is now `payroll-module-integration`.
10. **`V42__create_org_job_grades_positions.sql:4-5`** comment says payroll processing and salary calculation are explicitly out of scope; this comment is stale after the owner decision but must not be edited because V42 is applied. Add a new migration or docs note instead.
11. **`README.md` §1.1/§12.4/§24** and `DESIGN_SYSTEM.md:1718` still exclude payroll; proposed diffs are in §1.
12. **Employee code prefix default** was corrected by V146 (`POL`), but `README` examples still use `POL-`; no payroll impact.

---

## 3. India statutory rules — official source check

Checked against official Government of India and State Government sources on 2027-01-01. All rates are inputs to configurable, effective-dated, state-aware rule versions. **No rate may be hardcoded in Java/TypeScript or seed data.** Items marked **UNVERIFIED / CA CONFIRM** must be confirmed by the owner’s CA and the tenant’s adviser before production use.

### 3.1 Wages definition and the 50% rule (Code on Wages, 2019)

- **Source:** Code on Wages, 2019, Gazette copy: <https://egazette.gov.in/WriteReadData/2019/210356.pdf>; IndiaCode consolidated text: <https://indiacode.gov.in/server/api/core/bitstreams/7e3863af-0263-4c95-a42a-1bdd0a55a5fc/content>; commencement notification S.O. 5322(E) dated 21-11-2025: <https://www.labour.gov.in/static/uploads/2025/12/0fd090d29a4576739079a7b565c8ca9d.pdf>; Code on Wages (Central) Rules, 2026, G.S.R. 343(E) dated 08-05-2026: <https://www.labour.gov.in/static/uploads/2026/05/6eb0c35ba63b776487a025e5123b6b12.pdf>; MoLE FAQs dated 30-12-2025 and 16-03-2026: <https://www.labour.gov.in/static/uploads/2026/01/de4758d5bfeffc456d7de97a801891b0.pdf>, <https://www.labour.gov.in/static/uploads/2026/03/a4ccf4c6d97c4f1f36a6d83f8c64213d.pdf>; compiled FAQs 06-11-2026: <https://www.labour.gov.in/static/uploads/2026/11/da640b1558a315e81e22ce5ac12f463f.pdf>.
- **Effective:** Code on Wages provisions including §2(y) from **21 November 2025** (S.O. 5322(E)); Central Rules 2026 from **8 May 2026** (G.S.R. 343(E)).
- **Rule:** §2(y) includes basic pay, dearness allowance and retaining allowance. It excludes listed items (bonus under law, amenities, employer PF/pension contributions, conveyance/travelling, special expenses, HRA, award/settlement, overtime allowance, etc.). First proviso: if excluded items (a)–(i) together exceed 50% of all remuneration, the excess is added back to wages (or such other percentage as notified). MoLE FAQs state performance incentives, ESOPs, variable pay and reimbursements are not wages; in-kind benefit up to 15% is included per FAQ; overtime allowance forms part of the 50% calculation; statutory employer PF/pension and statutory bonus are included in the 50% base, while gratuity/ESI/retirement benefits are not. **The 15% in-kind and detailed inclusion/exclusion points are official FAQ guidance, not direct statutory text — CA CONFIRM.** This definition drives PF, gratuity, bonus, ESI and other wage bases under the Codes; do not apply it blindly to income-tax “salary”.
- **Design rule:** store a versioned `WAGES_50_RULE` rule with effective dates, included/excluded component tags and optional notified percentage; validate each structure against the 50% rule; keep component-level “wage base tags” for PF, ESI, bonus, gratuity, overtime and PT so bases can differ.

### 3.2 EPF, EPS, EDLI (separate ceilings and rates)

- **Sources:** EPFO FAQ (rates and split): <https://www.epfindia.nic.in/site_en/FAQ.php>; EDLI page: <https://www.epfindia.gov.in/insurance-scheme-edli>; EPFO wage-ceiling FAQ (24-09-2026): <https://pmvbry-cdn.epfindia.gov.in/wp-content/uploads/2026/09/EPFO_Wage_Ceiling_FAQs.pdf>; S.O. 5109(E) dated 17-09-2026 (₹25,000 ceiling): <https://www.labour.gov.in/static/uploads/2026/09/2b0f1dbbd3769fc388416186ec145328.pdf>; EPS 2026 G.S.R. 527(E) dated 29-06-2026: <https://egazette.gov.in/WriteReadData/2026/273951.pdf>; EPS contribution S.O. 3580(E) dated 01-07-2026: <https://egazette.gov.in/WriteReadData/2026/274111.pdf>; EPS amendment dated 15-10-2026: <https://egazette.gov.in/WriteReadData/2026/277193.pdf>; EDLI 2026 G.S.R. 526(E): <https://www.epfindia.gov.in/site_docs/PDFs/Downloads_PDFs/EDLIScheme_2026.pdf>; EDLI rate S.O. 3581(E) dated 01-07-2026: <https://egazette.gov.in/WriteReadData/2026/274104.pdf>.
- **Verified rates/ceilings:**
  - **EPF:** employee **12%** of EPF wages; employer **12%** of EPF wages, of which **8.33%** is diverted to EPS and the balance (normally 3.67%) to EPF (EPFO FAQ). EPFO FAQ states the 12% and 8.33% rates.
  - **EPS:** Employees' Pension Scheme, 2026 (G.S.R. 527(E), 29-06-2026) replaced EPS 1995; employer contribution **8.33%** of wages up to the notified wage ceiling (S.O. 3580(E), effective 29-06-2026). The 15-10-2026 amendment to paragraph 4(2) substitutes “wages up to ₹15,000 per month” with effect from 17-09-2026. **Separate EPS pensionable wage cap of ₹15,000 must be configurable and is not the same as the Chapter III ₹25,000 ceiling — CA CONFIRM exact contribution/benefit interaction.**
  - **Chapter III/EPFO statutory wage ceiling:** revised from **₹15,000 to ₹25,000 per month** with effect from **17 September 2026** (S.O. 5109(E)); applies to mandatory EPF, EPS and EDLI coverage/framework per EPFO FAQ. Monthly contributions for October 2026 onwards use the full revised ceiling; September 2026 has pro-rata treatment per EPFO FAQ. **Pro-rata September rule is FAQ guidance — implement as configurable and CA CONFIRM.**
  - **EDLI:** employer **0.5%** of wages, no employee contribution (EDLI Scheme 2026; S.O. 3581(E), effective 29-06-2026); EPFO FAQ places EDLI under the revised ₹25,000 ceiling. **Benefit ceiling (₹2.5 lakh–₹7 lakh per EPFO page) is separate from contribution ceiling; CA CONFIRM.**
  - **Admin charges:** EPFO FAQ example shows **0.50%** admin charges (A/c 2). Keep rate/ceiling/minimum configurable; **UNVERIFIED / CA CONFIRM** current applicability and minimum.
- **Effective:** rates per EPFO FAQ; EPFO ceiling **17-09-2026**; EPS/EDLI 2026 schemes **29-06-2026**; contribution notifications **01-07-2026** (scheme commencement 29-06-2026).
- **Design rule:** separate `PF_EPF`, `PF_EPS`, `PF_EDLI`, `PF_ADMIN` rules, each with own rate, wage-base tag, ceiling, rounding and effective range. Allow exempted establishments/PF trusts to override with evidence.

### 3.3 ESI (separate ceiling and rates)

- **Sources:** ESIC contribution page: <https://esic.gov.in/contribution>; ESIC coverage page: <https://www.esic.gov.in/coverage>; ESIC “at a Glance 2026”: <https://www.esic.gov.in/attachments/publicationfile/ESIC_at_a_Glance_2026_for_English_1792592404.pdf>; ESIC Standard Note 01-01-2026: <https://roap.esic.gov.in/attachments/publicationfile/Standard_Note_on_ESI_Scheme_as_on_01_01_2026_1791271940.pdf>; ESI Act/Rules PDF: <https://esic.gov.in/attachments/actfile/35df0691b900c1d011c6ceb7913eb1d6.pdf>.
- **Verified:**
  - Wage ceiling for coverage: **₹21,000 per month** (₹25,000 for persons with disability), effective **1 January 2017** (ESIC coverage page; Lok Sabha answer 2026 confirms last revision 01-01-2017).
  - Rates: employee **0.75%**, employer **3.25%** of wages, effective **1 July 2019** (ESIC contribution page).
  - Employees with daily average wage up to **₹176** are exempt from employee contribution; employer still contributes (ESIC contribution page).
  - Contribution payment: within **15 days** of the last day of the calendar month (ESIC contribution page).
  - Coverage is district-wise/establishment threshold based (ESIC coverage and Standard Note), not only a wage test.
- **UNVERIFIED / CA CONFIRM:** rounding convention (old Act/PDF wording rounds to next higher rupee multiple of five paise; Social Security (Central) Rules 2026 Rule 19 uses next higher rupee per secondary source — verify with ESIC/CA); exact ESI wage base after the Code on Social Security 2(y) wage definition (ESI “wages” and 50% rule interaction); contribution period continuation rules; implemented/notified districts.
- **Design rule:** separate `ESI_EMPLOYEE`, `ESI_EMPLOYER` rules; ceiling and disability ceiling configurable; eligibility flag per employee/contribution period; rounding mode configurable; no ESI deduction if not covered; retain daily-wage exemption.

### 3.4 Salary TDS under the Income-tax Act, 2025 (and 1961 transition)

- **Sources:** Income-tax Act, 2025 (Act 30 of 2025), assent 21-08-2025, in force **1 April 2026**: <https://www.incometaxindia.gov.in/documents/20117/43006/Income-tax-Act-2025_2026_2026-08-25_10-41-45_a1d3cd_en.pdf>; Income-tax Rules, 2026 (in force 01-04-2026): <https://www.incometaxindia.gov.in/documents/d/guest/en-notified-it-rules-2026-20-03-2026-pdf>; FAQs on Interplay and Transition: <https://www.incometaxindia.gov.in/documents/81799/11848482/FAQs-on-Interplay-and-Transition.pdf>; Section 202 new regime: <https://www.incometaxindia.gov.in/w/section-202-78>; Form 130 FAQ (earlier 16): <https://www.incometaxindia.gov.in/documents/d/guest/form-130-faqs>; Form 138 FAQ (earlier 24Q): <https://www.incometaxindia.gov.in/documents/d/guest/form-138-faqs>; salary forms mapping: <https://www.incometaxindia.gov.in/faqs-and-guidance-notes-on-forms-as-per-income-tax-rules-2026>; Form 124 (earlier 12BB): <https://www.incometaxindia.gov.in/documents/d/guest/form-124-faqs>; Form 122 (earlier 12B/12BAA): <https://www.incometaxindia.gov.in/documents/d/guest/form-122-faqs>; Form 123 (earlier 12BA): <https://www.incometaxindia.gov.in/faqs-and-guidance-notes-on-forms-as-per-income-tax-rules-2026>; Form 121 (earlier 15G/15H): <https://www.incometaxindia.gov.in/documents/d/guest/form-121-faqs>.
- **Verified:**
  - Income-tax Act, 2025 applies from **1 April 2026**; Income-tax Rules, 2026 from **1 April 2026**.
  - **Regimes:** the new tax regime is the default under section 202 of the 2025 Act; an individual/HUF/other specified person may opt out in the manner under section 202(4). The option exercised under the 1961 Act before commencement carries over (Interplay FAQ Q10.2). Old regime remains available on opt-out. **Implement both regimes as configurable slab/rebate/surcharge/cess rule sets; do not hardcode tax tables.**
  - **Declarations:** Form **124** (earlier 12BB, section 392(5)(b), Rule 205) for employee deduction/exemption claims with proof; Form **122** (earlier 12B/12BAA, section 392(4)(a), Rule 204) for other-employer salary/other income/house-property loss; Form **123** (earlier 12BA) for perquisites; Form **121** (earlier 15G/15H) for specified no-TDS declarations (e.g., PF accumulated balance; not a salary declaration). Employer should capture regime choice, declarations, proofs and verification status with audit.
  - **Salary TDS certificate:** Form **130** (earlier Form 16), section 395(4)(b)/Rule 215(1), issued annually by employer/specified bank; due **15 June** of the financial year immediately following the tax year in which income was paid and tax deducted.
  - **Salary TDS quarterly statement:** Form **138** (earlier Form 24Q), section 397(3)(b)/Rule 219, filed quarterly; due **31 July**, **31 October**, **31 January**, and **31 May** following the tax year for Q4.
  - **Earlier periods:** TDS is governed by the Act applicable to the financial year in which the sum is paid or credited (earlier of credit/payment). Sum paid/credited **on or before 31 March 2026** stays under the Income-tax Act, 1961 (Forms 16/24Q for FY 2025-26; Q4 FY 2025-26 Form 24Q due **31 May 2026**; Form 16 due **15 June 2026**). Sum paid/credited **on or after 1 April 2026** uses the 2025 Act (Forms 130/138). The transition year FY 2026-27 can require both old and new returns.
  - Section 392(7) threshold for PF accumulated balance TDS: ₹50,000 per TDS FAQ (not salary); **UNVERIFIED / CA CONFIRM** if used.
- **UNVERIFIED / CA CONFIRM:** current slab rates/rebates/surcharge/cess and standard deduction for each tax year (load from rule version, not hardcoded); HRA/LTA/perquisite valuation details; proof acceptance; Form 130 Part B and Form 138 annexure schema; TDS deposit/challan integration is out of scope unless owner approves a separate filing integration; state/non-resident cases; section 392(5) declaration details.
- **Design rule:** tax rule versions keyed by tax year (Indian tax year 1 April–31 March) and regime; transition rule selects 1961 vs 2025 engine by payment/credit date; store declaration snapshots and proof files; generate Form 130/138 datasets/PDF/CSV from locked payslip data, never recompute from live employee edits.

### 3.5 State-wise professional tax (PT)

- **Sources:** Article 276 of the Constitution and state Acts; Maharashtra Professional Tax Act, 1975 official PDF: <https://www.mahagst.gov.in/public/uploads/mvatservices/1760346808Maharashtra%20Profession%20Tax%20Act%201975.pdf>; Maharashtra rate schedules portal: <https://www.mahagst.gov.in/en/profession-tax-and-other-rate-schedule>; Karnataka PT FAQ (exemption below ₹25,000 w.e.f. 01-04-2023; February ₹300 notification 15-04-2025): <https://ptax.karnataka.gov.in/ptemployer/FAQ>; Karnataka Amendment Act 2026 (effective 01-04-2026): <https://www.indiacode.nic.in/bitstream/123456789/6864/1/22_of_2026_(e).pdf>; West Bengal Professional Tax portal (new schedule 2026): <https://professiontax.wb.gov.in/>; West Bengal Finance Act 2026 schedule: <https://comtax.wb.gov.in/pdf/SAR-470_Finance%20Dept(Rev)_1407-FT.pdf>.
- **Verified:**
  - PT is levied by State Governments; Article 276(2) caps tax on a person at **₹2,500 per year** (confirmed in Maharashtra Act §3 proviso and Karnataka Act reference to Article 276(2)).
  - Maharashtra official Act schedule: salary/wage earners above thresholds pay monthly/periodic amounts (Act PDF shows ₹175/month for ₹7,501–₹10,000; up to ₹2,500/year for higher slabs with February variation) — effective schedule dates are state-notified; current schedule is on MAHAGST portal.
  - Karnataka official FAQ: exemption for salaried monthly gross below **₹25,000** from **01-04-2023**; PT **₹200/month** and **₹300 for February** for eligible salary earners (Notification DPAL 08 SHASANA 2025 dated 15-04-2025); Karnataka Amendment Act 2026 effective **01-04-2026** (details of change must be read from the Act before configuration).
  - West Bengal: new tax schedule introduced by Finance Act 2026, notified 18-08-2026/16-09-2026; **slabs in the 2026 schedule are UNVERIFIED — CA confirm exact slabs and effective date.**
- **UNVERIFIED / CA CONFIRM:** every other State/UT schedule, exemption for senior citizens/persons with disability, part-month/February rules, municipal cess, enrolment vs profession tax, due dates, and whether PT applies in a given state (some states do not levy it). **Do not hardcode a “state list”; load state rule rows with source URL, effective dates and active flag.**
- **Design rule:** `pay_pt_slab` rows keyed by state code, effective range, monthly/annual wage thresholds, sex/age/category conditions, amount, February/special month override, rounding and due date. PT state resolution: employee payroll state > work location state > branch state > organisation profile state (configurable precedence, recorded in run snapshot).

### 3.6 Labour Welfare Fund (LWF)

- **Sources:** state LWF Acts; Karnataka Labour Welfare Fund Act, 1965 (IndiaCode): <https://www.indiacode.nic.in/bitstream/123456789/7601/1/15_of_1965_(e).pdf>; Tamil Nadu Labour Welfare Fund page: <https://labour.tn.gov.in/tnlabour_welfarefund.php>.
- **Verified:**
  - LWF is state-specific; not all states have an Act. Contributions and periodicity vary by state.
  - Karnataka official Act (as amended by Act 05 of 2025 w.e.f. 10-01-2025): employee **₹50**, employer **₹100**, State Government **₹50** per year per employee; employer pays by **15 January** of the following year.
  - Tamil Nadu official page (G.O. Ms. No. 16 dated 20-01-2015): employee **₹10/year**, employer **₹20/year**, Government **₹10/year**. **Current TN rate after later notifications is UNVERIFIED / CA CONFIRM.**
- **UNVERIFIED / CA CONFIRM:** Maharashtra, Gujarat, Delhi, Haryana, Andhra Pradesh, Telangana, Madhya Pradesh, Chhattisgarh, Punjab, Kerala, etc. current rates, wage ceilings, component base, employee eligibility and due dates. Some secondary sources show revised rates (e.g., Maharashtra ₹25/₹75; Haryana/Madhya Pradesh); not verified here.
- **Design rule:** `pay_lwf_rate` rows keyed by state code, effective range, employee/employer/government amounts, wage ceiling if any, periodicity (monthly/half-yearly/yearly), due date rule and establishment coverage; no state-specific logic in code.

### 3.7 Minimum wages

- **Sources:** Code on Wages §§5,6,9: <https://indiacode.gov.in/server/api/core/bitstreams/7e3863af-0263-4c95-a42a-1bdd0a55a5fc/content>; Code on Wages (Central) Rules, 2026 (G.S.R. 343(E), 08-05-2026): <https://www.labour.gov.in/static/uploads/2026/05/6eb0c35ba63b776487a025e5123b6b12.pdf>; Lok Sabha answer 21-12-2026 on floor wage: <https://sansad.in/getFile/lsapps/loksabhaquestions/annex/189/AU154_PXT0pG.pdf>; CLC minimum wages/VDA orders: <https://clc.gov.in/?page_id=144>; Haryana minimum wage notification 09-04-2026: <https://storage.hrylabour.gov.in/uploads/labour_laws/Y2026/April/W3/D18/1776485257.pdf>.
- **Verified:**
  - Code on Wages §§5–6 requires appropriate Governments to fix minimum wages; §9 requires a floor wage and bars states from fixing below it. Central Rules 2026 Rule 10 sets the consultation/fixation method; Rule 2/Chapter II provides daily = 8 hours and monthly = daily × 26 formula in the Central Rules context.
  - As of the Lok Sabha answer dated **21-12-2026**, the Central Government has notified the Central Advisory Board (21-07-2026) but has **not notified a floor wage amount**; the reply gives no amount/date.
  - Central sphere VDA/minimum wage orders are revised periodically; CLC portal lists VDA order October 2026 (30-09-2026). Exact Central rates and State rates are **UNVERIFIED** here and must be loaded from official notifications (or CA-verified rule imports).
- **Design rule:** `pay_minimum_wage` rows keyed by jurisdiction (Central/State), state/zone, category/skill, effective range, daily/monthly rate, VDA linkage; run validation warns/blocks when contractual earnings for covered employees fall below the configured minimum wage for the pay period; job/establishment coverage configurable.

### 3.8 Statutory bonus

- **Sources:** Code on Wages Chapter IV and §26: <https://www.indiacode.gov.in/server/api/core/bitstreams/7e3863af-0263-4c95-a42a-1bdd0a55a5fc/content>; eligibility notification S.O. 4711(E) dated 25-08-2026 (deemed w.e.f. 21-11-2025, wages up to ₹21,000/month): <https://egazette.gov.in/WriteReadData/2026/275747.pdf>; calculation wage notification S.O. 4710(E) dated 25-08-2026 (deemed w.e.f. 21-11-2025, ₹7,000/month or minimum wage whichever higher): <https://egazette.gov.in/WriteReadData/2026/275741.pdf>; Code on Wages (Central) Rules, 2026 Appendix/Schedule A: <https://www.labour.gov.in/static/uploads/2026/05/6eb0c35ba63b776487a025e5123b6b12.pdf>; MoLE bonus page for 8.33% minimum/20% maximum: <https://labour.gov.in/mainsecretariatdivisions/information-payment-bonus>.
- **Verified:**
  - Eligibility: employee with wages not exceeding the notified amount who worked at least **30 days** in the accounting year; Central notification S.O. 4711(E) sets **₹21,000/month**, deemed effective **21 November 2025**.
  - Minimum bonus **8.33%** of wages earned or **₹100**, whichever is higher; maximum bonus **20%** (Code on Wages §26 and MoLE page).
  - Calculation wage ceiling: where eligible wages exceed **₹7,000/month**, bonus is calculated as if wage was **₹7,000/month or the Central minimum wage, whichever is higher** (S.O. 4710(E), deemed effective 21 November 2025).
  - Accounting year/year-end payment timing and set-on/set-off rules exist in the Code; **exact due date (secondary source says 8 months / 30 November) is UNVERIFIED / CA CONFIRM.**
- **Design rule:** `pay_bonus_rule` version with eligibility wage ceiling, calculation wage floor, minimum/maximum percent, minimum service days, accounting-year period, payment due date and rounding; calculate bonus as a separate pay component or annual payout; do not hardcode 8.33/20/₹21,000/₹7,000.

### 3.9 Gratuity

- **Sources:** Code on Social Security, 2020 (in force 21-11-2025), Chapter V §§53–56: <https://indiacode.gov.in/server/api/core/bitstreams/0d5654a4-6119-4ef2-98d5-2a2fecd979dc/content>; IndiaCode §53: <https://www.indiacode.gov.in/show-data?actid=AC_CEN_6_0_00036_202036_1623221080799&orderno=53>; Payment of Gratuity Act, 1972 §4/§8: <https://www.indiacode.nic.in/show-data?actid=AC_CEN_6_6_00029_197239_1517807324619&orderno=5>; ₹20 lakh ceiling notification S.O. 1420(E) dated 29-03-2018: <https://egazette.gov.in/WriteReadData/2018/184299.pdf>; MoLE FAQs 30-12-2025: <https://www.labour.gov.in/static/uploads/2026/01/de4758d5bfeffc456d7de97a801891b0.pdf>; MoLE FAQs 16-03-2026: <https://www.labour.gov.in/static/uploads/2026/03/a4ccf4c6d97c4f1f36a6d83f8c64213d.pdf>; MoLE gratuity press note: <https://labour.gov.in/sites/default/files/gratuity_press_note.pdf>.
- **Verified:**
  - Payable on termination after continuous service of not less than **five years** (superannuation, retirement/resignation, death/disablement; fixed-term contract expiry added under Code §53(1)(d); death/disablement/fixed-term exceptions per MoLE FAQ); working journalists have 3-year continuous service under the Code.
  - Rate: **15 days’ wages** per completed year of service or part thereof in excess of six months (or such number notified), based on last drawn wages; monthly-rated formula **monthly wages ÷ 26 × 15** (Payment of Gratuity Act explanation; Code continues 15 days).
  - Amount ceiling: **₹20 lakh** (S.O. 1420(E), 29-03-2018); MoLE 2026 FAQ states current maximum under the Code is ₹20 lakh. **A fresh notification under the Code itself is UNVERIFIED / CA CONFIRM.**
  - Payment: within **30 days** from the date gratuity becomes payable (Code §56 / Payment of Gratuity Act §8); simple interest after delay (Payment of Gratuity Act §7(3A)). **Exact Code §56 wording should be checked by CA.**
- **Design rule:** `pay_gratuity_rule` version with eligibility years, minimum part-year months, days per year (15), divisor (26), wage-base tag (`WAGES_LAST_DRAWN`), ceiling, payment deadline, rounding; FnF engine computes gratuity for eligible exits; configurable exemptions/policy enhancements.

### 3.10 Overtime

- **Sources:** Code on Wages §14: <https://indiacode.gov.in/server/api/core/bitstreams/7e3863af-0263-4c95-a42a-1bdd0a55a5fc/content>; Code on Wages (Central) Rules, 2026, G.S.R. 343(E): <https://www.labour.gov.in/static/uploads/2026/05/6eb0c35ba63b776487a025e5123b6b12.pdf>; MoLE compiled FAQs 06-11-2026: <https://www.labour.gov.in/static/uploads/2026/11/da640b1558a315e81e22ce5ac12f463f.pdf>.
- **Verified:**
  - §14: where an employee whose minimum rate of wages is fixed under the Code works in excess of the normal working day, overtime is payable for every hour or part of an hour at a rate **not less than twice the normal rate of wages**.
  - MoLE FAQ confirms **twice the rate**; applicability to employees/working conditions and normal working hours may depend on the establishment/Code and state rules. Existing `OvertimePolicy` multipliers are configurable (`OvertimePolicy.java:55-62`); minimum statutory floor must be enforced by rule configuration, not assumed for every employee.
- **UNVERIFIED / CA CONFIRM:** normal working hours/day and weekly hours under OSH Code/state rules for each establishment; whether a category is covered; overtime allowance treatment in the 50% wage base (FAQ includes it; §2(y)(h) excludes it as a wage item — CA to confirm application).
- **Design rule:** `pay_overtime_rule` with multiplier floor (2.0), normal hourly divisor basis (26×8 or actual working hours), eligible categories, rounding; consume approved `OvertimeEntry` minutes (`OvertimeEntry.java:44-53`); store component `OVERTIME` separately and apply wage-base tags.

### 3.11 Deduction limits

- **Sources:** Code on Wages §18: <https://www.indiacode.nic.in/show-data?actid=AC_CEN_6_0_00035_201929_1608714855550&orderno=18&sectionId=51630&sectionno=18>; compiled FAQs 06-11-2026: <https://www.labour.gov.in/static/uploads/2026/11/da640b1558a315e81e22ce5ac12f463f.pdf>.
- **Verified:**
  - Deductions only for purposes authorised by the Code (§18(2)): fines, damage/loss, services supplied, recovery of advances/loans, income-tax/other statutory dues, cooperative society/insurance, etc.
  - Total deductions from wages in a wage period shall not exceed **50% of wages** (Code §18 and MoLE FAQ “caps all deductions at 50% of wages”); exceptions/ordered priorities apply and must be confirmed. **Exact exception list and priority order: CA CONFIRM.**
- **Design rule:** `pay_deduction_limit_rule` with max percent (default configurable 50), exempt statutory dues per law, loan/advance recovery cap, ordering; validation blocks or warns before run approval; never hardcode.

### 3.12 Payment and final settlement timelines

- **Sources:** Code on Wages §17: <https://www.indiacode.nic.in/show-data?actid=AC_CEN_6_0_00035_201929_1608714855550&orderno=17>; MoLE FAQs 06-11-2026: <https://www.labour.gov.in/static/uploads/2026/11/da640b1558a315e81e22ce5ac12f463f.pdf>; Code on Social Security gratuity §56: <https://indiacode.gov.in/server/api/core/bitstreams/0d5654a4-6119-4ef2-98d5-2a2fecd979dc/content>.
- **Verified:**
  - Monthly wages: before expiry of the **seventh day** of the succeeding month; daily at end of shift; weekly on last working day before weekly holiday; fortnightly before end of second day after fortnight (§17(1)).
  - On removal, dismissal, retrenchment, resignation or closure: wages payable within **two working days** (§17(2)). §17(3) allows appropriate Government to set another time limit.
  - MoLE FAQ states §17(2) covers payment of **“wages” only** within two days and does not itself specify payment of other components (e.g., gratuity, leave encashment, bonus).
  - Gratuity: within **30 days** from date payable (Code §56; Payment of Gratuity Act §8); interest after delay.
  - Bonus due date under Code: **UNVERIFIED / CA CONFIRM** (secondary sources say 8 months/30 November; verify Code §39).
- **Design rule:** `pay_settlement_rule` with monthly pay deadline, final-wage working-day deadline (2), gratuity deadline (30 days), other component deadlines configurable; FnF shows due dates and overdue flags; state-specific shorter/longer timelines override if legally notified.

### 3.13 Maternity/paternity salary percentage (input policy check)

- **Sources:** Code on Social Security, 2020 §60: <https://egazette.gov.in/WriteReadData/2020/222111.pdf>, <https://www.indiacode.nic.in/show-data?actid=AC_CEN_6_0_00036_202036_1623221080799&orderno=60>; Maternity Benefit Act, 1961 (historical): <https://labour.gov.in/static/uploads/2025/06/81e6ce628523bb7cb7579f39f22991f2.pdf>; MoLE compiled FAQs 06-11-2026: <https://www.labour.gov.in/static/uploads/2026/11/da640b1558a315e81e22ce5ac12f463f.pdf>.
- **Verified:**
  - Eligible woman employee: at least **80 days** actually worked in the 12 months before expected delivery; maternity benefit at **average daily wage** for actual absence; up to **26 weeks**, not more than **8 weeks** before delivery; **12 weeks** if two or more surviving children (not more than 6 weeks before delivery) (Code §60).
  - ESI-covered women interact with ESI maternity benefit; employer/ESI liability rules apply (CA confirm exact coordination).
  - **Paternity leave:** no central statutory paid paternity entitlement was found in the Code on Social Security or Code on Wages in the official sources checked. State/company policy may provide it. **UNVERIFIED / CA CONFIRM.**
- **Design rule:** `pay_maternity_rule` version with eligibility days/months, max weeks, pre/post split, salary percent/base, average-daily-wage method, certificate requirement, ESI coordination; paternity policy configurable with 0/company default; payroll uses the policy snapshot from the existing `MaternityPaternityPolicy` but does not assume `salaryPercent` is legally sufficient.

---

## 4. Payroll design

### 4.1 End-to-end flow

1. **Salary structure** → tenant defines earning/deduction/employer-contribution components and structure versions; effective-dated, no salary in shared org masters.
2. **Assignment** → employee receives a structure version with effective dates, CTC or component values, statutory profile and bank/state/tax declarations.
3. **Inputs** → attendance, approved leave (paid/unpaid/LOP), overtime, regularization, shifts, loans/advances, arrears, opening balances and prior FnF/adjustments are snapshotted for the pay period.
4. **Draft run** → calculate per-employee lines with saved structure, rule versions and input snapshot; show validation warnings/errors.
5. **Validation** → block on missing assignments/rules/bank/statutory data, negative net, deduction/loan caps, minimum wage/50% rule violations, duplicate run, unresolved attendance/leave conflicts; warnings require reviewer acknowledgement.
6. **Approval** → maker-checker: preparer cannot approve; separate approver permission; approval records reason, timestamp and rule/snapshot hashes.
7. **Lock** → finalize/lock run; run data, lines, payslips and inputs become immutable (DB trigger); no direct edit. Corrections use a reversal/correction run.
8. **Payslip** → publish employee payslip (PDF + structured data) from the locked run; employee self-view only; HR payroll role by permission.
9. **Bank file** → generate encrypted bank payment file from locked run, with hash and masked account list; second approver; download access audited.
10. **Statutory reports** → PF/EPS/EDLI, ESI, PT, LWF, TDS (Form 130/138 dataset/PDF/CSV) and registers generated from the same locked run and saved rule versions.

### 4.2 Money, rounding and reproducibility

- **Types:** Java `BigDecimal` only; PostgreSQL `NUMERIC(18,2)` for money columns, `NUMERIC(18,6)` for rates, proration factors and calculation intermediates; never `float`/`double`.
- **Documented rounding order (stored per run):**
  1. Evaluate each component at scale 6 with `HALF_UP` (or component-configured mode).
  2. Round each component period amount to 2 decimals `HALF_UP` (component rounding config).
  3. Sum rounded earnings, employer contributions and employee deductions separately.
  4. Compute each statutory wage base from **rounded component lines** and wage-base tags using the saved rule version.
  5. Compute each statutory contribution at scale 6, then round using the rule’s rounding mode (e.g., `HALF_UP` to 2 decimals; ESI/PT/TDS rounding as configured; statutory rounding rule is a rule-version field, not code).
  6. Apply deduction/loan caps in the saved rule order; compute net = rounded gross − rounded employee deductions − recoveries; round final net to 2 decimals `HALF_UP`.
  7. Employer cost is computed and stored separately; it never changes net.
- **Reproducibility:** a locked run stores a manifest: rule version IDs and checksums, structure/assignment version IDs, statutory profile snapshot, input snapshot IDs + SHA-256 hash, rounding config, component/line amounts, currency INR. A `replay` test must recompute byte-identical line amounts and manifest hash. Changing a rule/employee master later does not change a locked run; a new run/reversal uses the new version.
- **Immutability:** database triggers reject `UPDATE`/`DELETE` for `FINALIZED`/`LOCKED` runs, run lines, payslips, bank files and statutory returns; reversal and correction rows are new append-only runs. Draft/validated runs may be edited until approval, with audit.

### 4.3 Payroll calculations and edge cases

- **Proration:** component-level flag `proration_basis` = `CALENDAR_DAYS` | `WORKING_DAYS` | `NONE` | `ATTENDANCE_BASED`; mid-month join uses joining date and exclusion of pre-joining days; exit uses last working day (`EmployeeExitProcess.lastWorkingDay`); both use the pay period calendar and saved factor. Half-day/half-month factor rules are configurable.
- **Loss of pay (LOP):** calculated by payroll from approved unpaid leave (`LeaveType.isPaid=false`) and unapproved absence/attendance statuses using configured basis (gross or component basis) and day divisor; leave keeps its own ledger and never edits salary. Store LOP days and amount in run inputs for transparency.
- **Revisions:** salary assignment is effective-dated; a revision splits the month at the effective date into old/new segments; each segment uses its structure version and effective rule version; no retroactive overwrite of past locked runs.
- **Arrears:** when a revision applies to a date before the run period, payroll computes arrears for prior open periods using the old/new difference and rules **effective for each prior period**; arrears become a component with PF/ESI/tax wage-base tags; ceilings are applied per relevant period (not by treating all arrears as one period) as determined by rule config; arrears paid in later month are taxed under the TDS rule for the payment/credit period with snapshot of prior data, CA confirm.
- **Loans and advances:** `pay_loans_advances` stores principal, disbursement, EMI, interest (configurable), outstanding balance and schedule; recovery is an employee deduction capped by remaining outstanding and deduction-limit rule; recovery cannot make net negative; over-recovery blocked; closure/foreclosure/reversal audited.
- **Reversals:** create a reversal run against the locked run (full or employee-level) with negative lines and matching statutory reversals; original stays intact; corrected run is a new run; approval required; no deletion.
- **Full and final settlement (FnF):** uses exit process, last working day, final salary proration, leave encashment (approved/eligible days/value), gratuity rule, notice pay/recovery, bonus if applicable, loan/advance recovery, asset clearance data and manual adjustments; separate FnF statement/payslip; approval and payment status; links to `EmployeeExitProcess.finalSettlementStatus`; all components rule-versioned and audited.
- **Opening balances:** `pay_opening_balances` per employee/component/statutory year/loan/leave encashment as-of date, with importer validation and audit; carried into first run and reports; never silently overwrite existing calculated balances.
- **Statutory rule resolution precedence:** (1) active rule version matching pay period date (effective_from ≤ date ≤ effective_to), country `IN`, rule code/type, state code (employee payroll state > work location state > branch state > org state, recorded in snapshot), establishment type (branch > org), employee category, exemption flags, employee override (CA-approved); (2) if no rule, block run validation; (3) show source notification/URL/effective date and CA sign-off in UI; (4) any rule change creates a new version with effective dates; no in-place edit of used versions.

### 4.4 Data model — schema `polar_pay` (new migrations after V146)

All tables: UUID primary key, `tenant_id NOT NULL`, tenant-scoped composite FKs, `ENABLE` + `FORCE ROW LEVEL SECURITY` with `tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid`, `GRANT` to `polar_runtime` only, indexes starting `tenant_id`. Mutable common columns follow `docs/DATABASE_DESIGN.md` (status/is_active/is_deleted/created/updated/deleted_by/row_version). Money `NUMERIC(18,2)`, rates `NUMERIC(18,6)`.

| Table | Purpose / key fields | Immutability/notes |
|---|---|---|
| `pay_rule_versions` | Rule code/type, `country_code`, `state_code`, `establishment_type_id`, `employee_category_id`, `effective_from/to`, `version_no`, `parameters JSONB`, `source_url`, `notification_no`, `source_effective_date`, `checksum`, `approved_by`, `approved_at`, `ca_signoff_ref`, status | Immutable when ACTIVE/used; new version for changes; GIST/overlap guard by scope+effective range |
| `pay_pt_slabs` | FK `rule_version_id`, state code, min/max monthly wage, sex/age/category condition, monthly/annual amount, special-month override, due date | Rows immutable under active rule version |
| `pay_lwf_rates` | FK `rule_version_id`, state code, employee/employer/government amount, wage ceiling, periodicity, due-day rule | Same |
| `pay_minimum_wages` | FK `rule_version_id`, state/zone, category/skill, daily/monthly rate, VDA linkage | Same |
| `pay_salary_structures` / `pay_salary_structure_versions` | Tenant structure header; version effective range, status DRAFT/ACTIVE/RETIRED, currency INR, notes | New version; no overwrite of active used version |
| `pay_salary_components` | Version FK, code/name, type EARNING/DEDUCTION/EMPLOYER_CONTRIBUTION/REIMBURSEMENT, calc type FIXED/PERCENT_OF_BASIS/FORMULA/STATUTORY, taxable flag, wage-base tags (`pf`, `esi`, `bonus`, `gratuity`, `ot`, `pt`), proration basis, rounding mode, display order | Component definitions immutable once version ACTIVE |
| `pay_employee_salary_assignments` | Employee, structure version, effective_from/to, CTC/gross target, revision reason, status | Effective-dated, overlap exclusion per employee; history preserved |
| `pay_employee_component_values` | Assignment FK, component FK, fixed amount/percent/override | Effective-dated through assignment |
| `pay_employee_statutory_profiles` | Employee, payroll state code, PF exempt/trust flag, EPS eligibility, ESI covered flag, PT state, LWF state, tax regime, PAN/UAN/ESIC status references, effective range | Sensitive IDs stored encrypted/masked; state snapshot in run |
| `pay_tax_declarations` | Employee, tax year, regime NEW/OLD, Form 124/122/123/121 data snapshot, proof file IDs in `sys_files`, verification status, reviewer, timestamps | Append-only/versioned; proof access audited |
| `pay_payroll_runs` | Period year/month, status DRAFT/VALIDATED/PENDING_APPROVAL/APPROVED/LOCKED/FINALIZED/REVERSED, input snapshot hash, rule set hash, prepared_by, approved_by, locked_at, reversal_of_run_id | Finalized/locked immutable by trigger; unique active run per tenant/period |
| `pay_payroll_run_employees` | Run, employee, structure/assignment version snapshot, attendance/leave aggregation snapshot refs, gross/deductions/net/employer cost, currency, validation status | Immutable when run locked |
| `pay_payroll_run_lines` | Run employee, component/statutory code, amount, wage base, basis JSON, rule version FK, rounding recorded | Append-only after lock; no update/delete |
| `pay_payroll_inputs` | Run, employee, source type (`ATTENDANCE`,`LEAVE`,`OVERTIME`,`LOAN`,`ARREARS`,`OPENING`,`MANUAL`), source ids, normalized JSON, hash | Snapshot immutable; proof of reproducibility |
| `pay_payroll_run_approvals` | Run, step (PREPARE/REVIEW/APPROVE/LOCK), actor, decision, reason, timestamp | Append-only; maker ≠ approver enforced in service + DB check |
| `pay_payslips` | Run employee, payslip number, gross/deductions/net snapshot, PDF file id (in `sys_files`, encrypted), published_at, viewed_at? | Immutable once published; employee access audited |
| `pay_bank_files` | Run, format (`NACH`,`RTGS`,`CSV`,`OTHER` config), file id, SHA-256, record count, total amount, generated_by, approved_by, status | Immutable after approval; no plaintext account in API; decrypt only in file service |
| `pay_statutory_returns` | Run, type (`PF_ECR`,`EPS`,`EDLI`,`ESI`,`PT`,`LWF`,`TDS_130`,`TDS_138`), period, rule version, file id/hash, status, submitted/external ref | Immutable; generated from locked run |
| `pay_loans_advances` / `pay_loan_schedules` / `pay_loan_transactions` | Employee loan/advance, principal, rate, EMI, schedule, outstanding, recovery/closure/reversal, approval refs | Append-only transactions; balance check |
| `pay_arrears` / `pay_adjustments` | Employee, source period, target run, component, amount, basis, reason, approval | Append-only |
| `pay_full_final_settlements` / `pay_fnf_lines` | Exit process FK, last working day, gratuity/leave encashment/notice/bonus/loan/dues components, net payable, approval/payment refs | Immutable after approval; links exit completion |
| `pay_opening_balances` | Employee, balance type/component/statutory year/loan, as-of date, amount, source, import batch | Append-only with correction row |
| `pay_audit_access_log` (or use `audit_events`) | Payroll view/export/download/decrypt access events; store actor, employee/run id, action, masked metadata | Use append-only audit event stream; no salary values |

**Proposed migrations (never edit V1–V146):**

- `V147__create_payroll_core.sql`: `polar_pay` schema; rule versions/PT/LWF/minimum wage; salary structures/components/versions/assignments; statutory profiles; tax declarations; RLS policies, runtime grants; new payroll permissions seeds; audit action allowlist extension; notification template seeds if needed.
- `V148__create_payroll_runs_and_payslips.sql`: runs, run employees/lines/inputs/approvals, payslips, reversals, loans/advances, arrears/adjustments, FnF, opening balances; immutability triggers; RLS/grants; payroll audit actions/permissions.
- `V149__create_payroll_outputs.sql`: bank files, statutory returns, payroll report metadata, file storage references; RLS/grants; audit actions/permissions.
- `V150__payroll_jobs_and_templates.sql`: add payroll job names to `ck_sys_job_runs_job_name` (strict superset) and payroll notification templates/deep links. (If jobs are not built yet, defer V150 to the phase that adds them.)
- Each migration must update `docs/DATABASE_DESIGN.md`, `docs/API_DESIGN.md` where API changes, OpenAPI snapshot and `MigrationHeadDocsTest` references (latest head moves to V147, etc.) in the same implementation PR; docs-only proposed changes are in §1.

### 4.5 APIs (proposed, `/api/v1`; all tenant-scoped, permission-gated)

| Area | Method and path | Required permission (proposed) | Notes |
|---|---|---|---|
| Rules | `GET/POST/PUT /payroll/rules/{code}` | `PAYROLL_RULE_READ` / `PAYROLL_RULE_WRITE` | Create new version effective-dated, source URL/notification, CA sign-off |
| Structures | `GET/POST/PUT /payroll/structures`, `POST /payroll/structures/{id}/versions` | `PAYROLL_STRUCTURE_READ` / `PAYROLL_STRUCTURE_WRITE` | Version activation; no edit of used version |
| Assignments | `GET/POST/PUT /payroll/assignments`, `GET /payroll/employees/{employeeId}/salary` | `PAYROLL_ASSIGNMENT_READ` / `PAYROLL_ASSIGNMENT_WRITE` | Masked in lists; effective date overlap validation |
| Declarations | `GET/POST /payroll/tax-declarations`, `POST /payroll/tax-declarations/{id}/review`, `POST /payroll/tax-declarations/me` | `PAYROLL_TAX_DECLARATION_SELF` / `_READ` / `_REVIEW` | Form 124/122/123/121 data; proof files; employee self-only for own |
| Runs | `POST /payroll/runs` (draft), `POST /payroll/runs/{id}/validate`, `POST /payroll/runs/{id}/submit`, `POST /payroll/runs/{id}/approve`, `POST /payroll/runs/{id}/lock`, `POST /payroll/runs/{id}/reverse` | `PAYROLL_RUN_PREPARE` / `_VALIDATE` / `_APPROVE` / `_LOCK` / `_REVERSE` | Maker-checker; approve≠prepare; lock creates manifest; lists mask salary |
| Run reads | `GET /payroll/runs`, `GET /payroll/runs/{id}`, `GET /payroll/runs/{id}/lines`, `GET /payroll/runs/{id}/exceptions` | `PAYROLL_RUN_READ` | Amounts only with read permission; access audited |
| Payslips | `GET /payroll/me/payslips`, `GET /payroll/payslips/{id}`, `GET /payroll/payslips/{id}/pdf` | `PAYROLL_PAYSLIP_READ_SELF` / `PAYROLL_PAYSLIP_READ_ALL` | Self only for own; PDF access audited; no cache without `Cache-Control: private/no-store` |
| Bank files | `POST /payroll/runs/{id}/bank-files`, `GET /payroll/bank-files/{id}`, `GET /payroll/bank-files/{id}/file`, `POST /payroll/bank-files/{id}/approve` | `PAYROLL_BANK_FILE_GENERATE` / `_READ` / `_APPROVE` | Masked account list; encrypted file; hash; second approver; decrypt audited |
| Statutory | `POST /payroll/runs/{id}/statutory/{type}`, `GET /payroll/statutory/{id}`, `GET /payroll/statutory/{id}/file` | `PAYROLL_STATUTORY_READ` / `_EXPORT` | Types `PF_ECR`,`EPS`,`EDLI`,`ESI`,`PT`,`LWF`,`TDS_130`,`TDS_138`; rule version shown |
| Loans/advances | `GET/POST/PUT /payroll/loans`, `POST /payroll/loans/{id}/approve`, `GET /payroll/loans/{id}/schedule` | `PAYROLL_LOAN_READ` / `_WRITE` / `_APPROVE` | Recovery capped by rule |
| FnF | `GET/POST/PUT /payroll/fnf`, `POST /payroll/fnf/{id}/approve`, `GET /payroll/fnf/{id}/statement` | `PAYROLL_FNF_READ` / `_WRITE` / `_APPROVE` | Links exit process; gratuity/leave/bonus/loan |
| Opening balances | `GET/POST /payroll/opening-balances`, `POST /payroll/opening-balances/import` | `PAYROLL_ASSIGNMENT_WRITE` / `PAYROLL_RUN_PREPARE` | Validated batch import, audited |
| Reports | `GET /payroll/reports`, `GET /payroll/reports/{code}`, `GET /payroll/reports/{code}/export` | `PAYROLL_REPORT_READ` / `_EXPORT` | Payroll register, statutory summary, bank summary, cost variance, FnF, loan, TDS projections; reuse `ExportService` |
| Self service | `GET /payroll/me/statutory-profile`, `GET /payroll/me/payslips`, `POST /payroll/me/tax-declarations` | `PAYROLL_PAYSLIP_READ_SELF` / `PAYROLL_TAX_DECLARATION_SELF` | No salary of other employees |

All collection endpoints use existing pagination/filtering/sorting, RFC error envelope, correlation ID and OpenAPI contract snapshot (`docs/audit/openapi.json` updated only in implementation PRs).

### 4.6 Screens (proposed, `/dashboard/payroll/...`)

| Screen | Audience / permission | Purpose |
|---|---|---|
| Payroll dashboard | Payroll roles (`PAYROLL_RUN_READ` etc.) | Current period status, exceptions, upcoming statutory deadlines, run history; no salary for managers |
| Salary structures | `PAYROLL_STRUCTURE_READ/WRITE` | Structure/component builder, effective versions, wage-base tags, 50% rule preview |
| Employee salary assignments | `PAYROLL_ASSIGNMENT_READ/WRITE` | Effective-dated assignments, revisions, CTC breakdown, masked lists |
| Payroll runs | `PAYROLL_RUN_*` | Wizard: select period → validate → preview/exceptions → submit → approval → lock; maker-checker separate views |
| Run detail / exceptions | `PAYROLL_RUN_READ` | Employee lines, input snapshot links (attendance/leave/OT), rule versions used, audit trail |
| Tax declarations | `PAYROLL_TAX_DECLARATION_REVIEW` (admin) / `_SELF` (employee) | Regime choice, Form 124/122/123/121 data, proofs, verification |
| Payslips (admin) | `PAYROLL_PAYSLIP_READ_ALL` | Publish/regenerate from locked run, masked list, PDF download, audit |
| My Payslips | `PAYROLL_PAYSLIP_READ_SELF` | Employee self-service list and PDF |
| Bank files | `PAYROLL_BANK_FILE_*` | Generate/approve/download encrypted bank file, masked account preview, hash |
| Statutory outputs | `PAYROLL_STATUTORY_*` | PF/EPS/EDLI/ESI/PT/LWF/TDS registers, Form 130/138 exports, rule source and sign-off view |
| Loans & advances | `PAYROLL_LOAN_*` | Issue, schedule, recovery, closure, balances |
| Full & final | `PAYROLL_FNF_*` | Exit-linked settlement, gratuity, leave encashment, notice, recovery, statement |
| Payroll rules | `PAYROLL_RULE_READ/WRITE` | Effective-dated rule versions, state/establishment/category scope, source URL, CA sign-off, change history |
| Payroll reports | `PAYROLL_REPORT_*` | Payroll register, statutory summary, cost/variance, loan/FnF/TDS reports, CSV/XLSX export |
| Opening balances | `PAYROLL_ASSIGNMENT_WRITE` | Import/validate prior payroll balances |

Sidebar: add a `Payroll` group with permission-filtered items; employees see only `My Payslips` / tax declarations; managers get no payroll salary screens by default; platform admin gets no tenant salary access (consistent with platform admin separation).

### 4.7 Security, privacy and audit design

- **Row-level security:** every `polar_pay` table has `ENABLE` + `FORCE ROW LEVEL SECURITY`, tenant policy based on transaction-local `app.tenant_id`, `polar_runtime` `NOSUPERUSER NOBYPASSRLS`, cross-tenant isolation tests for every table. No payroll data in platform-owned tables; platform admin has no tenant payroll access.
- **New permissions (seed in V147/V148):** `PAYROLL_RULE_READ`, `PAYROLL_RULE_WRITE`; `PAYROLL_STRUCTURE_READ`, `PAYROLL_STRUCTURE_WRITE`; `PAYROLL_ASSIGNMENT_READ`, `PAYROLL_ASSIGNMENT_WRITE`; `PAYROLL_TAX_DECLARATION_READ`, `PAYROLL_TAX_DECLARATION_REVIEW`, `PAYROLL_TAX_DECLARATION_SELF`; `PAYROLL_RUN_READ`, `PAYROLL_RUN_PREPARE`, `PAYROLL_RUN_VALIDATE`, `PAYROLL_RUN_APPROVE`, `PAYROLL_RUN_LOCK`, `PAYROLL_RUN_REVERSE`; `PAYROLL_PAYSLIP_READ_ALL`, `PAYROLL_PAYSLIP_PUBLISH`, `PAYROLL_PAYSLIP_READ_SELF`; `PAYROLL_STATUTORY_READ`, `PAYROLL_STATUTORY_EXPORT`; `PAYROLL_BANK_FILE_READ`, `PAYROLL_BANK_FILE_GENERATE`, `PAYROLL_BANK_FILE_APPROVE`; `PAYROLL_LOAN_READ`, `PAYROLL_LOAN_WRITE`, `PAYROLL_LOAN_APPROVE`; `PAYROLL_FNF_READ`, `PAYROLL_FNF_WRITE`, `PAYROLL_FNF_APPROVE`; `PAYROLL_REPORT_READ`, `PAYROLL_REPORT_EXPORT`. Default grants: `TENANT_ADMIN` can configure/approve; `HR_ADMIN` gets read/prepare as owner approves; `MANAGER` and `EMPLOYEE` get no salary permissions by default (only self payslip/declaration for employee). Custom roles can receive explicit permissions; never rely on role names in controllers.
- **Maker-checker:** prepare, validate, approve and lock are separate permissions; database/service rejects same actor preparing and approving; lock requires separate approver (and optionally step-up/re-authentication); approvals record actor, reason, timestamp, hash. Bank-file approval and FnF approval are also dual-control.
- **Encryption:** reuse `EncryptionService` per-tenant DEK for bank/statutory identifiers and sensitive bank-file references; encrypt payslip PDFs, bank files and statutory export files before storage (per-tenant key, AAD includes tenant/run/file type), store SHA-256; decrypt only in the server-side file service, never return plaintext account/statutory values to the browser; masked lists (`****1234`, `ABCD****234F`).
- **Masking:** lists show masked salary? Requirement: no salary data for managers by default; payroll lists require payroll permission; employee self sees own; API list responses omit or mask amounts unless the caller has the matching read permission; logs/telemetry never include amounts or identifiers.
- **Access auditing:** record `PAYROLL_STRUCTURE_*`, `PAYROLL_ASSIGNMENT_*`, `PAYROLL_RULE_*`, `PAYROLL_RUN_*`, `PAYROLL_PAYSLIP_VIEWED/DOWNLOADED`, `PAYROLL_BANK_FILE_GENERATED/APPROVED/DOWNLOADED`, `PAYROLL_STATUTORY_EXPORTED`, `PAYROLL_LOAN_*`, `PAYROLL_FNF_*`, `PAYROLL_TAX_DECLARATION_*`; metadata only IDs/masked values, never amounts or plaintext.
- **Audit metadata/logging filters:** extend `AuditService` safe-key filter with `gross`, `net`, `basic`, `hra`, `allowance`, `deduction`, `pf`, `eps`, `edli`, `esi`, `pt`, `lwf`, `tds`, `tax`, `salary`, `ctc`, `payslip`, `accountNumber`, `ifsc`, `uan`, `pan`, `aadhaar`, `esic`; add logback/log scrub tests; no salary in exception messages, correlation logs or notifications.
- **Retention/offboarding:** add `PAYROLL` and `PAYROLL_STATUTORY` retention categories with legal-hold support and configurable statutory retention; erasure/anonymisation preserves payroll/statutory records required by law, masks identifiers and records retained reasons; tenant offboarding archive includes payroll manifest/files; purge is disabled by default and must be blocked while payroll legal hold/retention applies; audited.
- **Notifications:** templates/deep links for payroll run submitted/approved/locked/rejected, payslip published, bank file ready/approved, statutory due, FnF approved; never include salary amounts in email/in-app text by default (link only, user authenticates); employee self sees own.

### 4.8 Integration with existing modules (read contracts, no cross-module ownership)

- **Employee/HR (`emp`):** read employees, status, joining/exit (`EmployeeExitProcess`), work location/branch/org state, department/designation, employee category, bank accounts and statutory IDs. Payroll reads through services/read models, never directly mutates employee master except approved FnF link/exit settlement status.
- **Attendance/Shift (`att`/`shift`):** read daily records, statuses, worked minutes, late/early, period locks, regularizations, approved overtime entries, shift working days/overnight; payroll snapshots inputs. If attendance is reopened/corrected after payroll lock, the locked run does not change; payroll shows an exception and requires a correction/reversal run.
- **Leave (`lev`):** read approved leave dates/days, `LeaveType.isPaid` for LOP, encashment requests/policies/ledger, comp-off balances, maternity/paternity policy; payroll never writes leave ledger; leave never calculates salary. Leave encashment approval remains a leave action; payroll consumes approved days/value.
- **Notifications/audit:** use `WorkflowNotifier`/`NotificationInboxService` and `AuditService`; add templates/actions in migrations.
- **File storage:** use `polar_sys.sys_files` with encryption for payslips/bank/statutory files; payroll-specific owner types and access checks.
- **Billing:** `polar_billing` stays untouched; payroll is `polar_pay`; no employee salary, PF/ESI/TDS, or payroll invoices in platform billing.

---

## 5. Gaps ranked P0 / P1 / P2

### P0 — do not start payroll implementation without these

1. **No configurable India statutory rule engine.** No tables/services for effective-dated, state/establishment/category-aware rules; rates/ceilings/rounding/source/CA sign-off do not exist. Hardcoding is forbidden. (Evidence: §2.1.16; §3.)
2. **No salary structures, employee salary assignments or revisions.** Job grade bands are plain org data with no components, currency enforcement, effective dates or payroll link. (Evidence: `JobGrade.java:26-36`; `V42:9-15`; `V51:7-15`.)
3. **No payroll run engine.** No draft/validate/approve/lock/immutable ledger, input snapshots, rounding order, reproducibility manifest or reversal. (Evidence: no `polar_pay` schema; current scheduler/reports/audit have no payroll actions.)
4. **Statutory identity gaps.** ESIC is offered in UI but rejected by backend/DB (`EmployeeRecordPanels.tsx:59-60` vs `EmployeeStatutoryIdService.java:40` and `V46:42`); no PF establishment/member or ESIC employer/insured person profile; tax regime/declarations absent.
5. **No payroll security boundary.** No payroll permissions, RLS tables, maker-checker, salary masking, payroll log redaction, encrypted payslip/bank file storage, payroll access audit. Existing bank/statutory APIs never reveal plaintext, so the bank-file path needs a controlled decrypt design. (Evidence: `EmployeeBankAccountService.java:62-76`; `AuditService.java:42,71`; no `PAYROLL_*` actions in V145.)
6. **Attendance/leave cannot yet feed salary.** LOP missing; encashment BASIC/GROSS produce zero; comp-off and maternity `salaryPercent` have no payout; overtime has minutes/multiplier but no salary amount. (Evidence: §2.1.11–2.1.15; `LeaveEncashmentService.java:292-301`; `MaternityPaternityPolicy.java:31`.)

### P1 — needed to make payroll usable and compliant

7. **Proration, mid-month join/exit, revisions, arrears, loans/advances, reversals, FnF, opening balances.** Design is defined in §4.3, but no implementation/tables exist.
8. **Payslips, bank files and statutory outputs.** No payslip PDF, bank payment file (NACH/RTGS/CSV), PF/EPS/EDLI ECR, ESI, PT, LWF, TDS Form 130/138 outputs; only letter PDF and platform billing invoice PDF exist. (Evidence: `LetterController.java:118`; `BillingService.java:1225`; `ReportService.java:378-391`.)
9. **Notifications, audit actions, scheduler jobs and reports.** Existing notification/audit/scheduler/report frameworks can be reused, but payroll templates/actions/jobs/reports are absent. (Evidence: `JobRun.java:25-39`; `ReportService.java:100-204`; V145 audit allowlist.)
10. **Retention, legal hold and offboarding.** Existing retention categories and offboarding archive/purge have no payroll/statutory category, legal hold or FnF retention guard. (Evidence: `DataRetentionService.java:241-330`; `PlatformOffboardingService.java:201-225`; `PersonalDataErasureService.java:42,317-332`.)
11. **Doc/scope alignment.** README/SECURITY/ARCHITECTURE/DESIGN_SYSTEM/API/GAP_AUDIT still exclude or contradict payroll; stale branch names and stale Phase 7 claims must be updated with owner approval (§1, §2.3).

### P2 — enhancements after core payroll is correct

12. **CA/accountant collaboration:** read-only CA role/dashboard, declaration proof review workflow, bulk rule import with source citations, variance/analytics dashboards.
13. **Bank/statutory integrations:** configurable bank file formats/templates, optional challan/payment references, government portal imports/exports without storing government credentials unless owner approves a separate integration.
14. **Employee self-service enhancements:** payslip archive, tax projection, reimbursement claims if later in scope, mobile PWA payroll cards (salary values hidden by default until authenticated).
15. **Historical data migration tools:** opening balance import wizard, prior-year payslip/statutory archive import, reconciliation reports.
16. **Automation:** payroll cutoff reminders, auto-lock/approval reminders, statutory due-date calendar, scheduler enablement after staging verification.

---

## 6. Phased implementation plan with acceptance tests

**Guardrails for every phase:** no hardcoded rates; all money `BigDecimal`/`NUMERIC`; every new tenant table forced RLS; new permissions + maker-checker; no salary in logs/audit metadata; no change to `polar_billing`; never edit V1–V146; update docs/OpenAPI/migration-head tests in the same PR; run backend tests, frontend lint/tests/build and OpenAPI contract gate.

### Phase 17.0 — Approval, scope and CA validation (no code)

- Owner approves the scope diffs in §1 and the design in §4.
- CA validates rule sources, state coverage, tax tables/declarations, PF/EPS/EDLI/ESI bases and ceilings, PT/LWF state rules, minimum wage/bonus/gratuity/overtime/deduction/final-settlement assumptions, and rounding/timing questions in §7.
- Acceptance: signed decision record; materialised rule-source list with effective dates; no implementation until P0 questions are answered.

### Phase 17.1 — Rule engine, structures and assignments (V147)

- Implement `polar_pay` core tables, rule versions/PT/LWF/minimum wage, structures/components/versions, assignments, statutory profiles, tax declarations, permissions/RLS/audit actions.
- APIs/screens: rules, structures, assignments, declarations; no run yet.
- Acceptance tests:
  - Rule resolution selects the active version by date/state/establishment/category; changing a rule version changes a draft calculation; expired/missing rule blocks validation; overlap/duplicate rules rejected; source URL/CA sign-off required to activate.
  - Structure version cannot be edited once ACTIVE/used; assignment overlap rejected; mid-month revision creates two effective assignments.
  - Cross-tenant RLS: tenant A cannot read/write tenant B rules/structures/assignments/declarations; platform admin gets no tenant payroll access.
  - Permissions: manager/employee cannot read salary or structure; employee can only own declarations; maker cannot approve.
  - No hardcoded rates: test/grep gate confirms rates come from rule versions; test fixture uses multiple effective dates/states.
  - Audit: every create/update/activate/view logs IDs only; salary keys filtered; no salary in logs.

### Phase 17.2 — Inputs, draft run, validation, approval and lock (V148)

- Implement attendance/leave/overtime input snapshots, proration/LOP/revisions/arrears, draft/validate/approve/lock, immutable run/lines/approvals, reversal, payslip data (PDF in later phase if needed).
- APIs/screens: runs, run detail/exceptions, maker-checker.
- Acceptance tests include worked examples 1–7 below, plus:
  - Mid-month joiner and exit proration; LOP days from unpaid leave; approved regularization/overtime; locked attendance/leave changes after run lock do not change the locked run.
  - Duplicate run period rejected; missing bank/statutory profile or rule blocks; negative net blocked; deduction limit and loan recovery caps enforced.
  - Approval requires a different actor and permission; reject returns run to draft with audit; lock freezes rows; DB trigger rejects UPDATE/DELETE on locked run/lines; reversal creates new run and leaves original unchanged.
  - Replay/reproducibility test: stored manifest hash and every line amount recompute identically; changing employee master does not change locked run.
  - Large tenant performance test (for example 1,000 employees) with constant query count/no N+1.

### Phase 17.3 — Payslips, bank files and statutory outputs (V149)

- Payslip PDF/publish/self-service; encrypted bank file generation/approval; PF/EPS/EDLI, ESI, PT, LWF, TDS Form 130/138 datasets/PDF/CSV; statutory returns from locked run.
- Acceptance tests:
  - Payslip PDF contains employee/period/gross/deductions/net/employer contributions and is readable only by owner or payroll permission; PDF access audited; no salary in browser list without permission.
  - Bank file total equals locked run net for selected employees; hash stable; second approver required; plaintext account never returned in API/log; masked preview; duplicate/over-limit/closed loan blocked; file decrypt access audited.
  - PF/EPS/EDLI/ESI/PT/LWF/TDS outputs match worked examples and rule versions; changing a rule creates a new version and does not alter locked statutory outputs; Form 138 quarterly due dates and Form 130 annual due date use configured tax year; earlier FY 2025-26 data uses old 1961 form mapping.
  - No salary in notification text/email; notifications link to authenticated screens only; export formula/no-PII protections reuse `ExportService`.

### Phase 17.4 — Loans/advances, FnF, reports, retention and scheduler (V150+)

- Loans/advances, arrears/opening balances, FnF/gratuity/leave encashment/bonus, reports/dashboard, retention/legal hold/offboarding, payroll jobs and notification templates.
- Acceptance tests:
  - Loan schedule/EMI/interest/recovery/closure/reversal; recovery cannot make net negative; over-recovery blocked.
  - FnF worked example 5; gratuity eligibility/5-year/part-year/cap; leave encashment; notice/dues; exit process link and approval; statement immutable.
  - Opening balance import validates duplicates/tenant/employee and carries into first run; correction creates new row.
  - Retention: payroll legal hold blocks purge/anonymisation; offboarding archive includes payroll files/manifest; erasure retains required records masked; retention job dry-run/actual logs counts only.
  - Scheduler jobs (if added) are in `ck_sys_job_runs_job_name`, disabled by default, tenant-scoped, run-log audited, idempotent/deduplicated; staging enablement remains a separate owner gate.
  - Payroll reports reconcile to run totals; exports audited; no salary in manager views.

### Worked salary examples (test fixtures; all rates are rule-version inputs, never code constants)

**Example 1 — 50% wages test and monthly run (April, 30 days)**

Fixture rule versions: wages 50% rule with excluded items as in Code §2(y); EPF employee 12%, employer 12%; EPS 8.33% of pensionable wage capped at ₹15,000 (test fixture; CA to confirm); EPF/EDLI/admin ceiling ₹25,000; EDLI 0.5%; admin 0.5%; ESI 0.75%/3.25% with ceiling ₹21,000; PT state fixture ₹200/month if wage ≥₹25,000; TDS fixture ₹2,000 for the month from the annual tax engine.

| Component | Amount (₹) | Wage-base tag |
|---|---:|---|
| Basic | 15,000.00 | PF, ESI, bonus, gratuity, OT, PT |
| HRA | 18,000.00 | excluded from statutory wages (50% test) |
| Special allowance | 27,000.00 | excluded from statutory wages (50% test) |
| **Gross** | **60,000.00** | |

- 50% test: total remuneration 60,000; excluded HRA + special = 45,000; 50% threshold = 30,000; excess = 15,000 added back; **statutory wages = 15,000 + 15,000 = 30,000.00**.
- PF wages: min(30,000, 25,000) = 25,000. Employee EPF = 12% × 25,000 = **3,000.00**; employer 12% = 3,000.00; EPS = 8.33% × min(25,000, 15,000) = **1,249.50**; employer EPF residual = 3,000.00 − 1,249.50 = **1,750.50**; EDLI = 0.5% × 25,000 = **125.00**; admin = 0.5% × 25,000 = **125.00** (if admin rule active).
- ESI: gross 60,000 > 21,000 → not covered; **0.00**.
- PT: 200.00 (fixture).
- TDS: 2,000.00 (fixture from annual engine).
- **Net pay = 60,000.00 − 3,000.00 − 200.00 − 2,000.00 = 54,800.00.**
- **Employer cost = 60,000.00 + 3,000.00 + 125.00 + 125.00 = 63,250.00** (before gratuity provision, if any).
- Expected validation: 50% add-back line recorded; PF/EPS/EDLI/admin separate rules; no hardcoded amounts.

**Example 2 — Mid-month joiner (calendar-day proration)**

Joins 16 April 2027 in a 30-day month; proration factor 15/30 = 0.500000; same fixture rules as Example 1, April month, TDS fixture 1,000.00.

- Basic 15,000 × 0.5 = 7,500.00; HRA 18,000 × 0.5 = 9,000.00; special 27,000 × 0.5 = 13,500.00; **gross = 30,000.00**.
- Excluded allowances 22,500; 50% of gross 15,000; excess 7,500; **statutory wages = 15,000.00**.
- PF wages = min(15,000, 25,000) = 15,000.00; employee EPF = 1,800.00; employer EPF = 1,800.00; EPS = 8.33% × 15,000 = 1,249.50; employer EPF residual = 550.50; EDLI = 75.00; admin = 75.00.
- ESI: gross 30,000 > 21,000 → 0.00. PT = 200.00 (fixture, full month for employed on month end). TDS = 1,000.00 fixture.
- **Net = 30,000.00 − 1,800.00 − 200.00 − 1,000.00 = 27,000.00.**
- LOP test (separate case): full month with 2 unpaid leave days out of 22 working days → factor 20/22 = 0.909091; Basic = 15,000 × 20/22 = 13,636.36; HRA = 16,363.64; special = 24,545.45; gross = 54,545.45; payroll stores 2 LOP days and the factor; leave ledger remains untouched.

**Example 3 — Revision and arrears (PF ceiling interaction)**

Basic revised from ₹20,000 to ₹23,000 effective 1 January 2027; March 2027 run pays March at ₹23,000 plus January–February arrears (₹3,000 × 2 = ₹6,000.00). Assume PF ceiling ₹25,000 and EPS pensionable cap ₹15,000 (fixture), both already exceeded before/after for EPS.

- Arrears gross = 6,000.00. PF wage differential = (23,000 − 20,000) × 2 = 6,000.00 (both below ₹25,000 ceiling).
- Employee EPF differential = 12% × 6,000 = **720.00**; employer EPF differential = 12% × 6,000 = 720.00 → EPS differential 0 (both capped at 15,000) and employer EPF residual differential = 720.00; EDLI differential = 0.5% × 6,000 = **30.00**; admin differential = 0.5% × 6,000 = **30.00**.
- Net arrears effect before TDS = 6,000.00 − 720.00 = **5,280.00**; TDS is computed with the period tax rule version and stored separately; prior locked runs are unchanged.

**Example 4 — Overtime and 50% re-test**

April full month as Example 1 (gross 60,000; Basic 15,000; HRA 18,000; special 27,000) plus 4 approved overtime hours. Fixture normal hourly rate = Basic ÷ (26 × 8) = 15,000 ÷ 208 = 72.115385; statutory minimum multiplier 2.0 (rule); overtime = 4 × 72.115385 × 2 = **576.92** (rounded HALF_UP to 2 decimals). If the fixture instead uses Basic 30,000, hourly = 30,000 ÷ 208 = 144.230769; overtime = 4 × 144.230769 × 2 = **1,153.85**; use the configured basis consistently.

- With Basic 15,000: new total remuneration = 60,000 + 576.92 = 60,576.92; excluded HRA+special+OT = 45,576.92; 50% = 30,288.46; excess = 15,288.46; statutory wages = 15,000 + 15,288.46 = 30,288.46. Because PF wages remain above ₹25,000 ceiling, EPF/EPS/EDLI amounts from Example 1 do not change; the test asserts the 50% add-back includes overtime per the FAQ fixture.
- Overtime component is stored separately with minutes (240) and multiplier (2.0), and has its own rule version.

**Example 5 — Full and final settlement and gratuity**

Employee exits with last drawn statutory wages ₹30,000/month; continuous service 7 years 8 months (part >6 months counts as 8 years); 10 eligible leave days for encashment; outstanding loan ₹25,000; gratuity rule 15 days/year, divisor 26, ceiling ₹20,00,000; leave encashment fixture = 10 × last drawn wages ÷ 26.

- Gratuity = (30,000 ÷ 26) × 15 × 8 = 1,153.846154 × 15 × 8 = **138,461.54** (below ₹20,00,000 cap).
- Leave encashment = (30,000 ÷ 26) × 10 = **11,538.46**.
- Loan recovery = **25,000.00** (below net FnF; if recovery exceeds payable, cap per rule and carry/close remainder).
- **Net FnF = 138,461.54 + 11,538.46 − 25,000.00 = 125,000.00.**
- Bonus example: eligible wages ₹21,000/month; 12 months' calculation wage ₹7,000; 8.33% rate fixture → ₹7,000 × 12 × 8.33% = **6,999.72** (if exact one-twelfth configured, ₹7,000.00); maximum 20% = **16,800.00**. Actual annual eligibility/days must use the rule version and worked days.

**Example 6 — ESI (wage ceiling and rates)**

Fixture: employee gross ₹20,000/month (Basic 10,000, HRA 5,000, special 5,000); ESI wage-base rule fixture uses gross ₹20,000 (legacy ESI base; CA must confirm the Code 2(y) wage-base effect); ESI rate 0.75% employee / 3.25% employer; ceiling ₹21,000; no daily-wage exemption.

- ESI employee = 0.75% × 20,000 = **150.00**; employer = 3.25% × 20,000 = **650.00**; total **800.00**.
- If daily average wage ≤ ₹176, employee share = 0.00 and employer share remains 650.00 (fixture).
- If gross rises to ₹21,001, employee is outside coverage for that contribution period under the configured rule; no ESI deduction unless continuation rule applies.

**Example 7 — Reversal and immutability**

Locked April run has PT ₹200; a later state notification changes April PT to ₹300 effective 01-04-2027 and a correction is needed.

- Locked run remains unchanged (net 54,800.00, manifest hash X).
- Reversal run posts −54,800.00 for the employee with matching negative PF/PT/TDS lines; corrected run uses the new PT rule version (₹300) and posts net 54,700.00; approval by a second actor; original run is never edited/deleted.
- Replay test recomputes original locked run to hash X even after the PT rule changed; audit records reversal reason and rule versions.

---

## 7. Open questions for the owner and CA

1. **Scope boundaries:** which employee categories, establishments and states go live first? Do contract/fixed-term, probation, directors, part-time, apprentices/trainees and consultants get payroll? Is multi-state/multi-establishment payroll in phase 1 or later?
2. **Statutory applicability:** PF exempted establishments/trusts; EPS applicability and pensionable salary cap; EDLI contribution/benefit; ESI district/establishment coverage; PT/LWF states; minimum wage coverage; bonus eligibility/calculation; gratuity coverage; overtime-eligible categories. Confirm all rule values, rounding modes and effective dates against official notifications before configuring each tenant.
3. **Salary structure policy:** which earnings/deductions/employer contributions are allowed; how basic/DA/HRA/allowances are defined to meet the 50% rule; whether 50% add-back is blocking or warning; perquisite/reimbursement handling; currency rounding; proration basis (calendar days vs working days vs attendance days) per component; overtime hourly divisor (26×8 or actual working days).
4. **TDS and declarations:** default tax regime for new employees (new regime default, employee opt-out process); old-regime availability and proofs; Form 124/122/123/121 workflow; Form 130 distribution; Form 138 generation/filing boundary (export vs direct portal filing); transition treatment of FY 2025-26 vs TY 2026-27; arrears tax treatment across tax years; any need for Form 121/122 support.
5. **PF/EPS/EDLI/ESI bases:** confirm whether ESI wages follow Code on Social Security 2(y) or legacy ESI wage definition; confirm EPS pensionable cap ₹15,000 vs Chapter III ₹25,000 interaction, September 2026 pro-rata treatment, admin charges/minimums, rounding conventions (nearest rupee/multiple of five paise); confirm ESI continuation/contribution period logic.
6. **Bank file and payment:** required format(s) and bank(s) (NACH/RTGS/CSV), file approval/signing process, who can decrypt bank accounts, whether plaintext ever leaves the server, whether a bank integration is required, and how failed returns/reversals are handled.
7. **Approval and roles:** who prepares, reviews, approves and locks payroll; whether `TENANT_ADMIN` must be one of the makers/checkers; whether step-up/re-authentication is required for lock/approve/bank file; which permissions `HR_ADMIN` gets; can managers see any aggregate cost without salary detail (default: no salary); external CA read-only role and proof access.
8. **Final settlement and benefits:** FnF components (gratuity, leave encashment, notice pay/recovery, bonus, loan/advance, asset recovery, gratuity for fixed-term/death/disablement), FnF payment timeline per state/contract, leave encashment basis/formula, bonus payout timing, opening balance import policy and duplicate handling.
9. **Retention and legal hold:** statutory retention periods for payroll registers, payslips, PF/ESI/PT/LWF/TDS records, bank files and FnF; how legal hold applies; how erasure/offboarding handles payroll records and encrypted files; whether tenant purge can ever delete payroll before legal retention expires.
10. **Data and migration:** opening balances and historical payslips from an external payroll system; historical attendance/leave data quality; whether job grades should validate salary bands in phase 1 or stay optional reference; whether existing bank/statutory masked APIs need a new decryption permission for the bank-file path (separate from `EMPLOYEE_BANK_READ`).
11. **Documentation/scope:** confirm final wording of the §1 diffs; update `MASTER_DEVELOPMENT.md` and `MASTER_ROADMAP.md` to the new payroll phase (proposed in §1.7–1.8) before any implementation PR; decide whether this design replaces `GAP-M4-09` scope status in `GAP_AUDIT_AND_FIX_PLAN.md`.
12. **Rule governance:** who maintains rule versions (tenant admin, platform, CA)? What source URL/notification/CA sign-off evidence is required before activation? How are state rule changes announced and back-dated corrections handled without editing locked runs?

---

*This file is an audit and design proposal only. No application code, migration or database change is included. Implementation must wait for owner and CA approval.*
