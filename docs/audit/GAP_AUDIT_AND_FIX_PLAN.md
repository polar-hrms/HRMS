# Polar HRMS — Gap Audit and Fix Plan

Audit date: 2026-12-23
Repository: `/d/POLAR/HRMS`
Start state: branch `feat/frontend-design-overhaul`, HEAD `5a4b04c` (`chore(docs): remove outdated stabilization prompt document`), working tree clean (`git status --short` empty).
Scope: audit and documentation only. No application code, tests, migrations or configuration were changed in this task. README §1–§26 was not edited.

Method: every old finding was re-checked against current code and tests (`VERIFIED-CODE`, `VERIFIED-TEST`) or runtime output (`VERIFIED-RUNTIME`). Old executive summaries and module narratives describe pre-fix state and were not copied as current gaps. Market comparisons are `from general knowledge, unverified` (no vendor web research was done in this audit).

---

## 1. Summary

### 1.1 Verdict

**Conditional go for a controlled 1.0 release after P0 and the DPDP baseline (P1) are closed.** The platform is functionally broad and technically solid: multi-tenant RLS isolation, auth core, employee 360, attendance/leave/shift engines with multi-stage approvals, notifications, audit trail, CI gate and backups are in place. The main residual risks are:

1. **Privacy/DPDP obligations** required by README §12.5 are largely unimplemented (no notice/consent, no personal-data export package, no erasure workflow, no retention policy outside audit rows, no documented breach procedure).
2. **Security residuals:** PA-15 secret rotation/data cleanup still pending; auth rate limiting covers only 3 endpoints; no MFA/SSO; suspended-tenant access tokens remain valid up to the 15-minute access-token lifetime; Spring Boot 3.4.2 is past OSS support.
3. **Core HR operational gaps:** no bulk import, no document file storage/expiry alerts, no standard report set/export, incomplete workflow notification coverage, and no approved-leave cancellation.
4. **Old "FIXED" claims that are only partial:** tenant access-token window after suspension, active-employee DELETE bypass, legacy leave-reject stage guard, notification coverage, shift auto-end on termination, audit CSV export UI, employee-document audit.

### 1.2 Readiness score by module (0–10, 10 = release-ready)

| Module | Score | Reason |
|---|---:|---|
| M1 Auth, session, RBAC | 7 | Strong JWT/refresh rotation, lockout, verification/reset, unlock/resend, auth audit, backend permission enforcement. Missing MFA, SSO, change-own-password, session/device list, custom role writes; rate limits cover only login/forgot/register. |
| M2 Tenant, platform, billing | 6 | Registration/provisioning, trial subscription, plan limits, platform tenant registry/status history, platform audit. Suspend leaves access tokens valid for 15 min; no offboarding/deletion/data export; self-serve upgrade disabled; plan capability features unenforced; no invoicing. |
| M3 Organization and settings | 7 | Org profile, branches/work locations with geography, departments, designations, teams/divisions, org chart, global masters, reference-data masters. No logo upload, multi-entity, custom fields; branch holiday calendar only via work location; scope-drift masters need a keep/remove decision. |
| M4 Core HR | 6 | Employee 360, history, lifecycle effects, probation/confirmation, exit/complete, encrypted bank/statutory fields. No bulk import, no document files/expiry alerts, no onboarding checklist, change requests, letters/e-sign; document metadata unaudited; DELETE bypasses status matrix; bank/statutory scope drift. |
| M5 Attendance | 7 | Punch/out with server time and overnight, policies, regularizations, overtime, missing-punch, comp-off config, locks, holidays, summary, 7-job scheduler support. No muster roll/report export, no IP restriction, no split sessions; notification coverage incomplete. |
| M6 Leave and holidays | 7 | Multi-stage versioned workflows, ledger, accrual/carry-forward, team-lead routing, override, comp-off, encashment, calendar. No applicable employee categories (PRD), category/establishment model for labour-code rules, sandwich, optional holidays, delegation, approved-leave cancellation, escalation job; encashment self-service and manual comp-off gaps. |
| M7 Shifts | 7 | Shift masters, effective assignments, overlap guard, overnight, rotation, consent-based swap, My Shift. No roster calendar/bulk assignment, no split shifts, no auto-end on termination; assignment/rotation notifications missing. |
| M8 Workflow and notifications | 5 | In-app inbox + email outbox with retry, dedupe, workflow templates and Notifier wired to core flows. Overtime/missing-punch/rotation/encashment/shift-assignment events still silent; no unified approval inbox, user channel preferences, noticeboard or request search. |
| M9 Reports and dashboards | 5 | Four role dashboards verified; attendance summary and leave balances exist. No standard HR/attendance/leave report set, no CSV/Excel/PDF export for operational data, no scheduled reports. Custom builder is class C. |
| M10 Audit, privacy, security | 5 | Audit trail is transactional, append-only, RLS-scoped, export API exists, retention job exists, security hardening strong. DPDP gaps dominate (notice/consent, export, erasure, retention, breach); export missing in UI; retention default needs legal decision; destructive job permission too broad. |
| M11 Platform quality and UX | 7 | Pagination, allowed sort, empty/error states, permission-filtered shell, responsive layout, lazy routes, test coverage. No PWA, no automated accessibility gate, no API keys/webhooks; API_DESIGN §16 deviation table incomplete. |
| M12 Operations and release | 6 | CI, OpenAPI gate, health/metrics, backup/restore drill, runbooks. Spring Boot EOL, scheduler disabled by default, staging run unverified, PA-15 owner actions pending, release/roadmap/operations docs stale after V95. |

Overall: **~6.2 / 10** — broad functional coverage with strong backend fundamentals; release readiness depends on closing the P0 security/privacy set.

### 1.3 Gap counts

Total gaps: **70** (M1=6, M2=5, M3=5, M4=10, M5=4, M6=10, M7=3, M8=5, M9=4, M10=8, M11=5, M12=5).

| Class | Meaning | Count |
|---|---|---:|
| A | PRD gap (README required, missing/broken) | 16 |
| B | In-scope market gap | 48 |
| C | Outside PRD scope — roadmap option only | 4 |
| D | Scope drift already built — owner keep/remove | 2 |

| Severity | A | B | C | D | Total |
|---|---:|---:|---:|---:|---:|
| BLOCKER | 0 | 0 | 0 | 0 | 0 |
| CRITICAL | 0 | 0 | 0 | 0 | 0 |
| HIGH | 3 | 5 | 0 | 0 | 8 |
| MEDIUM | 8 | 25 | 3 | 1 | 37 |
| LOW | 5 | 18 | 1 | 1 | 25 |
| **Total** | **16** | **48** | **4** | **2** | **70** |

### 1.4 Top 10 actions

1. **GAP-M12-03 (PA-15):** owner rotates previously exposed credentials, moves `backups/*.dump` outside the project, deletes `tmp/` (owner action).
2. **GAP-M10-01/02/03/04/05:** DPDP baseline — privacy notice/consent, personal-data export package, erasure workflow, retention policy, breach procedure.
3. **GAP-M12-01:** upgrade Spring Boot to a supported line on a dedicated branch.
4. **GAP-M1-01 / GAP-M1-06 / GAP-M2-01:** add MFA, rate-limit all auth endpoints, close the suspended-tenant access-token window.
5. **GAP-M8-01:** complete workflow notifications for overtime, missing punch, shift assignment/rotation, leave encashment, and seed the missing templates.
6. **GAP-M4-07 / GAP-M4-08 / GAP-M6-09:** audit employee-document CRUD, enforce the status matrix on DELETE, fix legacy leave-reject stage guard.
7. **GAP-M4-01 / GAP-M4-02:** bulk employee CSV import and employee document file upload with expiry alerts.
8. **GAP-M9-01 / GAP-M9-02:** standard operational reports and CSV/Excel export.
9. **GAP-M6-01 / GAP-M6-06 / GAP-M6-05:** leave applicable employee categories, scheduled escalation job, approved-leave cancellation.
10. **GAP-M2-04 / GAP-M2-03 / GAP-M2-02:** tenant offboarding/data export, enforce advertised plan features, enable self-serve plan change.

### 1.5 Scope classification rule applied

- **A** — required by README (e.g., §12.5, §12.3, §9.3, §17.9, §18, §7.3) and missing or broken.
- **B** — standard for modern Indian SaaS HRMS and fits an existing PRD module, not explicitly required by README.
- **C** — excluded by README §1.3, §7.2, §8.3 or §24 (payroll/final settlement, biometrics/GPS/facial recognition, advanced BI/custom report builder, invoicing/payments). Listed as roadmap options; no implementation planned without owner approval and a PRD change.
- **D** — already built although README excludes or does not require it (bank accounts + statutory IDs per §7.2; job grades/cost centres/positions beyond the simple master list in §6.2). Owner must choose keep or remove; nothing is removed by this audit.

---

## 2. Baseline Results and Source Coverage

### 2.1 Baseline commands

| Check | Command | Result | Status | Log |
|---|---|---|---|---|
| Backend tests | `cd backend && mvn test` | `BUILD SUCCESS`; Tests run: **320**, Failures: 0, Errors: 0, Skipped: 0; 71 test classes reported; Total time 15:54 min | VERIFIED-TEST | `tmp/baseline-mvn.log` |
| Frontend typecheck | `cd frontend && npx tsc -b` | exit 0 | VERIFIED-TEST | `tmp/baseline-frontend.log` |
| Frontend lint | `npm run lint` | exit 0, 0 warnings, 0 errors | VERIFIED-TEST | `tmp/baseline-frontend.log` |
| Frontend unit tests | `npm test` | exit 0; 54 files, 248 tests passed | VERIFIED-TEST | `tmp/baseline-frontend.log` |
| Frontend build | `npm run build` | exit 0, production build succeeded | VERIFIED-TEST | `tmp/baseline-frontend.log` |
| OpenAPI contract | `bash scripts/check-openapi-contract.sh` | exit 0; `OpenAPI snapshot matches the committed contract.` (Testcontainers disposable DB; `docs/audit/openapi.json` unchanged) | VERIFIED-TEST | `tmp/baseline-openapi.log` |
| Playwright E2E | `cd frontend && npx playwright test` | **NOT RUN.** The configured local stack on 8080/5173 uses the persistent dev database (`polar-hrms-postgres`); no disposable stack was configured, and running the suite would write non-disposable data, which the ground rules forbid. | NOT VERIFIED | — |
| Local health (read-only) | HTTP check of existing local backend `:8080/actuator/health` and frontend `:5173` | both returned HTTP 200 earlier in this audit session | VERIFIED-RUNTIME (health only) | — |
| Data-mutating runtime probes | none performed | audit was read-only; all feature checks are code/test based | NOT VERIFIED | — |

### 2.2 Source coverage

All counts from `find`/`ls` on 2026-12-23. "Read" means the file was opened in full or read in targeted sections with `read_files`/`grep`. No full-tree line-by-line reading of every file was achieved; unread files are listed below.

| Area | Files found | Files read / opened | Not fully read |
|---|---:|---:|---|
| `backend/src/main/java` | 540 | ~101 | ~439: most DTOs (151 total, 8 opened), entities (83, 14), repositories (85, 3), mappers (7, 0), validation (5, 0), most services (102, 34), controllers (58, 26), exception (7, 2). All controller request mappings were enumerated by grep. |
| `backend/src/main/resources` | 102 | 34 | 67 Flyway migrations not opened (all 98 file names listed; 31 opened); 1 non-migration resource not read. |
| `backend/src/test/java` | 77 | ~22 | 55 tests not opened; all test class/method names used for evidence were located by grep. |
| `frontend/src` | 227 | ~72 | ~155 (pages 56, components/layouts 47, tests 54, api/types/services 13; most files inspected by grep/route list or selected reading, not full). |
| `frontend/e2e` | 15 | 4 | 11 specs not read. |
| `database` | 6 | 5 | 1 (`database/.env.example` not read; `.env` not opened per rules). |
| `scripts` | 4 | 4 | 0. |
| `.github` | 12 | 3 | 9 modernization hook/tooling files (not application code); read 2 workflows + dependabot. |
| Docs (README, CHANGELOG, RELEASE_CHECKLIST, docs md, old audit) | 20 | 8 full | 12 partial/search-only: `CHANGELOG.md` (head), `API_DESIGN.md` (headings, deviations, workflow endpoints), `ARCHITECTURE.md`, `DATABASE_DESIGN.md`, `DESIGN_SYSTEM.md`, `SECURITY.md` (headings + targeted), `OPERATIONS.md` (partial), `DEPLOYMENT.md` (headings only), `docs/audit/openapi.json` (not read), other large docs. |
| Unread test suite | Playwright E2E | not executed | 15 specs not run. |
| Disposable DB runtime | not provisioned | — | no runtime page/API walkthrough; no screenshots reviewed. |

Other audit artifacts found in `docs/assets/`: `demo-tenant-audit/*`, `tenant-admin-audit/*`, `org-chart/*` (screenshots, kept). No other dated audit/status/report files were found outside the four old reports, `docs/audit/openapi.json`, and these screenshot folders.

### 2.3 Baseline defects observed

None. All executed checks passed. Frontend build chunk sizes from prior records (vendor-react 218.23 kB) were not re-measured in this run beyond exit code 0.

---

## 3. Old-Report Closure Ledger

Old reports checked: `docs/audit/WORKFLOW_AUDIT.md`, `docs/audit/PROJECT_AUDIT.md`, `docs/audit/IMPLEMENTATION_PLAN.md`, `docs/audit/STABILIZATION_STATUS.md`.
Status values: `DONE`, `OPEN`, `PARTIAL`, `REGRESSED`, `NEEDS DECISION`, `NOT VERIFIED`.

### 3.1 WORKFLOW_AUDIT — 83 remediation rows

Old report claimed: 83 rows — 69 FIXED, 13 DEFERRED, 1 OBSERVATION. Every row below was re-checked. Non-DONE rows carry a new gap ID. `WF-AUTH-008` and `WF-TEAM-001` appear only as pre-work/design references, not remediation rows; recorded at the end.

| Old ID | Old status | New status | Evidence (current) | New gap |
|---|---|---|---|---|
| WF-AUTH-001 | FIXED | DONE | `AuthService.java:136,149,156,166,187,317,407,508,587,645,678`; V90; `AuthFlowIT` | — |
| WF-AUTH-002 | FIXED | DONE | `POST /auth/resend-verification`; `AuthService.java:561`; 60s cooldown; V90; `AuthFlowIT` | — |
| WF-AUTH-003 | FIXED | DONE | status transition/exit completion revoke login and refresh tokens (`EmployeeService`, `EmployeeExitService`) | — |
| WF-AUTH-004 | FIXED | DONE | `POST /auth/unlock` (`AuthController`), `AuthService.java:535-557`, V91, audited `AUTH_UNLOCKED` | — |
| WF-TENANT-001 | FIXED | PARTIAL | Refresh tokens revoked on suspend; access-token TTL window (15 min) unchanged (`docs/MASTER_DEVELOPMENT.md` limitation; JWT stateless validation) | GAP-M2-01 |
| WF-TENANT-002 | FIXED | DONE | Platform-scoped audit on suspend/activate; V27 flag fix verified (`PlatformTenantService`); `VERIFY-B1-01` | — |
| WF-TENANT-003 | FIXED | DONE | `TenantSubscriptionService.requireCapacity`; `EmployeeService.create`; `BranchService.create`; `409 PLAN_LIMIT_REACHED`; `OrgCoreHrIT` | — |
| WF-TENANT-004 | FIXED | DONE | `WorkflowNotifier` `TENANT_SUSPENDED`/`TENANT_ACTIVATED`; V85 templates | — |
| WF-TENANT-005 | DEFERRED | OPEN | No tenant delete/offboarding or tenant data export endpoint/UI (`grep` controllers, routes) | GAP-M2-04 |
| WF-TENANT-006 | FIXED | DONE | `verificationEmailStatus` in registration response; resend action on UI; `AuthFlowIT`, `EmailVerificationDisabledIT` | — |
| WF-TENANT-007 | FIXED | DONE | `GET /platform/tenants/{id}/status-history`; platform tenant UI History detail | — |
| WF-ORG-001 | FIXED | DONE | `OrgChartRefresher` after-commit `REQUIRES_NEW` refresh; failure logged (`OrgChartRefresher.java`) | — |
| WF-ORG-002 | FIXED | DONE | `TeamLeadLookup`, `TEAM_LEAD` approver type V88, team scopes; team-routing tests | — |
| WF-ORG-003 | FIXED | DONE | `GET /org/chart` scoped for non-tenant-wide callers (`OrgChartService`); 404 out-of-scope root | — |
| WF-ORG-004 | FIXED | DONE | Documented limitation in `docs/MASTER_DEVELOPMENT.md` (masters deactivate, never delete) | — |
| WF-ORG-005 | FIXED | DONE | Reference-data notice `frontend/src/modules/org/OrgStructurePage.tsx:187-188` | — |
| WF-EMP-001 | FIXED | DONE | `POST /employees/{id}/exit/complete`; `EmployeeExitService.java:167`; sets `TERMINATED`, revokes login, audits `EMPLOYEE_EXIT_COMPLETED` | — |
| WF-EMP-002 | FIXED | DONE | `EmployeeLifecycleService.applyEffects`; lifecycle tests (`Phase12OrgHrIT`/lifecycle ITs) | — |
| WF-EMP-003 | FIXED | PARTIAL | Login/refresh revocation done; future shift assignments/rotations are not auto-ended on termination (old fix note: "shift auto-end not included") | GAP-M7-03 |
| WF-EMP-004 | FIXED | DONE | V92 probation/confirmation dates; `EmployeeLifecycleService.probationReview`; `EmployeeDetailResponse`; frontend card; `Phase12OrgHrIT.probationDatesAreStoredOnEmployee` | — |
| WF-EMP-005 | FIXED | PARTIAL | DELETE still accepts ACTIVE employees and bypasses status matrix; `EmployeeController.java:138`; `EmployeeService.delete` has no status guard | GAP-M4-08 |
| WF-EMP-006 | FIXED | DONE | Exit initiate/complete, lifecycle, provisioning notifications via `WorkflowNotifier`; V85 templates | — |
| WF-EMP-007 | FIXED | DONE | `EmployeeUserAccountPanel.tsx:58` login-state hint; verified | — |
| WF-EMP-008 | FIXED | DONE | One open exit process guard in `EmployeeExitService`; duplicate guard verified | — |
| WF-EMP-009 | DEFERRED | NEEDS DECISION | Final settlement/payroll is checklist-only; payroll excluded by README §1.3 | GAP-M4-09 |
| WF-SHIFT-001 | FIXED | DONE | V86 consent state/history, accept/decline endpoints, audit, notifications; `ShiftSwapConsentIT` | — |
| WF-SHIFT-002 | FIXED | DONE | Requester-as-reviewer/self-review block covered by V86 flow and `ShiftSwapConsentIT`/swap guards | — |
| WF-SHIFT-003 | FIXED | DONE | `EmployeeShiftLookup` swap-aware current shift; `ShiftAssignmentIT`, `ShiftVisibilityIT` | — |
| WF-SHIFT-004 | FIXED | DONE | Both-way overlap rejection `409 SHIFT_ASSIGNMENT_OVERLAP` (`ShiftAssignmentService`/`ShiftRotationService`) | — |
| WF-SHIFT-005 | FIXED | DONE | `ShiftRotationService.end()` audits `SHIFT_ROTATION_ENDED` | — |
| WF-SHIFT-006 | FIXED | DONE | Swap notice uses tenant timezone day (`ShiftSwapService`) | — |
| WF-SHIFT-007 | FIXED | PARTIAL | Swap notifications exist; shift assignment/end and rotation events still emit nothing; `SHIFT_ASSIGNED` template seeded unused | GAP-M8-01 |
| WF-SHIFT-008 | DEFERRED | OPEN | Single shift per assignment/day; no split-shift model (`V14`–`V16`, `ShiftAssignmentService`) | GAP-M7-02 |
| WF-SHIFT-009 | FIXED | DONE | Review scope is permission-based (`SHIFT_ASSIGNMENT_WRITE`) | — |
| WF-ATT-001 | FIXED | DONE | Regularization self-review block + object scope (`AttendanceAccessGuard`, regularization service) | — |
| WF-ATT-002 | FIXED | DONE | Regularization create/cancel audit events | — |
| WF-ATT-003 | FIXED | DONE | Overtime self-review block `403 ATTENDANCE_SELF_REVIEW_FORBIDDEN`; review scope (`OvertimeService`) | — |
| WF-ATT-004 | FIXED | DONE | Missing-punch resolve requires an APPROVED regularization for same employee/date; `REGULARIZATION_NOT_APPROVED` (`MissingPunchService.java:88-115`) | — |
| WF-ATT-005 | FIXED | PARTIAL | Regularization notifications exist; overtime and missing-punch events emit nothing (`OvertimeService`, `MissingPunchService` have no `WorkflowNotifier`) | GAP-M8-01 |
| WF-ATT-006 | FIXED | DONE | Decision documented: punch history is in append-only `att_record_history`; `docs/API_DESIGN.md:1119`; audit covers corrections | — |
| WF-ATT-007 | FIXED | DONE | Dead regularization template soft-deleted in V87 | — |
| WF-ATT-008 | OBSERVATION | DONE | Partial unique index `uq_att_regularization_requests_pending` exists `V18__create_attendance_workflow.sql:103`; no code defect found; duplicate runtime rows not reproduced | — |
| WF-ATT-009 | DEFERRED | OPEN | One attendance session per day; auto-absent scheduler disabled by default (D-64) | GAP-M5-03; GAP-M12-02 |
| WF-LEAVE-001 | FIXED | DONE | Leave notifications via `WorkflowNotifier`; templates V85 | — |
| WF-LEAVE-002 | FIXED | DONE | `/dashboard/notifications` page + header bell; `NotificationsPage` route; tests | — |
| WF-LEAVE-003 | FIXED | DONE | `TEAM_LEAD` approver type V88; unassigned first stage skipped; `TeamLeadLookup` | — |
| WF-LEAVE-004 | FIXED | DONE | Workflow versioning; in-flight pinned; `workflowVersion`; `LeaveWorkflowVersioningIT` | — |
| WF-LEAVE-005 | DEFERRED | OPEN | Escalation runs lazily only on view/act; no scheduled job | GAP-M6-06 |
| WF-LEAVE-006 | FIXED | PARTIAL | Workflow-pinned requests covered; legacy request without `workflow_id` with inactive/removed leave type gets `policy == null` → empty stages → reject stage check skipped (`LeaveRequestService.workflowStagesFor` ~594-616; `reject` ~450-476) | GAP-M6-09 |
| WF-LEAVE-007 | FIXED | DONE | Dead templates soft-deleted V87 | — |
| WF-LEAVE-008 | FIXED | DONE | Docs updated (`docs/API_DESIGN.md` leave workflow sections) | — |
| WF-LEAVE-009 | DEFERRED | OPEN | Encashment create permission is admin-only; no split staff-create/admin-approve | GAP-M6-07 |
| WF-LEAVE-010 | FIXED | DONE | Encashment uses tenant-local date (`LeaveEncashmentService`) | — |
| WF-LEAVE-011 | DEFERRED | OPEN | No cancellation/reversal path for APPROVED leave (`LeaveRequestService` cancel only PENDING) | GAP-M6-05 |
| WF-LEAVE-012 | FIXED | DONE | V83 grants `LEAVE_REQUEST_OVERRIDE` only to `TENANT_ADMIN`/`HR_ADMIN` | — |
| WF-DASH-001 | FIXED | DONE | Live notification bell unread count + panel; V85 inbox; `NotificationsPage` | — |
| WF-DASH-002 | FIXED | DONE | Manager pending count is stage-aware (`DashboardService` + tests) | — |
| WF-DASH-003 | FIXED | DONE | Admin KPI label corrected; dashboard tests | — |
| WF-DASH-004 | FIXED | DONE | Dashboard work queues / probation-due count (`DashboardService`; frontend tests) | — |
| WF-DASH-005 | FIXED | DONE | Live counts; no caching layer | — |
| WF-DASH-006 | FIXED | DONE | `MANAGER` has `ATTENDANCE_REGULARIZATION_REVIEW` (`V19` line 167); nav regression test `DashboardLayout.test.tsx:126` | — |
| WF-AUDIT-001 | FIXED | DONE | Platform catalogue/auth/regularization audit coverage (V90/V93 + services); tests | — |
| WF-AUDIT-002 | FIXED | DONE | Platform audit populated (V27 flag; `PlatformTenantService` suspend/activate) | — |
| WF-AUDIT-003 | FIXED | DONE | Audit sanitization and append-only enforced (DB trigger + service) | — |
| WF-AUDIT-004 | DEFERRED | NEEDS DECISION | Audit retention default 365 days (`AuditRetentionProperties`); product/legal decision | GAP-M10-07 |
| WF-AUDIT-005 | FIXED | PARTIAL | API CSV export exists; audit UI has no export/download control (`AuditLogPage.tsx` has no export handler) | GAP-M10-06 |
| WF-SCHED-001 | DEFERRED | OPEN | `SCHEDULER_ENABLED=false` default (D-64); scheduled jobs do not run in default deployment | GAP-M12-02 |
| WF-SCHED-002 | FIXED | DONE | V89 partial unique RUNNING index; `409 JOB_ALREADY_RUNNING`; scheduled SKIPPED; scheduler tests | — |
| WF-SCHED-003 | FIXED | DONE | Job metadata + health covers all 7 jobs (`ScheduledJobsHealthIndicator`; `SchedulerJobCatalog`) | — |
| WF-SCHED-004 | DEFERRED | OPEN | No scheduler job for leave escalation/due-date processing | GAP-M6-06 |
| WF-SCHED-005 | DEFERRED | OPEN | Destructive `AUDIT_RETENTION` manual trigger shares `SCHEDULER_JOB_RUN` with non-destructive jobs (`SchedulerController` permission check) | GAP-M10-08 |
| WF-NOTIF-001 | FIXED | PARTIAL | Core workflows notify; overtime, missing punch, shift assignment/rotation, leave encashment have no emitter (`grep WorkflowNotifier` = 8 services) | GAP-M8-01 |
| WF-NOTIF-002 | FIXED | DONE | Inbox + outbox + unread endpoints; V85; `NotificationInboxService`, `NotificationsPage` | — |
| WF-NOTIF-003 | FIXED | DONE | Outbox retry job V94 + job handler; failure retested | — |
| WF-NOTIF-004 | FIXED | DONE | Email/in-app channel delivery verified in `WorkflowNotifier`/outbox | — |
| WF-NOTIF-005 | FIXED | DONE | Unused channels/templates removed V95 | — |
| WF-NOTIF-006 | FIXED | DONE | Notification permission/role targeting aligned with role-based recipients (`NOTIFICATION_READ` granted to all standard tenant roles V85) | — |
| WF-SHELL-001 | FIXED | DONE | Header notification bell live unread count, focus-managed panel | — |
| WF-SHELL-002 | FIXED | DONE | `ApprovalTimeline` component used in approval views; test coverage | — |
| WF-SHELL-003 | FIXED | DONE | Row-scoped predicates; leave `canReview`; swap row-scoped actions; regularization row predicate (Batch 5 continuation) | — |
| WF-SHELL-004 | DEFERRED | OPEN | Header search finds pages and employees only; no request/approval search (`HeaderSearch`/global search hook) | GAP-M8-05 |
| WF-SHELL-005 | FIXED | DONE | Approval action label clarity verified in UI tests | — |
| WF-SHELL-006 | DEFERRED | OPEN | No tenant-wide noticeboard/announcements module (`routes/index.tsx`; no backend table/endpoint) | GAP-M8-04 |

Notes: `WF-AUTH-008` (no finding; pre-work note that resend cooldown and login attempts use separate stores) — DONE/closed, no gap. `WF-TEAM-001` (design section for Batch 4 team routing; implemented via WF-ORG-002/003 and WF-LEAVE-003) — DONE, no gap.

Ledger tally for WORKFLOW_AUDIT: 83 rows = **62 DONE** (including the WF-ATT-008 observation closed as DONE) + **8 PARTIAL** + **2 NEEDS DECISION** + **11 OPEN**; 0 REGRESSED; 0 NOT VERIFIED. Exact lists and the mapping of all 21 non-DONE rows to gap IDs are in §3.5.

### 3.2 PROJECT_AUDIT — PA-01 to PA-24

| Old ID | Finding (short) | New status | Evidence | New gap |
|---|---|---|---|---|
| PA-01 | Committed platform-admin credential | DONE | V82 disables row; bootstrap syncs from env; `AuthFlowIT.committedPlatformAdminCredentialIsDisabled` | — |
| PA-02 | Demo seeding opt-in / password from env | DONE | opt-in default; `DEMO_ADMIN_PASSWORD`; `DemoSeedDefaultsTest`, `DemoTenantSeederTest` | — |
| PA-03 | Rate-limit key trusted proxy | DONE | socket peer + rightmost untrusted hop; `RateLimitFilterTest` | — |
| PA-04 | Frontend bootstrap tests | DONE | `AuthContext.test.tsx`; 54 files/248 tests passed in baseline | — |
| PA-05 | CI triggers disabled | DONE | `.github/workflows/ci.yml` PR/push triggers | — |
| PA-06 | Company expected attendance days | DONE | working calendar/holidays/joining dates; `AttendanceHrIT` | — |
| PA-07 | Demo seeder preserved attendance | DONE | insert-only seeding; `DemoReseedIT` | — |
| PA-08 | Leave reject stage guard | DONE | `Phase13WorkflowIT.lineManagerCannotRejectAtHrStage` | — |
| PA-09 | Explicit override permission | DONE | V83 `LEAVE_REQUEST_OVERRIDE`; `Phase13WorkflowIT` | — |
| PA-10 | Partial regularization conflict | DONE | reject with field error; `AttendanceRegularizationIT` | — |
| PA-11 | Upcoming leave separate field | DONE | `upcomingLeaveDays`; `LeaveApprovalIT`; `MyAttendancePage.test.tsx` | — |
| PA-12 | Team lead as member | DONE | `TeamService.create`; `Phase12OrgHrIT` | — |
| PA-13 | Spring Boot 3.4.2 OSS EOL | OPEN | `backend/pom.xml:17` spring-boot 3.4.2; 4.1/4.2 supported | GAP-M12-01 |
| PA-14 | Specification drift | DONE | README roadmap note + docs alignment; new post-V95 doc drift recorded separately as GAP-M12-05/GAP-M11-05 | — |
| PA-15 | Secret rotation, dumps, `tmp/` | OPEN | `tmp/`, `backups/*.dump`, `frontend/test-results/.last-run.json` exist on disk (gitignored; tracked tree clean) | GAP-M12-03 |
| PA-16 | Vendor chunk split | DONE | chunk split; largest 218.23 kB (prior recorded build; current build exit 0) | — |
| PA-17 | Leave date picker holidays/week-offs | DONE | `LeaveDatePicker.test.tsx`; `MyLeavePage.test.tsx` | — |
| PA-18 | Duplicate email pre-check | DONE | `beforeMigrate.sql`; `DuplicateEmailUpgradeIT`; OPERATIONS runbook | — |
| PA-19 | Working-day tests date-safe | DONE | baseline backend tests pass on 2026-12-23 | — |
| PA-20 | Demo seeding audit in tenant tx | DONE | `DemoTenantBaselineProvisioner` transactional audit; `DemoReseedIT` | — |
| PA-21 | Persona journey Manager | DONE | Playwright spec present; not re-run in this audit | — |
| PA-22 | Persona journey HR Admin | DONE | Playwright spec present; not re-run in this audit | — |
| PA-23 | Persona journey Employee / locator | DONE | `TC-P15-01` locator in `phase15-tenant-settings.spec.ts`; not re-run | — |
| PA-24 | Demo pending leave year-end | DONE | `DemoTenantBaselineProvisioner` year-safe dates; `DemoReseedIT` (prior pass) | — |

### 3.3 TA-01 to TA-25 (tenant-admin audit close-out) and other old IDs

All TA rows were reported Fixed in PROJECT_AUDIT and were spot-checked against current code/tests; none has an open residual.

| Old ID | Finding (short) | New status | Evidence |
|---|---|---|---|
| TA-01 | Admin approval of manager stage | DONE | PA-08/PA-09; `Phase13WorkflowIT` |
| TA-02 | Partial regularization | DONE | PA-10; `AttendanceRegularizationIT` |
| TA-03 | Branch delete guard | DONE | `IN_USE_BY_EMPLOYEES` guard (`BranchService`) |
| TA-04 | Shift on manual entry | DONE | manual attendance entry resolves shift (`AttendanceRecordService`) |
| TA-05 | Summary window and leave | DONE | PA-06/PA-11 |
| TA-06 | Review remarks persisted | DONE | approval/regularization review remarks persisted |
| TA-07 | Pending leave seed | DONE | demo baseline 3 pending stories |
| TA-08 | Attendance seed | DONE | PA-07 insert-only seeding |
| TA-09 | Holiday seed | DONE | fixed 2026–2027 dates (`DemoTenantBaselineProvisioner`) |
| TA-10 | Joining-date order | DONE | employee create validation |
| TA-11 | Demographics | DONE | demo seed fields |
| TA-12 | Unique admin email | DONE | V79; `409 TENANT_EMAIL_TAKEN` |
| TA-13 | Email verification enforced | DONE | prod forced (SEC-005); PA-22 |
| TA-14 | Attendance and Leave profile tabs | DONE | employee profile tabs present |
| TA-15 | Holiday calendar | DONE | PA-17 date picker |
| TA-16 | Company summary | DONE | PA-06 |
| TA-17 | Audit actor names | DONE | audit API resolves actor display |
| TA-18 | Raw UUID in account panel | DONE | `EmployeeUserAccountPanel.tsx` |
| TA-19 | Onboarding checklist | DONE | dashboard setup checklist |
| TA-20 | Seed audit noise | DONE | PA-20 baseline audit |
| TA-21 | Approval stage shown | DONE | approval stage/step display |
| TA-22 | Org navigation naming | DONE | nav labels |
| TA-23 | Bootstrap 401 | DONE | PA-04 |
| TA-24 | Policy category cleared on PUT | DONE | policy update preserves category |
| TA-25 | Entitlement hint | DONE | leave policy UI hint |
| VERIFY-B1-01 | Batch 1 regression (platform audit RLS flag, V85 head) | DONE | fixed `35d9bf4`; auth tests green in baseline |
| VERIFY-B1-02 | V84→V85 upgrade smoke | DONE (PASS) | migration/tests present |
| VERIFY-B2-01 | Batch 2 verification record | DONE (PASS) | recorded in old report; baseline green |
| VERIFY-B3-02 | V86 legacy swap backfill | DONE | V86 backfill; `ShiftSwapConsentIT` |
| DOC-B1-01 | Notifications section in API_DESIGN | DONE (PASS) | `docs/API_DESIGN.md` workflow endpoints section |
| GAP-01-FE | Notification bell + inbox UI | DONE | `NotificationsPage`; header bell; tests |
| SEC-005 | Prod profile assertion | DONE | startup profile assertion in config |
| DB-004 | RUNNING row + trigger audit same tx | DONE | `SchedulerController`/`SchedulerService`; tests |
| FE-007 | Allowed sort allow-list | DONE | `AllowedSort` + API_DESIGN sorting section |
| TC-P15-01 | Tenant notification override E2E | NOT VERIFIED (present, not run) | spec `phase15-tenant-settings.spec.ts` exists; Playwright not run |

### 3.4 IMPLEMENTATION_PLAN / STABILIZATION_STATUS items

| Old item | New status | Evidence | New gap |
|---|---|---|---|
| S0 gate baseline / date-safe tests (PA-04, PA-19) | DONE | baseline green 2026-12-23 | — |
| S1 credential removal/bootstrap (PA-01), demo opt-in (PA-02), trusted proxy (PA-03), leave reject/override (PA-08, PA-09) | DONE | V82/V83; tests | — |
| S2 attendance/leave/demo correctness (PA-06, PA-07, PA-10, PA-11, PA-12, PA-18, PA-20, PA-24) | DONE | tests + code | — |
| S3 personas, overnight/month-end, backup verification (PA-21–PA-23) | DONE (local); Playwright not re-run | specs/scripts present | — |
| S3 "staging scheduler run with `SCHEDULER_ENABLED=true`" | NOT VERIFIED | no staging environment | GAP-M12-04 |
| S3 "new stabilization screenshots not manually reviewed" | NOT VERIFIED (not a code gap) | see §8 | — |
| S4 docs, chunks, date picker (PA-14, PA-16, PA-17) | DONE | baseline build; docs | — |
| Decisions needed #1 PA-10, #2 PA-11 | DONE (answered/implemented) | code/tests | — |
| Decisions needed #3 PA-13 | NEEDS DECISION | `pom.xml:17` | GAP-M12-01 |
| Decisions needed #4 PA-15 | NEEDS DECISION | files on disk | GAP-M12-03 |
| Old V85 migration comment referencing deleted `WORKFLOW_AUDIT.md` | Historical reference; not edited per rule | `V85...sql:2` | — |
| CHANGELOG historical references to old reports | Historical; not edited | `CHANGELOG.md:104,302` | — |

### 3.5 Closure tally and cleanup gate

- WORKFLOW_AUDIT 83 rows: **62 DONE** (including the WF-ATT-008 observation, closed as DONE), **8 PARTIAL** (WF-TENANT-001, WF-EMP-003, WF-EMP-005, WF-SHIFT-007, WF-ATT-005, WF-LEAVE-006, WF-AUDIT-005, WF-NOTIF-001), **2 NEEDS DECISION** (WF-EMP-009, WF-AUDIT-004), **11 OPEN** (WF-TENANT-005, WF-SHIFT-008, WF-ATT-009, WF-LEAVE-005, WF-LEAVE-009, WF-LEAVE-011, WF-SCHED-001, WF-SCHED-004, WF-SCHED-005, WF-SHELL-004, WF-SHELL-006), **0 REGRESSED**, **0 NOT VERIFIED**. 62 + 8 + 2 + 11 = 83. All 21 non-DONE rows carry a gap ID in the mapping below.
- PROJECT_AUDIT 24 PA rows: 22 DONE, 2 OPEN (PA-13 → GAP-M12-01, PA-15 → GAP-M12-03).
- TA-01..TA-25: all DONE. Other IDs: VERIFY-B*/DOC-B1-01/GAP-01-FE/SEC-005/DB-004/FE-007 DONE; TC-P15-01 NOT VERIFIED (not a gap, E2E not run).
- STABILIZATION_STATUS/IMPLEMENTATION_PLAN: S0–S4 DONE; staging scheduler run → GAP-M12-04; PA-13/PA-15 carried.
- Gate check: every old ID is in this ledger; every non-DONE item has a new gap ID; counts match the new-gap mapping (see §6). Old reports may be deleted only after this section exists.

#### Old-ID → new-gap mapping

| New gap | Old IDs carried |
|---|---|
| GAP-M2-01 | WF-TENANT-001 (PARTIAL) |
| GAP-M2-04 | WF-TENANT-005 |
| GAP-M4-08 | WF-EMP-005 (PARTIAL) |
| GAP-M4-09 | WF-EMP-009 |
| GAP-M6-05 | WF-LEAVE-011 |
| GAP-M6-06 | WF-LEAVE-005, WF-SCHED-004 |
| GAP-M6-07 | WF-LEAVE-009 |
| GAP-M6-09 | WF-LEAVE-006 (PARTIAL) |
| GAP-M7-02 | WF-SHIFT-008 |
| GAP-M7-03 | WF-EMP-003 (PARTIAL) |
| GAP-M8-01 | WF-NOTIF-001 (PARTIAL), WF-ATT-005 (PARTIAL), WF-SHIFT-007 (PARTIAL) |
| GAP-M8-04 | WF-SHELL-006 |
| GAP-M8-05 | WF-SHELL-004 |
| GAP-M5-03 | WF-ATT-009 |
| GAP-M10-06 | WF-AUDIT-005 (PARTIAL) |
| GAP-M10-07 | WF-AUDIT-004 |
| GAP-M10-08 | WF-SCHED-005 |
| GAP-M12-01 | PA-13 |
| GAP-M12-02 | WF-SCHED-001 (and part of WF-ATT-009) |
| GAP-M12-03 | PA-15 |
| GAP-M12-04 | S3 staging scheduler run |

All 21 non-DONE WF rows, 2 PA rows, and the staging item map to at least one gap ID. No old item was dropped.

---

## 4. Module Sections (M1–M12)

### M1 — Auth, session, RBAC

**Current behaviour.** Email/password login (BCrypt), HS256 15-minute access token, 7-day rotating refresh cookie (`HttpOnly; SameSite=Strict; Path=/api/v1/auth`), refresh theft revocation, email-keyed lockout (5 failures/15 min → 30 min, 423), email verification 24 h, reset 60 min, resend verification with cooldown, admin unlock, logout, auth audit events (V90), email-verification dev/prod toggle (prod forces on). Roles: PLATFORM_ADMIN, TENANT_ADMIN, HR_ADMIN, MANAGER, EMPLOYEE; permissions enforced by backend method checks; read-only `GET /tenant/roles` and `/tenant/roles/{roleCode}/permissions` (Phase 16). Tenant users have one active session chain (rotation); no password change for own account.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §5.1 email/password, hashing, JWT, refresh rotation, logout/revocation, verification, reset, failure handling, activation/suspension | MET | `AuthService`; V7/V8; `AuthFlowIT` |
| §5.3 roles/permissions; backend checks not hidden buttons | MET | permission checks in controllers/services; `TenantHeaderRejectionFilterTest`; role matrix tests |
| §17.9 rate limiting for authentication endpoints | PARTIAL | `RateLimitFilter.java:42-45` covers only login/forgot/register |
| §17.12 secure session management | PARTIAL | No session/device list or revoke-other-sessions control |
| §18 user created / role or permission changed audited | PARTIAL | User lifecycle + auth audited; no custom role/permission write path exists |
| §12.5 access restrictions | MET | RLS forced; runtime role `NOBYPASSRLS`; route guards |

**Findings**

**GAP-M1-01 | class B | HIGH | old ID: —**
- Current: No TOTP/MFA or step-up verification anywhere (`grep -riE "totp|mfa|multi-factor" backend/src/main frontend/src` returns no implementation; `AuthService.login` is single-factor).
- Expected: Optional TOTP/enrolment + recovery codes for tenant admins/HR and platform admins; challenge after password; audited; recovery via admin reset. Standard in Keka/greytHR/Zoho People/Darwinbox (`from general knowledge, unverified`).
- Impact: Account takeover of privileged tenant/platform accounts; enterprise security questionnaires fail.
- Fix: Backend — TOTP secret table (envelope-encrypted with existing DEK scheme) + verification service + login challenge token + enrol/verify/disable endpoints in `auth`; enforce permission `MFA_MANAGE`. DB — new migration for `auth_mfa_credentials`/recovery codes with RLS. API — `/auth/mfa/enroll`, `/auth/mfa/verify`, `/auth/mfa/disable`, login response `mfaRequired`; OpenAPI snapshot update. UI — security settings page with QR/secret, recovery codes, login challenge step. Permissions — own credential only; admin reset needs `TENANT_USER_MANAGE`. Audit/notification — `AUTH_MFA_ENROLLED/VERIFIED/DISABLED/RESET`; email notice on change.
- Tests: `MfaLoginIT` (enrol → challenge → verify → refresh; wrong code lockout; recovery code single-use; cross-tenant reset denied); `AuthFlowIT` regression; `SecuritySettingsPage.test.tsx`.
- Accept: MFA can be enabled per user; login without valid second factor returns no tokens; all changes audited; OpenAPI matches.
- Effort: L. Dependencies: none (needs envelope-encryption helper reuse).

**GAP-M1-02 | class B | MEDIUM | old ID: —**
- Current: Only local email/password authentication; no OAuth2/OIDC/SAML endpoints (`grep -riE "oauth2|saml|openid" backend/src/main` returns none).
- Expected: OIDC SSO (Google/Microsoft) and optionally SAML for enterprise tenants, domain-based discovery, JIT user linking by verified email, break-glass local admin. Standard market capability (`from general knowledge, unverified`).
- Impact: Larger Indian SMBs/enterprises using Google Workspace/Microsoft 365 cannot enforce SSO; onboarding friction.
- Fix: Backend — Spring Security OAuth2 client configuration per tenant (`org`/`auth`), provider config table, callback handler that maps verified email to an existing active tenant user and issues the normal refresh cookie. DB — new migration `auth_identity_providers` + `auth_user_identities` RLS. API — `/auth/sso/providers`, `/auth/sso/{provider}/start|callback`, admin CRUD for providers. UI — login page "Sign in with …" and tenant settings SSO panel. Permissions — `TENANT_SETTINGS_MANAGE` for provider config. Audit/notification — `AUTH_SSO_CONFIGURED`, `AUTH_LOGIN_SUCCESS` with method metadata.
- Tests: `SsoLoginIT` (new user JIT, existing user link, unverified email rejected, provider disabled, cross-tenant state parameter rejection); `SecuritySettingsPage.test.tsx`.
- Accept: Configured provider signs a tenant user in and issues standard tokens; no auto-provisioning across tenants.
- Effort: XL. Dependencies: none; coordinate with M1-01/M1-05.

**GAP-M1-03 | class B | MEDIUM | old ID: —**
- Current: No endpoint to change the signed-in user's own password; `AuthService` only resets via emailed token or sets password on verification (`grep change-password` finds none; `AuthController` has no change-password mapping).
- Expected: Authenticated `POST /auth/change-password` requiring current password, new-password policy, revoking other refresh sessions, auditing, and notifying by email. Standard market capability.
- Impact: Users must use forgot-password email flow to rotate a known password; shared-device risk; poor UX.
- Fix: Backend — `AuthService.changeOwnPassword` (verify current hash, enforce 12–72 char policy, rotate refresh family, revoke other refresh tokens). DB — none. API — `POST /api/v1/auth/change-password` in `AuthController`, docs + OpenAPI snapshot. UI — account menu/My Profile change-password dialog. Permissions — authenticated tenant user (self only); platform admin excluded or separate flow. Audit/notification — `AUTH_PASSWORD_CHANGED`; email notice.
- Tests: `AuthFlowIT.changeOwnPasswordRevokesOtherSessionsAndAudits` (wrong current password 400, policy violation 400, old refresh cookie rejected); `ChangePasswordDialog.test.tsx`.
- Accept: User can change password while signed in; other sessions revoked; audit row written.
- Effort: S. Dependencies: none.

**GAP-M1-04 | class B | LOW | old ID: —**
- Current: No session/device list or "sign out everywhere"; only logout of the current refresh family (`AuthController.logout`; refresh token table stores hashes but no list endpoint).
- Expected: List active sessions (device/user-agent/IP/last-used) with individual revoke and revoke-all. Common in modern SaaS HRMS.
- Impact: Users cannot audit or cut off a lost device session beyond password reset.
- Fix: Backend — query refresh-token families for the current user; revoke one/all. DB — none if `auth_refresh_tokens` has family/created metadata (else add columns via migration). API — `GET /auth/sessions`, `DELETE /auth/sessions/{id}`, `POST /auth/sessions/revoke-all`. UI — My Profile security section. Permissions — self only. Audit/notification — `AUTH_SESSION_REVOKED`.
- Tests: `AuthSessionsIT` (list only own tenant/user sessions; revoke one leaves current alive; revoke-all kills others; cross-tenant denied); `MyProfilePage.test.tsx`.
- Accept: User sees own sessions and can revoke them; revoked refresh fails with 401.
- Effort: M. Dependencies: M1-03 (same UI surface).

**GAP-M1-05 | class B | LOW | old ID: —**
- Current: Roles and permissions are seeded; `GET /tenant/roles` and `GET /tenant/roles/{roleCode}/permissions` are read-only (`TenantRoleController`; Phase 16). No create/update role, grant/revoke permission, or assign role to user endpoints/UI (grep controllers).
- Expected: Tenant-defined custom roles with permission selection, and user role assignment (promote/demote), guarded against privilege escalation. Standard for mid-market HRMS.
- Impact: Tenants cannot model e.g. a read-only auditor or payroll-interface role; they must reuse fixed roles.
- Fix: Backend — role/permission write service with system-role protection, privilege ceiling (cannot grant permissions the actor lacks), optimistic locking; role assignment on tenant users. DB — `iam_roles`/`iam_role_permissions` already exist; new migration only if audit/version columns needed. API — `POST/PUT /tenant/roles`, `PUT /tenant/roles/{id}/permissions`, `PUT /tenant/users/{id}/role`. UI — `/dashboard/settings/roles` edit mode + drawer checkboxes; user list role assignment. Permissions — `TENANT_SETTINGS_MANAGE` plus escalation guard. Audit/notification — `ROLE_CREATED/UPDATED`, `ROLE_PERMISSIONS_UPDATED`, `USER_ROLE_CHANGED` (README §18).
- Tests: `TenantRoleAdminIT` (create custom role, assign, permission enforcement on a protected endpoint, cannot grant beyond own permission set, system role immutable, cross-tenant role id 404); `RolesPage.test.tsx`.
- Accept: Custom role created, assigned and enforced by backend; escalation blocked; all changes audited.
- Effort: L. Dependencies: README §18 audit action allow-list extension (migration).

**GAP-M1-06 | class A | MEDIUM | old ID: —**
- Current: `RateLimitFilter.java:42-45` limits only `POST /api/v1/auth/login` (10/min), `/forgot-password` (5/5 min), `/register` (3/h). `verify-email`, `reset-password`, `resend-verification`, `unlock`, `refresh` and change-password are unthrottled (only per-address lockout/resend cooldown apply).
- Expected: README §17.9 — rate limiting on authentication endpoints; sensible per-IP and per-identifier limits on all credential/token-issuing POSTs, with 429 envelope and `Retry-After`.
- Impact: Token/OTP guessing, email-bombing and resource abuse against reset/verify/resend endpoints; auth endpoints remain an easy DoS surface.
- Fix: Backend — extend `RateLimitFilter` LIMITS map (reset-password 5/15 min, verify-email 10/min, resend-verification 2/5 min per address + IP, unlock 10/min, refresh 60/min); use existing trusted-proxy client IP logic. DB — none. API — 429 error envelope documented in `API_DESIGN.md` and OpenAPI. UI — show 429 message with retry hint on auth forms. Permissions — public endpoints. Audit/notification — optional `AUTH_RATE_LIMITED` for repeated hits (no PII).
- Tests: `RateLimitFilterTest` cases per new path; `AuthFlowIT` 429 on reset/resend burst; frontend auth form test for 429 copy.
- Accept: Every auth POST path has a limit and returns 429 after threshold; existing login/forgot/register behaviour unchanged.
- Effort: S. Dependencies: none.

**Working well:** refresh rotation + theft revocation, lockout/unlock/resend flows, auth audit coverage, backend permission gates, tenant RLS and dev/prod verification toggle.

---

### M2 — Tenant, platform, billing

**Current behaviour.** Tenant registration provisions tenant + admin employee + trial subscription in one transaction; platform admin manages tenant list/status/suspend/activate/status-history; tenant subscription/usage APIs (`GET /tenant/subscription`, `/tenant/usage`, platform catalogue); plan limits enforced for employees and branches (`PLAN_LIMIT_REACHED`); suspend revokes refresh tokens, writes tenant + platform audit and notifies tenant admins. No plan change/upgrade mutation, no plan capability enforcement, no tenant deletion/export, no invoicing.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §4.1 tenant architecture + §4.2 isolation rules | MET | schemas/RLS; `TenantIsolationSweepIT` |
| §4.3 registration | MET | `AuthController` register; `TenantRegistrationIT`; `verificationEmailStatus` |
| §4.4 platform administration (tenant lifecycle) | PARTIAL | list/suspend/activate/history exist; no delete/offboarding or data export |
| §17.11 audit logging tenant created/suspended | MET | V85/V27 platform audit; `PlatformTenantService` |
| §25 initial release (platform) | MET | registration, provisioning, platform dashboard |
| Plan catalogue/usage (Phase 11 implementation) | PARTIAL | limits for employees/branches enforced; `API_ACCESS`, `ADVANCED_REPORTS`, `API_CALLS_PER_MONTH` advertised but unenforced |

**Findings**

**GAP-M2-01 | class A | MEDIUM | old ID: WF-TENANT-001 (PARTIAL)**
- Current: Suspend revokes all refresh tokens and blocks login, but already-issued JWT access tokens stay valid until expiry (15 min) because every request only validates the JWT signature (`JwtAuthenticationFilter`; documented limitation in `docs/MASTER_DEVELOPMENT.md`).
- Expected: A suspended tenant's users lose access immediately (or within a few seconds), including in-flight access tokens; README §4.4 tenant lifecycle/suspension and §17.12 secure session management.
- Impact: A suspended/compromised tenant can continue calling APIs for up to 15 minutes after suspension.
- Fix: Backend — token version/revocation check on tenant-scoped requests (e.g., `tenant.session_epoch` compared with JWT claim, cached briefly; bump epoch on suspend and on password/role change). DB — new migration adding `session_epoch` to tenant/users (or a small revocation cache table). API — no endpoint change; 401 `TOKEN_REVOKED` envelope documented. UI — login/API client handles 401 by clearing session and showing suspended/expired message. Permissions — unchanged. Audit/notification — suspend audit already present; no new notification.
- Tests: `TenantSuspendIT.accessTokenIsRejectedImmediatelyAfterSuspend` (suspend → old access token 401 on tenant endpoint; other tenant unaffected); `AuthFlowIT` regression.
- Accept: After suspend, a previously valid access token gets 401 within one request; no cross-tenant impact.
- Effort: M. Dependencies: none.

**GAP-M2-02 | class B | MEDIUM | old ID: —**
- Current: No plan change/upgrade/downgrade/cancel endpoint for tenants or platform; `SubscriptionPage.tsx:164` has a disabled "Upgrade plan" button; subscription rows are created at registration and only read afterwards (`TenantSubscriptionService` has no mutation beyond provisioning/usage).
- Expected: Self-serve plan upgrade/downgrade with proration or effective-date rules, or a platform-admin plan assignment; usage vs limit display; payment provider handoff. Standard in SaaS HRMS billing (`from general knowledge, unverified`).
- Impact: Tenants cannot change plans without database edits; growth path is blocked; the UI advertises an action that does nothing.
- Fix: Backend — `TenantSubscriptionService.changePlan` with effective-date/proration policy, downgrade guard when live usage exceeds target limits, platform override endpoint; optional payment provider hosted checkout link. DB — new migration for subscription history/effective dates if absent. API — `POST /tenant/subscription/change` (or `PATCH`), platform `PATCH /platform/tenants/{id}/subscription`; OpenAPI + API_DESIGN. UI — enable plan cards, confirm dialog showing new limits, billing history table. Permissions — tenant `TENANT_SETTINGS_MANAGE` (owner) or platform admin; restrict downgrade appropriately. Audit/notification — `SUBSCRIPTION_PLAN_CHANGED`; notify tenant admins.
- Tests: `SubscriptionPlanChangeIT` (upgrade immediate, downgrade blocked over limit, tenant cannot change another tenant, platform override, audit row); `SubscriptionPage.test.tsx`.
- Accept: Owner can move to a higher plan and use new limits immediately; downgrade below usage returns 409 with reason; audited.
- Effort: L. Dependencies: owner decision on billing provider; M2-03.

**GAP-M2-03 | class B | MEDIUM | old ID: —**
- Current: `V36__create_sys_subscription_catalog.sql:100-150` seeds features `API_ACCESS`, `ADVANCED_REPORTS`, `API_CALLS_PER_MONTH`; `grep API_ACCESS|ADVANCED_REPORTS|API_CALLS_PER_MONTH` finds no backend/frontend enforcement — only `MAX_EMPLOYEES`/`MAX_BRANCHES` are checked (`TenantSubscriptionService.requireCapacity`).
- Expected: Plan entitlements should either be enforced (feature gates and API call metering returning upgrade errors) or not advertised in the catalogue/plan UI. Market standard: plan-feature gating.
- Impact: Tenants are sold capabilities that do not exist; pricing tiers are inaccurate; `usage` meters are misleading.
- Fix: Backend — central `PlanEntitlementService` checking feature flags per request/module; API call meter incremented by a filter and periodically flushed; `402/403 PLAN_FEATURE_NOT_AVAILABLE`/`429 API_CALL_QUOTA_EXCEEDED` errors. DB — migration for API call counter/meter (or reuse `tenant_usage` with batch updates). API — expose effective entitlements in `GET /tenant/subscription`; document errors. UI — plan comparison from live features; locked feature notices with upgrade hint; hide/disable disabled features consistently. Permissions — enforcement server-side only. Audit/notification — `PLAN_LIMIT_REACHED` audit existing; add notification at 80%/100% usage.
- Tests: `PlanEntitlementIT` (plan without feature gets 403, with feature allowed; API quota exceeded returns 429/402 and resets monthly; unlimited plan bypass); `SubscriptionPage.test.tsx`.
- Accept: Every advertised plan feature has an enforcement path or is removed from the catalogue; API call meter matches requests within tolerance.
- Effort: L. Dependencies: M2-02; M11-03 (API keys) if API_ACCESS is kept.

**GAP-M2-04 | class B | MEDIUM | old ID: WF-TENANT-005**
- Current: Platform tenant registry has no delete/close/archive action and no tenant data export package; `TenantController`/platform controllers expose list/status/subscription reads only. Tenants can be suspended indefinitely.
- Expected: Tenant offboarding: platform-initiated closure with grace period/archival, optional tenant self-export of core data (employees, attendance, leave, documents metadata) before deletion, and auditable hard-delete/anonymise procedure per retention/DPDP. Standard in SaaS HRMS (`from general knowledge, unverified`).
- Impact: No contractual exit path; data remains indefinitely; conflicts with README §12.5 retention/erasure expectations.
- Fix: Backend — platform `offboard` (close date, reason, schedule) and `export` job producing a signed/expiring archive of tenant data; tenant admin `POST /tenant/export`; deletion executed as a controlled purge job with backup/retention policy. DB — new migration for tenant lifecycle columns/offboarding requests and export jobs. API — `/platform/tenants/{id}/offboard`, `/platform/tenants/{id}/export`, `/tenant/export`; OpenAPI + API_DESIGN. UI — platform tenant Offboard/Export dialog + tenant Data export button on settings. Permissions — PLATFORM_ADMIN for platform actions; TENANT_ADMIN for own export. Audit/notification — `TENANT_OFFBOARD_SCHEDULED/COMPLETED`, `TENANT_EXPORT_REQUESTED/READY`; email link delivery (not inline PII).
- Tests: `TenantOffboardingIT` (schedule → grace → purge; suspended tenant blocked from login; export includes own tenant only, excludes other tenant rows; audit rows written); `PlatformTenantsPage.test.tsx`.
- Accept: Platform can schedule offboarding + export; tenant admin can export own data; deletion is audited and irreversible only after grace period.
- Effort: XL. Dependencies: owner decision (GAP-M2-04 option); M10-02 data export design; M10-04 retention.

**GAP-M2-05 | class C | MEDIUM | old ID: —**
- Current: No invoicing, payment collection, tax/GST invoice generation or payment gateway integration; plans have prices only in catalogue.
- Expected (market): Subscription billing with invoices/receipts (GST for India), payment retries/dunning. Excluded from 1.0 by README §1.3/§25.
- Impact: Cannot commercialise paid plans without manual billing.
- Fix: Roadmap option only — requires PRD change to README §1.3/§25 and owner approval; then integrate a billing provider (GST-compliant invoices), webhook reconciliation, billing history UI.
- Tests: n/a until approved (then provider webhook + invoice tests).
- Accept: n/a.
- Effort: XL. Dependencies: owner approval + PRD change.

**Working well:** tenant registration/provisioning transaction, forced RLS + cross-tenant sweep test, plan limits for employees/branches, suspend refresh revocation + dual audit + notifications, status history, platform-specific dashboards and role separation.

---

### M3 — Organization and settings

**Current behaviour.** Org profile (name, legal name, logo URL, contact, address, state/city/PIN/country geography ids, timezone, date format, financial year start, default working days) is editable under `/org/profile`; departments, designations, branches, work locations (with geography), divisions, teams/members, job grades, cost centres, positions exist; org chart endpoint/UI; platform global masters (geography, locale, code sets, HR masters) with import/broadcast; subscription usage/plan read; notification overrides; roles read-only. Holidays are per work location or global, not per branch/state calendar. No file uploads anywhere (`grep MultipartFile` returns none).

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §6.1 org profile fields incl. logo, state/city/PIN, timezone, date format, FY start, default working days | MET | `OrganizationProfile` entity/DTO; `OrgProfileController`; profile page |
| §6.2 simple master-data modules (departments, designations, reporting managers, employment types/statuses, branches/work locations) | MET | org controllers/services; migrations V9–V12, V41–V55 |
| §12.1 India defaults, mobile/PIN/state master | MET | V31–V40.1 masters; V13 mobile CHECK |
| §12.3 separate holiday configurations for branches | PARTIAL | `att_holidays.applicable_work_location_id` (`V17:83-130`); no branch/state-based holiday calendar |
| Scope discipline §6.2 "simple master-data modules; avoid complicated hierarchy engines" | PARTIAL | divisions/teams/grades/cost centres/positions added later (class D drift, GAP-M3-05) |

**Findings**

**GAP-M3-01 | class B | LOW | old ID: —**
- Current: Organization logo is a URL string only (`OrgProfileController` DTO; profile UI URL input); no upload/storage pipeline (`grep MultipartFile` = none).
- Expected: Logo image upload with size/type validation, storage abstraction (local/S3-compatible), and public/tenant-scoped serving URL. Standard SaaS setting.
- Impact: Admins must host images externally; broken URLs; inconsistent branding.
- Fix: Backend — file storage service (object storage adapter + local dev disk), image validation (MIME, ≤1–2 MB, dimensions), `POST /org/profile/logo`, remove/replace cleanup. DB — new migration for stored object metadata (or a generic `sys_files` table reused by M4-02/M4-03). API — upload endpoint returning `logoUrl`; OpenAPI + API_DESIGN. UI — logo uploader/preview in org profile. Permissions — `TENANT_SETTINGS_MANAGE`/`ORG_PROFILE_WRITE`. Audit/notification — `ORG_PROFILE_UPDATED` metadata includes logo asset id (no binary).
- Tests: `OrgProfileLogoIT` (PNG accepted, SVG/HTML rejected, >2MB rejected, cross-tenant fetch denied, replacement cleans old object); `OrgProfilePage.test.tsx`.
- Accept: Tenant admin uploads/replaces logo; served safely; invalid files rejected with field error.
- Effort: M. Dependencies: shared storage abstraction (do with M4-02).

**GAP-M3-02 | class B | MEDIUM | old ID: —**
- Current: One tenant = one organisation profile. No parent/group entity mapping multiple legal entities/companies under one account (`grep -riE "multi.?entity|holding company|legal entity" migrations frontend/src` = none; org tables all keyed by `tenant_id` only).
- Expected: For Indian groups with multiple establishments/companies: multiple legal entities under one tenant or tenant switching, with entity-scoped employees/branches and group roll-up. Standard in Darwinbox/Zoho People enterprise tiers (`from general knowledge, unverified`).
- Impact: Groups need separate tenants (separate logins/billing) and cannot see consolidated reports.
- Fix: Backend — add `org_legal_entities` and nullable `legal_entity_id` on org profile/employees/branches; scope filters; migration/backfill default entity. DB — new migration + RLS. API — CRUD + entity selector in org profile/employees; OpenAPI + API_DESIGN. UI — entity switcher + entity field on employee/org forms; group dashboard. Permissions — entity-scoped roles (extend `user_entity_scope`). Audit/notification — entity CRUD audited.
- Tests: `LegalEntityIT` (two entities, employee isolation, group admin scope, cross-tenant denial); frontend entity form tests.
- Accept: Tenant can create ≥2 entities and assign employees/branches; existing single-entity tenants unaffected (backfilled default).
- Effort: XL. Dependencies: owner decision on model (multi-entity vs multi-tenant); touches M4/M5/M6/M7 queries.

**GAP-M3-03 | class B | MEDIUM | old ID: —**
- Current: No custom field definitions or values for employee/org records (`grep -riE "custom.?field" migrations frontend/src` = none; employee fields are fixed columns).
- Expected: Tenant-configurable custom fields (text/number/date/select/boolean, required, effective/visibility, section placement) stored per record and searchable/exportable. Standard HRMS capability.
- Impact: Tenants cannot capture establishment-specific data (e.g., PF exemption, uniform size, licence numbers) without code changes.
- Fix: Backend — `org_custom_field_definitions` + `emp_employee_custom_values` (or JSONB with validation) and validation service; include values in employee detail/create/update and CSV export. DB — new migration with RLS + indexes. API — `/org/custom-fields` CRUD; employee DTO extension; OpenAPI + API_DESIGN. UI — admin definitions page + dynamic fields in employee form/profile. Permissions — `TENANT_SETTINGS_MANAGE`/`ORG_PROFILE_WRITE` for definitions; employee read/write for values. Audit/notification — definition changes audited; employee changes via existing employee audit.
- Tests: `CustomFieldsIT` (create definitions, required validation, type validation, value on employee round-trip, tenant isolation, deactivate definition keeps old values); frontend form test.
- Accept: Admin defines a custom field; it appears on employee form/profile; invalid values rejected; values returned in API.
- Effort: L. Dependencies: M3-02 decision not required.

**GAP-M3-04 | class A | LOW | old ID: —**
- Current: Holidays are defined globally or per work location (`V17__create_attendance_core.sql:83-130`: `applicable_work_location_id`); no holiday calendar per branch or per state/establishment, and no automatic assignment of state holidays from the branch state. README §12.3 requires "state-specific and establishment-specific holiday calendars" and "separate holiday configurations for branches".
- Expected: Holiday calendar can target branch, state, establishment type and/or work location; employees see holidays from their branch/location; optional/restricted holidays flagged (see M6-03).
- Impact: Multi-branch/multi-state tenants must duplicate work locations to model state holidays; employees at a branch without a location miss state holidays.
- Fix: Backend — extend holiday model with `applicable_branch_id`, `applicable_state_id`, `establishment_type` and a resolver (location > branch > state/establishment > global) used by attendance/leave calculations and calendars. DB — new migration adding nullable columns/FKs + backfill; uniqueness per scope. API — extend `/attendance/holidays` DTO/filter; OpenAPI + API_DESIGN. UI — holiday form scope selector; calendars show resolved holidays. Permissions — `ATTENDANCE_WRITE`/HR admin. Audit/notification — holiday CRUD audited with scope metadata.
- Tests: `HolidayCalendarIT` (state/branch precedence, employee in branch B sees B holiday not A, cross-tenant isolation, attendance calculation uses resolved calendar); `HolidayPage.test.tsx`.
- Accept: A branch-specific/state holiday applies only to employees in that branch/state; global holidays still apply to all.
- Effort: M. Dependencies: none; coordinate with M6-03 optional holidays.

**GAP-M3-05 | class D | LOW | old ID: —**
- Current: Job grades, cost centres, positions, divisions, teams were built (V41–V55) although README §6.2 lists only departments, designations, reporting managers, employment types/statuses, branches/work locations as simple master data. Job grades/cost centres/positions are not linked to employees (reference-only notice `OrgStructurePage.tsx:187-188`; `WF-ORG-005`).
- Expected: Either keep as reference masters (documented as an extension beyond README §6.2) or remove them; owner decides.
- Impact: Extra schema/UI surface not used by any workflow; potential confusion about scope; future payroll linkage would be class C unless PRD changes.
- Fix: Owner decision. Keep: add a README/docs note describing them as optional org reference data and clarify they are not part of the 1.0 PRD; optionally map employee position/grade as a separate approved scope change. Remove: new migration to drop or archive tables/endpoints/UI after data-export check (forward-fix only, never edit applied migrations).
- Tests: If removed, `OrgStructurePage.test.tsx` and API tests updated; if kept, no code change.
- Accept: Decision recorded; docs match behaviour.
- Effort: S (decision + docs) / L (removal). Dependencies: owner decision.

**Working well:** org profile fields, branches/work locations with validated geography chain, departments/designations, teams with lead membership, org chart with scoped reads and post-commit refresh, global platform masters and provisioning defaults, code sets, notification overrides, timezone-aware dates.

---

### M4 — Core HR and employee lifecycle

**Current behaviour.** Employee create/update/list/detail with code generator, search/filter/pagination, soft delete, status transitions (`PATCH /employees/{id}/status`), append-only history timeline, employee 360 (education, family, bank accounts, statutory IDs, lifecycle events, exit process/clearance); lifecycle effects for TRANSFER/PROMOTION/DEMOTION/REHIRE; probation end/confirmation dates; exit completion; user provisioning/deprovisioning panel; document metadata CRUD (no file storage); profile photo URL field; encrypted bank/statutory fields with mask-only responses. Active employee DELETE still allowed. No bulk import, onboarding checklist, change-request approvals, letter templates/e-sign; document CRUD unaudited.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §7.1 create/edit/view/search/filter/activate/deactivate, departments/designations/managers/locations/joining dates, document metadata | MET | `EmployeeController`/`EmployeeService`; tests; document metadata endpoints |
| §7.2 personal/employment/additional fields incl. optional profile photograph; sensitive identifiers out of scope | PARTIAL | fields present; photo is URL-only (M4-03); bank/statutory built contrary to §7.2 (M4-10) |
| §7.3 employee status rules and history | PARTIAL | status matrix enforced on PATCH; DELETE bypasses matrix for ACTIVE employees (M4-08) |
| §18 employee created/updated/deactivated audited | PARTIAL | employee CRUD/status/lifecycle audited; document metadata CRUD not audited (M4-07) |
| §25 initial release Core HR | MET | listed core HR features present |

**Findings**

**GAP-M4-01 | class B | HIGH | old ID: —**
- Current: Employees can only be created one at a time through the form/API; no bulk CSV/Excel import or bulk update (`grep -riE "import|csv|excel|poi|xlsx|batch" backend/src/main/java/com/polar/hrms/emp frontend/src/modules/employees` shows no import endpoint/UI).
- Expected: Downloadable template, CSV/XLSX upload with row-level validation and error report, duplicate detection (official email/code), import modes (validate-only vs commit), async job for large files, and bulk update of selected fields (department/manager/location/shift via existing APIs). Standard for Indian HRMS onboarding (Keka/greytHR/Zoho People/Darwinbox; `from general knowledge, unverified`).
- Impact: Onboarding a 100+ employee tenant requires manual entry; high error rate; slow time-to-value.
- Fix: Backend — import service using a CSV/XLSX parser (existing dependency or small parser), template schema validation, per-row transaction or chunked batch, import job status, error report CSV; separate bulk-update endpoint for safe fields. DB — new migration for `emp_import_jobs`/row errors (or reuse scheduler job framework). API — `POST /employees/import` (multipart), `GET /employees/import/{id}`, `GET /employees/import/template`; OpenAPI + API_DESIGN. UI — Import wizard page + errors table + template download; bulk action on employee list. Permissions — `EMPLOYEE_CREATE`/`EMPLOYEE_UPDATE`; row-level field permissions enforced. Audit/notification — `EMPLOYEE_IMPORT_STARTED/COMPLETED` with counts; notification when import finishes.
- Tests: `EmployeeBulkImportIT` (valid file creates N, duplicate official email reported per row, bad mobile/date/unknown department errors, validate-only writes nothing, cross-tenant department id rejected, permission denied without EMPLOYEE_CREATE); frontend `EmployeeImportPage.test.tsx`.
- Accept: HR uploads template with 50 employees, sees per-row errors, commits valid rows once; invalid rows never partially written.
- Effort: L. Dependencies: shared file storage/upload pattern (M3-01/M4-02); plan limit check reuse (M2-03).

**GAP-M4-02 | class B | MEDIUM | old ID: —**
- Current: Employee documents store metadata only (type, name, number, issue/expiry dates, notes); there is no file upload, storage, download, or expiry alert (`grep MultipartFile` = none; `EmployeeDocumentService` metadata CRUD only).
- Expected: Upload PDF/image per document (virus/type/size checks), secure tenant-scoped download, versioning/replacement, and scheduled notifications before/at expiry. Standard HRMS document management.
- Impact: HR still keeps documents on shared drives; expiry compliance (visa, licence, certification) has no reminders.
- Fix: Backend — document file service using same storage adapter as M3-01; expiry scan job creates notifications; retention/delete rules. DB — new migration for file metadata (shared `sys_files`) and document file link; scheduler job registration. API — `POST/GET/DELETE /employees/{employeeId}/documents/{id}/file`; OpenAPI + API_DESIGN. UI — upload/dropzone, preview/download, expiry badge + list; notification preferences hook. Permissions — document file read/write permissions; sensitive docs restricted like employee documents. Audit/notification — `EMPLOYEE_DOCUMENT_FILE_UPLOADED/DELETED`; `DOCUMENT_EXPIRING`/`DOCUMENT_EXPIRED` in-app + email to HR/employee (if permitted).
- Tests: `EmployeeDocumentFileIT` (upload PDF, reject executable/oversize, download own tenant only, delete removes blob, expiry job creates notification once, cross-tenant 404); `EmployeeDocumentsTab.test.tsx`.
- Accept: HR uploads/downloads a document; expiry job notifies before expiry; files isolated per tenant.
- Effort: L. Dependencies: storage adapter (M3-01); scheduler job pattern (M6-06); notification templates (migration).

**GAP-M4-03 | class B | LOW | old ID: —**
- Current: Profile photograph is a URL text field only (`EmployeeFormPage.tsx:484` profile photo URL; no upload).
- Expected: Optional photo upload with crop/resize and fallback initials; served securely. Standard employee directory feature.
- Impact: Directory photos require external hosting; often left empty.
- Fix: Backend — reuse storage adapter; image validation/resize; update employee photo URL. DB — reuse `sys_files`. API — `POST /employees/{id}/photo`; OpenAPI + API_DESIGN. UI — photo uploader with preview in employee form and avatar display in directory/profile. Permissions — `EMPLOYEE_UPDATE` or self-profile write. Audit/notification — audit photo changed (no image content).
- Tests: `EmployeePhotoIT` (valid image accepted, invalid MIME rejected, replace cleans old, cross-tenant denied); frontend upload test.
- Accept: Photo uploaded and displayed in directory; invalid files rejected.
- Effort: M. Dependencies: M3-01 storage adapter.

**GAP-M4-04 | class B | MEDIUM | old ID: —**
- Current: Only a tenant-admin dashboard setup checklist exists (`dashboard/setupProgress`, localStorage dismissal); there is no employee onboarding checklist/task workflow (documents, IT, induction, probation review tasks).
- Expected: Configurable onboarding checklist per employee/category with assigned owners, due dates, completion tracking and reminders; exit checklist already partially exists via clearance items. Standard HRMS onboarding.
- Impact: Onboarding is manual and untracked; new joiners miss documents/induction items.
- Fix: Backend — onboarding template + per-employee instance/tasks, reuse clearance pattern; scheduler/reminders. DB — new migration for template/tasks with RLS. API — template CRUD + employee onboarding endpoints; include in employee 360; OpenAPI + API_DESIGN. UI — onboarding tab on employee profile, admin template settings, task tick-off. Permissions — `EMPLOYEE_UPDATE`/HR; task owner can complete own task. Audit/notification — `ONBOARDING_TASK_COMPLETED`, reminder notifications.
- Tests: `OnboardingChecklistIT` (template instantiated on create, tasks assigned, completion audited, cross-tenant denied); frontend onboarding tab test.
- Accept: HR configures a template; creating an employee creates tasks; completion is tracked and notified.
- Effort: L. Dependencies: notification templates (M8-01 pattern).

**GAP-M4-05 | class B | MEDIUM | old ID: —**
- Current: Employee data changes are made directly by HR with audit/history; no employee-initiated change request and approval queue (e.g., address/bank/family/document update request).
- Expected: Employee submits a change request with supporting document; HR/manager approves/rejects; approved value is applied to the record with history/audit. Standard self-service HRMS.
- Impact: Employees email HR for corrections; HR edits master data without traceable requester input; scale issue.
- Fix: Backend — change-request entity/service (field-level changes with validation, approval, apply-on-approve in one transaction). DB — new migration with RLS + status constraints. API — create/list/approve/reject endpoints; OpenAPI + API_DESIGN. UI — employee "Request change" on profile; HR approval queue/tab. Permissions — employee self-create; approver permission; no self-approval. Audit/notification — request create/approve/reject events; notifications to approver and requester.
- Tests: `EmployeeChangeRequestIT` (submit → HR approve applies field and writes history; reject leaves unchanged; self-approval blocked; cross-tenant denied); frontend request form test.
- Accept: Employee request flows through approval and updates profile only on approval; everything audited.
- Effort: L. Dependencies: unified approval inbox (M8-02, optional but recommended).

**GAP-M4-06 | class B | MEDIUM | old ID: —**
- Current: No letter templates or e-signature workflow (offer/experience/relieving letters); `grep -riE "letter|e.?sign" backend/src frontend/src` finds no implementation.
- Expected: Template management with merge fields, generate PDF from employee data, send for e-sign with audit trail, store signed copy in documents. Standard HRMS document automation (`from general knowledge, unverified`).
- Impact: HR prepares letters manually; no versioned signed record; exit/onboarding slower.
- Fix: Backend — template engine (HTML → PDF), merged fields, document generation, optional e-sign provider integration or internal acknowledgement; store generated file. DB — new migration for templates/generated documents with RLS. API — template CRUD, generate/send/status endpoints; OpenAPI + API_DESIGN. UI — templates settings page, generate action on employee profile, signed document in documents list. Permissions — template `TENANT_SETTINGS_MANAGE`; generation `EMPLOYEE_UPDATE`; self-acknowledge own letter. Audit/notification — `LETTER_GENERATED/SENT/ESIGNED`; notify employee.
- Tests: `LetterTemplateIT` (merge fields, PDF stored, e-sign status transitions, cross-tenant template denied, audit rows); frontend template test.
- Accept: HR generates a letter from template with employee data; signed copy downloadable and audited.
- Effort: L. Dependencies: M4-02 file storage; owner choice of e-sign provider; PRD unchanged (market-style).

**GAP-M4-07 | class A | MEDIUM | old ID: —**
- Current: `EmployeeDocumentService` creates/updates/deletes employee document metadata without any `AuditService` call (`grep auditService` in `EmployeeDocumentService.java` = no match; V85 audit action whitelist has no `EMPLOYEE_DOCUMENT_*` actions).
- Expected: README §18 — important actions must be recorded; employee document metadata is employee personal data and must be audited on create/update/delete (actor, document type, employee id; no document number/Aadhaar in metadata).
- Impact: Document additions/changes/deletions leave no audit trail; cannot investigate unauthorized changes; fails audit-logging requirement.
- Fix: Backend — inject `AuditService` into `EmployeeDocumentService` and record events in the business transaction for create/update/delete; sanitize metadata. DB — new migration extending `ck_audit_events_action` whitelist with `EMPLOYEE_DOCUMENT_CREATED/UPDATED/DELETED`. API — no contract change. UI — no change (audit appears in log page). Permissions — existing document permissions unchanged. Audit/notification — the events themselves; optional notification not required.
- Tests: `EmployeeDocumentIT` (create/update/delete write audit rows with correct action/entity and no PII; cross-tenant document access still denied/404); baseline audit tests.
- Accept: Each document metadata mutation creates one audit row in the same transaction; audit UI shows it.
- Effort: S. Dependencies: V85 whitelist migration (new version, never edit V85).

**GAP-M4-08 | class A | LOW | old ID: WF-EMP-005 (PARTIAL)**
- Current: `DELETE /api/v1/employees/{employeeId}` (`EmployeeController.java:138`) is handled by `EmployeeService.delete`, which soft-deletes and revokes login but has no employee-status guard; an ACTIVE employee can be deleted without first being INACTIVE/TERMINATED, bypassing the README §7.3 status lifecycle. The old fix only corrected login revocation and the audit action name (`EMPLOYEE_DELETED`).
- Expected: Destructive DELETE is allowed only for employees in a terminal/inactive state (or is removed in favour of status transitions); ACTIVE employees must be deactivated/terminated through the status matrix first; delete remains audited and tenant-scoped.
- Impact: HR can erase an active employee record without exit processing/history status event; data integrity and audit inconsistency.
- Fix: Backend — add status guard in `EmployeeService.delete` (`409 EMPLOYEE_STATUS_TRANSITION_INVALID` or 400 with allowed states); keep delete for INACTIVE/TERMINATED; consider deprecating DELETE in docs. DB — none. API — document error in `API_DESIGN.md` and OpenAPI. UI — show Delete only for inactive/terminated employees; confirm dialog text updated. Permissions — existing `EMPLOYEE_DELETE`/HR permission. Audit/notification — existing `EMPLOYEE_DELETED`; no new notification.
- Tests: `EmployeeLifecycleIT.deleteActiveEmployeeIsRejected` (ACTIVE → 409, status unchanged; INACTIVE → success; cross-tenant 404; login revoked); existing employee delete tests adjusted; frontend `EmployeeProfilePage.test.tsx` action visibility.
- Accept: DELETE on ACTIVE employee returns 409 and makes no change; INACTIVE/TERMINATED delete still works and is audited.
- Effort: S. Dependencies: none.

**GAP-M4-09 | class C | MEDIUM | old ID: WF-EMP-009**
- Current: Final settlement is a checklist field only (`exit` process has clearance items and `settlementStatus` COMPLETED); no dues calculation, gratuity/leave encashment settlement, payslip or full-and-final statement. Payroll is excluded by README §1.3.
- Expected (market): Full-and-final settlement computation (leave encashment, dues, gratuity) and payroll integration — outside 1.0 PRD.
- Impact: HR computes F&F manually outside the system.
- Fix: Roadmap option only — requires PRD change for payroll/final settlement; then integrate with payroll engine or provider and reuse leave encashment/asset clearance data. Do not implement before approval.
- Tests: n/a until approved.
- Accept: n/a.
- Effort: XL. Dependencies: owner decision + PRD change.

**GAP-M4-10 | class D | MEDIUM | old ID: —**
- Current: Bank accounts (account number/IFSC/bank/branch, encrypted) and statutory IDs (PAN, Aadhaar, UAN, ESIC, passport) are implemented in V45/V46, backend APIs/services, and employee profile tabs, with mask-only responses and read audits. README §7.2 explicitly says: "Aadhaar, PAN, bank information and other highly sensitive identifiers are outside the initial scope."
- Expected: Nothing in the initial scope per README §7.2. Owner must either keep the built capability (and amend the PRD/scope statement in a separate owner-approved change) or plan a controlled removal before/after 1.0.
- Impact: Built scope exceeds the stated PRD; increases sensitive-data exposure and DPDP obligations; audits/compliance reviews will flag the mismatch; removal would be a breaking schema/API change.
- Fix: Owner decision. Keep option — document as approved v1.0+ extension, ensure encryption/masking/audit/DPDP retention cover it, and add to release notes. Remove option — forward migration to archive/drop tables and endpoints, remove tabs, delete encrypted values per retention policy, update OpenAPI/docs/tests. No removal without explicit owner approval.
- Tests: Keep — existing `EmployeeSensitiveDataIT`/`Phase12OrgHrIT` encryption/masking tests remain gate; Remove — new regression tests for removed endpoints and data migration.
- Accept: Owner decision recorded; if kept, PRD/docs updated consistently; if removed, no residual endpoints/tables/UI and migration tested.
- Effort: S (decision + docs) / XL (removal). Dependencies: owner decision; legal/DPDP review.

**Working well:** employee code generation under lock, employee 360 composition, append-only employee history, lifecycle effects (transfer/promotion/rehire) with history, probation/confirmation dates, exit process with clearance and completion, login provisioning/deprovisioning/revocation, encrypted sensitive fields with masks and read audits, directory search/filter/pagination and self-profile controls.

---

### M5 — Attendance

**Current behaviour.** Server-timed self check-in/out, manual HR entry/correction, daily records, append-only history, monthly summary (`/attendance/summary`, company summary with working-calendar/joining/holiday-aware expected days), late/early/half-day/absent detection via policies, holidays, weekly offs, regularization requests (create/cancel/review with object scope and self-review block, approved regularization resolves missing punch), overtime policies/entries/review, missing-punch detection and resolve, comp-off settings, period locks with audited reopen, location-scoped shifts; 7 scheduled job types (auto-absent, overtime, missing-punch, etc.). No IP restriction, muster roll, split sessions; notifications for overtime/missing punch absent.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §8.2 check-in/out, daily records, history, monthly summary, correction, regularization, late/early/half-day/absent/holiday/weekly-off identification | MET | attendance controllers/services; `AttendanceHrIT`, `AttendanceOvernightIT` |
| §8.3 initial methods only (self-service, HR entry/correction; no biometric/GPS/facial) | MET | only manual/self methods built |
| §8.4 statuses incl. WFH | MET | policy statuses/derivation; smart summary |
| §8.5 calculation from shift/policy/overnight/off/holiday/leave; no hardcoded universal threshold | MET | `AttendanceCalculationService`; policy-driven tests |
| §8.6 regularization retains original values and audit history | MET | regularization approve updates record + history + audit |
| §8.7 period lock with audited admin reopen | MET | `att_period_locks`; reopen tests |
| §12.2 overtime, night shifts, rest intervals, holiday calendars | MET | Phase 13 overtime; shift grace/breaks; holidays |
| §18 attendance corrected audited | MET | regularization audit events |

**Findings**

**GAP-M5-01 | class B | LOW | old ID: —**
- Current: Self check-in/out accepts requests from any network; no IP allow-list or office-network restriction per branch/work location (`AttendanceController` check-in/out has no network check; `grep -riE "ip.?allow|ip.?restrict|whitelist" backend/src/main` finds no attendance restriction). GPS/biometric/facial are excluded by README §8.3 and remain class C.
- Expected (market): Optional IP allow-list/CIDR per work location/branch for web/self punches, with HR override/regularization; mobile/GPS/biometric are separate excluded items. Standard in greytHR/Keka attendance (`from general knowledge, unverified`).
- Impact: Employees can mark attendance from home/anywhere without restriction even when policy requires on-site presence; time-theft and compliance risk.
- Fix: Backend — store optional CIDR allow-list per work location; evaluate client IP (trusted-proxy aware) on self check-in/out; block with `403 ATTENDANCE_NETWORK_NOT_ALLOWED`; allow HR manual entry/regularization unaffected. DB — new migration adding `ip_allowlist` (or a child table) to work locations/branches. API — attendance policy/work-location DTO extension + check-in error; OpenAPI + API_DESIGN. UI — work-location IP allow-list setting + check-in error copy. Permissions — `ATTENDANCE_WRITE`/org admin to configure; employee self punch. Audit/notification — optional `ATTENDANCE_PUNCH_BLOCKED` audit (no IP PII beyond safe metadata).
- Tests: `AttendanceIpRestrictionIT` (allowed CIDR succeeds, non-allowed 403, disabled setting allows all, HR manual entry unaffected, XFF trusted-proxy handling); work-location settings test.
- Accept: When configured, self punch outside allowed CIDRs is rejected with 403; existing tenants without config are unaffected.
- Effort: M. Dependencies: none; coordinate with M5-02/M3-04.

**GAP-M5-02 | class B | MEDIUM | old ID: —**
- Current: Monthly attendance summary exists per employee/company (`GET /attendance/summary`), but there is no month-end muster roll view or export (employee × date grid with statuses, marks, lock state) and no CSV/Excel/PDF download (`grep -riE "muster" backend/src frontend/src` = none; attendance page has no export).
- Expected: Muster roll register for a month (filters: branch/department/location/shift/status), printable/exportable, honoring locked periods; standard statutory/HR requirement in India. Standard in Keka/greytHR/Zoho People/Darwinbox (`from general knowledge, unverified`).
- Impact: HR cannot produce the statutory-style muster register or share attendance data with auditors/payroll without manual exports.
- Fix: Backend — muster query (single SQL/window query, paginated employees, date range ≤ one month, tenant/location scope) returning per-day status codes + totals; export via shared export helper (CSV/XLSX/PDF). DB — indexes on `(tenant_id, employee_id, attendance_date)` if not existing (verify V17 indexes). API — `GET /attendance/muster` and `GET /attendance/muster/export`; OpenAPI + API_DESIGN. UI — attendance navigation entry "Muster Roll" with filters, sticky employee column, export buttons. Permissions — `ATTENDANCE_READ` plus manager/team scopes; export same scope. Audit/notification — `ATTENDANCE_MUSTER_EXPORTED` (filters only, no PII); no notification.
- Tests: `AttendanceMusterIT` (status grid matches records, manager scope limited to team, cross-tenant 404, locked months still readable, export content-type + row count); frontend `MusterRollPage.test.tsx`.
- Accept: HR opens muster roll for a month and exports it; managers see only their authorized employees.
- Effort: M. Dependencies: shared export helper (M9-02); M9-01.

**GAP-M5-03 | class B | MEDIUM | old ID: WF-ATT-009**
- Current: One attendance session per employee/day (`att_attendance_records` unique per employee/date); a second check-in after checkout is rejected/treated as the same day. Split-shift/ multiple work sessions per day are not modelled (`V17` schema; `AttendanceRecordService`).
- Expected: Support multiple punch sessions per day (e.g., split shift, field visit return) with summed worked duration and policy-based overtime; UI shows sessions; audit/history preserved. Standard for split shifts and field staff in Indian HRMS (`from general knowledge, unverified`).
- Impact: Employees with split shifts or multiple on-site sessions cannot record accurate attendance; overtime/duration totals wrong; HR must correct manually.
- Fix: Backend — model attendance sessions (child table) or allow multiple records per day with a computed daily aggregate; update calculation/summary/overtime; ensure locked-period behavior. DB — new migration creating `att_attendance_sessions` (or relax unique constraint with `session_no`) + backfill existing rows; RLS/grants. API — check-in/out return session list; records/summary include sessions; OpenAPI + API_DESIGN. UI — today card shows sessions with individual times; daily detail/history shows sessions. Permissions — existing punch permissions; object scoping unchanged. Audit/notification — punch history rows per action; existing `att_record_history` remains append-only.
- Tests: `AttendanceSplitSessionIT` (two sessions sum duration, overnight boundary, summary totals, regularization targets a session/day, lock blocks employee edits, history append-only); frontend `MyAttendancePage.test.tsx`.
- Accept: Two check-in/out pairs in a day are stored and reported correctly; existing single-session data backfilled unaffected.
- Effort: XL. Dependencies: owner decision (post-1.0 timing); touches M7 split shifts (GAP-M7-02), overtime and summary.

**GAP-M5-04 | class C | MEDIUM | old ID: —**
- Current: No biometric device ingestion/import, GPS tracking, or facial recognition; README §8.3 explicitly excludes these from the initial release.
- Expected (market): Biometric device sync (eSSL/ZKTeco), mobile GPS geofencing, facial recognition, field attendance. Excluded by PRD §8.3.
- Impact: Tenants with biometric devices must integrate or import manually; field-work tracking absent.
- Fix: Roadmap option only — requires README §8.3 change and owner approval; then add a biometric import/connector (CSV/device API) first, GPS/mobile later; security/privacy review for biometric data under DPDP.
- Tests: n/a until approved.
- Accept: n/a.
- Effort: XL. Dependencies: owner decision + PRD change; DPDP assessment.

**Working well:** server-timed punches, overnight derivation, policy-driven calculations, regularization with self-review/object-scope guards and history retention, overtime/missing-punch/comp-off engines, period locks with audited reopen, 7-job scheduler integration, company summary correctness fixes.

---

### M6 — Leave and holidays

**Current behaviour.** Leave types (paid/unpaid, statutory category mapping, comp-off flag), effective-dated policies (annual entitlement, accrual frequency, carry-forward/max, max consecutive days, half-day, applicable work location, workflow), balances + append-only ledger, apply/cancel pending, multi-stage versioned workflows (MANAGER, TEAM_LEAD, SKIP_LEVEL, HR, DESIGNATION, USER_GROUP, parallel stages, lazy escalation, override with explicit permission, self-approval guard), atomic approval with `ON_LEAVE` attendance sync, accrual/carry-forward/encashment jobs, comp-off credit via overtime, team leave calendar, leave date picker marking holidays/week-offs. No employee-category applicability, no category/establishment model for labour-code rules, no sandwich/optional holidays/delegation, no approved-leave cancellation, no scheduled escalation, encashment staff-create gap, no manual comp-off adjustment.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §9.2 configurable leave types incl. comp-off; categories per establishment/employee category | PARTIAL | types/comp-off present; leave policy has no employee-category applicability (M6-01) |
| §9.3 policy configuration fields incl. applicable employee categories and locations | PARTIAL | all fields except employee categories (`V21` policy columns; UI form) |
| §9.4 apply, balance view, full/half-day, status, cancel pending | MET | leave pages/APIs; tests |
| §9.5 manager + optional HR approval, statuses PENDING/APPROVED/REJECTED/CANCELLED | MET (exceeds) | multi-stage workflow engine; `Phase13WorkflowIT`; `LeaveWorkflowVersioningIT` |
| §9.6 proper leave ledger | MET | `lev_leave_ledger`, balance reconciliation, tests |
| §12.3 state/establishment holiday calendars, branch holidays; leave entitlements/accrual/carry-forward/eligibility not identical | PARTIAL | holiday branch/state calendar missing (GAP-M3-04); category model missing (M6-10) |
| §12.4 configurable labour-code rules by state/establishment type/employee category/working conditions/effective date/exemptions | PARTIAL/MISSING | state/effective dates exist; no establishment type/employee category/working-condition/exemption configuration (M6-10) |

**Findings**

**GAP-M6-01 | class A | MEDIUM | old ID: —**
- Current: Leave policies are scoped only by `applicable_work_location_id` (`V21__create_leave_types_and_policies.sql:62-75`); no applicable employee category/employment type/designation dimension exists in policy DTO/UI/service. README §9.3 explicitly requires "Applicable employee categories".
- Expected: A policy can target employee categories (e.g., permanent/probation/contract or configured categories) as well as locations; the applicable policy resolver chooses the most specific matching policy; no match yields a clear error.
- Impact: Different employee categories cannot have different entitlements; tenants work around with multiple locations or manual balances; fails PRD and Indian establishment-specific leave requirements.
- Fix: Backend — add category/employment-type criteria (nullable) to policy model and resolution order (location+category > category > location > default); extend `LeavePolicyService.applicablePolicy` and request submission validation. DB — new migration adding applicable criteria columns/join table + backfill default; constraints. API — create/update/list policy DTO fields; OpenAPI + API_DESIGN. UI — policy form multi-select for applicable categories; show resolved policy on apply. Permissions — `LEAVE_POLICY_WRITE`/HR admin. Audit/notification — policy create/update audited with criteria.
- Tests: `LeavePolicyApplicabilityIT` (category-specific policy wins, location-specific fallback, no matching policy error, cross-tenant criterion id rejected, existing policies with null criteria unchanged); frontend policy form test.
- Accept: HR creates two policies for same type with different categories and employees resolve the correct one.
- Effort: M. Dependencies: M6-10 (category master/field).

**GAP-M6-02 | class B | MEDIUM | old ID: —**
- Current: Leave requests compute working days excluding weekly offs and holidays (`LeaveRequestService`/date calculator); no sandwich rule that counts intervening weekends/holidays between leave days as leave. `grep -ri "sandwich" backend/src frontend/src` = none.
- Expected (market): Optional per-policy sandwich rule (e.g., weekend/holiday between two leave days is deducted), with configurable holidays/week-offs inclusion. Standard in Indian payroll/HRMS (Keka/greytHR/Zoho People; `from general knowledge, unverified`).
- Impact: Employees can bridge a Friday and Monday leave to avoid deducting weekend; policy cannot enforce establishment rules.
- Fix: Backend — policy flag(s) for sandwich rule; date calculation counts sandwiched off/holiday days and ledger deduction/balance reflects them; preview endpoint in apply. DB — new migration policy columns (default false, no behavior change). API — policy fields + apply preview; OpenAPI + API_DESIGN. UI — policy form toggle with explanation; application day count preview. Permissions — policy write; leave apply unchanged. Audit/notification — policy update audited; request audit includes deducted days.
- Tests: `LeaveSandwichRuleIT` (Fri–Mon with sandwich counts 4 days, without counts 2, holiday sandwich, policy off default behavior unchanged); date calculator unit tests.
- Accept: Enabling sandwich on a policy deducts sandwiched days exactly as configured; existing policies unchanged by default.
- Effort: M. Dependencies: M6-01 policy model change (can share migration).

**GAP-M6-03 | class B | LOW | old ID: —**
- Current: Holidays are either holidays or weekly offs; no optional/restricted holiday concept (employee chooses a limited number from a list) (`V17 att_holidays`; holiday UI).
- Expected (market): Restricted/optional holiday list with per-employee selection limit, reflected in leave balances/attendance and displayed on calendar. Standard Indian HRMS feature.
- Impact: Tenants with optional holidays manage them manually or grant extra leave types.
- Fix: Backend — holiday type `OPTIONAL/RESTRICTED`, per-employee selection table with limit from policy; selected optional holidays count as holiday for that employee. DB — new migration for holiday type + employee holiday selections + RLS. API — holiday CRUD extension + selection endpoints; attendance/calendar resolution includes selections; OpenAPI + API_DESIGN. UI — holiday admin type selector; employee optional-holiday picker; calendar badges. Permissions — employee self-select within limit; HR config. Audit/notification — `OPTIONAL_HOLIDAY_SELECTED`; reminder notification before deadline.
- Tests: `OptionalHolidayIT` (limit enforced, selected optional holiday excluded from absent/leave day, unselected optional day is working day, cross-tenant denied); frontend picker test.
- Accept: Employee selects up to the limit; attendance/leave calculations respect selection.
- Effort: M. Dependencies: M3-04 holiday model change.

**GAP-M6-04 | class B | MEDIUM | old ID: —**
- Current: Leave approval workflow stages are resolved to explicit users/roles; no out-of-office delegation (approver assigns a delegate for a date range) and no automatic delegation when an approver is on leave. `grep -ri delegat backend/src frontend/src` = none.
- Expected (market): Approver delegation for a period (to a peer/subordinate with permission), audit trail, notifications, auto-routing while delegate active, delegation list UI. Standard in HRMS approval flows.
- Impact: Approvals stall when managers are on leave; HR override is the only workaround and hides the delegate's action.
- Fix: Backend — `lev_approval_delegations` (delegator, delegate, date range, permission, active), resolver checks active delegation before stage actor resolution (preserve audit showing delegator + delegate). DB — new migration with RLS + no-self/date checks. API — delegation CRUD + list; OpenAPI + API_DESIGN. UI — "Delegation" section on profile/approvals; pending-approval lists include delegated items. Permissions — approver can delegate only permissions they hold; delegate must have user account in same tenant. Audit/notification — `DELEGATION_CREATED/REVOKED`; notify delegate and delegator.
- Tests: `ApprovalDelegationIT` (delegate approves in range, out-of-range denied, revoked delegation denied, cross-tenant delegate rejected, audit actor includes both); frontend delegation form test.
- Accept: Delegate sees and acts on approvals during the window; outside window denied; audited.
- Effort: L. Dependencies: M8-02 (unified inbox optional); workflow resolver changes.

**GAP-M6-05 | class B | MEDIUM | old ID: WF-LEAVE-011**
- Current: Employees can cancel only PENDING requests (`LeaveRequestService.cancel`); APPROVED leave cannot be cancelled/reversed, so attendance (`ON_LEAVE`) and ledger remain until manual adjustment. Old report deferred this as a GAP.
- Expected: Cancel/reverse an approved leave (employee request or HR action with reason) before/after start per policy, restoring ledger and attendance in one transaction, with audit; restricted if period locked or already past. Standard HRMS requirement.
- Impact: Erroneous/aborted leave cannot be corrected without manual balance/attendance edits; audit inconsistency.
- Fix: Backend — `cancelApproved` path: validate policy/date/period lock/approval state, write reversal ledger entry + balance reconciliation, revert `ON_LEAVE` attendance history/status, mark request CANCELLED (or REVOKED) with audit; handle multi-stage state. DB — new migration only if new status/action columns/constraints needed. API — `POST /leave/requests/{id}/cancel-approved` (or extend cancel) + OpenAPI/API_DESIGN. UI — Cancel button on approved request (with reason dialog, policy hint); HR action in approvals. Permissions — employee own with policy permission; HR override with `LEAVE_REQUEST_OVERRIDE`; no cross-tenant. Audit/notification — `LEAVE_APPROVED_CANCELLED`; notify approver/employee.
- Tests: `LeaveApprovedCancellationIT` (cancel approved restores ledger and attendance, locked period rejected, balance cannot go negative incorrectly, double cancel idempotent/conflict, cross-tenant denied); frontend dialog test.
- Accept: Cancelling approved leave restores balance and attendance atomically; audit trail shows reversal.
- Effort: M. Dependencies: none; coordinate with M8-01 notifications.

**GAP-M6-06 | class B | MEDIUM | old ID: WF-LEAVE-005, WF-SCHED-004**
- Current: Workflow escalation is lazy: due stages are escalated only when a request is viewed/acted on (`LeaveRequestService.escalateDueStages` invoked from read/approve paths); there is no scheduled job scanning pending approvables, no escalation audit/notification at due time, and no generic due-date job.
- Expected: A scheduler job runs at the configured cadence to escalate overdue stages, notify next-level approvers/escalation contacts, and record audit events even when nobody opens the request; health/job-run metadata included in scheduler registry. Standard approval workflow capability.
- Impact: Requests sit beyond SLA until someone opens the list; escalation is silent/unreliable; managers/HR miss deadlines.
- Fix: Backend — new scheduler job (e.g., `LEAVE_ESCALATION_SCAN`) calling escalation logic for pending requests across tenants; persist escalation event/timestamp and notify escalation recipients; idempotent per stage/period. DB — new job name in `sys_job_runs` constraint (migration), audit action whitelist for `LEAVE_ESCALATED`; template seeds for escalation notification. API — job metadata/health automatically included; optional manual trigger via existing scheduler API; OpenAPI unchanged unless DTO fields added. UI — operations page shows new job; request timeline shows escalation. Permissions — job trigger permission unchanged (`SCHEDULER_JOB_RUN`); see M10-08. Audit/notification — `LEAVE_ESCALATED`; in-app/email to escalation approver and requester (if configured).
- Tests: `LeaveEscalationJobIT` (job escalates overdue stage without user action, notifies + audits, second run idempotent, cross-tenant isolation, disabled scheduler no-op); `ScheduledJobsHealthIT` updated for new job.
- Accept: Overdue stages escalate on schedule and notify; audit/notification present; job health monitored.
- Effort: M. Dependencies: V85 notification templates extension; M12-02 scheduler enablement decision; M8-01 notifier patterns.

**GAP-M6-07 | class B | LOW | old ID: WF-LEAVE-009**
- Current: Leave encashment creation is performed with an admin/HR permission; there is no split where an employee requests encashment and HR approves. Old report deferred as DEFERRED (rationale) pending product decision.
- Expected (market): Optional self-service encashment request workflow with eligibility rules and admin approval, or documented admin-only policy. Standard in leave modules with encashment.
- Impact: Employees cannot initiate encashment; HR must key all requests; limited transparency.
- Fix: Backend — if self-service approved: split permissions `LEAVE_ENCASHMENT_REQUEST` (self) and `LEAVE_ENCASHMENT_APPROVE` (HR), request/approval state, ledger/balance update on approval; if admin-only kept: document and hide from self-service. DB — migration for permission seed/role grants and state columns if workflow added. API — `POST /leave/encashment/requests` + approve/reject endpoints; OpenAPI + API_DESIGN. UI — employee encashment request form + status; HR approval list. Permissions — as above; self-approval blocked. Audit/notification — request/approval audit; notifications.
- Tests: `LeaveEncashmentRequestIT` (employee requests, HR approves, balance/ledger updated, self-approval blocked, cross-tenant denied); frontend form test.
- Accept: Either a working request→approve flow or a recorded decision that encashment stays admin-only with UI/docs consistent.
- Effort: M. Dependencies: owner decision (GAP-M6-07).

**GAP-M6-08 | class B | LOW | old ID: —**
- Current: Comp-off is credited automatically from approved overtime via policy (`comp-off settings`, scheduler); there is no manual comp-off grant/adjustment (e.g., for worked holiday with no overtime entry) and no expiry sweep UI beyond the scheduled expiry if configured. `grep -ri "comp.?off" backend/src/main/java` shows overtime credit flow, no manual adjustment endpoint.
- Expected: HR can manually grant/adjust comp-off days with reason and optional expiry date, with ledger entry, audit, and expiry job consistency. Standard HRMS comp-off handling.
- Impact: Edge cases (holiday work, manual credit, correction) require direct DB changes; balances inaccurate.
- Fix: Backend — manual comp-off adjustment service writing ledger + balance with approval/audit; validation vs duplicate manual grants; expiry job respects manual expiry. DB — new migration if manual adjustment requires reference/expiry columns. API — `POST /leave/balances/{employeeId}/comp-off` (or dedicated endpoint); OpenAPI + API_DESIGN. UI — HR balance adjustment dialog with reason/expiry; employee balance history shows entry. Permissions — `LEAVE_BALANCE_WRITE`/HR admin. Audit/notification — `COMP_OFF_ADJUSTED`; notify employee.
- Tests: `CompOffAdjustmentIT` (manual grant credits balance and ledger, duplicate/negative rejected, expiry works, audit row, cross-tenant denied); frontend dialog test.
- Accept: HR can grant a comp-off day manually with reason; ledger and balance reconcile; audited.
- Effort: S. Dependencies: none.

**GAP-M6-09 | class A | LOW | old ID: WF-LEAVE-006 (PARTIAL)**
- Current: Reject stage authorization resolves stages via `workflowStagesFor(request, policy, principal, actorId)` (`LeaveRequestService` ~594-616). If the request has no `workflow_id` (legacy pre-Phase-13 request) and the leave type is inactive or removed, `policyService.applicablePolicy` returns null → `workflowStagesFor` returns `List.of()` → the `if (!workflowStages.isEmpty())` stage check in `reject` is skipped, so any holder of `LEAVE_REQUEST_APPROVE` in the reporting chain/tenant scope can reject a request at any stage.
- Expected: Reject stage enforcement is independent of leave-type state for every pending request; if stages cannot be resolved, reject must fail closed (e.g., 409/403 with unassigned-stage handling) or attach a default workflow before evaluating.
- Impact: Narrow edge case: a legacy pending request whose leave type was later deactivated could be rejected by a non-current-stage approver.
- Fix: Backend — in `reject` (and actor checks), resolve from `request.workflowId` first; if absent and no policy, return fail-closed `403/409` or use the workflow captured at submit/policy snapshot rather than skipping; align with approval path. DB — optional migration to backfill missing workflow ids on pending requests if any exist. API — document error; no DTO change. UI — no change. Permissions — existing leave approval permissions. Audit/notification — existing reject audit; failure audit not needed.
- Tests: `Phase13WorkflowIT` new case: legacy request with null workflow_id + inactive type rejects for wrong-stage manager with `LEAVE_STAGE_NOT_ASSIGNED`; normal active-type flow unchanged; `LeaveWorkflowVersioningIT` regression.
- Accept: A wrong-stage approver cannot reject a legacy request with an inactive leave type; error is deterministic and tested.
- Effort: S. Dependencies: none.

**GAP-M6-10 | class A | MEDIUM | old ID: —**
- Current: README §12.4 requires configurable rules by state/UT, establishment type, employee category, applicable working conditions, effective date and exemptions. The model has no employee category field on employees, no establishment type on org/branch, no working-conditions/exemption config, and no category-aware leave policy scoping (`grep -riE "employee.?category|establishment.?type|working.?conditions"` finds only a global `PERMANENT` employment type master row in V34; `V21` policies have only `applicable_work_location_id`).
- Expected: Master/config fields for employee category, establishment type, working conditions and exemptions (effective-dated where relevant) attached to org/branch/employee and usable by leave/attendance policy resolution, with defaults so existing tenants are unaffected. This is a design/enablement requirement (not a certification engine), per README §12.4.
- Impact: Tenants in different states/establishments cannot configure differentiated rules; labour-code readiness is only partially met; combined with M6-01 it blocks establishment-specific leave policies.
- Fix: Backend — new masters `org_employee_categories`, establishment type/working-conditions fields on org/branch, optional employee category FK, exemption flags; expose in org/employee DTOs and policy resolver. DB — new migration with seeded default categories/types and nullable FKs (backfill null = default). API — CRUD/read endpoints + fields in org profile/branch/employee; OpenAPI + API_DESIGN. UI — settings master page, org/branch form fields, employee form category select, policy form criteria. Permissions — `TENANT_SETTINGS_MANAGE`/`ORG_PROFILE_WRITE`; employee read/write. Audit/notification — master/config changes audited.
- Tests: `LabourCodeConfigIT` (create category/establishment type, assign to employee/branch, policy resolves by category/state/effective date, defaults preserved for existing tenants, cross-tenant ids rejected); frontend settings/employee tests.
- Accept: Tenant can configure state/establishment/employee-category rules with effective dates; existing data remains valid; leave policy resolver uses them.
- Effort: L. Dependencies: M6-01; domain validation by labour-law professional (README §12.4 caveat).

**Working well:** leave types/policies with effective dates, ledger + balance reconciliation, multi-stage parallel workflows with versioning and in-flight pinning, team-lead routing, explicit override permission and override audit, self-approval guard, accrual/carry-forward/encashment jobs, comp-off credit, team leave calendar, holiday-aware date picker, cross-year guard.

---

### M7 — Shifts

**Current behaviour.** Shift definitions (name/code/times/grace/breaks/working days/overnight/scope by work location or all), effective-dated shift assignments with GiST overlap guard and auto-close option, rotation plans, consent-based shift swap (requester → target accept/decline → manager/HR review, append-only consent history), current shift/My Shift swap-aware via `EmployeeShiftLookup`, department/team scopes. No roster calendar or bulk assignment grid; no split/multiple shifts per day; termination doesn't auto-end assignments; assignment/rotation notifications missing.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §10.2 shift configuration (timings, grace, weekly offs, breaks, effective dates, active) | MET | `ShiftController`/`ShiftService`; V14–V16; shift tests |
| §10.3 assignment rules and effective-dated assignments | MET | `ShiftAssignmentService`; GiST overlap; `ShiftAssignmentIT` |
| §10.4 overnight shifts and rules | MET | overnight derivation; `ShiftOvernightIT` |
| §12.2 night shifts and daily/weekly schedules | MET | shift config + attendance integration |
| Employee self-service view assigned shift (§5.3) | MET | `/shifts/me`, My Shift page tests |

**Findings**

**GAP-M7-01 | class B | MEDIUM | old ID: —**
- Current: Assignments are managed per employee or per shift (`POST /employees/{employeeId}/shift-assignments`, `/shifts/...`); there is no roster calendar view (employees × dates) and no bulk assignment/rotation apply to a selected group for a date range. `frontend/src` has no roster page; `ShiftAssignmentService` is single-employee per call.
- Expected (market): Monthly/weekly roster calendar with drag/drop or bulk select (department/team/location), conflict preview (overlap/leave/holiday), publish/notify, and export/print. Standard in Keka/greytHR/Zoho People/Darwinbox (`from general knowledge, unverified`).
- Impact: Rostering 50+ shift employees requires many single calls; overlaps only found one at a time; managers use spreadsheets.
- Fix: Backend — bulk assignment endpoint accepting employee ids/group + shift + date range, transactional all-or-nothing or per-row error report, reuse overlap/auto-close rules; roster read endpoint (date range capped, e.g. 62 days). DB — no new tables (reuse assignments/rotations); indexes for range queries if needed. API — `POST /shifts/assignments/bulk`, `GET /shifts/roster`; OpenAPI + API_DESIGN. UI — Roster calendar page with group filters, bulk apply, conflict markers, leave/holiday overlay; assignment drawer. Permissions — `SHIFT_ASSIGNMENT_WRITE` for edits, `SHIFT_ASSIGNMENT_READ`/team scope for view. Audit/notification — per-employee `SHIFT_ASSIGNED` audit + notification (with M8-01).
- Tests: `ShiftRosterIT` (bulk assigns N employees, overlap conflict returns per-row error without partial corrupt state, manager sees only team roster, cross-tenant shift/employee rejected, roster range cap); `ShiftRosterPage.test.tsx`.
- Accept: Manager assigns a shift to a team for a month in one action; conflicts shown and rejected; roster view matches assignments.
- Effort: L. Dependencies: M8-01 (assignment notifications); M4-01 if bulk by CSV.

**GAP-M7-02 | class B | MEDIUM | old ID: WF-SHIFT-008**
- Current: One shift assignment per day; no split-shift model (two shifts in one day, e.g. store split hours or two locations) in schema/schedule resolution. Old report deferred as a GAP.
- Expected (market): Optional split shifts (multiple shift segments per day) configurable per tenant/shift, reflected in schedule resolution and attendance duration/overtime. Standard in retail/hospitality/factory shift planning (`from general knowledge, unverified`).
- Impact: Split-shift establishments cannot model real schedules; attendance/overtime calculations undercount.
- Fix: Backend — model shift segments/split assignments (child segments table or two assignment slots/day) and schedule resolver returning segments; calculation uses summed scheduled minutes. DB — new migration for split-shift config/segments + constraints; backfill unaffected. API — shift configuration split flag; assignment/me endpoints return segments; OpenAPI + API_DESIGN. UI — shift form split mode with segment times; roster/day view shows segments. Permissions — existing shift write/read. Audit/notification — same assignment audit.
- Tests: `SplitShiftIT` (split shift resolved as two segments, attendance late/early evaluated per segment, overlap guard intact, existing single shifts unchanged); frontend shift form test.
- Accept: A split shift can be configured and assigned; My Shift shows both segments; calculations use both.
- Effort: XL. Dependencies: owner decision; GAP-M5-03 (split attendance sessions) strongly recommended first; M5-02 muster roll.

**GAP-M7-03 | class B | MEDIUM | old ID: WF-EMP-003 (PARTIAL)**
- Current: Status change to INACTIVE/TERMINATED revokes login and refresh tokens, but active/future shift assignments and rotation plans are not ended; `EmployeeShiftLookup` can still resolve an assigned shift for a terminated employee. Old fix note explicitly said "shift auto-end not included".
- Expected: Terminal employee status ends/auto-closes active and future shift assignments (with audit) and excludes the employee from active rotations; historical shift data remains readable for attendance history.
- Impact: Terminated employees remain in shift rosters; reports/attendance calculations may show a shift; stale assignments can conflict if an employee is rehired.
- Fix: Backend — in employee status transition/exit completion, call `ShiftAssignmentService`/`ShiftRotationService` to end assignments effective on the status date with audit and system actor; make idempotent. DB — none. API — no new endpoint; document behaviour. UI — shift history shows auto-ended banner; no action needed. Permissions — system/HR status transition path. Audit/notification — `SHIFT_ASSIGNMENT_ENDED` with reason `EMPLOYEE_TERMINATED`; notification not required.
- Tests: `EmployeeLifecycleShiftIT` (terminate ends active assignment and rotation, rehire can reassign, termination date effective, history preserved, cross-tenant unaffected); lifecycle tests regression.
- Accept: After termination no active assignment resolves via current/My Shift; assignment history shows auto-end.
- Effort: S. Dependencies: M8-01 for `SHIFT_ASSIGNMENT_ENDED` template.

**Working well:** shift configuration with overnight and breaks, effective-dated assignments with overlap guard and auto-close, rotation engine, consent-based swap with append-only history and notifications, object-scoped reads, My Shift swap-aware display.

---

### M8 — Workflow and notifications

**Current behaviour.** `WorkflowNotifier` writes in-app notifications + email outbox rows in the same transaction as the business change, with dedupe indexes, recipient resolution, locale fallback and retry job (V94); inbox list/unread/mark-read/read-all APIs and UI (bell + `/dashboard/notifications`); tenant notification overrides (V75) and expiry of overrides; workflow templates (V85) for leave, regularization, shift swap, lifecycle/exit, tenant suspend/activate; template retirement V87/V95. Overtime, missing-punch, shift assignment/rotation, leave encashment emit nothing. No unified approval inbox, user channel preferences, noticeboard or request search.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §9.5 leave approval workflow (manager + optional HR) | MET | multi-stage workflow; `Phase13WorkflowIT` |
| §18 important actions audited | MET (mostly) | audit events across modules; gaps M4-07/M8-01 are notification/audit coverage residuals |
| Notifications/inbox (Phase 13/15/16 + Batch 1/2 implementation) | PARTIAL | core events wired; coverage gaps for 5 modules (M8-01) |
| Employee self-service UX consistency | PARTIAL | no unified approval worklist across approval types |

**Findings**

**GAP-M8-01 | class B | HIGH | old ID: WF-NOTIF-001, WF-ATT-005, WF-SHIFT-007**
- Current: `WorkflowNotifier` is called by only 8 services (leave, regularization, swap, employee lifecycle/exit/provisioning, tenant suspend/activate); `OvertimeService`, `MissingPunchService`, `ShiftAssignmentService`, `ShiftRotationService`, `LeaveEncashmentService` contain no notifier call; `V85` notification-template seeds (lines ~140-220) have no `OVERTIME_*`, `MISSING_PUNCH_*`, `SHIFT_ROTATION_*`, `LEAVE_ENCASHMENT_*` templates; `SHIFT_ASSIGNED` template is seeded but unused.
- Expected: Every workflow event notifies the relevant recipients in-app + email via the outbox: overtime submit/approve/reject, missing-punch detected/resolved, shift assignment/end/rotation start/end, leave encashment create/approve, and (from M7-03) auto-end. Recipients follow existing role/team-lead rules; dedupe and retry apply.
- Impact: Employees/managers/HR are silent for 5 workflows; approvals wait on manual checking; inconsistent with the product's notification promise and the existing inbox.
- Fix: Backend — inject `WorkflowNotifier` into the 5 services and emit on state transitions in the same transaction (dedupe key per event/recipient); extend `NotificationRecipientResolver` for overtime/missing-punch/rotation if needed. DB — new migration inserting the missing notification templates (all active locales/channels, copy-on-write overrides) and any needed audit actions. API — no endpoint change (templates resolved server-side); notification DTO type filter may gain values (OpenAPI update if enum). UI — notification list/icon/labels support new types; deep links where available. Permissions — recipients only; `NOTIFICATION_READ` unchanged. Audit/notification — the notifications themselves; state transitions already audited where applicable.
- Tests: `NotificationCoverageIT` (overtime submit notifies approver, approve notifies employee; missing-punch detection notifies employee/HR; shift assignment notifies employee; rotation start/end notifies; encashment notifies; dedupe on repeated call; cross-tenant recipient isolation; outbox row created); template-resolution test for each code; `NotificationsPage.test.tsx` new type rendering.
- Accept: Each listed event produces exactly one in-app row and one outbox row per recipient in the business transaction; templates resolve in all configured locales.
- Effort: M. Dependencies: none; coordinate with M7-03/M6-06/M6-07 for event points.

**GAP-M8-02 | class B | MEDIUM | old ID: —**
- Current: Approvals live in separate pages/lists by type: leave approvals/review, attendance review (regularization), overtime review, swap reviews; there is no single "My Approvals" inbox aggregating all pending items with counts/deep links. `frontend/src/routes/index.tsx` has module pages only; dashboard has counts.
- Expected (market): Unified approval inbox showing all pending items assigned to the user (leave, regularization, overtime, swap, future change requests), filters by type/team/date, bulk actions where safe, deep links to the item, and consistent permission/scope rules. Standard in Keka/greytHR/Zoho People/Darwinbox (`from general knowledge, unverified`).
- Impact: Managers/HR must check several pages; approvals missed; poor mobile experience.
- Fix: Backend — aggregate query/endpoint calling each module's pending-list predicate for the current user (permission/stage/team aware), pagination + type counts; keep module endpoints for actions. DB — no new tables. API — `GET /approvals/pending` (filters: type, page, size, sort) + counts; OpenAPI + API_DESIGN. UI — `/dashboard/approvals` page with tabs/badges, item cards showing type/employee/dates/status and action buttons opening existing review components; nav entry for approvers. Permissions — existing module review permissions; no new grant; backend hides nothing without permission. Audit/notification — read-only inbox; actions still audit in their modules.
- Tests: `ApprovalInboxIT` (manager sees only scoped pending leave/regularization/overtime/swap; HR sees tenant; employee sees empty/403; counts match; cross-tenant denied; pagination/sort); `ApprovalInboxPage.test.tsx`.
- Accept: Approver sees all assigned pending items in one page and can act via existing flows; counts match module lists.
- Effort: L. Dependencies: notification deep links (M8-01); optional M6-04 delegation and M4-05 change requests plug in later.

**GAP-M8-03 | class B | LOW | old ID: —**
- Current: Notification delivery is always in-app + email (where SMTP configured); there are no per-user channel preferences (mute category, email digest, in-app only, unsubscribe from non-critical) in backend or UI.
- Expected (market): Per-user notification preferences by category/channel with tenant defaults and admin overrides; transactional vs marketing classification. Standard SaaS notification settings.
- Impact: Users cannot reduce email noise; risk of marking notification emails as spam; compliance with preference expectations.
- Fix: Backend — preference table keyed (tenant/user/category/channel), resolver in `WorkflowNotifier` before delivery; tenant admin default preferences. DB — new migration with RLS + constraints. API — `GET/PUT /notifications/preferences`; OpenAPI + API_DESIGN. UI — preferences section on `/dashboard/notifications` or profile with category toggles. Permissions — self only; admin defaults need `TENANT_SETTINGS_MANAGE`. Audit/notification — `NOTIFICATION_PREFERENCES_UPDATED`; no email for preference change unless security-relevant.
- Tests: `NotificationPreferencesIT` (email disabled still creates in-app, in-app disabled still sends email if allowed, default from tenant, cross-tenant/user denied); frontend preferences test.
- Accept: User can choose channels per category and delivery honors it; existing defaults unchanged.
- Effort: M. Dependencies: M8-01 template categories.

**GAP-M8-04 | class B | LOW | old ID: WF-SHELL-006**
- Current: No tenant noticeboard/announcements module (no table, controller, route; `frontend/src/routes/index.tsx` has no announcements page). Old report deferred as skipped for 1.0 per recommended default.
- Expected (market): Optional tenant announcements/noticeboard with publish/expiry, target groups (all/branch/department), read tracking, and optional notification. Standard in HRMS home pages.
- Impact: HR uses email for company announcements; no in-app bulletin or read confirmation.
- Fix: Backend — announcement CRUD + publish/expire + read receipts; reuse notification for publish. DB — new migration with RLS. API — `/announcements` CRUD + list/read endpoints; OpenAPI + API_DESIGN. UI — dashboard banner/noticeboard page + admin compose. Permissions — `TENANT_SETTINGS_MANAGE`/HR to publish; employees read targeted. Audit/notification — `ANNOUNCEMENT_PUBLISHED`; optional in-app notification.
- Tests: `AnnouncementIT` (publish targets group, expiry hides, read receipt recorded, cross-tenant denied); frontend noticeboard test.
- Accept: HR publishes an announcement visible to target employees until expiry.
- Effort: M. Dependencies: owner decision (post-1.0); M8-01 notifications.

**GAP-M8-05 | class B | LOW | old ID: WF-SHELL-004**
- Current: Header search finds navigation pages and employees (debounced `EmployeePicker`/header search); no search for leave/attendance/overtime/swap request IDs or employee names within requests. Old report deferred as optional improvement depending on notification deep links.
- Expected (market): Global search across pages, employees, requests/approvals (by id, type, employee), with permission-scoped results and deep links. Standard SaaS HRMS search.
- Impact: Managers/HR must navigate to each module and type names/IDs; slow handling of notification links.
- Fix: Backend — unified search endpoint dispatching to module search queries with object scopes (employee/team/tenant), capped results, type labels and deep-link URLs. DB — existing indexes (employee name/code, request IDs); add only if explain shows gaps. API — `GET /search?q=`; OpenAPI + API_DESIGN. UI — extend header search results with grouped sections and keyboard navigation. Permissions — caller's module read permissions and scopes enforced server-side. Audit/notification — none (read-only).
- Tests: `GlobalSearchIT` (employee result permitted, manager sees team request only, employee cannot search others' requests, cross-tenant zero results, query length cap); `HeaderSearch.test.tsx`.
- Accept: Header search returns permitted request matches with working deep links; unauthorized results absent.
- Effort: M. Dependencies: notification deep links (M8-01); unified inbox routes (M8-02).

**Working well:** transactional notifier + outbox with dedupe/retry, inbox APIs/UI with unread count and filters, locale-aware templates and tenant overrides, role-targeted recipients, workflow templates aligned with real workflows, V87/V95 cleanup of dead templates/channels.

---

### M9 — Reports and dashboards

**Current behaviour.** Four role dashboards (tenant admin, manager, employee, platform) with constant-query tests and permission/null section gating; admin dashboard redesign with today/timezone/new joiners/employee trend/department overview/upcoming leaves; attendance monthly summary (`/attendance/summary`, company summary) and leave balances/ledger; audit CSV export API. No reports page/route; no standard operational report set, no operational CSV/XLSX/PDF export UI, no scheduled reports/custom builder.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §11.1 tenant admin dashboard KPIs/trends/activity | MET | dashboard API/UI; contract fixtures; tests |
| §11.2 employee dashboard | MET | dashboard tests; UI |
| §11.3 manager dashboard (team, pending approvals, calendar) | MET | manager dashboard + team calendar tests |
| §8.2 monthly attendance summary | MET | `AttendanceRecordService.summarize`; `AttendanceHrIT` |
| §15/§22 testing strategy | MET | backend 320 tests, frontend 248 tests |
| Reporting/export (market expectation, not explicit PRD) | PARTIAL | summary APIs only; no report set/exports UI |

**Findings**

**GAP-M9-01 | class B | HIGH | old ID: —**
- Current: There is no reports module/page (`frontend/src/routes/index.tsx` has no reports route; `backend/src/main/java` has no report controller/service beyond dashboard/audit/summary endpoints). Standard reports (headcount, joining/leaving, attendance register, leave utilisation, overtime, regularization, shift roster, document expiry, audit) are absent.
- Expected (market): A Reports hub with standard report list (HR headcount & movement, attendance/muster, leave balance/utilisation, overtime, regularization, shift schedule, document expiry, audit), filters (date range, branch, department, location, status), role/scope enforcement, pagination and export. Standard in Keka/greytHR/Zoho People/Darwinbox (`from general knowledge, unverified`).
- Impact: HR cannot answer routine management/statutory questions without DB access or manual spreadsheets; managers lack team reports.
- Fix: Backend — report service with dedicated read queries per report (SQL, indexed, capped date ranges, tenant + object scope), stable DTOs; reuse attendance summary/muster, leave ledger, overtime, shift data. DB — indexes only if query plans need them. API — `GET /reports` catalogue + `GET /reports/{code}` with filters/pagination; OpenAPI + API_DESIGN. UI — `/dashboard/reports` page with report cards, filter bar, results table, export actions, empty/error states; permission-filtered entries. Permissions — report-specific read permissions mapped to existing module read permissions + object scopes (manager team only). Audit/notification — optional `REPORT_VIEWED/EXPORTED` audit (filters only); no notification.
- Tests: `ReportsIT` per report code (row counts vs seeded data, filters, manager scope, cross-tenant zero/404, date range cap, permission denied); `ReportsPage.test.tsx`.
- Accept: Reports hub lists available reports; each report returns correct scoped data and filters work; unauthorized roles cannot access.
- Effort: L. Dependencies: M5-02 muster; M9-02 export helper.

**GAP-M9-02 | class B | MEDIUM | old ID: —**
- Current: Operational lists/summaries have no CSV/Excel/PDF export. Only audit events have an API CSV export (`GET /audit/events/export`), not wired in UI. `frontend/src` has no report/export download components outside audit API usage.
- Expected (market): CSV/XLSX (and PDF for registers/letters) export on reports, attendance/leave/shift lists and audit UI, honoring current filters/permissions/scopes, with safe filename and `text/csv`/spreadsheet content type. Standard HRMS expectation.
- Impact: HR copies tables manually; statutory submissions require spreadsheet exports; audit export exists but is inaccessible.
- Fix: Backend — shared export service (streaming CSV/XLSX writer, optional PDF renderer), endpoint pattern `/reports/{code}/export` and `?format=csv|xlsx` on report/list endpoints; reuse audit export. DB — none. API — export parameters documented; OpenAPI + API_DESIGN. UI — Export dropdown on reports and audit log page (`AuditLogPage.tsx`) with loading/error toast; audit export button uses existing API. Permissions — same read permission + scope as the view; never expand rows via export. Audit/notification — `REPORT_EXPORTED` / `AUDIT_EXPORTED` (existing) audit; no notification.
- Tests: `ReportExportIT` (CSV header+rows match filters, XLSX parse, manager scope, cross-tenant no leak, export without permission 403, large range capped); `AuditLogPage.test.tsx` export button; frontend export util tests.
- Accept: CSV/XLSX download from reports and audit UI matches on-screen filtered data and permissions.
- Effort: M. Dependencies: M9-01; M10-06 (audit UI button).

**GAP-M9-03 | class B | LOW | old ID: —**
- Current: No scheduled report delivery (email digest, saved report schedule). `ADVANCED_REPORTS` exists only as a catalogue feature name in V36 (`V36:100-150`), with no implementation.
- Expected (market): Scheduled/saved reports with recipients, frequency, format and last-run status, gated by plan feature. Standard in Zoho People/Keka (`from general knowledge, unverified`).
- Impact: Management reporting remains manual; plan feature cannot be sold honestly.
- Fix: Backend — report schedule entity + scheduler job (new job type, health coverage) that renders report to CSV/XLSX/PDF and enqueues to the email outbox; saved filters. DB — new migration for schedules + new job name in `sys_job_runs` constraint. API — schedule CRUD + run-now; OpenAPI + API_DESIGN. UI — schedules panel on Reports page. Permissions — `TENANT_ADMIN`/HR with report permissions; `ADVANCED_REPORTS` feature gate (M2-03). Audit/notification — `REPORT_SCHEDULE_CREATED/RUN`; email delivery via outbox.
- Tests: `ScheduledReportIT` (schedule runs at due time, email outbox row created, disabled schedule skipped, cross-tenant recipient rejected, feature-gated); scheduler health test update.
- Accept: A saved report schedule delivers the formatted report to configured recipients on time; job health visible.
- Effort: L. Dependencies: M9-01/M9-02; M2-03; M12-02 scheduler enablement.

**GAP-M9-04 | class C | LOW | old ID: —**
- Current: No custom report builder/advanced BI (drag-drop dimensions/metrics, ad-hoc query builder, charts). Advanced BI is outside README §1.3 scope.
- Expected (market): Self-service custom report builder and analytics dashboards (enterprise HRMS suites).
- Impact: Tenants with bespoke analytics needs must use exports.
- Fix: Roadmap option only — requires README §1.3 change and owner approval; then evaluate a BI/analytics layer over read replicas/reporting views rather than free-form SQL against tenant tables.
- Tests: n/a until approved.
- Accept: n/a.
- Effort: XL. Dependencies: owner decision + PRD change.

**Working well:** four dashboards with role/contract tests, constant query counts, permission/null gating, redesigned admin dashboard, monthly attendance/company summary, leave balances/ledger, audit export API foundation.

---

### M10 — Audit, privacy, security

**Current behaviour.** Transactional audit events with append-only trigger, dual tenant/platform RLS, PII-filtered metadata, request/correlation IDs, tenant/platform audit APIs and UI; CSV export API; retention job (default 365 days) with audited purge path; auth/platform/catalogue/regularization events added. Security: BCrypt, JWT/refresh, RLS, restricted runtime role, trusted-proxy rate limiter, security headers, CORS, secrets from env, prod profile assertion, SMTP/TLS, metrics loopback. Privacy (README §12.5): no privacy notice/consent capture, no personal-data export package, no erasure workflow, no retention config beyond audit rows, no documented breach response procedure.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §18 audit fields, append-only, safe metadata, key actions audited | MET (mostly) | audit schema/trigger/RLS; service; event whitelist V85/V90/V93; gaps M4-07/M8-01 are module coverage residuals |
| §12.5 purpose-based collection | PARTIAL | minimum fields in schema, but no purpose/notice capture |
| §12.5 appropriate notices | MISSING | no privacy notice/consent records |
| §12.5 access restrictions | MET | RLS + permissions; sensitive fields masked |
| §12.5 data accuracy controls | PARTIAL | user edit/change history; no employee correction request workflow (M4-05) |
| §12.5 secure storage | MET | encryption-at-rest scope, envelope encryption, TLS, secret env |
| §12.5 data retention configuration | PARTIAL | only `AUDIT_RETENTION_DAYS`; no policy for employee/attendance/leave/document data |
| §12.5 audit trails | MET | append-only audit + history tables |
| §12.5 data export capability | PARTIAL | audit CSV API only; no personal-data/tenant data export |
| §12.5 secure deletion workflows where legally permissible | MISSING | soft delete only; no DPDP erasure/anonymisation workflow |
| §12.5 personal data breach response procedures | MISSING | OPERATIONS incident checklist covers secret exposure/restore, not breach notification procedure |

**Findings**

**GAP-M10-01 | class A | HIGH | old ID: —**
- Current: No privacy notice text/versioning, no consent capture or withdrawal for employee personal data processing (employee/candidate/third-party), no purpose register in code or UI (`grep -riE "privacy.?notice|consent" backend/src/main frontend/src` finds only shift-swap target consent, unrelated). README §12.5 requires appropriate notices and purpose-based collection.
- Expected: Versioned privacy notice shown and accepted at employee/account creation or first login, with recorded consent (who, when, version, purpose), notice content managed per tenant with platform default, withdrawal/communication path, and retention of consent evidence. Not just a public privacy-policy page.
- Impact: Processing employee personal data without demonstrable notice/consent; DPDP compliance gap; cannot evidence lawful basis.
- Fix: Backend — notice entity (platform default + tenant override), versioned, acceptance records per user/employee with IP/user-agent (safe); consent check for optional processing (photo, bank/statutory fields if kept). DB — new migration for notices/acceptances with RLS + append-only triggers. API — public/authenticated notice fetch, accept/withdraw endpoints, admin notice management; OpenAPI + API_DESIGN. UI — notice panel on first login/profile, admin settings page for notice version, employee notice history. Permissions — admin manage with `TENANT_SETTINGS_MANAGE`; self accept/withdraw. Audit/notification — `PRIVACY_NOTICE_ACCEPTED/WITHDRAWN`, `PRIVACY_NOTICE_PUBLISHED`; notification when a new version is published.
- Tests: `PrivacyNoticeConsentIT` (new user must accept before protected access, record immutable, new version re-prompt, withdrawal recorded, cross-tenant notice isolation, audit rows); `PrivacyNoticePage.test.tsx`.
- Accept: A user cannot use the tenant app without accepting the current notice; consent version/history is stored and auditable; owner/legal approves notice text.
- Effort: L. Dependencies: owner/legal notice content; M12-03 security hygiene.

**GAP-M10-02 | class A | HIGH | old ID: —**
- Current: No personal-data access/export package for an employee (or data subject) and no tenant-wide export of HR data beyond the audit CSV API; README §12.5 requires data export capability. Employee profile API returns data piecemeal but no portable export.
- Expected: Data-subject access export: single employee package (profile, contacts, documents metadata/files, attendance, leave, shifts, salary-free fields, audit trail references) as JSON/CSV/PDF, downloadable by the employee (self) or authorised HR, including source/purpose metadata and generated timestamp; tenant-level export for offboarding (M2-04). Export itself audited; sensitive fields masked/filtered per permission.
- Impact: Employees' access requests cannot be fulfilled; DPDP rights request handling is manual; exit/offboarding data handover missing.
- Fix: Backend — export service composing module repositories in one read transaction with row caps, streaming ZIP/JSON/CSV; async for large packages with expiry; access check for self vs HR. DB — new migration for export jobs/artefacts (or reuse `sys_files`); no schema change to source data. API — `POST /employees/{id}/data-export`, `GET /employees/{id}/data-export/{requestId}`, self `POST /me/data-export`; OpenAPI + API_DESIGN. UI — "Export personal data" on own profile and HR employee 360; status/download list. Permissions — self (own data only) or `EMPLOYEE_READ`/appropriate HR permission; sensitive bank/statutory only with explicit permission and masked/decrypt rules. Audit/notification — `PERSONAL_DATA_EXPORT_REQUESTED/COMPLETED/DOWNLOADED`; notify requester when ready (expiring link).
- Tests: `PersonalDataExportIT` (self export contains only own records; HR export scoped; cross-tenant denied; sensitive fields depend on permission; audit rows; file expires); frontend export test.
- Accept: Employee or HR can generate a complete, permission-appropriate personal-data archive; every export audited.
- Effort: XL. Dependencies: M10-01 (purpose/notice), M3-01/M4-02 file storage for document files, M2-04 tenant export alignment.

**GAP-M10-03 | class A | MEDIUM | old ID: —**
- Current: Deletion is soft delete for business records; no DPDP erasure/anonymisation workflow for an individual's personal data, no retention-triggered deletion of employee/attendance/leave/document data, and no handling of legal-hold/statutory exceptions (`grep -riE "erasure|anonymi[sz]|right to be forgotten" backend/src` = none). README §12.5 requires secure deletion workflows where legally permissible.
- Expected: A controlled erasure/anonymisation workflow: request (data principal or HR), identity verification, legal/statutory check (labour/payroll/audit retention exceptions), approval, irreversible anonymisation or deletion of personal data while preserving required aggregate/statutory records, certificate/audit, and documentation of retained exceptions.
- Impact: Data-subject erasure requests cannot be honoured; personal data accumulates indefinitely; DPDP exposure.
- Fix: Backend — erasure service with per-table anonymisation map (replace names/emails/phones/addresses/docs with tokens; preserve IDs/aggregates and audit references), approval step, dry-run/report; scheduler retention job extension. DB — new migration for erasure requests/approvals + any anonymisation markers; audit whitelist actions. API — `POST /privacy/erasure-requests`, approve/reject/execute endpoints; OpenAPI + API_DESIGN. UI — HR/privacy admin queue + data principal request form; timeline. Permissions — `TENANT_ADMIN`/privacy officer permission (new), approve ≠ requester; platform support optional. Audit/notification — `ERASURE_REQUESTED/APPROVED/COMPLETED/REJECTED`; notify requester and approver.
- Tests: `DataErasureIT` (request → approve → execute anonymises employee/contact/document/attendance/leave personal fields, aggregate/statutory rows preserved, cannot execute without approval, self-approval blocked, cross-tenant denied, audit rows); legal-hold block test.
- Accept: Approved erasure anonymises personal fields irreversibly with a completion report; retained data/exceptions documented; all steps audited.
- Effort: L. Dependencies: owner/legal policy (retention + exceptions); M10-04; M10-01.

**GAP-M10-04 | class A | MEDIUM | old ID: —**
- Current: Retention configuration exists only for audit events (`AUDIT_RETENTION_DAYS`, default 365, scheduler job); no configurable retention for employees, attendance, leave, documents, notifications/outbox, exports or logs, and no documented schedule/disposal report (`grep -riE "retention"` matches audit retention and README/tests only).
- Expected: Tenant/platform-configurable retention periods per data category (with statutory minimums, legal hold/exemptions), scheduled purge/anonymisation jobs for each category, dry-run/reporting, and a documented retention schedule. README §12.5 requires data retention configuration.
- Impact: Data kept longer than needed; storage/cost and breach impact grow; cannot evidence retention compliance.
- Fix: Backend — retention policy entity (category, days, action delete/anonymise, hold flags), jobs per category using safe batch deletes, dry-run summaries; reuse scheduler and audit purge pattern. DB — new migration for retention config + job names; verify append-only/history rules (history rows may need retention rules). API — `GET/PUT /tenant/settings/retention` (constrained by platform min), dry-run endpoint; OpenAPI + API_DESIGN. UI — settings page showing effective periods and last run. Permissions — `TENANT_SETTINGS_MANAGE` with platform floor; platform admin can set minimums. Audit/notification — `RETENTION_CONFIG_UPDATED`, `RETENTION_PURGE_COMPLETED`; no notification.
- Tests: `DataRetentionIT` (categories purge after configured days, floor prevents too-short period, legal hold blocks purge, dry-run leaves data, job health registered, cross-tenant isolation); scheduler tests.
- Accept: Each data category has a configured retention period and a tested job/dry-run; settings are bounded by platform minimums.
- Effort: L. Dependencies: owner/legal retention schedule; M10-07 default decision; M10-03 erasure alignment.

**GAP-M10-05 | class A | MEDIUM | old ID: —**
- Current: `docs/OPERATIONS.md` incident checklist covers 5xx, login failures, cross-tenant concerns, secret exposure and restore; there is no personal-data breach runbook (detection, containment, assessment, notification to Data Protection Board/affected persons within statutory timelines, evidence log, post-incident review), and no breach register/record entity. README §12.5 requires personal data breach response procedures.
- Expected: Documented breach response procedure with roles/contacts, statutory timelines (DPDP), notification templates, evidence preservation, and a breach register with status; tabletop/tested once.
- Impact: A breach would be handled ad hoc; missed notification deadlines increase regulatory exposure.
- Fix: Backend/ops — breach runbook in `docs/OPERATIONS.md` (or `docs/PRIVACY.md`), breach register (new migration with RLS/platform scope) + API/UI for logging incidents and decisions, scheduled reminder for deadlines. DB — new migration `sec_breach_incidents` (platform/tenant scope). API — create/update/list breach incidents for platform admin/privacy officer; OpenAPI + API_DESIGN. UI — platform security/privacy page listing incidents and status. Permissions — PLATFORM_ADMIN or tenant privacy officer; no ordinary tenant users. Audit/notification — `BREACH_INCIDENT_RECORDED/NOTIFIED/CLOSED`; internal notification to security contacts.
- Tests: `BreachRegisterIT` (record/update incident, status transitions, cross-tenant denied, audit rows); runbook review as acceptance.
- Accept: Runbook exists and is approved; breach register works and is audited; owner/legal signs off procedure.
- Effort: M. Dependencies: owner/legal input; M10-01/M10-02 context.

**GAP-M10-06 | class B | LOW | old ID: WF-AUDIT-005 (PARTIAL)**
- Current: Backend CSV export API exists (audited, scope-filtered), but `frontend/src/modules/audit/AuditLogPage.tsx` has no export/download button or handler; users can only read the on-screen list. Old row was marked FIXED although only the API was delivered.
- Expected: Export button on tenant audit log and platform audit pages, using the current filters (date range, action, actor, entity) and showing download progress/errors; exported CSV matches on-screen filtered rows; export audit event recorded.
- Impact: Tenant admins/HR cannot obtain an audit extract for investigations/compliance without API tooling; the API feature is effectively invisible.
- Fix: Backend — expose filter parameters on `/audit/events/export` consistently with list endpoint (or confirm existing parity); ensure streaming and row cap. DB — none. API — document export params; OpenAPI already includes export if exposed (verify snapshot). UI — add Export CSV button on `AuditLogPage.tsx` (tenant + platform views) using current query state; toast on success/failure. Permissions — same `AUDIT_LOG_READ` (platform admin for platform page). Audit/notification — existing `AUDIT_EXPORTED` event (verify it is emitted); no notification.
- Tests: `AuditExportIT` (export filters match list; cross-tenant rows absent; unauthenticated/unauthorized denied); `AuditLogPage.test.tsx` button calls API with filters and handles error.
- Accept: Clicking Export on the audit page downloads a CSV containing exactly the filtered rows; unauthorized roles see no button and API returns 403.
- Effort: S. Dependencies: none.

**GAP-M10-07 | class B | LOW | old ID: WF-AUDIT-004**
- Current: `AuditRetentionProperties` defaults `AUDIT_RETENTION_DAYS=365`; security/workflow events older than 365 days are purged by the daily job unless the operator overrides. Old report deferred this as a product/legal decision; no default change was made.
- Expected: Owner/legal decision on minimum retention (e.g., 3 years / statutory period) and/or exempting security/workflow audit actions from short purge; documented in README/OPERATIONS and reflected in defaults and tests.
- Impact: Short default can destroy audit evidence needed for investigations or statutory/labour requirements; inconsistent with recommended 3-year retention.
- Fix: Owner decision. Backend — if changed: update default in `AuditRetentionProperties`/config, optionally add excluded-action list to purge query; DB — no schema change unless adding retention config entity (M10-04). API — no change. UI — settings display effective retention (M10-04). Permissions — existing `AUDIT_RETENTION` job. Audit/notification — purge event already logged; no notification.
- Tests: `AuditRetentionJobIT` updated (default/floor, excluded actions preserved, boundary date, zero disables).
- Accept: Recorded decision reflected in default + docs + tests.
- Effort: S. Dependencies: owner/legal decision (GAP-M10-07).

**GAP-M10-08 | class B | LOW | old ID: WF-SCHED-005**
- Current: Manual scheduler trigger (`POST /scheduler/jobs/{job}/run`) requires `SCHEDULER_JOB_RUN` and accepts any known job name, including destructive `AUDIT_RETENTION`; the same permission is granted for non-destructive operational jobs. Old report deferred this as a low-severity least-privilege improvement.
- Expected: Separate destructive-job permission (e.g., `AUDIT_RETENTION_RUN`) or role restriction so that operations users who can run accrual/missing-punch jobs cannot trigger permanent audit deletion; UI reflects disabled state; audit records actor/job/params.
- Impact: An HR/ops user with scheduler permission can permanently delete audit rows older than retention window; least-privilege violation.
- Fix: Backend — map job names to required permissions in `SchedulerController` (AUDIT_RETENTION requires new permission; regular jobs keep `SCHEDULER_JOB_RUN`); deny with 403 envelope. DB — new migration seeding `AUDIT_RETENTION_RUN` and granting to `TENANT_ADMIN` (and platform where relevant). API — document per-job permission; OpenAPI unchanged (403 documented). UI — Operations page enables Run only when caller has permission for that job. Permissions — as above. Audit/notification — existing `SCHEDULER_JOB_TRIGGERED` audit; no notification.
- Tests: `SchedulerTenantIsolationIT`/`SchedulerJobIT` (HR with only `SCHEDULER_JOB_RUN` gets 403 for AUDIT_RETENTION; TENANT_ADMIN with new permission succeeds; other jobs unchanged); `OperationsPage.test.tsx`.
- Accept: Destructive retention job cannot be triggered without the dedicated permission; other jobs unaffected.
- Effort: S. Dependencies: none.

**Working well:** append-only transactional audit trail with dual RLS, safe metadata/PII filtering, auth/platform/catalogue/regularization events, audit CSV export API, retention job with sanctioned purge path, security headers/CORS/RLS/least-privilege runtime role, encrypted sensitive fields with mask-only reads, seeded security tests and startup profile assertion.

---

### M11 — Platform quality and UX

**Current behaviour.** React/Vite SPA with lazy routes, permission-filtered shell navigation, pagination/allow-listed sorting/debounced search, empty/error/toast states, confirm dialogs, RHF+Zod forms, responsive layout, accessibility attributes (skip link, focus-managed drawer/dialog, aria-expanded labels); 54 test files/248 tests; Playwright suite present; OpenAPI contract snapshot. No PWA/service worker, no automated axe/WCAG CI gate, no API keys management, no webhooks/inbound integrations; `API_DESIGN.md` §16 deviations table incomplete.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §2.1 React/TS/Vite stack | MET | `frontend/package.json`; baseline build |
| §15 frontend standards | MET | components/pages/structure; lint/tsc/build pass |
| §22 testing strategy (backend/frontend/e2e) | PARTIAL | backend + frontend tests pass; Playwright not run in this audit; no automated a11y |
| §16 REST API design vs implementation | PARTIAL | DOC-004 deviations documented; table misses `/tenant/settings` and shift-assignment paths (GAP-M11-05) |
| §17.4 backend authorization | MET | permission checks across controllers/services; frontend hides as UX only |

**Findings**

**GAP-M11-01 | class B | MEDIUM | old ID: —**
- Current: Web-only responsive SPA; no PWA manifest/service worker/install/offline support (no `manifest.json`/`serviceWorker` in `frontend`; `index.html` standard vite shell).
- Expected (market): Installable PWA with manifest/icons, offline shell/error state, safe caching (no sensitive data offline), and optionally push notifications; mobile-first self-service for attendance/leave. Standard in Keka/greytHR/Zoho People mobile offerings (`from general knowledge, unverified`).
- Impact: Mobile users get browser-only experience; no home-screen app; poor field attendance UX; no push.
- Fix: Backend — none mandatory for PWA; optional Web Push subscription endpoints later. Frontend — add `manifest.webmanifest`, icons, service worker (precache shell only, runtime cache static assets, never cache API/PII), offline fallback, install prompt; audit cache headers. API — no change. UI — add-to-home-screen hint, offline banner. Permissions — none. Audit/notification — optional push subscription audit; no notification.
- Tests: Lighthouse PWA/offline check in CI or manual acceptance; `frontend` unit test for offline banner/service worker registration; verify no API response cached.
- Accept: App installs from Chrome, opens offline with shell + honest offline message, no sensitive API data cached.
- Effort: M. Dependencies: none; security review of cache policy.

**GAP-M11-02 | class B | MEDIUM | old ID: —**
- Current: Accessibility is implemented by convention (focus management, aria attributes, skip link) but there is no automated axe/WCAG check in tests or CI (`grep -ri axe frontend/src frontend/package.json` = none; old QA sign-off recorded "no automated axe run").
- Expected (market): Automated accessibility checks on key pages/forms in CI (axe-core/jest-axe or Playwright axe) with zero serious violations baseline, keyboard/focus tests, contrast tokens; documented WCAG 2.1 AA target. Standard quality expectation for SaaS HRMS.
- Impact: Regressions in accessibility go undetected; legal/procurement accessibility requirements unmet; keyboard/screen-reader users may be blocked.
- Fix: Frontend — add axe test harness for representative pages (login, dashboard, employee form, leave apply, audit list, notifications) and CI step; fix violations found (labels, roles, contrast, table semantics). Backend — none. API — none. UI — fixes from audit. Permissions — none. Audit/notification — none.
- Tests: `a11y.test.tsx` or Playwright axe specs for key routes (no serious/critical violations; keyboard tab/escape on dialogs/drawers).
- Accept: Automated axe run passes on key pages in CI; documented exceptions list is empty or approved.
- Effort: M. Dependencies: Playwright/CI setup (existing workflow).

**GAP-M11-03 | class B | LOW | old ID: —**
- Current: No API key management (create/rotate/revoke, scopes, expiry) and no machine-to-machine authentication; only user JWT login. `API_ACCESS` is advertised in plan features (V36) but no key endpoints exist (`grep -riE "api.?key"` finds none).
- Expected (market): Tenant-scoped API keys with hashed storage, scopes/permissions, expiry/rotation, usage/audit, optional IP allow-list; enables integrations. Standard in Zoho People/Darwinbox/Keka API tiers.
- Impact: Integration partners must use a user login; cannot offer API access commercially; `API_ACCESS` plan feature is unimplemented.
- Fix: Backend — API key entity (hash only, prefix for display), authentication filter mapping key to tenant + scoped service principal, last-used timestamp, optional IP allow-list; route permission checks honor scopes. DB — new migration with RLS + audit whitelist. API — `/tenant/api-keys` create/list/revoke/rotate (secret shown once); OpenAPI + API_DESIGN. UI — API keys settings page with create dialog, one-time secret, revoke/rotate. Permissions — `TENANT_SETTINGS_MANAGE`; key scopes limited by creator's permissions. Audit/notification — `API_KEY_CREATED/REVOKED/ROTATED`; optional email on create/rotate.
- Tests: `ApiKeyIT` (create returns secret once, key authenticates with scopes, revoked key 401, expired key 401, cross-tenant key cannot read other tenant, last-used updated, audit); `ApiKeysPage.test.tsx`.
- Accept: Tenant admin creates a scoped API key and can call permitted endpoints; revoke works immediately; secret never stored plaintext.
- Effort: L. Dependencies: M2-03 (feature enforcement); owner decision on API_ACCESS plan.

**GAP-M11-04 | class B | LOW | old ID: —**
- Current: No outbound webhooks or inbound integration connectors (accounting/payroll/SSO/device); `grep -riE "webhook"` finds none. No integration settings UI.
- Expected (market): Webhook subscriptions for key events (employee created/updated/terminated, leave approved, attendance regularized) with signed payloads, retries/backoff, delivery logs, secret rotation, and event filtering. Standard for HRMS integrations.
- Impact: Tenants/partners cannot react to HR events; manual data sync; blocks ecosystem integrations.
- Fix: Backend — webhook subscription entity, event publisher hooking domain events/outbox, HMAC-SHA256 signature header with timestamp, retry job with exponential backoff and delivery log, auto-disable after repeated failures; reuse scheduler/outbox patterns. DB — new migration for subscriptions/deliveries/RLS. API — `/webhooks` CRUD + test delivery + delivery log; OpenAPI + API_DESIGN. UI — integrations/webhooks settings page showing subscriptions, secrets (masked), recent deliveries and retry. Permissions — `TENANT_SETTINGS_MANAGE`; URL validation (https, block private ranges) to prevent SSRF. Audit/notification — `WEBHOOK_SUBSCRIBED/UPDATED/DELETED/TEST_SENT`; notify admins on auto-disable.
- Tests: `WebhookIT` (subscription delivers signed payload, retry on 5xx then success, 4xx no retry, secret signature verifies, SSRF URL rejected, cross-tenant isolation, delivery log retained); job health test; frontend webhook page test.
- Accept: A configured webhook receives signed events with retry/logging; invalid URLs blocked.
- Effort: L. Dependencies: event catalogue (M8-01 events); M12-02 scheduler; owner priority.

**GAP-M11-05 | class A | LOW | old ID: —**
- Current: `docs/API_DESIGN.md` §"README §16 Deviations (DOC-004)" (line 1955) lists only 6 deviations and states "No other README §16 path is used..."; README §16 also requests `GET/PUT /api/v1/tenant/settings` (unimplemented; org profile is `/org/profile`) and `/api/v1/leave/balances` / shift assignment paths differ (`/employees/{employeeId}/shift-assignments`, `/shifts/...`), which are not listed. The PRD is authoritative and unchanged; the implemented-contract explanation is incomplete.
- Expected: Deviation table lists every README §16 path with either the implemented equivalent or `not implemented` and rationale (e.g., tenant settings represented by org profile), so readers are not misled. No behaviour change in this task.
- Impact: API consumers/doc reviewers assume `/tenant/settings` works or miss shift-assignment routes; support/documentation confusion.
- Fix: Docs/API — update `docs/API_DESIGN.md` deviation table (list `/tenant/settings` as not present/replaced, shift assignment paths, leave balances actual paths) and verify all README §16 paths against controller mappings; add a check/comment in the contract script or docs test if feasible. Backend/DB/UI — none. Permissions — none. Audit/notification — none.
- Tests: Doc review; optional script check mapping README §16 paths to OpenAPI paths.
- Accept: Every README §16 path appears in the deviation table or matches an implemented route.
- Effort: S. Dependencies: none.

**Working well:** TS strict build, lint, 248 unit tests, lazy route splitting, shared UI primitives/dialogs/toasts, URL-synced tabs, permission-filtered navigation, responsive narrow layouts, date/timezone-safe pickers, contract fixtures.

---

### M12 — Operations and release

**Current behaviour.** GitHub Actions CI (backend + frontend) and Playwright workflow; OpenAPI contract script using Testcontainers; health/readiness + Prometheus metrics on loopback in prod; structured logs with request/correlation IDs; backup/restore scripts + executed drill; Operations runbook; 7 scheduler job types with health indicator and manual triggers; `SCHEDULER_ENABLED=false` default (D-64); Flyway V1–V95; Spring Boot 3.4.2 (OSS EOL); docs (RELEASE_CHECKLIST/OPERATIONS/MASTER_ROADMAP) partially stale after V95.

**PRD traceability**

| README requirement | Status | Evidence |
|---|---|---|
| §13 PostgreSQL + Flyway migrations only | MET | 98 migrations present; Flyway-only |
| §19–20 DB env/config | MET | compose + env config; no secrets tracked |
| §21 roadmap phases 1–9 (plus delivered 10–16) | MET | phases delivered; MASTER_ROADMAP/DEVELOPMENT |
| §22 testing strategy | MET (backend/frontend), E2E not run in audit | baseline logs |
| §25 initial release definition | MET | functional scope present; see P0/P1 gaps |
| README §2 Spring Boot 3.x | MET (support lifecycle risk) | `pom.xml:17` 3.4.2; 3.4 OSS ended 2025-12-31 (GAP-M12-01) |

**Findings**

**GAP-M12-01 | class B | HIGH | old ID: PA-13**
- Current: `backend/pom.xml:17` uses Spring Boot 3.4.2; OSS support for 3.4 ended 2025-12-31 (as of 2026-12-23 no free security patches). Supported OSS lines: 4.1 (to 2027-07-31) and 4.2 (to 2027-12-31) per support records checked 2026-12-17.
- Expected: Supported Spring Boot line with all security patches; upgrade on a dedicated branch with the full standard gate; dependencies compatible.
- Impact: Security vulnerabilities in framework/dependencies will not be patched; compliance/security review failure; harder upgrade the longer it waits.
- Fix: Backend — upgrade parent/dependencies and resolve breaking changes (Jakarta/Spring Security/Spring Data/Hibernate, testcontainers, springdoc compatibility), adjust config/security filters as needed; no DB migration expected. API — OpenAPI snapshot may change only if annotations change; contract must stay compatible. UI — none expected. Permissions — security behaviour must remain equivalent. Audit/notification — none.
- Tests: Full `mvn test`, OpenAPI contract, frontend build/tests, smoke auth/attendance/leave/shift flows; dedicated upgrade branch; document version matrix.
- Accept: Build on chosen supported line; 320+ tests, contract and frontend gate green; no behaviour regressions.
- Effort: XL (mostly dependency/test fixes). Dependencies: owner decision on 4.1 vs 4.2; schedule separately from feature work.

**GAP-M12-02 | class B | MEDIUM | old ID: WF-SCHED-001**
- Current: `SCHEDULER_ENABLED=false` by default (D-64); auto-absent, leave accrual/carry-forward, overtime calculation, missing-punch detection, notification outbox retry, audit retention and (new) escalation/scheduled reports do not run automatically in a default deployment; Operations/Release checklist documents disabled state.
- Expected: Scheduler enabled by default in production (or explicit deployment mode) once preconditions are met, with all jobs running and health monitored; manual triggers remain for recovery. Requires owner decision because D-64 was an explicit 1.0 decision.
- Impact: Attendance auto-absent, accrual/carry-forward, overtime and missing-punch jobs only run if manually triggered; balances/notifications lag; product promise of automation not met by default.
- Fix: Config/backend — enable scheduler by default for prod profile (keep dev/test configurable), verify per-job cron env, document enablement preconditions and overrides, ensure job health alerts; no schema change. DB — none. API — no change. UI — Operations page shows enabled/disabled state and last runs. Permissions — existing scheduler perms (M10-08 for destructive). Audit/notification — job health/notifications existing; add alerting guidance.
- Tests: Existing `SchedulerTenantIsolationIT`, `AutoAbsentJobIT`, `LeaveAccrualJobIT`, `ScheduledJobsHealthIT`; add config test asserting prod default; staging run (GAP-M12-04).
- Accept: After owner approval, scheduled jobs run on cron in staging/prod and health is UP; documented rollback to disabled.
- Effort: S (decision + config + verification). Dependencies: owner decision; M12-04; restore drill.

**GAP-M12-03 | class A | HIGH | old ID: PA-15**
- Current: Previously exposed credentials (`.env`), database dumps and `tmp/` are still on the local disk (`tmp/`, `backups/*.dump`, `frontend/test-results/.last-run.json` exist; gitignored). Tracked tree is clean, but rotation/move/delete actions were not done. `tmp/baseline-*.log` created by this audit are logs only, no secrets.
- Expected: Secrets that were ever present in `.env` are rotated (DB passwords, JWT signing material, platform admin password, SMTP creds, encryption key as applicable); dumps moved outside the project folder or secured/deleted per retention; `tmp/` cleaned; sharing via `git archive` or git. README §17.13 secrets outside source control.
- Impact: Anyone with access to old archive/dumps/secrets can compromise environments or data; exposed database dumps contain personal data.
- Fix: Owner/ops actions — rotate credentials at source of truth and update environment/secret store; verify old credentials invalid; move/secure/delete dumps under backup policy; remove `tmp/`; confirm `.gitignore` covers dumps/tmp; record attestation. No code change required (optional docs update to mark PA-15 closed).
- Tests: Ops verification — old credentials fail, new credentials work, tracked tree clean (`git status`), no dump/secret files inside repo, backup location secured, health check after rotation.
- Accept: Owner attests rotation + file relocation/cleanup; commit contains no secrets/dumps; app works with new credentials.
- Effort: S (owner/ops time). Dependencies: owner action (cannot be done by code change).

**GAP-M12-04 | class B | LOW | old ID: S3 staging scheduler run**
- Current: Scheduler integration tests pass locally, but no staging environment run with `SCHEDULER_ENABLED=true` has been performed; all seven job types and health/monitoring are only locally verified.
- Expected: Staging (or disposable production-like) run with scheduler enabled confirming each job executes, records `sys_job_runs`/health and produces expected notifications; backup/restore tested there.
- Impact: Production scheduler enablement risk (cron/timezone/tenant iteration/health) is unverified; D-64 remains in place partly due to this.
- Fix: Ops — provision staging (or disposable stack) with `SCHEDULER_ENABLED=true`, execute all jobs for a test tenant, verify health endpoint/Operations page and notifications, run backup→restore drill in staging, record evidence; then support M12-02 decision. No code change expected unless defects found.
- Tests: Staging verification transcript — job runs table rows, health UP, each job output verified, restore drill.
- Accept: Recorded staging evidence for every job type and restore.
- Effort: M (environment/ops). Dependencies: staging access; M12-02.

**GAP-M12-05 | class A | LOW | old ID: —**
- Current: Docs are stale after V95: `RELEASE_CHECKLIST.md:61-65` says Flyway applies V1–V30 and V30 is latest; line 93 says "all five enablement preconditions"; `docs/OPERATIONS.md` says "Three tenant jobs exist" (lines 48-54) and lists only 3 of 7; `docs/MASTER_ROADMAP.md:18` says migrations V1–V83, line 65 says "six jobs", branch field still `stabilize/2026-12-17`; `docs/MASTER_DEVELOPMENT.md` references old audits and pre-V95 state; role/permission count statements may be stale.
- Expected: Release/operations/roadmap docs match current V95 code and job list, rate-limit endpoints and role permissions; release checklist reflects actual gate and latest migration (verify V95 head); links point to this report after cleanup.
- Impact: Operators follow outdated migration/job/checklist instructions; audit/readiness reviews get conflicting facts.
- Fix: Docs — update RELEASE_CHECKLIST (latest migration head, job count/preconditions, rate-limit endpoints, DB checks), OPERATIONS scheduled jobs table, MASTER_ROADMAP migration/branch/deferred items, MASTER_DEVELOPMENT source-of-truth links; update as part of cleanup commit. Code/DB/UI — none. Permissions — none. Audit/notification — none.
- Tests: Doc review/consistency check; grep for V83/V1–V30/six jobs references.
- Accept: Docs state V95/current 7 job types and link to `GAP_AUDIT_AND_FIX_PLAN.md`; no stale migration/job counts remain.
- Effort: S. Dependencies: report cleanup (Phase 5).

**Working well:** CI gates, OpenAPI contract snapshot/check, 320 backend tests, frontend 248 tests/build, backup/restore runbook + drill, health/metrics separation, scheduler job-run audit idempotency, trusted-proxy rate limiting, RLS/least-privilege runtime role, structured logs, release checklist structure.

---

## 5. Market Comparison Matrix

Comparison target: modern SaaS HRMS products for Indian businesses (Keka, greytHR, Zoho People, Darwinbox and similar). Sources are general product knowledge and are **unverified** unless marked as README/PRD. Market columns: `Yes` = standard in most products; `Some` = in some tiers/modules.

| Capability | Typical in market | Polar | Class | Source |
|---|---|---|---|---|
| Email/password, JWT, refresh rotation, lockout, reset/verification | Yes | Yes | — | README §5.1; code |
| MFA/2FA (TOTP, recovery codes) | Some | No | B (M1-01) | General knowledge, unverified |
| SSO (Google/Microsoft OIDC/SAML) | Some (mid/enterprise) | No | B (M1-02) | General knowledge, unverified |
| Change own password | Yes | No | B (M1-03) | General knowledge, unverified |
| Session/device list and revoke | Some | No | B (M1-04) | General knowledge, unverified |
| Custom roles / permission builder | Yes (mid/enterprise) | Partial (read-only) | B (M1-05) | General knowledge, unverified |
| Tenant isolation / RLS / RBAC | Yes | Yes | — | README §4.2/§5.3; tests |
| Plan limits and usage display | Yes | Partial (employees/branches; features unenforced) | B (M2-03) | General knowledge, unverified |
| Self-serve plan upgrade/downgrade | Yes | No | B (M2-02) | General knowledge, unverified |
| Billing/invoicing/GST | Yes | No | C (M2-05) | README §1.3; general knowledge |
| Tenant offboarding/data export | Yes | No | B (M2-04) | General knowledge, unverified |
| Organization profile and masters | Yes | Yes | — | README §6; code |
| Logo upload | Yes | No (URL only) | B (M3-01) | General knowledge, unverified |
| Multi-entity/company group | Some | No | B (M3-02) | General knowledge, unverified |
| Employee custom fields | Yes | No | B (M3-03) | General knowledge, unverified |
| State/establishment/branch holiday calendars | Yes | Partial (work location only) | A (M3-04) | README §12.3; V17 |
| Job grades/cost centres/positions | Yes | Yes (reference only) | D (M3-05) | README §6.2; code |
| Employee profile/360/history | Yes | Yes | — | README §7; code |
| Bulk employee import/update (CSV/Excel) | Yes | No | B (M4-01) | General knowledge, unverified |
| Document upload/storage + expiry alerts | Yes | Partial (metadata only) | B (M4-02) | General knowledge, unverified |
| Profile photo upload | Yes | No (URL only) | B (M4-03) | General knowledge, unverified |
| Onboarding checklist/workflow | Yes | No (dashboard setup only) | B (M4-04) | General knowledge, unverified |
| Employee change-request approval | Some | No | B (M4-05) | General knowledge, unverified |
| Letter templates + e-sign | Some | No | B (M4-06) | General knowledge, unverified |
| Bank/statutory IDs (Aadhaar/PAN) | Yes | Yes (built) | D (M4-10) | README §7.2 excludes; V45/V46 |
| Payroll / full-and-final settlement | Yes (separate module) | No | C (M4-09) | README §1.3 |
| Self-service punch, regularization, locks | Yes | Yes | — | README §8; code |
| Overtime, missing punch, comp-off | Yes | Yes | — | Phase 13; code |
| IP/network restriction for punches | Some | No | B (M5-01) | General knowledge, unverified |
| Biometric/GPS/facial attendance | Yes (some products) | No | C (M5-04) | README §8.3 excludes |
| Month-end muster roll + export | Yes | No | B (M5-02) | General knowledge, unverified |
| Split attendance sessions | Some | No | B (M5-03) | General knowledge, unverified |
| Leave types/policies/balances/ledger | Yes | Yes | — | README §9; code |
| Leave policy applicable employee categories | Yes | No | A (M6-01) | README §9.3; V21 |
| Sandwich rule | Some | No | B (M6-02) | General knowledge, unverified |
| Optional/restricted holidays | Yes (India) | No | B (M6-03) | General knowledge, unverified |
| Approval delegation | Yes | No | B (M6-04) | General knowledge, unverified |
| Cancel/reverse approved leave | Yes | No | B (M6-05) | General knowledge, unverified |
| Scheduled escalation | Yes | Partial (lazy only) | B (M6-06) | General knowledge, unverified |
| Leave encashment | Yes | Partial (admin-only) | B (M6-07) | General knowledge, unverified |
| Manual comp-off adjustment | Yes | No | B (M6-08) | General knowledge, unverified |
| Employee category/establishment config for labour-code rules | Yes (India compliance) | No | A (M6-10) | README §12.4; grep |
| Shift masters/assignments/overnight/swap | Yes | Yes | — | README §10; code |
| Roster calendar + bulk assignment | Yes | No | B (M7-01) | General knowledge, unverified |
| Split shifts | Some | No | B (M7-02) | General knowledge, unverified |
| Shift auto-end on termination | Yes | No (login revoked only) | B (M7-03) | Old fix note; code |
| Workflow engine + inbox/outbox | Yes | Partial (core events) | B (M8-01) | V85; code |
| Unified approval inbox | Yes | No | B (M8-02) | General knowledge, unverified |
| Notification preferences | Yes | No | B (M8-03) | General knowledge, unverified |
| Noticeboard/announcements | Some | No | B (M8-04) | General knowledge, unverified |
| Global search incl. requests | Some | Partial (pages/employees) | B (M8-05) | General knowledge, unverified |
| Role dashboards | Yes | Yes | — | README §11; tests |
| Standard reports + exports | Yes | No | B (M9-01, M9-02) | General knowledge, unverified |
| Scheduled reports | Some | No | B (M9-03) | General knowledge, unverified |
| Custom report builder / advanced BI | Some (enterprise) | No | C (M9-04) | README §1.3 |
| Append-only audit trail + retention job | Yes | Yes (mostly) | — | README §18; code |
| Audit export in UI | Yes | Partial (API only) | B (M10-06) | Code; `AuditLogPage.tsx` |
| DPDP privacy notice/consent | Yes (India) | No | A (M10-01) | README §12.5 |
| Personal-data access/export package | Yes | No | A (M10-02) | README §12.5 |
| Erasure/anonymisation workflow | Some | No | A (M10-03) | README §12.5 |
| Data retention configuration | Yes | Partial (audit only) | A (M10-04) | README §12.5 |
| Breach response procedure/register | Yes | No | A (M10-05) | README §12.5 |
| Responsive web UI / pagination / search / empty states | Yes | Yes | — | Frontend baseline |
| PWA/mobile app | Yes | No (responsive only) | B (M11-01) | General knowledge, unverified |
| Automated accessibility checks | Some | No | B (M11-02) | General knowledge, unverified |
| API keys for integrations | Some | No | B (M11-03) | General knowledge, unverified |
| Webhooks | Some | No | B (M11-04) | General knowledge, unverified |
| CI, backups/restore, health/metrics | Yes | Yes | — | CI/scripts; runbooks |
| Supported framework line / security patches | Yes | No (Boot 3.4.2 EOL) | B (M12-01) | `pom.xml:17`; PA-13 |
| Scheduler enabled by default | Yes | No (disabled by default) | B (M12-02) | D-64; config |

---

## 6. Fix Plan

Rules: every class A (16) and class B (48) gap appears in **exactly one** phase below; class C (4) and D (2) are not scheduled for implementation. Order inside a phase is the recommended sequence.

### P0 — Security and data integrity (release blocker for production)

| Order | Gap | Severity | Summary | Depends on |
|---:|---|---|---|---|
| 1 | GAP-M12-03 (PA-15) | HIGH A | Owner rotates exposed credentials, moves dumps, cleans `tmp/` | owner/ops |
| 2 | GAP-M12-01 (PA-13) | HIGH B | Spring Boot upgrade to supported line on dedicated branch | owner choice 4.1/4.2 |
| 3 | GAP-M2-01 | MEDIUM A | Immediate access-token invalidation on tenant suspend | none |
| 4 | GAP-M1-06 | MEDIUM A | Rate-limit all auth POST endpoints | none |
| 5 | GAP-M1-01 | HIGH B | MFA/TOTP for privileged accounts | encryption helper |
| 6 | GAP-M4-07 | MEDIUM A | Audit employee-document CRUD | new V-migration whitelist |
| 7 | GAP-M4-08 | LOW A | Reject DELETE for ACTIVE employees | none |
| 8 | GAP-M6-09 | LOW A | Fail-closed legacy leave-reject stage guard | none |
| 9 | GAP-M10-08 | LOW B | Separate permission for destructive retention trigger | new permission seed |

**P0 risks:** Spring Boot major upgrade can break tests/runtime; run alone on a branch, do not combine with feature work. Token epoch cache must not bypass tenant isolation. MFA enrolment needs recovery path.
**Rollback:** config/permission changes are forward-fix migrations (V96+); Boot upgrade is a branch revert; owner credential rotation is irreversible but verified before old creds are discarded.
**Exit gate:** P0 items merged; `mvn test` + frontend baseline + OpenAPI contract green; owner attests PA-15; suspending a tenant returns 401 on old access token; MFA login flow test passes; no ACTIVE-employee DELETE; document CRUD audited; destructive retention trigger forbidden without new permission.

### P1 — PRD gaps (README-required)

| Order | Gap | Severity | Summary | Depends on |
|---:|---|---|---|---|
| 1 | GAP-M10-01 | HIGH A | Privacy notice versions + consent capture/withdrawal | owner/legal notice text |
| 2 | GAP-M10-02 | HIGH A | Personal-data access/export package | M10-01; M3-01/M4-02 storage |
| 3 | GAP-M10-03 | MEDIUM A | Erasure/anonymisation workflow | legal retention/exceptions; M10-04 |
| 4 | GAP-M10-04 | MEDIUM A | Retention configuration per data category + jobs | legal schedule; M10-07 decision |
| 5 | GAP-M10-05 | MEDIUM A | Breach response runbook + breach register | owner/legal input |
| 6 | GAP-M6-10 | MEDIUM A | Employee category / establishment / working-conditions config (labour-code enablement) | labour-law validation |
| 7 | GAP-M6-01 | MEDIUM A | Leave policy applicable employee categories | M6-10 |
| 8 | GAP-M3-04 | LOW A | Branch/state/establishment holiday calendars | none |
| 9 | GAP-M11-05 | LOW A | Complete API_DESIGN §16 deviation table | none |
| 10 | GAP-M12-05 | LOW A | Update stale release/operations/roadmap docs after V95 | cleanup commit |

**P1 risks:** privacy/erasure touches personal data irreversibly; require approval workflow, dry-run and backups. Policy-scoping changes must preserve existing tenant behaviour (null = default). Legal sign-off needed for notice/retention/breach timelines.
**Rollback:** new tables are additive; anonymisation cannot be rolled back — restrict to approved requests with dry-run and backup verification. Docs changes are revertible.
**Exit gate:** Privacy notice blocks app use until accepted; personal-data export and erasure tests pass; retention config/jobs tested; breach runbook approved and register works; employee category resolves leave policies; branch holiday calendars resolve; §16 deviation table complete; docs match current head/job count.

### P2 — High-value in-scope market gaps

| Order | Gap | Severity | Summary | Depends on |
|---:|---|---|---|---|
| 1 | GAP-M4-01 | HIGH B | Bulk employee CSV/XLSX import + template/errors | shared storage/upload; plan limits |
| 2 | GAP-M8-01 | HIGH B | Notifications for overtime/missing-punch/shift/rotation/encashment | new template migration |
| 3 | GAP-M9-01 | HIGH B | Standard reports hub | M5-02; M9-02 |
| 4 | GAP-M4-02 | MEDIUM B | Document file upload/download + expiry alerts | storage adapter; scheduler |
| 5 | GAP-M9-02 | MEDIUM B | CSV/XLSX export helper + report/export UI | M9-01 |
| 6 | GAP-M5-02 | MEDIUM B | Muster roll view + export | M9-02 |
| 7 | GAP-M2-04 | MEDIUM B | Tenant offboarding/export | M10-02; owner decision |
| 8 | GAP-M2-03 | MEDIUM B | Enforce/sync advertised plan features | M2-02; M11-03 if API_ACCESS kept |
| 9 | GAP-M2-02 | MEDIUM B | Self-serve plan change + history/audit | owner billing choice |
| 10 | GAP-M6-05 | MEDIUM B | Cancel/reverse approved leave atomically | none |
| 11 | GAP-M6-06 | MEDIUM B | Scheduled leave-escalation job + audit/notifications | scheduler enablement |
| 12 | GAP-M6-02 | MEDIUM B | Sandwich rule per leave policy | policy model (M6-01) |
| 13 | GAP-M6-04 | MEDIUM B | Approval delegation | workflow resolver |
| 14 | GAP-M7-01 | MEDIUM B | Roster calendar + bulk shift assignment | M8-01 |
| 15 | GAP-M8-02 | MEDIUM B | Unified approvals inbox | deep links |
| 16 | GAP-M1-03 | MEDIUM B | Change own password | none |
| 17 | GAP-M1-02 | MEDIUM B | OIDC/SAML SSO | M1-05 optional |
| 18 | GAP-M3-02 | MEDIUM B | Multi-entity/legal-entity model | owner model decision |
| 19 | GAP-M3-03 | MEDIUM B | Custom fields | none |
| 20 | GAP-M4-04 | MEDIUM B | Onboarding checklist | notification templates |
| 21 | GAP-M4-05 | MEDIUM B | Employee change-request approval | M8-02 optional |
| 22 | GAP-M4-06 | MEDIUM B | Letter templates + e-sign | M4-02 storage; provider choice |
| 23 | GAP-M5-03 | MEDIUM B | Split attendance sessions | owner timing; M7-02 |
| 24 | GAP-M7-02 | MEDIUM B | Split shifts | owner timing; M5-03 |
| 25 | GAP-M7-03 | MEDIUM B | Auto-end shift assignments on termination | M8-01 |
| 26 | GAP-M11-01 | MEDIUM B | PWA shell/install/offline | security cache review |
| 27 | GAP-M11-02 | MEDIUM B | Automated accessibility (axe) gate | CI |
| 28 | GAP-M12-02 | MEDIUM B | Scheduler enabled by default in prod | owner decision; M12-04 |

**P2 risks:** scope is large; sequence by release value (bulk import, notifications, reports/muster first). Bulk import/multi-entity/split sessions touch large schemas and need migrations + backfill; schedule as separate releases. Reports must reuse existing object scopes to avoid data leaks. PWA cache must exclude API/PII. SSO/multi-entity are XL and may ship after 1.0.1.
**Rollback:** additive tables/endpoints; feature flags for plan enforcement, scheduler default, and PWA; forward-fix migrations only. Bulk import dry-run/rollback by row report.
**Exit gate:** each shipped release passes backend/frontend/contract gates; import/muster/export/notification tests green; cross-tenant tests for every new endpoint; reports scoped; notifications create inbox+outbox rows; owner-approved timing for XL items.

### P3 — Polish

| Order | Gap | Severity | Summary | Depends on |
|---:|---|---|---|---|
| 1 | GAP-M10-06 | LOW B | Audit export button in UI | none |
| 2 | GAP-M10-07 | LOW B | Audit retention default decision | owner/legal; P1 retention policy |
| 3 | GAP-M8-03 | LOW B | User notification preferences | M8-01 |
| 4 | GAP-M8-05 | LOW B | Global search incl. requests | deep links |
| 5 | GAP-M8-04 | LOW B | Tenant noticeboard (owner decision) | M8-01 |
| 6 | GAP-M1-04 | LOW B | Session/device list + revoke | M1-03 UI |
| 7 | GAP-M1-05 | LOW B | Custom role/permission write API + UI | audit whitelist |
| 8 | GAP-M3-01 | LOW B | Logo upload | storage adapter |
| 9 | GAP-M4-03 | LOW B | Profile photo upload | storage adapter |
| 10 | GAP-M5-01 | LOW B | IP allow-list per location/branch | none |
| 11 | GAP-M6-03 | LOW B | Optional/restricted holidays | M3-04 |
| 12 | GAP-M6-07 | LOW B | Encashment self-service split (owner decision) | owner |
| 13 | GAP-M6-08 | LOW B | Manual comp-off adjustment | none |
| 14 | GAP-M9-03 | LOW B | Scheduled reports | M2-03; scheduler |
| 15 | GAP-M11-03 | LOW B | API keys | M2-03; owner API plan |
| 16 | GAP-M11-04 | LOW B | Webhooks | M8-01 events; scheduler |
| 17 | GAP-M12-04 | LOW B | Staging scheduler verification + restore drill | staging |

**P3 risks:** low individually; do not let PWA/API keys/webhooks distract from P0/P1. Logos/photos require content-type/SSRF/size validation. IP allow-list needs trusted-proxy correctness.
**Rollback:** each item is additive/flag-gated; migrations forward-fix.
**Exit gate:** audit UI export works; chosen policy decisions reflected in code/docs; new endpoints tested with cross-tenant cases; no regression in baseline gates.

### Roadmap — Class C only (requires PRD change + owner approval before any work)

| Gap | Summary | Business value | Exact PRD change needed |
|---|---|---|---|
| GAP-M2-05 | Invoicing/GST payments | Commercial billing of paid plans | README §1.3/§25 allow billing/payment module |
| GAP-M4-09 | Payroll / full-and-final settlement | Complete salary/F&F processing | README §1.3 allow payroll; define statutory calculation scope |
| GAP-M5-04 | Biometric/GPS/facial attendance | Device and field attendance | README §8.3 change to allow methods + DPDP biometric assessment |
| GAP-M9-04 | Custom report builder / advanced BI | Self-service analytics | README §1.3 allow advanced BI/reporting |

### Class D — Owner keep/remove decisions (not in phases)

| Gap | Built feature | Options | Recommendation |
|---|---|---|---|
| GAP-M3-05 | Job grades, cost centres, positions (reference-only) | Keep as documented extension / remove | Keep; add docs note that they are optional reference data beyond §6.2 and not linked to payroll |
| GAP-M4-10 | Bank accounts + statutory IDs (Aadhaar/PAN/UAN/ESIC/passport) | Keep with PRD amendment / remove | Keep (already encrypted, masked, audited) and record an explicit owner-approved PRD amendment; otherwise remove before 1.0 |

---

## 7. Owner Decisions Required

| # | Decision | Options | Recommendation |
|---:|---|---|---|
| 1 | PA-13 / GAP-M12-01 Spring Boot line | (a) 4.1 conservative (OSS to 2027-07-31), (b) 4.2 latest (OSS to 2027-12-31), (c) stay on 3.4.2 with risk acceptance | (b) upgrade to 4.2 on a dedicated branch with full gate; do not combine with feature work |
| 2 | PA-15 / GAP-M12-03 secret rotation and data cleanup | (a) owner rotates + moves dumps + deletes `tmp/` now; (b) defer with written risk acceptance | (a) do immediately; production credentials exposed to old archive cannot be considered safe |
| 3 | GAP-M4-10 bank/statutory scope drift vs README §7.2 | (a) keep and amend scope statement; (b) remove feature before 1.0 | (a) keep with DPDP controls and explicit owner-approved scope amendment; removing loses encrypted/audited functionality |
| 4 | GAP-M3-05 extra org masters | (a) keep as reference-only optional data; (b) remove | (a) keep; document as beyond §6.2, not linked to payroll |
| 5 | GAP-M10-07 audit retention default | (a) keep 365 days; (b) raise to 1095 days / statutory period; (c) exclude security/workflow actions from short purge | (b) 36 months default or at least (c) for security/workflow actions; requires legal confirmation |
| 6 | GAP-M10-01..05 DPDP policy content | (a) approve notice text, retention schedule, breach timeline and erasure exceptions; (b) treat as post-1.0 | (a) approve before production with qualified Indian privacy counsel; DPDP is README §12.5 mandated |
| 7 | GAP-M12-02 scheduler default | (a) enable by default in prod after staging verification; (b) keep opt-in | (a) enable after GAP-M12-04 staging evidence + restore drill; alert on failed jobs |
| 8 | GAP-M6-07 leave encashment self-service | (a) employee request + HR approval; (b) remain admin-only | (a) if tenants ask for it; otherwise (b) with UI/docs clearly stating admin-only |
| 9 | GAP-M7-02 / GAP-M5-03 split shifts and split attendance sessions | (a) 1.0.1 together; (b) post-1.0; (c) drop | (b) post-1.0 unless a pilot tenant requires split shifts; they share schema impact |
| 10 | GAP-M2-04 tenant offboarding/deletion | (a) implement suspend + archive + export + scheduled purge; (b) soft-delete only; (c) keep indefinite suspension | (a) implement with grace period; needed for exit contracts and DPDP retention |
| 11 | GAP-M8-04 noticeboard | (a) post-1.0; (b) skip | (b) skip for 1.0; notifications cover urgent communication |
| 12 | GAP-M2-05 invoicing, GAP-M4-09 payroll/F&F, GAP-M5-04 biometrics/GPS/facial, GAP-M9-04 custom report builder | Approve PRD change or keep excluded | Keep excluded for 1.0; revisit with PRD change only |
| 13 | GAP-M11-03/M11-04 API keys and webhooks priority | (a) 1.0.1; (b) post-1.0; (c) drop API_ACCESS from plans | (b) post-1.0 unless paying tenants need integrations; meanwhile remove/disable API_ACCESS feature advertising |
| 14 | GAP-M2-02/M2-03 billing provider and plan change | (a) platform-admin plan assignment first, payment provider later; (b) integrate provider now | (a) platform-admin change + enforce existing features first; choose payment provider when commercial launch is set |
| 15 | GAP-M1-01/M1-02 MFA and SSO priority | (a) MFA in 1.0 security phase, SSO in 1.0.1; (b) both 1.0; (c) both post-1.0 | (a) MFA in P0; SSO after 1.0 unless an enterprise pilot requires it |
| 16 | GAP-M3-02 multi-entity model | (a) single tenant with legal entities; (b) separate tenants; (c) defer | (c) defer until a group tenant requires it; (a) is the right long-term model |
| 17 | GAP-M4-06 e-sign provider | (a) internal acknowledgement only; (b) third-party e-sign provider | (a) for 1.0; add provider if legally required |
| 18 | GAP-M12-04 staging environment | (a) provision staging now for scheduler/restore verification; (b) rely on disposable local stack | (a) staging is the only way to close the unverified scheduler/monitoring items |

**Owner actions on disk (not deleted or altered by this audit):** `tmp/` (baseline/audit logs; safe to clean by owner), `frontend/test-results/.last-run.json` (test artefact; gitignored), `backups/*.dump` (database dumps; move outside the project folder and secure/delete per backup policy). The tracked tree contains none of these files.

---

## 8. Not Verified and Assumptions

### 8.1 Not verified

1. **Playwright E2E suite was not run.** The local stack on 8080/5173 uses the persistent dev database `polar-hrms-postgres`; running specs would write non-disposable data. No disposable stack was configured. All 15 specs and the persona journeys are NOT VERIFIED in this audit; prior reports claim 30/30 on clean volume.
2. **No runtime API/UI walkthrough.** The audit was read-only; feature presence/absence is established from code, migrations, controller mappings, routes and tests, not from live requests or screenshots. Only health HTTP 200 was observed for the existing local stack.
3. **Staging scheduler run** with `SCHEDULER_ENABLED=true` is NOT VERIFIED (no staging environment); only local integration tests pass.
4. **Screenshots** in `docs/assets/*-audit/` and prior stabilization screenshots were not manually reviewed for visual correctness/accessibility.
5. **Full-file review not achieved.** Approximately 101 of 540 backend Java files, 34 of 102 backend resources, 22 of 77 test files, 72 of 227 frontend src files, 4 of 15 E2E specs and 8 of 20 docs were read in full/targeted. The rest were searched (controllers, routes, service names, migration names, grep patterns). Coverage table in §2.2 lists the gaps. Claims about absence rely on repo-wide grep over those trees and could miss dynamically constructed/reflective behaviour.
6. **Old tests were not re-run individually per finding.** The full `mvn test` (320 tests) and frontend suites passed; DONE classifications rely on code inspection plus the passing suite, not on re-running a named test per old row.
7. **Market comparison is from general knowledge, unverified.** No vendor pages were fetched; confirm specific features/tier availability before quoting to customers.
8. **Line-ending-only changes:** `git status` was clean at start; no line-ending normalization was performed. `git diff --stat --ignore-space-at-eol` is reported after cleanup.
9. **OpenAPI snapshot** matched; no snapshot was changed by this audit. `docs/audit/openapi.json` is preserved for the contract check.
10. **`docs/audit/openapi.json`** was not read line by line; only the contract check was executed.

### 8.2 Assumptions

1. README §1–§26 is the PRD; README §16 endpoints are proposals and `docs/API_DESIGN.md` is the implemented contract, with deviations documented (DOC-004). README was not edited.
2. Old report history (counts, commit references, prior Playwright passes) is accepted as historical record only; it was not treated as proof of current behaviour.
3. Deferred rationales in old reports (payroll, split shifts, split sessions, noticeboard, audit retention, encashment self-service) are product-owner decisions, not technical limitations; they remain owner decisions in §7.
4. The local dev/prod Spring profiles, env var names and migration head (V95) reflect the current repository; deployment-specific secrets/config were not inspected (`database/.env`, root `.env` not opened per rules).
5. `V85`'s stale comment referencing `WORKFLOW_AUDIT.md`, CHANGELOG historical mentions, and other applied migrations are left unchanged per the no-edit-applied-migrations/no-CHANGELOG-history rule; they are historical references, not broken links requiring code changes.
6. Class A/B/C/D assignments follow the README scope rules; any PRD change for class C or D requires explicit owner approval and is not part of this fix plan.
7. The cleanup in Phase 5 (deleting the four old reports, fixing links) is documentation hygiene only; it does not change application behaviour, tests, migrations or configuration.


---

## 9. Fix Status

This is the only progress file. Status values: `TODO`, `DONE`, `PARTIAL`, `BLOCKED`, `DEFERRED`, `NOT A GAP`.
Start of remediation: branch `fix/gap-remediation` from `a5c3733` (audit changes already committed in `a5c3733`; working tree clean).

### 9.1 Baseline gate (start of remediation)

| Check | Command | Result | Evidence |
|---|---|---|---|
| Backend tests | `cd backend && mvn test` | PASS on Spring Boot 4.2.1: 320 tests, 0 failures, 0 errors | `tmp/boot42-full2.log` (commit `fcf1a3a`). The first 3.4.2 run was disturbed by a mid-run recompile and was superseded by the clean 4.2.1 run. |
| Frontend typecheck/lint/test/build | `cd frontend && npx tsc -b && npm run lint && npm test && npm run build` | PASS: 0 lint warnings/errors, 248 tests, build exit 0 | `tmp/baseline-frontend.log` |
| OpenAPI contract | `bash scripts/check-openapi-contract.sh` | PASS exit 0 | `tmp/boot42-contract.log` |
| Playwright E2E | `cd frontend && npx playwright test` (disposable DB `127.0.0.1:55432`) | 30/31 passed on first run; 1 stale selector fixed in GAP-PW-01; targeted rerun passes | `tmp/baseline-playwright2.log`, `tmp/baseline-playwright-fix.log` |

Baseline Playwright new gap: **GAP-PW-01** (stale dashboard smoke selector; fixed before feature work, commit `1a9f2f9`).


#### Release gate results

| Release | Check | Command | Result | Evidence |
|---|---|---|---|---|
| R0 (P0) | Backend tests | `cd backend && mvn test` | 334 tests run, 333 pass; `DuplicateEmailUpgradeIT` expected migration head 95 and was updated to V99 (`ea5b168`), targeted rerun passes; full log before the fix shows no other failures | `tmp/r0-mvn.log`, `tmp/r0-dupemail.log` |
| R0 (P0) | Frontend typecheck/lint/test/build | `cd frontend && npx tsc -b && npm run lint && npm test && npm run build` | PASS exit 0 | `tmp/r0-frontend.log` |
| R0 (P0) | OpenAPI contract | `bash scripts/check-openapi-contract.sh` | PASS exit 0 after MFA snapshot regeneration | `tmp/openapi-mfa.log` |
| R0 (P0) | Playwright E2E | disposable DB `127.0.0.1:55432`, backend V96-V99 applied | 31/31 passed | `tmp/r0-playwright.log` |

### 9.2 Owner decisions applied

- Decision 1: Spring Boot 4.2 upgrade on branch `chore/spring-boot-4.2`, alone; fall back to 3.4.2 and mark BLOCKED if not green.
- Decision 2: keep bank/statutory IDs; amend README 7.2 (optional, encrypted, masked).
- Decision 3: keep job grades/cost centres/positions; document in MASTER_DEVELOPMENT.
- Decision 4: build DPDP mechanisms; placeholder notice (does not block app use), retention dry-run, erasure execution disabled by default.
- Decision 5: keep 365-day audit retention; exempt security/workflow actions from purge.
- Decision 6: optional TOTP + recovery codes for privileged accounts.
- Decision 7: platform admin changes plans; no payment provider; stop advertising `API_ACCESS`, `API_CALLS_PER_MONTH`, `ADVANCED_REPORTS`.
- Decision 8: leave encashment stays admin-only; UI and docs say so.
- Decision 9: e-sign is internal acknowledgement only.
- Decision 10: tenant offboarding = grace period, export, archive; permanent purge disabled by default.
- Decision 11: scheduler stays off by default (no staging).
- Deferred (do not build): M1-02, M3-02, M5-03, M7-02, M8-04, M11-03, M11-04.
- Excluded class C: M2-05, M4-09, M5-04, M9-04.
- Blocked on owner: M12-03, M12-04, M12-02.

### 9.3 Gap status table

**Final verification (2026-12-25, branch `fix/gap-remediation`):** backend `mvn test` from clean Testcontainers databases: 421 tests, 0 failures, 0 errors. Frontend: tsc, lint, 310 tests and production build pass. OpenAPI contract script: snapshot matches the committed contract. Playwright on a clean disposable stack with `EMAIL_VERIFICATION_REQUIRED=true`: 34/34 pass (one retry of `org-core-hr-smoke`). Backup/restore drill with `database/backup.sh` and `database/restore.sh`: restored database had 1 tenant user and 1 `ORG_LOGO` stored-file row; restored stored file content SHA-256 matched the original. Security tests passed: `TenantRoleAdminIT` (custom roles, permission ceiling, system-role immutability, cross-tenant isolation) and `OrgProfileLogoIT` (SVG/HTML/fake PNG/oversize rejection, replacement and cross-tenant isolation). CI e2e workflow now sets `EMAIL_VERIFICATION_REQUIRED=true`, `APP_STORAGE_ROOT` and `APP_PLATFORM_ADMIN_EMAIL`; Playwright global setup verifies the seeded demo admin when verification is required.

| Gap | Status | Commit | Tests | Notes |
|---|---|---|---|---|
| GAP-M1-01 | DONE | `bbf3daf` | `MfaLoginIT` 5 pass; `AuthFlowIT` 16 pass; `RateLimitFilterTest` 7 pass; `SecuritySettingsPage.test.tsx` 3 pass; `LoginPage.test.tsx` 6 pass; `AuthContext.test.tsx` 3 pass; OpenAPI contract script exit 0 | V99 adds encrypted TOTP credentials + hashed single-use recovery codes with RLS, `MFA_MANAGE`, `AUTH_MFA_*` audit actions. Login returns `mfaRequired` + challenge token with no tokens until `/auth/mfa/challenge` verifies TOTP/recovery; wrong codes share lockout. Enrol/verify/status/disable/admin-reset endpoints, security settings UI and login challenge step; OpenAPI snapshot regenerated. |
| GAP-M1-02 | DEFERRED | — | — | Deferred by owner (SSO, do not build) |
| GAP-M1-03 | DONE | `2cf8a71` | `AuthFlowIT` 17 pass; `ChangePasswordDialog.test.tsx` pass; full backend `mvn test` 406 pass (one OpenAPI snapshot failure regenerated, then `OpenApiContractIT` pass); frontend tsc/lint/test/build pass; Playwright 31/31 on disposable DB | V116 adds `POST /api/v1/auth/change-password` with current-password check, shared password policy, full refresh-token revocation, fresh refresh cookie, `AUTH_PASSWORD_CHANGED` audit and best-effort notice email; My Profile dialog |
| GAP-M1-04 | DONE | `8e97ebe` | `AuthSessionsIT` 1 pass; `AuthFlowIT` 17 pass; `SessionsSection.test.tsx` 2 pass; tsc pass; full gate pass (backend 416 incl. two migration-head assertions fixed then rerun pass; frontend 310; OpenAPI; Playwright 34/34) | Lists active refresh-token sessions (`GET /auth/sessions`), revokes one other session with a replay-safe token sentinel (`DELETE /auth/sessions/{sessionId}`), and revokes all sessions issuing a fresh refresh cookie (`POST /auth/sessions/revoke-all`); `AUTH_SESSION_REVOKED` audit; My Profile Sessions panel |
| GAP-M1-05 | DONE | `4549988` | `TenantRoleAdminIT` 1 pass; `RolesPage.test.tsx` 2 pass; tsc pass; full gate pass (backend 416 incl. two migration-head assertions fixed then rerun pass; frontend 310; OpenAPI; Playwright 34/34) | V121 adds tenant unique custom role code index; `TenantRoleService`/`TenantRoleController` add create/update/delete/permission catalog/permission update APIs, system roles are immutable (`SYSTEM_ROLE_IMMUTABLE`), grants beyond caller permissions are blocked (`PERMISSION_CEILING_EXCEEDED`), `TenantUserRoleController` assigns roles; audit `ROLE_*`/`USER_ROLE_CHANGED`; settings page custom-role panel and user-role assignment |
| GAP-M1-06 | DONE | `e1021a4` | `RateLimitFilterTest` 7 pass; `AuthRateLimitIT` 2 pass; `LoginPage.test.tsx` 5 pass | Every auth POST path has per-IP limit + `429 RATE_LIMITED` + `Retry-After`; login page shows retry hint |
| GAP-M2-01 | DONE | `a4a5b57` | `TenantSuspendIT` 1 pass; `AuthFlowIT` 16 pass | V96 adds `tenant_tenants.session_epoch`, bumped on status change; tenant JWT carries `session_epoch`; filter returns 401 `TOKEN_REVOKED` on stale epoch or inactive tenant; other tenants unaffected |
| GAP-M2-02 | DONE | `6a875d6` | `SubscriptionPlanChangeIT` pass; full backend `mvn test` 387 pass; frontend tsc/lint/test/build pass (284); OpenAPI contract pass; Playwright 31/31 on disposable DB | V112 `polar_tenant.tenant_subscription_history` with RLS; `POST /api/v1/platform/tenants/{id}/subscription/change` and `GET .../subscription/history`; immediate plan change, live-usage downgrade guard `409 PLAN_DOWNGRADE_BLOCKED`, history row, tenant/platform audit `SUBSCRIPTION_PLAN_CHANGED`, tenant admin notification |
| GAP-M2-03 | DONE | `6a875d6` | `SubscriptionPlanChangeIT` pass; full backend `mvn test` 387 pass; frontend tests pass (284); OpenAPI contract pass; Playwright 31/31 on disposable DB | V113 deactivates `API_ACCESS`, `API_CALLS_PER_MONTH`, `ADVANCED_REPORTS` and deletes plan mappings; subscription services list only active features; `syncUsage` soft-deletes stale usage meters |
| GAP-M2-04 | DONE | `8bcf386` | `TenantOffboardingIT` pass; full backend `mvn test` 387 pass; frontend tests pass (284); OpenAPI contract pass; Playwright 31/31 on disposable DB | V114 `tenant_offboarding_requests` with RLS; platform offboard (suspends tenant), archive (export archive row-capped `TENANT_EXPORT` file), export, tenant `POST /tenant/export`; permanent purge returns `409 PURGE_DISABLED` unless `OFFBOARDING_PURGE_ENABLED=true`; audit events and UI actions |
| GAP-M2-05 | DEFERRED | — | — | Class C, excluded by PRD/owner |
| GAP-M3-01 | DONE | `d77a14d` | `OrgProfileLogoIT` 1 pass; `OrgProfilePage.test.tsx` 6 pass; tsc pass; full gate pass (backend 416 incl. two migration-head assertions fixed then rerun pass; frontend 310; OpenAPI; Playwright 34/34) | V122 extends `sys_files` owner type with `ORG_LOGO`; `POST /api/v1/org/profile/logo` validates PNG/JPEG/WebP magic bytes and 2 MB cap (`INVALID_LOGO_TYPE`, `LOGO_TOO_LARGE`), stores via `FileStorageService`, replaces and soft-deletes old files with blob cleanup, audits `ORG_PROFILE_LOGO_UPDATED`; `GET /api/v1/org/profile/logo/{fileId}` serves bytes tenant-scoped with `nosniff`; profile page upload control and preview |
| GAP-M3-02 | DEFERRED | — | — | Deferred by owner (multi-entity, do not build) |
| GAP-M3-03 | DONE | `2cf8a71` | `CustomFieldsIT` 1 pass; full gate pass; follow-up `708e8d1` cross-tenant/permission assertions in `CustomFieldsIT` | V116 adds forced-RLS custom field definitions and employee values with CRUD API/audit, typed validation (`CUSTOM_FIELD_REQUIRED`, `CUSTOM_FIELD_INVALID`, `CUSTOM_FIELD_UNKNOWN`), employee form/profile fields and active fields in HEADCOUNT columns/exports as `cf_<KEY>`; settings page at `/dashboard/settings/custom-fields`. Follow-up `a3cd76b` adds custom field values (with masked sensitive values) to personal-data export and erasure |
| GAP-M3-04 | DONE | `5087725` | `HolidayCalendarIT` 1 pass; `HolidaysPage.test.tsx` 1 pass; tsc pass | V106 adds nullable branch/state-id/state/establishment-type scope to `att_holidays` with scoped uniqueness and RLS; resolver applies global < state/establishment < branch < location precedence in attendance/leave calculations, auto-absent and overtime jobs; holiday API filters/DTO/audit expose scope; holiday form/table expose scope; cross-tenant isolation tested. Optional/restricted holiday flags remain tracked by GAP-M6-03 |
| GAP-M3-05 | DECIDED | — | — | Decision recorded: keep job grades, cost centres and positions as optional organisation reference data beyond README §6.2, not linked to employees or payroll; documented in README §7.2 and MASTER_DEVELOPMENT |
| GAP-M4-01 | DONE | `1a20ef2`, `5213954` | `EmployeeBulkImportIT` 5 pass; `EmployeeImportParserTest` 6 pass; full backend `mvn test` 358 pass; `DuplicateEmailUpgradeIT` pass; frontend tsc/lint/test/build pass; OpenAPI contract pass; Playwright 31/31 on disposable DB (with `EMAIL_VERIFICATION_REQUIRED=true`) | V108 adds tenant-RLS `emp_import_jobs`/`emp_import_row_errors`, audit actions `EMPLOYEE_IMPORT_STARTED/COMPLETED` and `EMPLOYEE_BULK_UPDATED`, and `EMPLOYEE_IMPORT_COMPLETED` templates. CSV/XLSX templates and upload (5 MB/2,000 rows), validate-only and commit modes, per-row duplicate/format/date/reference errors, CSV error report, job GET, HR/admin completion notification; bulk-update endpoint for department/manager/location/category/shift (up to 200 employees; shift requires `SHIFT_ASSIGNMENT_WRITE`) with `EMPLOYEE_BULK_UPDATED`; import page and employee-list bulk action; docs/OpenAPI updated. Follow-up `5213954`: whole-batch `MAX_EMPLOYEES` plan-limit pre-check (409 `PLAN_LIMIT_REACHED`, job `FAILED`, no partial rows), formula-injection-safe CSV error report, XLSX zip/entry/column/row bounds and malformed-file 400 handling, 6 MB multipart limit, and updated employee-list e2e name-cell selector |
| GAP-M4-02 | DONE | `c095fbe`, `a7e188a` | `EmployeeDocumentFileIT`, `PersonalDataExportIT`, `DataErasureIT` pass; full backend `mvn test` 387 pass; `EmployeeDocumentsTab.test.tsx` pass; frontend tsc/lint/test/build pass (284); OpenAPI contract pass; Playwright 31/31 on disposable DB | V111 tenant-scoped `sys_files` (forced RLS), local storage adapter, PDF/PNG/JPEG magic+declared type check, 5 MB limit, tenant-scoped keys, `/employees/{id}/documents/{docId}/file` upload/download/delete with read-scope checks and audit, file metadata in document responses and privacy export, file redaction/blob deletion on erasure, `DOCUMENT_EXPIRY_ALERTS` job + templates; scheduler health/job-count tests include the new job |
| GAP-M4-03 | DONE | `269dbe1` | `EmployeePhotoIT` pass; `EmployeeDetailPage.test.tsx`/`EmployeesPage.test.tsx` 9 pass; tsc pass | V123 adds `EMPLOYEE_PHOTO` sys_files owner type and `EMPLOYEE_PHOTO_UPDATED`; `POST/GET /api/v1/employees/{id}/photo[/{fileId}]` validates PNG/JPEG/WebP magic bytes and 2 MB limit, replaces with cleanup, serves tenant-scoped nosniff; detail/list avatar UI |
| GAP-M4-04 | DONE | `67d4c86`, `18e8867` | `OnboardingChecklistIT` 1 pass; `OnboardingTemplatePage.test.tsx` 2 pass; full backend `mvn test` 410 pass; frontend tsc/lint/test/build pass (302 tests); Playwright 34/34 on clean disposable DB | V117 adds tenant onboarding template items and per-employee tasks with RLS and audit/notification wiring, instantiates the default four-task checklist on employee create, and adds `/dashboard/settings/onboarding`, the employee Onboarding tab and My Profile checklist |
| GAP-M4-05 | DONE | `a70371e` | `EmployeeChangeRequestIT` 1 pass; `ChangeRequestDialog.test.tsx` 2 pass; full backend `mvn test` 410 pass; frontend 302 tests pass; Playwright 34/34; follow-up `708e8d1` cross-tenant/permission assertions | V118 adds whitelisted profile change requests with RLS, `EMPLOYEE_CHANGE_REQUEST_REVIEW`, lifecycle `PERSONAL_DETAILS`, notifications and audit; approval applies the validated field, rejection leaves the profile unchanged, self-approval returns `403 SELF_APPROVAL_FORBIDDEN`, and cross-tenant access is denied; `/dashboard/employee-change-requests` queue and My Profile request dialog |
| GAP-M4-06 | DONE | `8faadd4` | `LetterTemplateIT` 1 pass; `LetterTemplatesPage.test.tsx` 2 pass; full backend `mvn test` 410 pass; frontend 302 tests pass; Playwright 34/34; OpenAPI contract pass | V119 adds letter templates and employee letters with RLS, merge-field validation (`LETTER_MERGE_FIELD_UNKNOWN`), dependency-free PDF storage as `EMPLOYEE_DOCUMENT` + `emp_employee_documents` row, `GENERATED -> SENT -> ACKNOWLEDGED` transitions with self-acknowledgement and audit `LETTER_GENERATED/SENT/ACKNOWLEDGED`; `/dashboard/settings/letter-templates`, Letters tab and My Profile panel |
| GAP-M4-07 | DONE | `732bdfc` | `EmployeeDocumentIT` 1 pass | V97 whitelists `EMPLOYEE_DOCUMENT_CREATED/UPDATED/DELETED`; mutations audit in-transaction with safe metadata (no names/URLs) |
| GAP-M4-08 | DONE | `7ca70e2` | `EmployeeLifecycleIT` 2 pass; `OrgCoreHrIT` 7 pass; `EmployeeDetailPage.test.tsx` 5 pass | DELETE returns 409 `EMPLOYEE_STATUS_TRANSITION_INVALID` for ACTIVE/ON_NOTICE; INACTIVE/TERMINATED still delete, audit and revoke login; UI hides Delete for non-deletable statuses |
| GAP-M4-09 | DEFERRED | — | — | Class C, excluded by PRD/owner |
| GAP-M4-10 | DECIDED | — | — | Decision recorded: keep bank and statutory identifier fields as optional, encrypted at rest, masked in API responses and readable only by authorised HR roles; README §7.2 amended |
| GAP-M5-01 | DONE | `fea2d9c` | `AttendanceIpRestrictionIT` pass; tsc pass | V124 adds `org_work_locations.ip_allowlist`; `ClientIpResolver`/`IpAllowlist`; self check-in/out from a non-allowed IP returns `403 ATTENDANCE_NETWORK_NOT_ALLOWED`; HR manual entry unaffected; work location UI field |
| GAP-M5-02 | DONE | `c17d68e` | `AttendanceMusterIT` 3 pass; `ExportServiceTest` 3 pass; `MusterRollPage.test.tsx` 3 pass; full backend `mvn test` 380 tests (379 pass + `OpenApiContractIT` pass after snapshot refresh); frontend tsc/lint/test/build pass (280 tests); OpenAPI contract pass; Playwright 31/31 on disposable DB | V110 adds `ix_att_records_tenant_employee_date` and `ATTENDANCE_MUSTER_EXPORTED`; shared `ExportService` caps rows, sanitises filenames and neutralises spreadsheet formulas; `GET /api/v1/attendance/muster` and `/muster/export` return the monthly grid/export with manager team scope and date-range guard; `/dashboard/attendance/muster` UI and nav |
| GAP-M5-03 | DEFERRED | — | — | Deferred by owner (split attendance, do not build) |
| GAP-M5-04 | DEFERRED | — | — | Class C, excluded by PRD/owner |
| GAP-M6-01 | DONE | `a79ceda` | `LabourCodeConfigIT` 1 pass; `LeavePoliciesPage.test.tsx` 4 pass; tsc pass | V105 adds nullable applicable employee category, establishment type and state criteria to leave policies; resolver chooses most specific active effective-dated match (location+category > category > location > default, with establishment/state scoring); validation rejects cross-tenant criteria; policy form exposes criteria fields |
| GAP-M6-02 | DONE | `d869f4c` | `LeaveSandwichRuleIT` 2 pass; `LeavePoliciesPage.test.tsx` 5 pass; full backend `mvn test` 402 pass; frontend tsc/lint/test/build pass; OpenAPI contract pass; Playwright 31/31 on disposable DB | V115 adds `sandwich_rule_enabled`; plan/preview/approve expand interior off-days and holidays when enabled (not half-day) and mark those dates `ON_LEAVE` at approval; leave policy form exposes the toggle |
| GAP-M6-03 | DONE | `45f5a64` | `OptionalHolidayIT` pass; `HolidaysPage.test.tsx`/`MyAttendancePage.test.tsx` 7 pass; tsc pass | V125 adds `holiday_type` PUBLIC/OPTIONAL/RESTRICTED and forced-RLS `att_optional_holiday_selections`; optional list/select/deselect endpoints; holiday resolution applies selections to leave working days, calculation summary, muster, auto-absent and overtime; holiday admin type selector and employee optional picker |
| GAP-M6-04 | DONE | `d869f4c` | `ApprovalDelegationIT` 2 pass; `LeaveApprovalsPage.test.tsx` pass; full gate pass | V115 adds forced-RLS `lev_approval_delegations` with active-window/no-self checks; active delegate with active login and `LEAVE_REQUEST_APPROVE` can act on stages where the delegator is the natural approver and sees delegated team requests; stage/final audit metadata records delegator and delegate; revoke API and approvals-page panel |
| GAP-M6-05 | DONE | `d869f4c` | `LeaveApprovedCancellationIT` 2 pass; `MyLeavePage.test.tsx` 7 pass; full gate pass | `POST /api/v1/leave/requests/{id}/cancel-approved` requires approved status and reason, atomically refunds ledger (`REFUND`), reverts `ON_LEAVE` attendance with `LEAVE_CANCELLED` history, audits `LEAVE_APPROVED_CANCELLED` and notifies; self cancellation only before leave start, override allowed, locked periods rejected |
| GAP-M6-06 | DONE | `d869f4c` | `LeaveEscalationJobIT` 2 pass; `SchedulerTenantIsolationIT` and `ScheduledJobsHealthIT` pass; full gate pass | V115 adds `LEAVE_ESCALATION_SCAN` job (cron `0 */30 * * * *`, scheduler stays off by default); overdue stage inserts one `ESCALATED` approval row, audits `LEAVE_ESCALATED` and notifies; auto-approve stages finalize ledger/attendance with the system actor; V115 seeds templates for escalation, approved cancellation and delegation events |
| GAP-M6-07 | DONE | `86c24e7` | tsc pass; docs updated | Decision applied: encashment stays admin-only; request action removed from UI with admin-only notice; API_DESIGN records the rule |
| GAP-M6-08 | DONE | `fa8dec8` | `CompOffAdjustmentIT` pass; tsc pass | V126 adds `COMP_OFF_ADJUSTED` audit action and templates; `POST /api/v1/leave/balances/{employeeId}/comp-off` (LEAVE_BALANCE_ADJUST) validates positive days/reason/expiry, rejects same-date duplicate 409, posts manual ACCRUAL ledger, reconciles balance, audits and notifies; balances page grant form |
| GAP-M6-09 | DONE | `773fac8` | `Phase13WorkflowIT` 4 pass; `LeaveWorkflowVersioningIT` 1 pass | `reject` throws 403 `LEAVE_STAGE_NOT_ASSIGNED` when `workflowStagesFor` yields no stages (legacy `workflow_id = NULL` + inactive type); normal/override flows unchanged |
| GAP-M6-10 | DONE | `a79ceda` | `LabourCodeConfigIT` 1 pass; `LabourCodeSettingsPage.test.tsx` 1 pass; `EmployeeFormPage.test.tsx` 1 pass; `LeavePoliciesPage.test.tsx` 4 pass; `DashboardLayout.test.tsx` 15 pass; tsc pass | V105 adds tenant `org_employee_categories` and `org_establishment_types` masters with seeded defaults and RLS, branch establishment/working-condition/exemption fields, employee category assignment, master CRUD APIs/audit, branch/employee form fields and `/dashboard/settings/labour-code` UI; cross-tenant ids rejected. Domain validation by labour-law professional pending per README §12.4 caveat |
| GAP-M7-01 | DONE | `2cf8a71` | `ShiftRosterIT` 1 pass; full gate pass; follow-up `708e8d1` cross-tenant/permission assertions | V116 adds `POST /api/v1/shifts/assignments/bulk` (selected employees or org filters, all-or-nothing with per-row errors) and `GET /api/v1/shifts/roster` (≤62 days, approved leave/holiday overlays); `SHIFT_ROSTER_TEAM_READ` grants managers reporting-chain and led-team roster reads; roster page at `/dashboard/shifts/roster` |
| GAP-M7-02 | DEFERRED | — | — | Deferred by owner (split shifts, do not build) |
| GAP-M7-03 | DONE | `597b966` | `EmployeeLifecycleShiftIT` 3 pass; full backend `mvn test` 380 tests (379 pass + `OpenApiContractIT` pass after snapshot refresh); frontend tsc/lint/test/build pass (280 tests); OpenAPI contract pass; Playwright 31/31 on disposable DB | `EmployeeService.updateStatus` and `EmployeeExitService.complete` end active/future shift assignments and rotation assignments effective on the status date with history reason `EMPLOYEE_TERMINATED`/`EMPLOYEE_INACTIVE`; assignments starting after the end date are soft-deleted; audit metadata includes `reason` and `autoEnded` |
| GAP-M8-01 | DONE | `dc4dfea` | `NotificationCoverageIT` 5 pass; `NotificationsPage.test.tsx` 8 pass; full backend `mvn test` 366 pass; `DuplicateEmailUpgradeIT`, `AuditActionUpgradeIT`, `MigrationConstraintGuardTest` pass; frontend tsc/lint/test/build pass; OpenAPI contract pass; Playwright 31/31 on disposable DB | V109 seeds IN_APP+EMAIL templates for OVERTIME_*, MISSING_PUNCH_*, SHIFT_* (including SHIFT_ASSIGNED EMAIL and SHIFT_ASSIGNMENT_ENDED), SHIFT_ROTATION_* and LEAVE_ENCASHMENT_*; `WorkflowNotifier` wired into `OvertimeService`/`OvertimeCalculationJob`, `MissingPunchDetectionJob`/`MissingPunchService`, `ShiftAssignmentService` (assign/end/auto-close), `ShiftRotationService` and `LeaveEncashmentService` with existing dedupe indexes, recipient rules and module action URLs; `NotificationsPage` labels the new template families; migration-head guards/docs updated to V109 |
| GAP-M8-02 | DONE | `2cf8a71` | `ApprovalInboxIT` 1 pass; `ApprovalInboxPage.test.tsx` pass; full gate pass; follow-up `708e8d1` cross-tenant/permission assertions | V116 adds `GET /api/v1/approvals/pending` aggregating pending LEAVE, REGULARIZATION, OVERTIME and SHIFT_SWAP with type filter, paging, per-type counts, team scope, self-review exclusion and deep links; page at `/dashboard/approvals` |
| GAP-M8-03 | DONE | `dedf324` | `NotificationPreferencesIT` 1 pass; `NotificationPreferencesPanel.test.tsx`; `NotificationsPage.test.tsx`; `DashboardLayout.test.tsx` 24 pass; tsc pass; full gate pass (backend 416 incl. two migration-head assertions fixed then rerun pass; frontend 310; OpenAPI; Playwright 34/34) | V120 adds `notif_preferences` (user or tenant-default rows, RLS, categories LEAVE/OVERTIME/ATTENDANCE/SHIFT/EMPLOYEE/ONBOARDING/WORKFLOW, channels IN_APP/EMAIL); `GET/PUT /notifications/preferences` and `/preferences/defaults` (`TENANT_SETTINGS_MANAGE`); `NotificationPreferencesService` wired into notifier; audit `NOTIFICATION_PREFERENCES_UPDATED`; preferences panel in settings and notifications page |
| GAP-M8-04 | DEFERRED | — | — | Deferred by owner (noticeboard, do not build) |
| GAP-M8-05 | DONE | `69a081a` | `GlobalSearchIT` 1 pass; tsc pass; full gate pass (backend 416 incl. two migration-head assertions fixed then rerun pass; frontend 310; OpenAPI; Playwright 34/34) | `GET /api/v1/search?q=` returns permission-scoped employee, leave, regularization, overtime and shift-swap items with deep links, query cap 100 (`SEARCH_QUERY_TOO_LONG`) and 30-item cap; tenant/team/self scopes and cross-tenant denial tested; header search uses the endpoint |
| GAP-M9-01 | DONE | `924c49f`, `a10b8e5`, `c612a71` | `ReportsIT` 3 pass; `ReportExportIT` 2 pass; `ReportsPage.test.tsx` 3 pass; full backend `mvn test` 380 tests (379 pass + `OpenApiContractIT` pass after snapshot refresh); frontend tsc/lint/test/build pass (280 tests); OpenAPI contract pass; Playwright 31/31 on disposable DB | `GET /api/v1/reports` catalogue, `GET /api/v1/reports/{code}` and `GET /api/v1/reports/{code}/export` (`csv`/`xlsx`) for HEADCOUNT, JOINING_LEAVING, ATTENDANCE_REGISTER, LEAVE_UTILISATION, OVERTIME, REGULARIZATION, SHIFT_ROSTER, DOCUMENT_EXPIRY and AUDIT; permission-filtered catalogue, manager team scope, tenant isolation, 366-day range cap, 5000-row export cap, formula neutralisation, `REPORT_VIEWED`/`REPORT_EXPORTED` audits; `/dashboard/reports` UI/nav; OpenAPI snapshot and migration-head docs updated to V110 |
| GAP-M9-02 | DONE | `af3918f` | `AuditAccessGuardIT` 7 pass; `AuditLogPage.test.tsx` 5 pass; full backend `mvn test` 380 tests (379 pass + `OpenApiContractIT` pass after snapshot refresh); frontend tsc/lint/test/build pass (280 tests); OpenAPI contract pass; Playwright 31/31 on disposable DB | `ExportService` shared CSV/XLSX helper; `AuditController` export uses it with 5000-row cap and `AUDIT_EXPORTED` audit inside the tenant transaction; audit page Export CSV button and API client |
| GAP-M9-03 | DONE | `a278978` | `ScheduledReportIT` pass; tsc pass | V127 adds forced-RLS `sys_report_schedules`, `REPORT_SCHEDULE_RUN` job and `REPORT_SCHEDULE_*` audit actions; admin CRUD and run-now at `/api/v1/reports/schedules`; validates report code, CSV/XLSX format and active tenant-user recipients; job renders due reports and enqueues email outbox rows; Reports page schedules panel |
| GAP-M9-04 | DEFERRED | — | — | Class C, excluded by PRD/owner |
| GAP-M10-01 | DONE | `2e51ac9` | `PrivacyNoticeConsentIT` 5 pass; `PrivacyNoticePage.test.tsx` 3 pass; `DashboardLayout.test.tsx` 15 pass; tsc pass | V100 adds versioned platform/tenant notices + append-only tenant-scoped consent records with RLS and audit whitelist; placeholder notice non-blocking per owner decision 4; accept/withdraw/history/catalog/publish endpoints; optional-consent withdrawal blocks bank/statutory processing (`403 OPTIONAL_CONSENT_WITHDRAWN`); tenant publish notifies users; `/dashboard/privacy` page, sidebar link and My Profile link |
| GAP-M10-02 | DONE | `7edcfd0` | `PersonalDataExportIT` 2 pass; `PersonalDataExportPanel.test.tsx` 2 pass; `EmployeeDetailPage.test.tsx` 5 pass; tsc pass; follow-up `a3cd76b` `PersonalDataExportIT` pass | V101 adds `priv_data_exports` with RLS and 24h expiry; self and HR JSON/CSV exports with row caps, masked sensitive sections gated by read permission, consent/audit references; audited REQUESTED/COMPLETED/DOWNLOADED + in-app notification; My Profile and Employee Detail export panels. Follow-up `a3cd76b` adds onboarding tasks, change requests, letters and custom field values (sensitive definitions masked) to export sections and sources |
| GAP-M10-03 | DONE | `0c1f02f` | `DataErasureIT` 2 pass; `ErasureRequestsPage.test.tsx` 2 pass; `DashboardLayout.test.tsx` 15 pass; tsc pass; follow-up `a3cd76b` `DataErasureIT` pass | V102 adds erasure requests/decisions with RLS, `PRIVACY_ERASURE_MANAGE` permission and `ERASURE_*` audit actions; self/HR request, approve/reject/dry-run/execute endpoints; self-approval blocked, legal hold blocks execution, execution disabled by default (`app.privacy.erasure.execution-enabled=false`); anonymises personal fields with completion report and retained exceptions; `/dashboard/privacy/erasure` UI. Follow-up `a3cd76b` redacts onboarding tasks, change requests, letters, custom field values and document file blobs, and reports these counts in dry-run/report |
| GAP-M10-04 | DONE | `2bca436` | `DataRetentionIT` 1 pass; `RetentionSettingsPage.test.tsx` 2 pass; `OperationsPage.test.tsx` 2 pass; `DashboardLayout.test.tsx` 15 pass; tsc pass | V103 adds platform floor/tenant override retention policies with RLS, `RETENTION_CONFIG_UPDATED/PURGE_COMPLETED` audit actions, tenant/platform retention APIs and dry-run endpoint; `DATA_RETENTION` job registered with dry-run default (`app.privacy.retention.dry-run=true`), legal-hold skip, per-category purge/anonymise, last-run status and `/dashboard/settings/retention` UI |
| GAP-M10-05 | DONE | `9a86422` | `BreachRegisterIT` 1 pass; `BreachRegisterPage.test.tsx` 2 pass; `OperationsPage.test.tsx` 2 pass; `DashboardLayout.test.tsx` 15 pass; tsc pass | V104 `priv_breach_incidents` with tenant/platform RLS, `BREACH_REGISTER_MANAGE` permission, status transitions, configurable deadlines, audit actions, security-contact notifications, `BREACH_DEADLINE_REMINDER` job/health and tenant/platform breach register UI; breach runbook in `docs/OPERATIONS.md`. Owner/legal sign-off pending |
| GAP-M10-06 | DONE | `3063251` | `AuditAccessGuardIT` 8 pass (includes tenant and platform export CSV); `AuditLogPage.test.tsx` 6 pass; tsc pass; full gate pass (backend 416 incl. two migration-head assertions fixed then rerun pass; frontend 310; OpenAPI; Playwright 34/34) | Tenant audit page already has Export CSV; adds `GET /api/v1/platform/audit/events/export` (`PLATFORM_ADMIN`, CSV, 5,000-row cap, `AUDIT_EXPORTED` platform audit) and wires Export CSV on the platform audit page; tenant admin denied platform export |
| GAP-M10-07 | DONE | `8d192a6` | `AuditRetentionIT` 5 pass; full backend `mvn test` 387 pass; OpenAPI contract pass; Playwright 31/31 on disposable DB | Keeps 365-day default; `AuditRetentionJob.EXEMPT_ACTIONS` excludes security/workflow actions from the purge SQL; run audit metadata records `exemptActions`; docs updated |
| GAP-M10-08 | DONE | `04f5398` | `SchedulerTenantIsolationIT` 5 pass; `AuditRetentionIT` 4 pass; `OperationsPage.test.tsx` 2 pass | V98 seeds `AUDIT_RETENTION_RUN` for TENANT_ADMIN only; `AUDIT_RETENTION` returns 403 `FORBIDDEN` without it; other jobs keep `SCHEDULER_JOB_RUN`; UI disables Run without the job permission |
| GAP-M11-01 | DONE | `4a4771d` | `serviceWorker.test.ts` 4 pass; `PwaStatus.test.tsx` 2 pass; frontend tsc/lint/test/build pass (302 tests); Playwright 34/34 | Adds `manifest.webmanifest`, 192/512 install icons, `sw.js` precaching only static shell assets, never intercepting or caching `/api/` or navigations, offline `/index.html` fallback, production-only registration, offline banner and install prompt |
| GAP-M11-02 | DONE | `10778a8` | `accessibility.spec.ts` 3 pass (axe WCAG 2.1 AA zero serious/critical on public + authenticated routes) on clean disposable DB; Playwright 34/34; frontend 302 tests pass; follow-up `4bc197c` Playwright setup verifies served frontend API target and records fetch/xhr origins | Adds `@axe-core/playwright` WCAG 2.0/2.1 A+AA gate failing on serious/critical violations across public and authenticated key routes, dedicated CI step (`e2e.yml`), keyboard focus checks and `docs/ACCESSIBILITY.md` (WCAG 2.1 AA target, no approved exceptions) |
| GAP-M11-03 | DEFERRED | — | — | Deferred by owner (API keys, do not build) |
| GAP-M11-04 | DEFERRED | — | — | Deferred by owner (webhooks, do not build) |
| GAP-M11-05 | DONE | pending | Doc review; `scripts/check-openapi-contract.sh` comment added; contract script passed | `docs/API_DESIGN.md` "README §16 Deviations (DOC-004)" now accounts for all 7 auth, 4 tenant, 6 organisation, 5 employee, 6 attendance, 8 leave and 5 shift paths, including `/tenant/settings` as not implemented/replaced by module settings, `/shifts/assignments` mapped to employee/shift-scoped routes, and `{id}` path-variable renames; no behaviour change |
| GAP-M12-01 | DONE | `fcf1a3a` | `mvn test` 320 pass; `bash scripts/check-openapi-contract.sh` exit 0; frontend baseline pass; Playwright 31/31 after GAP-PW-01 | Spring Boot 4.2.1 on `chore/spring-boot-4.2`, merged into `fix/gap-remediation` by fast-forward. Jackson 3 with Jackson 2 compatibility defaults, Hibernate `Jackson3JsonFormatMapper`, springdoc 3.3.0, relocated actuator health imports, `spring-boot-starter-restclient` test scope. OpenAPI snapshot changed only in schema rendering. README technology line left unchanged under rule 1. |
| GAP-M12-02 | BLOCKED | — | — | Needs M12-04 staging decision; scheduler stays off by default |
| GAP-M12-03 | BLOCKED | — | — | Owner action: rotate exposed credentials, move `backups/*.dump` outside project, delete `tmp/` |
| GAP-M12-04 | BLOCKED | — | — | Owner action: provision staging environment |
| GAP-M12-05 | DONE | `9cd9598`, `d47ae20` | Doc review (no stale V1–V83/V84–V106/V1–V106/V96–V106 references remain in current-state docs; historical drill and phase notes retained); contract script passed | `RELEASE_CHECKLIST.md` reflects branch/gate, V1–V107 head, V107 migration check and nine jobs, all auth rate-limit paths and scheduler preconditions; `docs/OPERATIONS.md` lists all nine jobs with cron/permission notes, current V107 chain, corrected latest-version query and complete rate-limit table; `docs/MASTER_ROADMAP.md` updated to `fix/gap-remediation`, P0/P1 complete with M12-03/M12-04 blocked, V84–V107 and nine jobs; `docs/MASTER_DEVELOPMENT.md` adds current-state/source-of-truth links, V96–V107 S4 row and Phase 16 count caveat; `docs/DEPLOYMENT.md` and `docs/ARCHITECTURE.md` corrected from V83 to V107 head |
| GAP-PW-01 | DONE | `1a9f2f9` | `npx playwright test e2e/dashboard-smoke.spec.ts` 1 pass (baseline suite 30/31 then fixed) | New gap from baseline Playwright: stale `Pending approvals` selector renamed to `Pending requests` in Batch 5 |

### 9.4 Post-remediation database follow-up: V100-V108 audit-action repair

| Item | Status | Result / Evidence |
|---|---|---|
| Root cause | CONFIRMED | V99 `ck_audit_events_action` allowed 155 actions including `AUTH_MFA_ENROLLED`, `AUTH_MFA_VERIFIED`, `AUTH_MFA_DISABLED` and `AUTH_MFA_RESET`. V100 rebuilt the constraint with 154 actions (added 3 privacy actions, dropped the 4 MFA actions); V101-V105 kept the omission; V107 restored all four (176 actions); V108 added 3 bulk-import actions (179 actions). |
| Reproduction before fix | CONFIRMED | Disposable PostgreSQL 17 on `127.0.0.1:55447`: migrate to V99, insert an `AUTH_MFA_ENROLLED` audit row, migrate latest -> `V100__privacy_notice_and_consent.sql` line 162 failed with SQLSTATE `23514` (`ck_audit_events_action` violated by some row). The new upgrade IT failed the same way before the fix. |
| Migration fix | DONE | V100-V105 allowlists now preserve every predecessor value plus their own new actions (added the four `AUTH_MFA_*` actions); V107, V108 and all pre-V100 migrations are unchanged. Allowlist counts: V99 155, V100 158, V101 161, V102 165, V103 167, V104 172, V105 176, V107 176, V108 179. |
| Constraint scan | DONE | Every CHECK drop/re-add through V108 was compared to its predecessor. Post-fix V100-V105 all lost=0 (each gained only its new actions). Remaining historical pre-V100 findings are intentional: V58 replaces `HR`/`SELF` with six source values after migrating rows; V72 drops both source checks in favour of the `sys_punch_types` FK and null-pair checks; V40 re-adds the same currency regex. |
| Upgrade IT | PASS | `AuditActionUpgradeIT`: at V99 inserts one row for each of the 155 allowed actions, migrates to V108, asserts all 155 rows retained, zero failed `flyway_schema_history` rows, head version `108`, and a new `AUTH_MFA_ENROLLED` insert succeeds. |
| Recurrence guards | PASS | `MigrationConstraintGuardTest`: fails if any later migration removes an allowed CHECK value without a documented exception (V58/V72 documented); scans main Java sources for `auditService.record*` calls and fails if an emitted action is absent from the final V108 `ck_audit_events_action` allowlist. |
| Operations documentation | DONE | `docs/OPERATIONS.md` "Flyway checksum mismatch and schema-history repair" documents detection, verified backup, schema verification, exact launcher (`repair-db`) and standalone migrator commands, migrate step and post-checks, plus the V99 no-repair case. `repair-db` was added to both launchers and `FlywayMigrator` but not executed. |
| Full gate | PASS | Backend `mvn test`: 361 tests, 0 failures, 0 errors, 0 skipped (`BUILD SUCCESS`). Frontend: `npx tsc -b`, `npm run lint`, `npm test` (65 files, 272 tests), `npm run build` all pass. OpenAPI contract check: `OpenAPI snapshot matches the committed contract.` Disposable-DB Playwright: 31 passed (2.6m) with `EMAIL_VERIFICATION_REQUIRED=true` (dev profile defaults verification off, which omits the verification links 15 link-dependent specs require). Targeted guards `MigrationConstraintGuardTest` (2) and `AuditActionUpgradeIT` (1) pass. |
| Local dev DB | NOTE | A database still at V99 has no applied V100+ checksum to mismatch, so it needs no Flyway repair; rerun migrations with the corrected files. No evidence of V100+ being applied in staging/production was found on this unreleased branch. |

CHECK allowlist scan across all 110 migrations present at the fix commit (V1-V108 including fractional 40.1 and 55.1; a later V109 workflow-notification migration does not touch `ck_audit_events_action`). Every rebuilt constraint was compared with the predecessor definition:

| Migration | Constraint(s) | Disappearing values vs predecessor | Result |
|---|---|---|---|
| V58 | `ck_att_records_check_in_source`, `ck_att_records_check_out_source` | `HR`, `SELF` | Documented pre-V100 historical exception: rows are translated to `HR_MANUAL`/`SELF_WEB` before the allowlist expands to six source values; excluded from edits on this branch. |
| V72 | `ck_att_records_check_in_source`, `ck_att_records_check_out_source` | Checks dropped (previous six values) | Documented pre-V100 historical exception: replaced by `sys_punch_types` FK plus null-pair checks; excluded from edits on this branch. |
| V100 | `ck_audit_events_action` | Pre-fix: `AUTH_MFA_DISABLED`, `AUTH_MFA_ENROLLED`, `AUTH_MFA_RESET`, `AUTH_MFA_VERIFIED`; post-fix: none | Fixed: predecessor 155 + 3 privacy = 158. |
| V101 | `ck_audit_events_action` | Pre-fix: four `AUTH_MFA_*`; post-fix: none | Fixed: predecessor 158 + 3 export = 161. |
| V102 | `ck_audit_events_action` | Pre-fix: four `AUTH_MFA_*`; post-fix: none | Fixed: predecessor 161 + 4 erasure = 165. |
| V103 | `ck_audit_events_action`; `ck_sys_job_runs_job_name` | Pre-fix: four `AUTH_MFA_*` on audit; none on job name | Fixed: predecessor 165 + 2 retention = 167; job name + `DATA_RETENTION` = 8. |
| V104 | `ck_audit_events_action`; `ck_sys_job_runs_job_name` | Pre-fix: four `AUTH_MFA_*` on audit; none on job name | Fixed: predecessor 167 + 5 breach = 172; job name + `BREACH_DEADLINE_REMINDER` = 9. |
| V105 | `ck_audit_events_action` | Pre-fix: four `AUTH_MFA_*`; post-fix: none | Fixed: predecessor 172 + 4 labour-code = 176. |
| V107 | `ck_audit_events_action` | none | Unchanged: 176 -> 176. |
| V108 | `ck_audit_events_action` | none (`EMPLOYEE_BULK_UPDATED`, `EMPLOYEE_IMPORT_COMPLETED`, `EMPLOYEE_IMPORT_STARTED` gained) | Unchanged: 176 -> 179. |
| V20, V23, V30, V40, V55.1, V60, V67, V70, V74, V80, V81, V85, V86, V88, V90, V91, V93, V94, V97, V99 | All other rebuilt named CHECK constraints | none | Gain-only or same expression (V40 currency regex); no disappearing values. |

## 10. Re-verification

Independent re-verification of branch `fix/gap-remediation` against base `eb41fb7` (2026-12-25). Method: read §9, inspected code, wrote failing tests first, fixed defects, then ran the full gate from clean disposable databases on ports 8081/5174/55432. The dev stack on ports 8080/5173/5432 was not stopped, modified or tested against.

Verdict values: `CONFIRMED` (re-checked against code/tests and observed), `FIXED NOW` (defect found and fixed in this pass), `PARTIAL` (automated suites pass, but the full UI→API→service→database trace was not repeated), `FAILED`, `NOT VERIFIED`, `BLOCKED` (needs a person).

### 10.1 Counts by verdict

| Verdict | Count |
|---|---|
| FIXED NOW | 8 |
| CONFIRMED | 17 (4 DONE gaps + 13 DEFERRED/DECIDED unchanged) |
| PARTIAL | 41 |
| FAILED | 0 |
| NOT VERIFIED | 0 (see limitations in 10.4) |
| BLOCKED | 3 |
| **Total gap rows** | **69** |

### 10.2 Defects found and fixed

| Severity | Gap | Defect | Fix | Commit |
|---|---|---|---|---|
| High | GAP-M9-03 | Scheduled reports built a synthetic scheduler principal with all report permissions, ignored saved filters at run time, failed the whole run when one recipient was deactivated, and sent creator-scoped data to every recipient. | `ScheduledReportService` reloads the creator at send time (inactive/unpermitted creator → `FAILED` and `CREATOR_UNAVAILABLE` audit, no send), renders per active permitted recipient with that recipient's own scope, applies parsed saved filters and skips inactive/unpermitted recipients with counts. `ScheduledReportAccessIT` added. | `7821c80` |
| High | GAP-M8-05 | Global search used over-permissive gates (`EMPLOYEE_WRITE`, `ATTENDANCE_WRITE/REVIEW`, `SHIFT_ASSIGNMENT_READ` for swaps), missed self-read gates, and omitted led-team members from manager scope. | `GlobalSearchService` gates now match list permissions (employee READ/TEAM/SELF, leave READ/TEAM/APPROVE/SELF_READ, regularization READ/REVIEW/self, overtime `ATTENDANCE_READ`, shift swap REVIEW tenant-wide/CREATE self) and manager scope includes led-team members. Parity test `searchNeverReturnsRowsListEndpointsWouldDeny` added to `GlobalSearchIT`. | `d37e149` |
| Medium | GAP-M5-01 | `IpAllowlist` resolved hostnames (e.g. `localhost`) and did not handle IPv4-mapped IPv6; `ClientIpResolver` did not canonicalise IPv6 trusted-proxy hops. | `IpAllowlist` accepts numeric literals only and normalises IPv4-mapped IPv6; `ClientIpResolver` canonicalises trusted proxies and hops. `IpAllowlistTest` (2) and `ClientIpResolverTest` (3) added. | `7424696` |
| Medium | GAP-M10-02, M10-03, M10-04, M2-04 | Personal-data export, erasure, retention and tenant offboarding missed data added after `a3cd76b`: `sys_files` EMPLOYEE_PHOTO rows/blobs, `att_optional_holiday_selections`, `notif_preferences`, `auth_refresh_tokens`, `lev_leave_ledger` notes/remarks, `sys_report_schedules`. No guard test existed for new personal-data tables. | Export adds sections `leaveLedger`, `optionalHolidaySelections`, `photoFiles`, `notificationPreferences`, `sessions`, `reportSchedules`; erasure anonymises/physical-deletes and reports counts for all six; retention purges photo files, optional selections and document files/blobs; offboarding archive includes `reportSchedules`. `PersonalDataClassificationTest` fails when a new table is not classified; `PersonalDataExportIT`/`DataErasureIT` extended with seeded rows and assertions. | `f9faf33` |
| Low | GAP-M3-01 | Organization Profile logo file input caused horizontal scroll at 375 px (390 px width). | Added width/min-width constraints to the upload control in `OrgProfilePage.tsx`. | `937857b` |
| Info | — | `GAP-M11-05` §9 row still shows commit `pending`; the API deviations documentation and contract script comment are on the branch and the contract script passes. | Recorded here (no code change). | — |

Priority check 2 (custom roles): inspected `TenantRoleService`/`TenantUserRoleController`; create, update, permission update and assignment all enforce the caller's permission ceiling, system roles are immutable, and `TenantRoleAdminIT` passed in the full suite. Self-assignment and changing a held role cannot exceed the ceiling; no escalation path found.

Priority check 9 (upgrade): `V83UpgradeIT` seeds a tenant, user and employee at V83 and migrates to V127 with zero failed Flyway history rows and intact data; `EmptyUpgradeIT` migrates an empty database to V127 with zero failed rows. Commit `55921fd`.

### 10.3 Gap rows

| Gap | Verdict | Evidence | Commit |
|---|---|---|---|
| GAP-M1-01 | PARTIAL | Full backend suite passed (`MfaLoginIT`, `AuthFlowIT`, `RateLimitFilterTest`); deep trace not repeated | existing branch commits |
| GAP-M1-02 | CONFIRMED | Still DEFERRED; no SSO code added | — |
| GAP-M1-03 | PARTIAL | Full backend/frontend suites passed (`AuthFlowIT`, `ChangePasswordDialog.test.tsx`); deep trace not repeated | existing branch commits |
| GAP-M1-04 | PARTIAL | Full suites passed (`AuthSessionsIT`, `SessionsSection.test.tsx`); deep trace not repeated | existing branch commits |
| GAP-M1-05 | CONFIRMED | `TenantRoleService` ceiling/immutability inspected; `TenantRoleAdminIT` passed in full suite; tenant isolation and audit events confirmed in test | existing branch commits |
| GAP-M1-06 | PARTIAL | Full suites passed (`RateLimitFilterTest`, `AuthRateLimitIT`); deep trace not repeated | existing branch commits |
| GAP-M2-01 | PARTIAL | Full suite passed (`TenantSuspendIT`, `AuthFlowIT`); deep trace not repeated | existing branch commits |
| GAP-M2-02 | PARTIAL | Full suite passed (`SubscriptionPlanChangeIT`); deep trace not repeated | existing branch commits |
| GAP-M2-03 | PARTIAL | Full suite passed; inactive feature mappings not re-inspected | existing branch commits |
| GAP-M2-04 | FIXED NOW | Offboarding archive now includes `sys_report_schedules`; `TenantOffboardingIT` passed in full suite and targeted rerun; export/erasure/retention gaps closed under `f9faf33` | `f9faf33` |
| GAP-M2-05 | CONFIRMED | Still DEFERRED; no invoicing code added | — |
| GAP-M3-01 | FIXED NOW | `OrgProfileLogoIT` passed in full suite; mobile overflow at 375 px found in enhancement pass and fixed; screenshot re-check shows no overflow | `937857b` |
| GAP-M3-02 | CONFIRMED | Still DEFERRED; no multi-entity code added | — |
| GAP-M3-03 | PARTIAL | Full suite passed (`CustomFieldsIT`); export/erasure values re-covered by `PersonalDataExportIT`/`DataErasureIT` | `f9faf33` |
| GAP-M3-04 | PARTIAL | Full suite passed (`HolidayCalendarIT`, `HolidaysPage.test.tsx`); deep trace not repeated | existing branch commits |
| GAP-M3-05 | CONFIRMED | Still DECIDED; README scope amendment present and owner-approved | `058858a` |
| GAP-M4-01 | PARTIAL | Full suite passed (`EmployeeBulkImportIT`, `EmployeeImportParserTest`); deep trace not repeated | existing branch commits |
| GAP-M4-02 | PARTIAL | Full suite passed (`EmployeeDocumentFileIT`); retention/erasure file handling now covered by new tests | `f9faf33` |
| GAP-M4-03 | PARTIAL | Full suite passed (`EmployeePhotoIT`); erasure/retention/export photo coverage now tested | `f9faf33` |
| GAP-M4-04 | PARTIAL | Full suite passed (`OnboardingChecklistIT`); deep trace not repeated | existing branch commits |
| GAP-M4-05 | PARTIAL | Full suite passed (`EmployeeChangeRequestIT`); deep trace not repeated | existing branch commits |
| GAP-M4-06 | PARTIAL | Full suite passed (`LetterTemplateIT`); deep trace not repeated | existing branch commits |
| GAP-M4-07 | PARTIAL | Full suite passed (`EmployeeDocumentIT`); deep trace not repeated | existing branch commits |
| GAP-M4-08 | PARTIAL | Full suite passed (`EmployeeLifecycleIT`, `OrgCoreHrIT`); deep trace not repeated | existing branch commits |
| GAP-M4-09 | CONFIRMED | Still DEFERRED; README scope amendment noted, no payroll code added | — |
| GAP-M4-10 | CONFIRMED | Still DECIDED; README scope amendment present and owner-approved | `058858a` |
| GAP-M5-01 | FIXED NOW | Hostname resolution and IPv6 normalisation defects fixed; `IpAllowlistTest`/`ClientIpResolverTest` pass; `AttendanceIpRestrictionIT` passed in full suite | `7424696` |
| GAP-M5-02 | PARTIAL | Full suite passed (`AttendanceMusterIT`, `ExportServiceTest`, `MusterRollPage.test.tsx`); deep trace not repeated | existing branch commits |
| GAP-M5-03 | CONFIRMED | Still DEFERRED; no split-attendance code added | — |
| GAP-M5-04 | CONFIRMED | Still DEFERRED; no excluded feature added | — |
| GAP-M6-01 | PARTIAL | Full suite passed (`LabourCodeConfigIT`); deep trace not repeated | existing branch commits |
| GAP-M6-02 | PARTIAL | Full suite passed (`LeaveSandwichRuleIT`); deep trace not repeated | existing branch commits |
| GAP-M6-03 | PARTIAL | Full suite passed (`OptionalHolidayIT`); new privacy tests exercise select/export/erasure/retention | existing branch commits |
| GAP-M6-04 | PARTIAL | Full suite passed (`ApprovalDelegationIT`); deep trace not repeated | existing branch commits |
| GAP-M6-05 | PARTIAL | Full suite passed (`LeaveApprovedCancellationIT`); deep trace not repeated | existing branch commits |
| GAP-M6-06 | PARTIAL | Full suite passed (`LeaveEscalationJobIT`, `SchedulerTenantIsolationIT`); deep trace not repeated | existing branch commits |
| GAP-M6-07 | PARTIAL | Full suite and frontend tests passed; UI/API decision not re-inspected line by line | existing branch commits |
| GAP-M6-08 | PARTIAL | Full suite passed (`CompOffAdjustmentIT`); deep trace not repeated | existing branch commits |
| GAP-M6-09 | PARTIAL | Full suite passed (`Phase13WorkflowIT`, `LeaveWorkflowVersioningIT`); deep trace not repeated | existing branch commits |
| GAP-M6-10 | PARTIAL | Full suite passed (`LabourCodeConfigIT`, `LabourCodeSettingsPage.test.tsx`); domain validation still needs an owner/labour-law expert | existing branch commits |
| GAP-M7-01 | PARTIAL | Full suite passed (`ShiftRosterIT`); manager roster 403 noise noted as suggestion | existing branch commits |
| GAP-M7-02 | CONFIRMED | Still DEFERRED; no split-shift code added | — |
| GAP-M7-03 | PARTIAL | Full suite passed (`EmployeeLifecycleShiftIT`); deep trace not repeated | existing branch commits |
| GAP-M8-01 | PARTIAL | Full suite passed (`NotificationCoverageIT`); deep trace not repeated | existing branch commits |
| GAP-M8-02 | PARTIAL | Full suite passed (`ApprovalInboxIT`); deep trace not repeated | existing branch commits |
| GAP-M8-03 | PARTIAL | Full suite passed (`NotificationPreferencesIT`); preferences now exported/erased by new tests | `f9faf33` |
| GAP-M8-04 | CONFIRMED | Still DEFERRED; no noticeboard code added | — |
| GAP-M8-05 | FIXED NOW | Permission gates and team scope fixed; `GlobalSearchIT` (2 tests incl. parity test) passes | `d37e149` |
| GAP-M9-01 | PARTIAL | Full suite passed (`ReportsIT`, `ReportExportIT`); deep trace not repeated | existing branch commits |
| GAP-M9-02 | PARTIAL | Full suite passed (`AuditAccessGuardIT`); deep trace not repeated | existing branch commits |
| GAP-M9-03 | FIXED NOW | Send-time creator/recipient permission and active checks, recipient scope and saved filters fixed; `ScheduledReportIT` and `ScheduledReportAccessIT` pass | `7821c80` |
| GAP-M9-04 | CONFIRMED | Still DEFERRED; no excluded feature added | — |
| GAP-M10-01 | PARTIAL | Full suite passed (`PrivacyNoticeConsentIT`); legal notice text still placeholder per owner decision | existing branch commits |
| GAP-M10-02 | FIXED NOW | Export covers six missing sources; `PersonalDataExportIT` (2 tests, extended assertions) passes | `f9faf33` |
| GAP-M10-03 | FIXED NOW | Erasure anonymises photos, selections, preferences, sessions, ledger notes and schedule recipients; `DataErasureIT` (2 tests, extended assertions) passes | `f9faf33` |
| GAP-M10-04 | FIXED NOW | Retention purges photo files, optional selections and document files/blobs; `DataRetentionIT` passes; classification guard passes | `f9faf33` |
| GAP-M10-05 | PARTIAL | Full suite passed (`BreachRegisterIT`); legal sign-off remains an owner action | existing branch commits |
| GAP-M10-06 | PARTIAL | Full suite passed (`AuditAccessGuardIT`); deep trace not repeated | existing branch commits |
| GAP-M10-07 | PARTIAL | Full suite passed (`AuditRetentionIT`); deep trace not repeated | existing branch commits |
| GAP-M10-08 | PARTIAL | Full suite passed (`SchedulerTenantIsolationIT`, `AuditRetentionIT`); deep trace not repeated | existing branch commits |
| GAP-M11-01 | PARTIAL | Full suites passed (`serviceWorker.test.ts`, `PwaStatus.test.tsx`); offline behaviour not observed in browser | existing branch commits |
| GAP-M11-02 | CONFIRMED | Playwright run on disposable stack: 34/34 passed, including 3 axe accessibility specs | existing branch commits |
| GAP-M11-03 | CONFIRMED | Still DEFERRED; no API-key code added | — |
| GAP-M11-04 | CONFIRMED | Still DEFERRED; no webhook code added | — |
| GAP-M11-05 | CONFIRMED | `bash scripts/check-openapi-contract.sh` exit 0; API deviations table present; §9 commit `pending` is stale metadata | existing branch commits |
| GAP-M12-01 | CONFIRMED | Build and full suite run on Spring Boot 4.2.1; isolated `mvn package` succeeded | `fcf1a3a` / existing branch commits |
| GAP-M12-02 | BLOCKED | Owner staging decision pending; scheduler stays off | — |
| GAP-M12-03 | BLOCKED | Owner must rotate exposed credentials, move dumps, delete `tmp/` | — |
| GAP-M12-04 | BLOCKED | Owner must provision staging | — |
| GAP-M12-05 | PARTIAL | Spot check: current-state docs updated, historical V107/V83 mentions are contextual; not every doc re-read | existing branch commits |
| GAP-PW-01 | PARTIAL | Full Playwright 34/34 passed, including dashboard smoke; deep trace not repeated | existing branch commits |

### 10.4 Gate results

| Check | Result | Evidence |
|---|---|---|
| Backend `mvn test` | PASS: 433 tests, 0 failures, 0 errors, 0 skipped (36 min 28 s), clean Testcontainers databases | `tmp/reverify-full-mvn.log` |
| Backend `mvn clean package` | PASS: `BUILD SUCCESS`; JAR 73,257,357 bytes. Built from an isolated source copy because the dev backend locks `backend/target/*.jar` | `tmp/reverify-package.log`, `tmp/reverify-src/backend/target/` |
| Frontend `npx tsc -b` | PASS exit 0 | `tmp/reverify-frontend.log` |
| Frontend `npm run lint` | PASS: 0 warnings, 0 errors | `tmp/reverify-frontend.log` |
| Frontend `npm test -- --run` | PASS: 79 files, 310 tests | `tmp/reverify-frontend.log` |
| Frontend `npm run build` | PASS exit 0 | `tmp/reverify-frontend.log` |
| OpenAPI contract | PASS: snapshot matches committed contract | `tmp/reverify-openapi.log` |
| Playwright | PASS: 34/34 (2.5 min) on disposable stack (ports 8081/5174, disposable Postgres 55432, `DISPOSABLE_STACK=true`, `EMAIL_VERIFICATION_REQUIRED=true`), incl. 3 axe WCAG checks | `tmp/reverify-playwright.log` |
| CI workflow match | `.github/workflows/ci.yml` runs backend `mvn test`, contract script, frontend `npm ci`, `tsc --noEmit`, `npm test`, `npm run lint`, `npm run build`; `e2e.yml` builds backend and runs axe + Playwright `--grep-invert @a11y`. GitHub CI run not observed → not counted as verified | `.github/workflows/*.yml` |
| Launcher isolated test | NOT VERIFIED: `.sh`/`.ps1` hardcode container `polar-hrms-postgres` and repo-root `.env`/`database/` compose; an isolated run would collide with the dev stack, so it was not executed. Previous launcher fix `3cb20be` is not runtime-verified here | — |

### 10.5 Re-verification findings outside gap rows

- Existing failing tests were proven first (`tmp/reverify-failing-tests.log`): 10 targeted tests, 5 failures, 1 error before fixes. All targeted tests now pass.
- Privacy classification guard: `PersonalDataClassificationTest` fails for any table created in migrations that is not classified, and verifies export/erasure/retention/offboarding coverage claims in service sources. Residual tables still marked not covered in the manifest remain owner-suggested follow-ups (for example attendance history, overtime/regularization, auth MFA/verification/login attempts, import jobs, leave approvals/delegations/balances, shift swap/rotation, exit process, employee history/lifecycle, notifications/outbox, breach incidents, erasure requests/decisions, tenant/platform user tables).
- README changes on the branch since `eb41fb7`: (1) "Scope Amendments (owner decisions)" for GAP-M4-10 and GAP-M3-05 — owner-approved; (2) disposable-stack Playwright instructions — documentation/test fix, not owner-approved PRD amendment; (3) replaced old audit-doc links with `GAP_AUDIT_AND_FIX_PLAN.md` — documentation fix, flagged. No other README change.
- Enhancement pass: 50 screenshots saved to `tmp/reverify-screens/` (platform admin, tenant admin, manager, employee; desktop 1280 px and 375 px; 25 pages). Checked navigation, headings, empty/loaded states, horizontal overflow, API failures and console errors. Fixed the one horizontal overflow (Organization Profile logo input). Suggestions only: non-platform roles trigger 403/401 console noise on some pages (Roles, Approvals, Shift roster `/employees`, My Profile `platform/document-categories`); employee `/dashboard/reports` renders a shell with no heading; dark mode and offline behaviour were not exercised.
- Dev stack check after cleanup: ports 8080 and 5173 still respond; disposable backend, frontend server and Postgres container were stopped and removed.

### 10.6 Owner actions and verdict

Owner actions still open:
1. GAP-M12-03: rotate previously exposed credentials, move `backups/*.dump` outside the project, delete `tmp/`.
2. GAP-M12-04: provision a staging environment; GAP-M12-02: staging scheduler decision.
3. Legal sign-off for the privacy notice text and breach register; labour-law validation of labour-code configuration; triage residual personal-data tables listed in the classification test manifest as suggestions.
4. Approve or adjust the two README documentation additions flagged in 10.5.
5. Observe GitHub CI and run the launcher isolated tests in a safe environment (or add isolation knobs for container name, ports and `.env` paths).

**Verdict: `READY FOR REVIEW`.** The branch is not `READY FOR STAGING` or production-ready: M12-02/03/04 are blocked on owner actions, GitHub CI was not observed, the launcher isolated test is `NOT VERIFIED`, many DONE gaps have automated-suite evidence only (`PARTIAL`), and the listed owner/legal sign-offs are outstanding.
