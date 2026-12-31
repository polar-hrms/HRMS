# PLATFORM_ADMIN Audit — Polar HRMS

Audit date: 2026-12-26. This audit is independent of `docs/audit/GAP_AUDIT_AND_FIX_PLAN.md`; no status or ID from that document is used as proof. Evidence is code, disposable-stack requests/responses, SQL queries, test runs and screenshots. Test artefacts and screenshots stay under git-ignored `tmp/`.

---

## 1. Executive summary

### Branch and commit

| Item | Value |
| --- | --- |
| Branch audited | `dev` (checked out; `feat/frontend-design-overhaul` and `fix/gap-remediation` point at the same commit) |
| Commit | `b1ff162cc6a18310e4e368bbd970111066fc9ba95865cea0874ef949e0e05141` |
| Branch contents check | Confirmed Breach Register (`V104`, `/dashboard/platform/breach-incidents`) and Platform Security / MFA (`V99`, `/dashboard/settings/security`) exist on `dev` |
| Working tree at audit start | Clean |
| Runtime used for tests | Throwaway PostgreSQL 17 container on `127.0.0.1:5439`, backend on `127.0.0.1:8081` with `DISPOSABLE_STACK=true`, frontend on `127.0.0.1:5174` |
| Secrets | Read from environment/`backend/.env` only; never printed, logged or written here |

### Plain-language verdict

**Not ready to operate as a paying multi-tenant SaaS console.** The platform admin can see tenant counts, suspend and activate tenants, edit global masters, plans, templates and the breach register. Those parts work. But the console is far from a production operator console: one export button lets the platform admin download employee personal data (name, personal email, phone, attendance, leave, documents), which the PRD explicitly forbids; a page reload signs the operator out; MFA is optional and the password cannot be changed in the app; several dangerous actions have no confirmation, no reason and no audit for global-master writes; and many backend APIs (billing summary, subscription/usage/plan change/history, offboarding archive/purge, feature catalog, master broadcast, platform privacy notices and retention floors) are not wired to any screen.

The tenant isolation plane is mostly sound: tenant roles receive `403` on platform endpoints, platform admin receives `403` on tenant endpoints, and the platform export is the main boundary breach.

### Readiness per area

| Area | Readiness | Reason |
| --- | --- | --- |
| Operator dashboard | Partial | Counts and two tenant lists only; no growth, trial expiry, past due, near-limit, failed jobs or actions needed (PADM-008) |
| Tenant lifecycle | Partial | List/suspend/activate/history/offboard/export exist; export breaches PRD boundary (PADM-001); no confirmation or reason (PADM-011); archive/purge API-only (PADM-009); no verify/onboarding progress |
| Tenant 360 (metadata) | Not ready | No tenant detail screen, contacts, plan/usage summary, onboarding progress or last activity (PADM-012) |
| Plans and entitlements | Partial | Catalog and limits exist and `MAX_EMPLOYEES`/`MAX_BRANCHES` are enforced on create; duplicate subscription write path bypasses downgrade guard and history (PADM-006); no feature CRUD UI (PADM-010) |
| Billing | Not ready | Billing summary API only, not in UI (PADM-009); no invoices/GST/payments/dunning; double-key distribution map; outside PRD (PADM-025 decision) |
| Platform team | Not ready | Exactly one seeded operator account; no invite, disable, roles or least privilege (PADM-004) |
| Operator security | Not ready | MFA optional and not enforced, no step-up, no IP controls (PADM-005); reload logs operator out (PADM-002); cannot change password in app, env re-sync on every start (PADM-003); no session list |
| Platform settings | Not ready | PRD §4.4 "manage basic platform configuration" has no API or screen; `sys_app_settings` is read-only (PADM-007) |
| Global masters | Partial | CRUD screens for coded masters, countries/states/cities exist; writes are not audited (PADM-020); no deactivate/import; broadcast API-only and limited to two master kinds (PADM-010) |
| Templates | Partial | Notification and workflow template CRUD UI exist; no preview/test send/variables/delivery log/retry (PADM-010, target spec); attendance-regularization template type is inert (PADM-016) |
| Operations | Not ready | Health page shows only status and service; `/dashboard/operations` is tenant-only; no cross-tenant job runs, mail failures, storage, backup or alerts (PADM-021) |
| Privacy and compliance | Partial | Breach register works but the form lacks detected time and affected tenant, and lifecycle is limited (PADM-017); platform privacy notice/retention APIs have no UI (PADM-010); CERT-In 6-hour / 180-day duties and DPDP Rule 7 (from 13 May 2027) need product and legal work (PADM-018) |
| Audit | Partial | Append-only platform audit exists with CSV export; global-master writes are not audited (PADM-020); action/entity filters are ignored by the platform API and rows show raw UUIDs/JSON with no actor/tenant filter (PADM-019) |
| Support | Not ready | No announcements, tenant contact/support requests log or consented support access (PADM-023) |

### Top 10 gaps

1. **PADM-001 (P0)** — `GET /platform/tenants/{id}/export` returns employee personal data, attendance, leave and document files to PLATFORM_ADMIN (PRD §4.4 boundary).
2. **PADM-002 (P1)** — No refresh token for platform admins: every reload forces re-login; 15-minute token; unsaved work lost.
3. **PADM-005 (P1)** — MFA optional for PLATFORM_ADMIN and not enforced; no step-up for suspend/offboard/purge.
4. **PADM-003 (P1)** — Platform admin gets `403` on change-password and sessions; credential is re-synced from environment on every start; lockout recovery is environment-only.
5. **PADM-006 (P1)** — Two subscription write APIs diverge: `POST .../subscription` bypasses downgrade guard and history, allows inactive plan/unsupported status.
6. **PADM-009 (P1)** — Subscription, usage, plan change, history, billing summary and offboarding archive/purge have no UI.
7. **PADM-007 (P1)** — No Platform Settings screen or API despite PRD §4.4 and DESIGN_SYSTEM listing it.
8. **PADM-011 (P1)** — Suspend/Activate/Offboard/Export run on one click with no confirmation, no reason and weak idempotency; Offboard hard-codes reason and grace days.
9. **PADM-020 (P1)** — Platform writes to global masters produce no audit event; no deactivate/import.
10. **PADM-017 + PADM-018 (P1)** — Breach register misses detected time, affected tenant and partial notification, and does not support CERT-In 6-hour reporting / DPDP Rule 7 evidence (legal review required).

### Finding counts

| Severity | Count |
| --- | --- |
| P0 | 1 |
| P1 | 10 |
| P2 | 10 |
| P3 | 4 |
| **Total** | **25** |

By tier: T1 = 10, T2 = 11, T3 = 4. By confidence: CONFIRMED = 24, SUSPECTED = 0, NOT VERIFIED = 1 (PADM-012 pagination at 100+ tenants; the finding itself is confirmed, that sub-check is not).

### Documentation drift observed

| Claim | Reality |
| --- | --- |
| `docs/ARCHITECTURE.md:243` says Phases 11–16 add platform masters/plans/**settings** | No platform settings API or screen exists (PADM-007) |
| `docs/DESIGN_SYSTEM.md:404` lists "Platform Settings" | Missing (PADM-007) |
| `README.md` §22 documents `npm run test:e2e` | `frontend/package.json` has no `test:e2e` script |
| `docs/OPERATIONS.md:134` says the platform administrator can request a tenant data export | This conflicts with README §4.4 / boundary rule that platform admin must not read employee HR records (PADM-001) |
| `README.md` §18 requires audit for important actions | Platform global-master writes emit no audit event (PADM-020) |
| `README.md` §12.1 requires `DD-MM-YYYY` | Tenants registry and audit pages render `MM/DD/YYYY` (PADM-013) |

---

## 2. Capability matrix

Legend: **C**=COMPLETE, **P**=PARTIAL, **AO**=API ONLY (no UI), **UO**=UI ONLY, **B**=BROKEN, **M**=MISSING, **NV**=NOT VERIFIED. Every endpoint and every frontend route reachable by PLATFORM_ADMIN is listed.

### 2.1 Tenant lifecycle — `PlatformTenantController` (`@PreAuthorize hasRole('PLATFORM_ADMIN')`)

| # | Capability | Endpoint | UI | Audit | Tests | Status |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | List tenants (page/size, cap 100) | `GET /api/v1/platform/tenants` | Tenants page (10/page) | none | `TenantSuspendIT`, `PlatformTenantsPage.test.tsx` | P (no search/filter/plan/usage) |
| 2 | Status history | `GET /api/v1/platform/tenants/{id}/status-history` | History panel on Tenants | none | `PlatformGlobalFoundationIT` | C |
| 3 | Suspend/activate | `PATCH /api/v1/platform/tenants/{id}/status` | One-click Suspend/Activate | `TENANT_SUSPENDED`/`TENANT_ACTIVATED` (tenant + platform rows) | `TenantSuspendIT`, `PlatformTenantsPage.test.tsx` | P (no confirm/reason) |
| 4 | Schedule offboarding | `POST /api/v1/platform/tenants/{id}/offboard` | One-click Offboard, fixed reason/30 days | `TENANT_OFFBOARD_SCHEDULED` | `TenantOffboardingIT` | P (no confirm/reason/preview) |
| 5 | List offboarding | `GET /api/v1/platform/tenants/{id}/offboarding` | None | none | `TenantOffboardingIT` | AO (PADM-009) |
| 6 | Archive offboarding | `POST /api/v1/platform/tenants/{id}/offboarding/archive` | None | `TENANT_OFFBOARD_ARCHIVED` | `TenantOffboardingIT` (only via service/API) | AO |
| 7 | Purge offboarding | `POST /api/v1/platform/tenants/{id}/offboarding/purge` | None | `TENANT_OFFBOARD_PURGED` | `TenantOffboardingIT` (disabled default) | AO (config-disabled) |
| 8 | Export tenant | `GET /api/v1/platform/tenants/{id}/export` | One-click Export | `TENANT_EXPORT_REQUESTED`/`COMPLETED` (tenant rows only) | `TenantOffboardingIT.exportIncludesDocumentFileContentsAndCompletionFlags` | **B (PADM-001 boundary breach)** |

### 2.2 Plans, features, subscriptions, billing — `PlatformSubscriptionController` (`hasRole('PLATFORM_ADMIN')`)

| # | Capability | Endpoint | UI | Audit | Tests | Status |
| --- | --- | --- | --- | --- | --- | --- |
| 9 | List plans | `GET /api/v1/platform/subscription-plans` | Subscription Plans page | none | `PlatformGlobalFoundationIT` | C |
| 10 | Get plan | `GET /api/v1/platform/subscription-plans/{id}` | Used implicitly | none | `PlatformGlobalFoundationIT` | C |
| 11 | Create plan | `POST /api/v1/platform/subscription-plans` | Create plan modal | `PLATFORM_PLAN_CREATED` | `PlatformGlobalFoundationIT` | C (no frontend test) |
| 12 | Update plan | `PUT /api/v1/platform/subscription-plans/{id}` | Save limits | `PLATFORM_PLAN_UPDATED` | `PlatformGlobalFoundationIT` | P (limits only; active/public toggle not in UI) |
| 13 | List features | `GET /api/v1/platform/features` | Read only inside plans page | none | `PlatformGlobalFoundationIT` | P (no feature catalog screen) |
| 14 | Create feature | `POST /api/v1/platform/features` | None | `PLATFORM_FEATURE_CREATED` | none | AO (PADM-010) |
| 15 | Update feature | `PUT /api/v1/platform/features/{id}` | None | `PLATFORM_FEATURE_UPDATED` | none | AO |
| 16 | Tenant subscription | `GET /api/v1/platform/tenants/{id}/subscription` | None | none | `PlatformGlobalFoundationIT` (tenant trial only) | AO |
| 17 | Assign subscription | `POST /api/v1/platform/tenants/{id}/subscription` | None | `PLATFORM_SUBSCRIPTION_ASSIGNED` | none | **B (PADM-006 duplicate/unguarded path)** |
| 18 | Change plan | `POST /api/v1/platform/tenants/{id}/subscription/change` | None (`changeTenantPlan` in `api.ts` unused) | `SUBSCRIPTION_PLAN_CHANGED` (tenant + platform) + history + notification | `SubscriptionPlanChangeIT` | AO (backend sound, no UI) |
| 19 | Subscription history | `GET /api/v1/platform/tenants/{id}/subscription/history` | None | none | `SubscriptionPlanChangeIT` | AO |
| 20 | Tenant usage | `GET /api/v1/platform/tenants/{id}/usage` | None | none | `PlatformGlobalFoundationIT` | AO |
| 21 | Billing summary | `GET /api/v1/platform/dashboard/billing` | None | none | `PlatformGlobalFoundationIT.billingSummaryAggregatesEveryTenantAcrossRls` | AO (PADM-009; mixed-key distribution) |

### 2.3 Global masters — `PlatformMasterDataController`

Writes are `hasRole('PLATFORM_ADMIN')`. Reads are shared with tenant permissions (`ORG_PROFILE_READ`, `EMPLOYEE_READ`, `LEAVE_POLICY_READ`, `ATTENDANCE_POLICY_READ`, `ORG_EMPLOYMENT_TYPE_READ`). All share the Global Masters page (tabs/panels). **No write emits an audit event (PADM-020).**

| # | Capability | Endpoint(s) | UI | Audit | Tests | Status |
| --- | --- | --- | --- | --- | --- | --- |
| 22 | Countries read | `GET /api/v1/platform/countries` (q, page, size) | Countries tab | none | `PlatformGlobalFoundationIT` | C |
| 23 | Country write | `POST /api/v1/platform/countries`, `PUT /api/v1/platform/countries/{id}` | Add/Edit country | none | `PlatformGlobalFoundationIT` | P (no audit, no deactivate) |
| 24 | States read | `GET /api/v1/platform/states` | States tab | none | `PlatformGlobalFoundationIT` | C |
| 25 | State write | `POST /api/v1/platform/states`, `PUT /api/v1/platform/states/{id}` | Add/Edit state | none | `PlatformGlobalFoundationIT` | P |
| 26 | Cities read | `GET /api/v1/platform/cities` | Cities tab | none | `PlatformGlobalFoundationIT` | C |
| 27 | City write | `POST /api/v1/platform/cities`, `PUT /api/v1/platform/cities/{id}` | Add/Edit city | none | `PlatformGlobalFoundationIT.cityEditIsVisibleToTenantsImmediately` | P |
| 28 | Read-only reference lists | `GET /api/v1/platform/currencies`, `/timezones`, `/date-formats` | Read by tenant forms | none | `PlatformGlobalFoundationIT` (partial) | C |
| 29 | Employment types | `GET`, `POST`, `PUT /api/v1/platform/employment-types` (`/{id}`) | Master tab | none | `PlatformGlobalFoundationIT` | P (no audit) |
| 30 | Document categories | `GET`, `POST`, `PUT /api/v1/platform/document-categories` (`/{id}`) | Master tab | none | none dedicated | P |
| 31 | Genders | `GET`, `POST`, `PUT /api/v1/platform/genders` (`/{id}`) | Master tab | none | none dedicated | P |
| 32 | Marital statuses | `GET`, `POST`, `PUT /api/v1/platform/marital-statuses` (`/{id}`) | Master tab | none | none dedicated | P |
| 33 | Leave categories | `GET`, `POST`, `PUT /api/v1/platform/leave-categories` (`/{id}`) | Master tab | none | none dedicated | P |
| 34 | Punch types | `GET`, `POST`, `PUT /api/v1/platform/punch-types` (`/{id}`) | Master tab | none | none dedicated | P |
| 35 | Attendance statuses | `GET /api/v1/platform/attendance-statuses` | Master tab (read only) | none | none dedicated | C (read only by design) |
| 36 | Master broadcast | `POST /api/v1/platform/masters/{master}/broadcast` (`EMPLOYMENT_TYPES`/`LEAVE_TYPES`) | None | `PLATFORM_MASTER_BROADCAST` + per-tenant `TENANT_MASTERS_SEEDED` | none dedicated | AO (PADM-010) |

### 2.4 Templates — `PlatformWorkflowController` (`hasRole('PLATFORM_ADMIN')`)

| # | Capability | Endpoint(s) | UI | Audit | Tests | Status |
| --- | --- | --- | --- | --- | --- | --- |
| 37 | List workflow templates | `GET /api/v1/platform/workflow-templates` | Workflow Templates page | none | none dedicated | C |
| 38 | Create workflow template | `POST /api/v1/platform/workflow-templates` | New workflow modal (steps as raw JSON) | `PLATFORM_WORKFLOW_TEMPLATE_CREATED` | none dedicated | P (no preview/test send/variables) |
| 39 | Update workflow template | `PUT /api/v1/platform/workflow-templates/{id}` | Edit modal | `PLATFORM_WORKFLOW_TEMPLATE_UPDATED` | none dedicated | P |
| 40 | List notification templates | `GET /api/v1/platform/notification-templates` | Notification Templates page (search/filter/paging) | none | none dedicated | C |
| 41 | Create notification template | `POST /api/v1/platform/notification-templates` | New template modal | `PLATFORM_NOTIFICATION_TEMPLATE_CREATED` | none dedicated | P |
| 42 | Update notification template | `PUT /api/v1/platform/notification-templates/{id}` | Edit modal | `PLATFORM_NOTIFICATION_TEMPLATE_UPDATED` | none dedicated | P |

### 2.5 Dashboard, audit, privacy, breach

| # | Capability | Endpoint | UI | Audit | Tests | Status |
| --- | --- | --- | --- | --- | --- | --- |
| 43 | Platform dashboard | `GET /api/v1/dashboard/platform` | `/dashboard` (PlatformDashboard) | none | `PlatformDashboard.test.tsx` | P (counts + 2 lists only) |
| 44 | Platform audit events | `GET /api/v1/platform/audit/events` (only `from`, `to`, `page`, `size`) | Platform Audit page; Action/Entity inputs are displayed but ignored by API | none | `AuditAccessGuardIT`, `AuditLogPage.test.tsx` | P (PADM-019) |
| 45 | Platform audit export | `GET /api/v1/platform/audit/events/export` | Export CSV | `AUDIT_EXPORTED` | `AuditAccessGuardIT` | C |
| 46 | Platform privacy notices read | `GET /api/v1/platform/privacy/notices` | None | none | `PrivacyNoticeConsentIT` (API) | AO (PADM-010) |
| 47 | Publish platform privacy notice | `POST /api/v1/platform/privacy/notices` | None | privacy audit action (service) | `PrivacyNoticeConsentIT` | AO |
| 48 | Platform retention floors read | `GET /api/v1/platform/privacy/retention` | None | none | `DataRetentionIT` | AO |
| 49 | Platform retention floors write | `PUT /api/v1/platform/privacy/retention` | None | `RETENTION_CONFIG_UPDATED` | `DataRetentionIT` | AO |
| 50 | Platform breach list | `GET /api/v1/platform/privacy/breach-incidents` | Platform Breach Register page | none | `BreachRegisterPage.test.tsx` | P (PADM-017) |
| 51 | Platform breach create | `POST /api/v1/platform/privacy/breach-incidents` | Breach form (no detected-at field) | `BREACH_INCIDENT_RECORDED` | `BreachRegisterIT` | P |
| 52 | Platform breach get | `GET /api/v1/platform/privacy/breach-incidents/{id}` | None | none | `BreachRegisterIT` | AO |
| 53 | Platform breach update | `PATCH /api/v1/platform/privacy/breach-incidents/{id}` | Status buttons | `BREACH_INCIDENT_UPDATED/_NOTIFIED/_CLOSED` | `BreachRegisterIT` | P |

### 2.6 Platform use of auth, MFA, health and scheduler

| # | Capability | Endpoint | UI | Notes | Tests | Status |
| --- | --- | --- | --- | --- | --- | --- |
| 54 | Platform login | `POST /api/v1/auth/login` | Login page | Returns access token only; no refresh cookie | `MfaLoginIT`, `AuthFlowIT` | P (PADM-002) |
| 55 | MFA challenge | `POST /api/v1/auth/mfa/challenge` | Login page | Only reached when MFA already enabled | `MfaLoginIT` | C |
| 56 | MFA enroll / verify / status / disable | `POST /api/v1/auth/mfa/enroll`, `/verify`, `/disable`; `GET /auth/mfa/status` | Platform Security page | Allowed for PLATFORM_ADMIN; optional | `MfaLoginIT`, `SecuritySettingsPage.test.tsx` | P (not enforced; PADM-005) |
| 57 | MFA admin reset | `POST /api/v1/auth/mfa/admin-reset` | None | Requires tenant `TENANT_USER_MANAGE`; not available to platform admin | `MfaLoginIT` | M (PADM-003/004) |
| 58 | Refresh | `POST /api/v1/auth/refresh` | API client interceptor | Platform admin has no refresh cookie → `401` | `AuthFlowIT` | B (PADM-002) |
| 59 | Logout | `POST /api/v1/auth/logout` | Account menu | Clears cookie; platform has none; access token remains valid until expiry | `AuthFlowIT` | P |
| 60 | Change password | `POST /api/v1/auth/change-password` | None for platform | Platform admin gets `403` | `AuthFlowIT` | B (PADM-003) |
| 61 | Me | `GET /api/v1/auth/me` | Shell header | Works | `AuthFlowIT` | C |
| 62 | Sessions list/revoke | `GET /api/v1/auth/sessions`, `DELETE /auth/sessions/{id}`, `POST /auth/sessions/revoke-all` | None | Platform admin gets `403` | `AuthFlowIT` | M (PADM-002/003) |
| 63 | Health | `GET /api/v1/health` (public) | `/dashboard/health` | Returns status/service/disposable only | `HealthEndpointIT`, `Health.test.tsx` | P (PADM-021) |
| 64 | Actuator health | `GET /actuator/health` (public, exposed health only) | Not used by platform UI | `show-details: when-authorized` | `HealthEndpointIT` | NV (not exercised) |
| 65 | Scheduler jobs list/run | `GET /api/v1/scheduler/jobs`, `POST /api/v1/scheduler/jobs/{jobName}/run` | `/dashboard/operations` (tenant only) | Platform admin has no `SCHEDULER_JOB_RUN` and no tenant → `403`; no cross-tenant view | `ScheduledJobsHealthIT` (tenant) | AO for platform / M (PADM-021) |
| 66 | Tenant-scoped export/subscription/usage | `POST /api/v1/tenant/export`, `GET /api/v1/tenant/subscription`, `GET /api/v1/tenant/usage` | Tenant settings pages | Platform admin `403` (verified) | `PlatformGlobalFoundationIT` | C (tenant plane) |

### 2.7 Frontend routes and navigation reachable by PLATFORM_ADMIN

| Route | Page | Guard | Menu entry | Status |
| --- | --- | --- | --- | --- |
| `/dashboard` | `PlatformDashboard` (DashboardRouter) | ProtectedRoute + route logic | Dashboard | P |
| `/dashboard/platform/tenants` | `PlatformTenantsPage` (`routes/index.tsx:299`) | `RequireRole PLATFORM_ADMIN` | Platform → Tenants | P |
| `/dashboard/platform/masters` | `GlobalMastersPage` (`:307`) | `RequireRole PLATFORM_ADMIN` | Platform → Global Masters | P |
| `/dashboard/platform/plans` | `SubscriptionPlansPage` (`:315`) | `RequireRole PLATFORM_ADMIN` | Platform → Subscription Plans | P |
| `/dashboard/platform/notifications` | `NotificationTemplatesPage` (`:323`) | `RequireRole PLATFORM_ADMIN` | Platform → Notification Templates | P |
| `/dashboard/platform/workflows` | `WorkflowTemplatesPage` (`:331`) | `RequireRole PLATFORM_ADMIN` | Platform → Workflow Templates | P |
| `/dashboard/platform/breach-incidents` | `PlatformBreachRegisterPage` (`:440`) | `RequireRole PLATFORM_ADMIN` | Platform → Breach Register | P |
| `/dashboard/platform/audit` | `PlatformAuditPage` (`:448`) | `RequireRole PLATFORM_ADMIN` | Platform → Platform Audit | P |
| `/dashboard/health` | `HealthPage` (`:291`) | `RequireRole PLATFORM_ADMIN` | Platform → System Health (outside `/dashboard/platform/`) | P (PADM-022) |
| `/dashboard/settings/security` | `SecuritySettingsPage` (`:355`) | `RequireSecurityAccess` (MFA_MANAGE or PLATFORM_ADMIN) | Platform → Platform Security (outside `/dashboard/platform/`; duplicates Settings item) | P (PADM-022) |

All other dashboard routes require tenant permissions (`RequirePermission`/`RequireAnyPermission`/`RequireTenantUser`) or a non-platform role; a PLATFORM_ADMIN holds no permissions, so direct URLs render AccessDenied. No `/dashboard/platform` index route exists.

Not present (MISSING): platform settings, tenant detail/360, billing, feature catalog, privacy notices/retention, announcements/support, cross-tenant operations, operator team.

---

## 3. Test results

### 3.1 Environment and seed data

- Disposable PostgreSQL 17 container `polar-hrms-padm-postgres` on `127.0.0.1:5439` (separate cluster; the persistent dev DB on 5432 was not used for writes).
- Backend jar from HEAD on `127.0.0.1:8081`; `/api/v1/health` returned `{"status":"UP","service":"polar-hrms","disposable":"true"}`.
- Frontend Vite dev server on `127.0.0.1:5174` with `VITE_API_BASE_URL=http://127.0.0.1:8081/api/v1`.
- Seeded via public API on the disposable stack:
  - **Padm Alpha** on **FREE** plan (1 employee / 25 limit), later offboard-scheduled (→ SUSPENDED).
  - **Padm Beta** on **STARTER** plan, suspended via `PATCH .../status`.
  - **Padm Gamma** on custom plan **AUDITTINY** (`MAX_EMPLOYEES=2`, `MAX_BRANCHES=1`), with 2 employees → **2/2 at plan limit** (`remaining: 0`).
  - Throwaway plans `AUDITTINY` (limit 2) and `AUDITONE` (limit 1) created through the platform API to test downgrade guard.
- A fourth disposable tenant (Padm RoleCheck) was used for cross-role write checks.
- Rate limiter disabled on the disposable stack (`RATE_LIMIT_ENABLED=false`), scheduler disabled, demo seed disabled.

### 3.2 Authorization by endpoint and role

Raw results are in `tmp/padm-probe-console.log` and `tmp/padm-probe2-console.log`.

| Caller | Test | Result |
| --- | --- | --- |
| Anonymous | 12 sampled platform endpoints (tenants, status, offboard, export, plans, features) | All `401` |
| Tenant admin | `GET /platform/tenants`, status-history, offboarding, export, subscription, history, usage, billing, audit list/export, workflow/notification templates, broadcast, privacy notices/retention/breach | `403` |
| Tenant admin | Valid-body writes: `PATCH .../status`, `POST /platform/features`, `POST /platform/countries`, `POST /platform/subscription-plans` | `403 FORBIDDEN` |
| Tenant admin | Shared global-master reads: `GET /platform/countries`, `/states`, `/employment-types` | `200` (by design per controller `@PreAuthorize` "PLATFORM_ADMIN or tenant read permission") |
| Tenant admin | Malformed/empty body on `PATCH .../status`, `POST .../offboard`, `POST /platform/...` writes, `PUT /platform/privacy/retention` | `400`/`400 MALFORMED_REQUEST` instead of `403` (validation runs before method security; no write occurs — PADM-024) |
| PLATFORM_ADMIN | Tenant endpoints: `GET /dashboard/admin`, `/employees`, `/leave/requests`, `/tenant/subscription`, `/audit/events`, `/search`, `/scheduler/jobs`, `POST /employees`, `POST /attendance/check-in` | `403 FORBIDDEN` (no data returned) |
| PLATFORM_ADMIN | `POST /leave/requests` (empty body), `GET /attendance/records` (missing required params), `GET /tenant/profile`, `/tenant/settings` | `400 VALIDATION_ERROR` / `400 TYPE_MISMATCH` / `404 NOT_FOUND`; no data returned |
| PLATFORM_ADMIN | `GET /platform/tenants/{id}/export` | `200 application/json` containing `employees` (firstName, lastName, officialEmail, personalEmail, contactNumber, dateOfJoining, …), attendance, leaveRequests, documents, documentFiles (base64), reportSchedules, subscriptions — **leak confirmed (PADM-001)** |
| PLATFORM_ADMIN | `GET /platform/audit/events?...&action=NO_SUCH_ACTION&entityType=NO_SUCH_ENTITY` | `totalElements` unchanged (21 vs 21) — filters silently ignored (PADM-019). Tenant `/audit/events?action=NO_SUCH_ACTION` correctly returned 0 vs 4 |
| Suspended tenant | Login | `401 INVALID_CREDENTIALS`; an access token issued before suspension returned `401` on `/dashboard/admin` |
| Platform admin | Login response | `roles: ["PLATFORM_ADMIN"]`, 0 `Set-Cookie` headers; `POST /auth/refresh` → `401`; `POST /auth/change-password` → `403`; `GET /auth/sessions` → `403`; `POST /auth/sessions/revoke-all` → `403` |
| Platform admin | Browser reload after login | Full-page reload to `/dashboard` rendered the login screen (token lost) |

Platform export response size was 2,016 bytes for a 1-employee tenant (Alpha). Tenant-admin own export (`POST /tenant/export`) returned 2,377 bytes.

### 3.3 Data correctness (disposable DB vs SQL)

| Check | API result | SQL result | Verdict |
| --- | --- | --- | --- |
| Tenant counts before offboard | total 3, active 1, suspended 2, inactive 0 | `status=1:1`, `status=2:2` | Match |
| Billing summary (at check time, before Alpha offboard) | `tenantCount:2`, `activeCount:2`, `trialCount:0`, `pastDueCount:0`, `mrr:1`, `distribution:{ACTIVE:2, FREE:1, AUDITONE:1}` | Active tenants: Alpha (FREE, 0) + Gamma (AUDITONE, 1); Beta suspended (STARTER, 1499) excluded | MRR and active count reconcile; `distribution` mixes status and plan-code keys, and suspended tenants are silently excluded from `tenantCount` while the dashboard counts all tenants (design gap, see PADM-008/PADM-021) |
| Usage for Gamma after 2nd employee | MAX_EMPLOYEES current 2, limit 2, remaining 0 | 2 active employees | Match; `MAX_EMPLOYEES` enforced on `POST /employees` (`EmployeeService.java:237` → `TenantSubscriptionService.requireCapacity`) |
| Downgrade guard | `/subscription/change` to limit 1 → `409 PLAN_DOWNGRADE_BLOCKED`; `/subscription` to same limit-1 plan → `200`, subscription history count `0` | Tenant now over limit (2 employees on limit 1) | **Divergence confirmed (PADM-006)** |
| Platform audit rows | 15 rows after seed probe (actions listed in `tmp/padm-probe-console.log`) | `audit_events WHERE tenant_id IS NULL` grouped by action matched the same set | Match |
| Status history | Suspend+offboard+reactivate+reactivate wrote `null→1`, `1→2`, `2→1`, `1→1` | — | Re-activating an active tenant creates a redundant 1→1 history row (PADM-011) |

### 3.4 Gate results (run on this working tree)

| Gate | Command | Result |
| --- | --- | --- |
| Frontend unit tests | `cd frontend && npm test` | **PASS** — 89 test files, 368 tests passed, exit 0 (`tmp/padm-fe-test.log`) |
| Frontend typecheck | `npx tsc -b` | **PASS**, exit 0 (`tmp/padm-tsc.log`) |
| Frontend lint | `npm run lint` | **PASS**, exit 0 (`tmp/padm-lint.log`) |
| Frontend build | `npm run build` | **PASS**, exit 0 (`tmp/padm-build.log`) |
| Backend focused ITs | `mvn -Dtest='PlatformGlobalFoundationIT,SubscriptionPlanChangeIT,TenantSuspendIT,TenantOffboardingIT,BreachRegisterIT,AuditAccessGuardIT,MfaLoginIT,HealthEndpointIT' test` | **PASS** — 31 tests, 0 failures (`tmp/padm-backend-tests.log`, surefire reports) |
| Full `mvn test` | not run | **NOT VERIFIED** (time; focused suite covered all platform IT classes) |
| OpenAPI contract | `scripts/check-openapi-contract.sh` not run | **NOT VERIFIED** |
| Playwright clean-volume suite / axe gate | not run through config | **NOT VERIFIED**; README §22 `npm run test:e2e` script is missing from `frontend/package.json`. A manual Playwright + axe probe was run against the disposable stack (below) |
| Manual axe (serious/critical) on platform routes at 1440 px | custom probe | No violations on dashboard, tenants, masters, plans, notifications, workflows, breach, platform audit, security. **Health: `color-contrast` (serious) on "System is healthy" text** (`tmp/padm-ui-console.log`, `tmp/padm-shots/clean-health.png`) |
| Responsive overflow (360/768 px) | custom probe | `scrollWidth == clientWidth` at 360 and 768 on dashboard and tenants; tenants table scrolls horizontally inside its card at 360 px (`tmp/padm-shots/tenants-360.png`) |

The repository's accessibility gate (`frontend/e2e/accessibility.spec.ts`) lists only `/dashboard`, `/dashboard/employees*`, `/dashboard/leave/my`, `/dashboard/audit-log`, `/dashboard/notifications`, `/dashboard/my-profile` — **no `/dashboard/platform/*` route is covered**, and it logs in as the demo tenant admin, not PLATFORM_ADMIN. Confirmed gap.

Platform features without dedicated tests: Global Masters UI (`GlobalMastersPage`), Subscription Plans UI, Notification Templates UI, Workflow Templates UI, feature CRUD API, master broadcast API, platform privacy notice/retention APIs/UI, platform audit filter behaviour, platform reload/refresh behaviour, tenant export boundary.

### 3.5 Seed lead verdicts (from the audit brief)

| Lead | Verdict | Evidence |
| --- | --- | --- |
| Billing summary API with no UI | **CONFIRMED** | `PlatformSubscriptionController.java:136`, no frontend caller (`grep` of `frontend/src`), no route |
| Tenant subscription/usage/plan change/history API with no UI | **CONFIRMED** | Controller endpoints 16–20; `changeTenantPlan` defined in `frontend/src/modules/platform/api.ts:251` but unused |
| Offboarding status/archive/purge API with no UI | **CONFIRMED** | Controller 5–7; Tenants page only calls `offboard` (schedule), no list/archive/purge controls |
| Master broadcast API with no UI | **CONFIRMED** | `PlatformMasterBroadcastController`, no frontend reference |
| Feature catalog create/edit with no UI | **CONFIRMED** | `POST/PUT /platform/features`, plans page only reads features |
| Two subscription writes duplicate/diverging rules (downgrade guard) | **CONFIRMED** | `PlatformSubscriptionService.assignSubscription` (line 239) vs `changeTenantPlan` (line 282, guard at 315); live probe: change `409`, assign `200`, history 0 |
| Platform privacy notices and retention floors API only | **CONFIRMED** | `PlatformPrivacyController`, `RetentionController:49-63`, no frontend callers/routes |
| Dashboard shows tenant counts and two tenant lists only | **CONFIRMED** | Screenshot `tmp/padm-shots/dashboard-after-wait.png`, `PlatformDashboard.tsx` |
| Tenants list shows History/Export/Offboard/Suspend, no search/filter/detail/plan/usage/onboarding | **CONFIRMED** (pagination exists) | Screenshot `clean-tenants.png`; `PlatformTenantsPage.tsx` has only Tenant/Email/Status/Created/Actions columns; `pagination` prop at line 283; no table search/filter |
| Pagination with 100+ tenants | **PARTIAL / NOT VERIFIED at 100+** | Code paginates server-side (10/page, cap 100) and `DataTable` renders pagination; seed had 3–4 tenants. `?tenant=slug` drill-down fetches only page 0 size 100 (`PlatformTenantsPage.tsx:53-62`), so a tenant outside the first 100 cannot be found by that path (PADM-012) |
| Demo tenant shows `25-12-2026` on dashboard and `12/26/2026` in registry | **CONFIRMED** | Dashboard uses `formatLeaveDate` → `26-12-2026`; registry uses `new Date(...).toLocaleDateString()` → `12/26/2026` (screenshots; `PlatformTenantsPage.tsx:191`) |
| Dates `MM/DD/YYYY` on Tenants and Audit vs PRD `DD-MM-YYYY` | **CONFIRMED** | `tmp/padm-ui-console.log` (Tenants `12/26/2026`; Platform audit `12/26/2026, 8:40:46 PM`) |
| Header search says "Search employees..." for user who must not see employees | **CONFIRMED** | `DashboardLayout.tsx:1139`; placeholder observed "Search employees, modules, actions..."; `GET /search?q=a` as platform admin → `403` |
| Search icon misaligned on Notification and Workflow Templates | **CONFIRMED** | Screenshot `clean-notifications.png`; Playwright: input top 194 h 38, icon top 218 (should be ~205) |
| Workflow page mentions attendance regularization but only leave templates appear; check engine | **CONFIRMED GAP** | DB has only `LEAVE_REQUEST` templates (2); `LeaveWorkflowService` is the only consumer of `sys_workflow_templates`; no attendance-regularization engine reads it — the `ATTENDANCE_REGULARIZATION` option is inert (PADM-016) |
| Breach form says deadlines use detected time but has no such field; missing affected-tenant field, lifecycle actions, layout | **CONFIRMED** | Screenshot `clean-breach.png`; form labels only Title/Description/Category/Severity; API accepts `detectedAt` but the page never sends it; `BreachDtos` has no affected-tenant field; "Record notification" sets both board and affected flags true; no root-cause/remediation inputs |
| Audit shows raw UUIDs and truncated JSON, no visible actor or tenant filter | **CONFIRMED** | Screenshot `clean-platform-audit.png`; Entity column shows raw UUID, Metadata clipped; Actor column exists but no actor/tenant filter; API ignores action/entity filters |
| Health shows only status and service name | **CONFIRMED** | Screenshot `clean-health.png`; `HealthPage.tsx:86-91`; no h1 on page |
| Health and Security outside `/dashboard/platform/`; on Security the Platform menu collapses and loses active item | **CONFIRMED** | Routes at `routes/index.tsx:291,355`; screenshot `clean-security.png` shows Platform group collapsed (`aria-expanded="false"`) and no active item; root cause `groupKeyForPath` (`DashboardLayout.tsx:743`) picks the hidden Settings group for the shared `/dashboard/settings/security` href |
| MFA is optional and was not enabled | **CONFIRMED** | Login without MFA succeeded; `AuthService.java:983` only challenges when already enabled; Security page shows "Not enabled" |
| No refresh token for platform admins: re-login every 15 minutes; check reload and unsaved work | **CONFIRMED** | `AuthService.java:1020-1025`; login 0 cookies; `/auth/refresh` 401; reload returns to login; access TTL `access-ttl-minutes: 15` (`application.yml`) |
| Platform admins get 403 on change-password; password re-synced from env on startup; check reset/rotation/lockout recovery | **CONFIRMED** | `AuthService.java:489-491`; `PlatformAdminPasswordBootstrap.java:48-72`; unlock endpoint requires tenant `EMPLOYEE_PROVISION_USER` (`AuthController.java:222`) |
| Only one platform operator account can exist | **CONFIRMED** | `sys_platform_users` has 1 row; `PlatformUserRepository.findFirstByOrderByCreatedAtAsc`; bootstrap updates only that row; no platform-user API/UI |
| PRD §4.4 "manage basic platform configuration" / DESIGN_SYSTEM "Platform Settings" has no screen | **CONFIRMED** | No UI route; `sys_app_settings` only read by `PlatformDefaultsService`; no write endpoint |

---

## 4. Findings

Every finding is unique and referenced by ID elsewhere. Effort: S ≤ 1 day, M 2–5 days, L > 5 days.

### PADM-001 — Platform tenant export exposes employee, attendance, leave and document personal data

- **Tier / Severity / Confidence:** T1 / **P0** / CONFIRMED
- **Evidence:** `GET /api/v1/platform/tenants/{id}/export` returned `200 application/json` with sections `organizationProfile, employees, branches, departments, attendance, leaveRequests, documents, documentFiles, reportSchedules, subscriptions`; employee objects contained `firstName, lastName, officialEmail, personalEmail, contactNumber, dateOfJoining, employmentStatus, …` (`tmp/padm-probe-console.log`). Code: `PlatformOffboardingService.java:240-248` (`exportTenant`) calls `buildExportPayload` at `:290`, which reads `polar_emp.emp_employees` (`:327`), `polar_att.att_records` (`:347`), `polar_lev.lev_leave_requests` (`:355`), `polar_emp.emp_employee_documents` (`:363`) and base64 document contents. The same payload is used for archive. The tenancy admin UI exposes it as a one-click **Export** button (`PlatformTenantsPage.tsx:202-208`, no confirmation). `TenantOffboardingIT.exportIncludesDocumentFileContentsAndCompletionFlags` asserts the leak.
- **Current:** PLATFORM_ADMIN can download customer HR data for any tenant without consent, time limit, scoped purpose or tenant-visible access record. This contradicts README §4.4 ("platform administrators must not automatically receive access to tenant employee records") and the audit's fixed boundary (D-24/D-52). `docs/OPERATIONS.md:134` documents the behaviour, so docs and PRD disagree.
- **Expected:** Platform admin has no automatic read access to employee/attendance/leave/document records. Offboarding export is either performed by the tenant (self-service `POST /tenant/export`) or is a metadata-only manifest (schema version, row counts, checksums, file list without personal fields). Any support access to content is a separate, owner-approved, tenant-consented, time-limited, least-privilege flow with audit visible to the tenant.
- **Impact:** Direct personal-data exposure (DPDP purpose limitation / minimisation; breach of stated platform boundary); a compromised or rogue operator can exfiltrate every tenant's HR data. Legal and customer-trust exposure.
- **Recommendation:** Remove the human-readable HR content from platform export immediately. Replace with a metadata-only offboarding manifest, move data export to tenant-initiated self-service (and, if required, a tenant-approved export job), remove the Export button from Tenants until the replacement exists, update tests (`TenantOffboardingIT`), and update `OPERATIONS.md`.
- **Acceptance criteria:** (1) `GET /platform/tenants/{id}/export` no longer returns employee names, personal/official emails, phone numbers, attendance rows, leave rows, document files or document URLs; (2) platform archive contains only metadata, counts, checksums and tenant-owned export file reference; (3) `PlatformTenantsPage` has no employee-data export action; (4) automated test asserts the response contains no personal fields and includes counts only; (5) a platform admin calling the new endpoint cannot read any employee content; (6) tenant self-service `POST /tenant/export` still exports the tenant's own data.
- **Effort:** M

### PADM-002 — Platform admin session is lost on every reload; no refresh or session management

- **Tier / Severity / Confidence:** T1 / **P1** / CONFIRMED
- **Evidence:** Platform login response carries `accessToken` only (0 `Set-Cookie`; `AuthService.java:1020-1025`); `POST /auth/refresh` → `401`; access TTL 15 min (`application.yml: `access-ttl-minutes: 15`). Playwright: after login to `/dashboard`, a full reload rendered the login form (`tmp/padm-ui-console.log` first run, every route showed "Sign in to your workspace"). `GET /auth/sessions` → `403` (`AuthService.java:551`).
- **Current:** Any browser refresh, new tab, or 15-minute token expiry signs the operator out; unsaved edits on plans/masters/templates are lost; no session list or remote revoke; logout only clears a cookie that platform admins never receive.
- **Expected:** Refresh-token rotation with HttpOnly/Secure cookie or equivalent secure session for platform admins; silent refresh on reload; idle/absolute timeouts; "sign out everywhere" and session list; explicit warning before expiry for long forms.
- **Impact:** Blocks day-to-day operation; encourages insecure workarounds (long copied tokens, shared credentials); worsens after mandatory MFA.
- **Recommendation:** Add a platform refresh-token family (e.g., `platform_user_id` + nullable tenant on a dedicated table or platform flag in the existing token table with RLS), wire the frontend refresh interceptor, expose session list/revoke for platform users, and audit refresh/logout.
- **Acceptance criteria:** (1) Login sets an HttpOnly SameSite cookie (Secure in prod) for PLATFORM_ADMIN; (2) `POST /auth/refresh` rotates it and returns a fresh access token; (3) a browser reload keeps the operator signed in until idle/absolute expiry; (4) `GET /auth/sessions` lists platform sessions; revoking ends the session; (5) logout/revoke revokes the refresh family; (6) access token still uses short TTL; (7) automated tests cover login→refresh→reload→logout.
- **Effort:** M

### PADM-003 — Platform password cannot be changed in-app; credential is environment-controlled and lockout recovery is env-only

- **Tier / Severity / Confidence:** T1 / **P1** / CONFIRMED
- **Evidence:** `POST /auth/change-password` as platform admin → `403 FORBIDDEN` ("Only tenant users can change their password while signed in", `AuthService.java:489-491`). `PlatformAdminPasswordBootstrap.java:48-72` overwrites email and BCrypt hash from `APP_PLATFORM_ADMIN_EMAIL`/`APP_PLATFORM_ADMIN_PASSWORD` on every startup. `POST /auth/unlock` requires `EMPLOYEE_PROVISION_USER` (`AuthController.java:222`); `POST /auth/mfa/admin-reset` requires tenant `TENANT_USER_MANAGE` (`AuthController.java:125-127`) — neither can be held by a platform admin.
- **Current:** Rotation requires an infrastructure change + restart; any in-app change would be overwritten on restart; a locked-out or MFA-lost operator needs environment change + restart; no recovery codes workflow at platform level beyond self-service disable (which also needs a code).
- **Expected:** Platform admin can change own password (current password + policy, revoke all sessions, audit + notice), rotate credentials without relying on restart-only sync; documented break-glass recovery (secondary operator with reset permission, or DB/env procedure with audit); environment bootstrap remains for first start only or only when no credential is set.
- **Impact:** Weak operational security hygiene; a leaked environment secret persists until deploy; lockout can cause operational outage.
- **Recommendation:** Implement platform self-service password change and operator-admin reset (with PADM-004 roles), make env bootstrap seed-only (first run / explicit force flag) and log every reset/change event; document break-glass and test it.
- **Acceptance criteria:** (1) Platform admin changes own password (`204`), old password rejected, all other refresh families revoked, `AUTH_PASSWORD_CHANGED` recorded; (2) restart does not overwrite a changed password unless an explicit force-rotation env flag is set (or documented and audited); (3) a second authorised operator can reset an operator's password/MFA/unlock; (4) lockout recovery steps are documented and exercised in a test.
- **Effort:** M

### PADM-004 — Only one platform operator account; no invite, disable, roles or least privilege

- **Tier / Severity / Confidence:** T2 / **P2** / CONFIRMED
- **Evidence:** `sys_platform_users` has 1 row in the disposable DB (`SELECT count(*)` → 1); `PlatformUserRepository.java` has `findFirstByOrderByCreatedAtAsc`, `findByEmailIgnoreCase` only; no controller/UI for platform users; `PlatformAdminPasswordBootstrap` always updates the earliest row. No role claim except `PLATFORM_ADMIN` (`AuthService.java:282,1002`).
- **Current:** One shared operator identity; every operator gets all powers (plans, export, purge, breach, templates); no invite, deactivate, offboarding, per-person audit attribution beyond the single email row; no read-only or billing-only roles.
- **Expected:** Multiple named operators with invite/disable/reset, least-privilege roles (e.g. Owner, Billing, Support-read-only, Compliance, Auditor) and per-operator audit. Platform team is expected before selling to paying customers (T2); support-read-only/billing roles reduce PADM-001-type risk.
- **Impact:** No separation of duties, shared credentials, ineffective offboarding, weak audit attribution; risk of one person having hidden data-access capability.
- **Recommendation:** Add platform team management (invite email, activation, disable, role assignment, MFA reset, session revoke), role checks on platform endpoints (`hasAnyRole`), four roles minimum, and self-lockout protection (cannot disable last Owner).
- **Acceptance criteria:** (1) Owner can invite/disable operators and assign roles; (2) disabled operator cannot log in and sessions are revoked; (3) each role is enforced server-side on every platform endpoint; (4) audit shows operator ID/email; (5) last active Owner cannot be removed; (6) invite/disable/reset are audited and tested.
- **Effort:** L

### PADM-005 — MFA is optional for PLATFORM_ADMIN and there is no step-up or IP control

- **Tier / Severity / Confidence:** T1 / **P1** / CONFIRMED
- **Evidence:** Login as platform admin succeeded with password only; `AuthService.java:983` challenges only if `mfaService.isMfaEnabled(...)` is already true. Security page shows "Not enabled" (`tmp/padm-shots/clean-security.png`); `SecuritySettingsPage.tsx` allows enroll/disable; no step-up check in `PlatformTenantController`, `PlatformOffboardingService`, `PlatformSubscriptionService` or breach endpoints; no IP allowlist concept in platform security.
- **Current:** Highest-privilege operator can use single-factor login indefinitely; destructive actions (suspend, plan change, offboard, purge, broadcast) execute on the same session without re-authentication; no IP restriction option.
- **Expected:** Mandatory MFA enrollment for PLATFORM_ADMIN (enforce at login or first privileged action), recovery-code/break-glass procedure, step-up (re-authenticate/TOTP) for destructive actions (purge, archive, offboard, plan change, broadcast), optional IP allowlist for the platform console, alerts on new operator login.
- **Impact:** Credential phishing/theft yields full SaaS control; destructive action CSRF/session-hijack risk.
- **Recommendation:** Make MFA mandatory for platform roles (block privileged API calls with `mfaRequired` guidance), add step-up token for destructive endpoints, add optional IP allowlist config, audit every step-up success/failure.
- **Acceptance criteria:** (1) A PLATFORM_ADMIN without confirmed MFA cannot obtain a usable session (or is routed to enrollment before any platform API); (2) disabling MFA requires current TOTP/recovery code and step-up; (3) purge/archive/offboard/plan change/broadcast require a valid step-up assertion (< 5 min); (4) IP allowlist config can restrict the console; (5) tests cover blocked first login, enrollment, step-up failure/success, recovery.
- **Effort:** M

### PADM-006 — Two subscription write paths diverge: assign bypasses downgrade guard, history and inactive-plan check

- **Tier / Severity / Confidence:** T2 / **P1** / CONFIRMED
- **Evidence:** `PlatformSubscriptionService.assignSubscription` (`:239-280`) vs `changeTenantPlan` (`:282-360`). Live probe: Gamma at 2/2 usage, `/subscription/change` to limit-1 plan → `409 PLAN_DOWNGRADE_BLOCKED`; `/subscription` with the same limit-1 plan → `200` plan `AUDITONE`, and `GET .../subscription/history` remained `0`. `assignSubscription` looks up the plan with `findByCodeAndIsDeletedFalse` (no `isActive` check), accepts any status string, arbitrary period days/start, and writes no `tenant_subscription_history` row. `changeTenantPlan` checks active plan, unchanged plan, downgrade usage, writes history and sends notification.
- **Current:** Two APIs with different rules; the UI has neither; a scripted/API caller can put a tenant over plan limits, assign an inactive plan, set an arbitrary status/period, and leave no subscription history.
- **Expected:** One subscription lifecycle service with consistent validation (active plan, downgrade guard including branches and other limited features, status allow-list, period validation, history row, audit, notification) used by both assignment and change; unique/idempotent semantics; deprecate or restrict the legacy path.
- **Impact:** Entitlement/billing integrity risk and audit/history gaps; two clients can reach contradictory states.
- **Recommendation:** Consolidate on `changeTenantPlan` semantics; make `POST /subscription` create-only (reject when a live subscription exists) or delegate to the same guarded method; validate status enum and period; always write history.
- **Acceptance criteria:** (1) Both write endpoints reject downgrade when live usage exceeds any target limit with `409 PLAN_DOWNGRADE_BLOCKED`; (2) inactive/unknown plans are rejected on both; (3) every successful write creates exactly one history row and one platform audit event; (4) status is restricted to documented enum values; (5) tests cover create, guard, history and inactive plan on both paths.
- **Effort:** S–M

### PADM-007 — No Platform Settings screen or API despite PRD §4.4

- **Tier / Severity / Confidence:** T1 / **P1** / CONFIRMED
- **Evidence:** No route or component for platform settings (`frontend/src/routes/index.tsx`, `DashboardLayout.tsx:629-694`); `sys_app_settings` is only read by `PlatformDefaultsService.java:65-80`; no controller writes it (code search returned only the reader and migration seeds V4/V40). README §4.4 lists "Manage basic platform configuration"; `docs/DESIGN_SYSTEM.md:404` lists "Platform Settings".
- **Current:** Defaults for new tenants (country IN, timezone Asia/Kolkata, date format DD-MM-YYYY, currency INR, week start, financial year month, working days, default plan, trial days) come only from DB migration seeds. No UI/API to change them, no branding, sender identity, registration on/off, maintenance mode, or notification sender settings.
- **Expected:** A Platform Settings screen backed by an audited API for safe global settings: registration open/closed, new-tenant defaults, support/sender identity, branding (platform console), default plan/trial, maintenance banner/mode, with validation and audit before/after. Secrets (SMTP credentials, JWT) stay environment-only and read-only masked status.
- **Impact:** Every product/default change needs a migration or DB edit; blocks operating the SaaS (PRD requirement); operational risk during maintenance/registration incidents.
- **Recommendation:** Add platform settings domain (`GET/PUT /api/v1/platform/settings` with allow-listed keys, typed validation, audit of before/after), UI page in Platform group, and tests. Keep secrets env-only.
- **Acceptance criteria:** (1) Platform admin can view and update allow-listed settings from UI; (2) validation rejects malformed values; (3) changes affect new tenant provisioning and are audited with before/after; (4) secrets are never returned; (5) non-platform roles get `403`; (6) tests cover read, update, validation, audit, role denial.
- **Effort:** M

### PADM-008 — Operator dashboard lacks operational signals

- **Tier / Severity / Confidence:** T2 / **P2** / CONFIRMED
- **Evidence:** Screenshot `tmp/padm-shots/dashboard-after-wait.png`: 4 counters (Total/Active/Suspended/Inactive) and lists "Recently created tenants" (limit 5) and "Suspended tenants" (limit 5). `PlatformDashboardService.java:37-66`. Billing summary (`/platform/dashboard/billing`) is not shown; no trials expiring, past due, near-limit, failed jobs, open incidents or action items. `billingSummary` excludes suspended tenants from `tenantCount` (`:475-535`) and its `distribution` map mixes status keys and plan codes (`:510-511`).
- **Current:** Operator cannot answer "what needs action today?" from the dashboard; counts do not distinguish trials from paid; suspended tenants are excluded from billing summary entirely.
- **Expected:** Dashboard showing total/active/trial/past-due, trials expiring soon, plan limits near breach (>80%), failed/skipped jobs in last 24 h, open breach incidents, onboarding/incomplete tenants, recent platform errors, and a prioritised "Actions needed" list; counts reconcile with SQL and with billing summary; distribution separated into `byStatus` and `byPlan`.
- **Impact:** Slow detection of revenue risk, limit breaches and failed operations; operator relies on ad-hoc SQL.
- **Recommendation:** Extend `/dashboard/platform` (or a summary endpoint) with trials expiring, past-due, near-limit (top N), failed jobs, open incidents; add cards/lists and links to detail; separate billing `byStatus`/`byPlan`; add SQL-backed tests.
- **Acceptance criteria:** (1) Dashboard shows trial/active/past-due counts, trials expiring within 7 days, near-limit tenants, failed jobs, open incidents; (2) each count has a defined SQL and test; (3) billing summary keys are separated and suspended tenants are explicitly reported; (4) links navigate to pre-filtered lists.
- **Effort:** M

### PADM-009 — Subscription, usage, billing and offboarding administration APIs have no UI

- **Tier / Severity / Confidence:** T2 / **P1** / CONFIRMED
- **Evidence:** Endpoints 5–7, 16–21 listed in §2; no frontend caller for `/platform/dashboard/billing`, `/platform/tenants/{id}/usage`, `/platform/tenants/{id}/subscription`, `/history`, `/offboarding` list/archive/purge (`grep` of `frontend/src`); `changeTenantPlan` exists in `platform/api.ts:251` but is unused. Offboard UI sends a fixed reason and 30 days (`PlatformTenantsPage.tsx:112`).
- **Current:** Operator must use curl/Postman to see a tenant's plan or usage, change plans, view history, see billing summary, or archive/purge an offboarding. Offboard in UI cannot set reason/grace days.
- **Expected:** Tenant 360 "Commercial" panel (plan, status, trial end, usage bars, plan change with reason and downgrade feedback, history), Offboarding panel (status, schedule with reason/grace days, archive when due, purge when enabled with strong confirmation/step-up), and a Billing overview screen.
- **Impact:** Core SaaS operation is not deliverable by non-technical operators; errors and missed downgrade checks.
- **Recommendation:** Wire existing APIs into Tenant detail and Billing screens after PADM-006 and PADM-001 are fixed; add confirmations/reasons (PADM-011); add component tests.
- **Acceptance criteria:** (1) Billing overview displays summary (counts, MRR, by-status/by-plan) matching API; (2) Tenant detail shows plan, status, trial days, usage with limits and remaining; (3) Plan change dialog requires target plan + reason, shows downgrade errors, refreshes usage and history; (4) Offboarding panel lists requests and offers archive/purge with confirmation/step-up; (5) every action is keyboard accessible and covered by component tests.
- **Effort:** M

### PADM-010 — Feature catalog, master broadcast, platform privacy notices and retention floors have no UI

- **Tier / Severity / Confidence:** T2 / **P2** / CONFIRMED
- **Evidence:** Endpoints 14–15 (`/platform/features` writes), 36 (broadcast), 46–49 (`/platform/privacy/notices`, `/platform/privacy/retention`) have no route or control in `frontend/src`; `SubscriptionPlansPage` only reads features. `GlobalMastersPage` has no broadcast button; `api.ts` has no broadcast function.
- **Current:** Feature catalog can only be changed via API; after editing a master there is no way to push seeds to existing tenants; platform privacy notice version and retention minimum ("floors") can only be set via API; platform admin cannot view platform notice history or retention floors in UI.
- **Expected:** Configuration → Features page (list/create/edit/disable with limit semantics); Global Masters "Broadcast to tenants" action with preview, confirmation, per-tenant results; Compliance → Privacy Notices (versioned publish, view effective/tenant overrides) and Retention Floors (with dry-run/last run); all actions audited and gated.
- **Impact:** PRD/data-protection configuration is effectively engineering-only; operators cannot safely change global defaults or publish notices.
- **Recommendation:** Wire existing endpoints into screens; add broadcast result dialog and confirmation; add tests.
- **Acceptance criteria:** (1) Feature CRUD available in UI with validation; (2) broadcast shows scanned/updated/inserted/failures and requires confirmation; (3) platform notice publish and retention floor edit available with audit and validation; (4) role guards and 403 handling verified by component/API tests.
- **Effort:** M

### PADM-011 — Destructive actions lack confirmation, reason and idempotency

- **Tier / Severity / Confidence:** T1 / **P1** / CONFIRMED
- **Evidence:** `PlatformTenantsPage.tsx:206` Export, `:214` Offboard, `:223` Suspend, `:234` Activate — all call mutations directly from button click, no `ConfirmDialog`, no reason input; offboard body hard-codes `'Offboarding requested by platform administrator'` and `30` (`:112`); suspend/activate body sends only `{ status }` (`:139`). API: `suspendTenant`/`activateTenant` accept optional reason and write an identical 1→1 status history row when re-activating an active tenant (probe: history contained `1->1:Again`). Offboard archive/purge have no UI confirmation. README §15 requires confirmation before destructive actions.
- **Current:** A mis-click suspends a paying tenant, schedules offboarding (which suspends immediately) or downloads data with no confirmation; reason defaults are not meaningful; repeat actions are not idempotent (duplicate history rows; repeated offboarding guarded by unique index but returns 409).
- **Expected:** Confirmation dialog with consequence summary; mandatory reason; typed tenant-name confirmation for offboard/suspend/purge; idempotent no-op (or 409) when status already equals target; step-up (PADM-005); audit metadata contains reason.
- **Impact:** Accidental customer outage and data loss risk; poor audit quality; PRD non-compliance.
- **Recommendation:** Add confirmation + reason for suspend/activate/offboard/export replacement/archive/purge, enforce non-blank reason server-side, make status change a no-op when unchanged (or reject), return previous state; write tests.
- **Acceptance criteria:** (1) No destructive mutation executes without explicit confirmation; (2) reason is required and stored in status history, audit and notification where relevant; (3) same-status call creates no duplicate history; (4) offboard dialog collects reason and grace days with consequence text; (5) tests cover cancel, confirm, reason validation, idempotency.
- **Effort:** M

### PADM-012 — Tenants registry lacks search, filters, tenant 360 and plan/usage/onboarding columns; deep-link lookup breaks past 100 tenants

- **Tier / Severity / Confidence:** T2 / **P2** / CONFIRMED (100+ pagination sub-check NOT VERIFIED)
- **Evidence:** Screenshot `clean-tenants.png` shows columns Tenant, Business Email, Status, Created, Actions only; no table search/filter control; `PlatformTenantsPage.tsx` has `PAGE_SIZE = 10` and `pagination` (`:283`). When `?tenant=<slug>` is present the page requests `{ page: 0, size: 100 }` and filters in the browser (`:53-62`), so a tenant beyond the first 100 (oldest-first) cannot be shown via the dashboard drill-down. No detail route exists (`routes/index.tsx`).
- **Current:** Operator cannot find a tenant by name/slug/email/plan/status, cannot filter overdue trials or near-limit tenants, and sees no plan, usage, onboarding, last activity or contacts.
- **Expected:** Server-side search and filters (status, plan, created date, near-limit, trial expiring), sortable columns (tenant, plan, status, created, last activity), page sizes, and a Tenant 360 detail page (metadata only: profile, contacts, plan, usage, status history, onboarding progress, last activity) with actions.
- **Impact:** Registry becomes unusable at scale; operator cannot triage onboarding/billing issues; dashboard drill-down fails for older tenants.
- **Recommendation:** Add server-side query params (`q`, `status`, `planCode`, `createdFrom/To`) to `GET /platform/tenants`, a tenant detail endpoint (metadata), UI search/filter/columns and route `/dashboard/platform/tenants/:tenantId`; fix `?tenant=` fallback to server search.
- **Acceptance criteria:** (1) Search by name/slug/email returns matching tenants server-side; (2) filters compose and paginate correctly with >100 seeded tenants; (3) tenant detail shows only metadata allowed by boundary; (4) deep-link by id works for any tenant; (5) tests create 100+ tenants and verify pagination/filter results.
- **Effort:** M–L

### PADM-013 — Date and time formatting is inconsistent and not the PRD format

- **Tier / Severity / Confidence:** T1 / **P2** / CONFIRMED
- **Evidence:** Dashboard shows `Created 26-12-2026` (`formatLeaveDate`, `PlatformDashboard.tsx:157`); Tenants registry shows `12/26/2026` (`new Date(tenant.createdAt).toLocaleDateString()`, `PlatformTenantsPage.tsx:191`); Platform audit shows `12/26/2026, 8:40:46 PM` (`AuditLogPage.tsx:26`). Playwright log `tmp/padm-ui-console.log`; screenshots `clean-tenants.png`, `clean-platform-audit.png`. README §12.1 requires `DD-MM-YYYY` and Asia/Kolkata defaults. Audit/history use browser local timezone via `toLocaleString()`.
- **Current:** Three formats in one console; locale-dependent rendering; no explicit `Asia/Kolkata` timezone; operator can misread a US date as DD/MM.
- **Expected:** One shared formatter: dates `DD-MM-YYYY`, date-times in `Asia/Kolkata` (or platform timezone setting) with explicit timezone label; inputs documented; reused across dashboard, registry, audit, breach, history.
- **Impact:** Misreading dates (e.g., 12/26 vs 26/12) and PRD non-compliance.
- **Recommendation:** Introduce shared platform date/time utilities (`formatDateDDMMYYYY`, `formatDateTimeIST`), replace raw `toLocale*` calls on platform screens, add tests with fixed timezone.
- **Acceptance criteria:** (1) Every platform date is `DD-MM-YYYY`; (2) date-times are shown in a declared timezone (default Asia/Kolkata) and tested; (3) no `toLocaleDateString()` without options remains on platform pages; (4) visual regression covers dashboard, tenants, audit, breach.
- **Effort:** S

### PADM-014 — Header search promises employee search to a role that cannot search employees

- **Tier / Severity / Confidence:** T2 / **P2** / CONFIRMED
- **Evidence:** Placeholder `"Search employees, modules, actions..."` rendered for PLATFORM_ADMIN (`DashboardLayout.tsx:1139`, probe log). `GET /api/v1/search?q=a` as platform admin → `403 FORBIDDEN` (`tmp/padm-probe-console.log`); `HeaderSearch` calls `fetchGlobalSearch` for any query ≥ 2 chars.
- **Current:** UI invites the operator to search employees; backend correctly refuses; users see misleading empty/error behaviour.
- **Expected:** Role-aware copy ("Search platform pages and tenants") and a platform search that never queries employee/attendance/leave modules; tenant search only if within boundary (tenant metadata).
- **Impact:** Confusing UX; implies a capability the platform admin must not have.
- **Recommendation:** Branch placeholder/help text and query enablement on `isPlatformAdmin`; optionally implement metadata search (tenant name/slug/email).
- **Acceptance criteria:** (1) Platform admin sees platform-scoped placeholder; (2) search does not call tenant/employee endpoints and shows no error; (3) tenant users keep existing behaviour; (4) component test for both roles.
- **Effort:** S

### PADM-015 — Search icon misaligned on Notification and Workflow Templates

- **Tier / Severity / Confidence:** T3 / **P3** / CONFIRMED
- **Evidence:** Screenshot `clean-notifications.png` (magnifier sits at lower-left inside the search box); DOM measurement on both pages: input top 194 h 38, icon top 218 (expected ~205). Uses shared `SearchInput` (`frontend/src/components/ui/SearchInput.tsx`) inside a grid with `SelectField`; height mismatch pushes centre off.
- **Current:** Visual polish defect on two platform screens (and any screen using the same grid).
- **Expected:** Icon vertically centred in the input at all widths.
- **Impact:** Perceived quality; minor accessibility/visual alignment.
- **Recommendation:** Make the input and icon share a fixed height or `relative` wrapper aligned to the input (e.g., wrap input only or `top-1/2` on an input-height container); check other SearchInput uses.
- **Acceptance criteria:** (1) Icon centre equals input centre within 1 px on Notification and Workflow Templates at 360/768/1440; (2) screenshot/test assertion added.
- **Effort:** S

### PADM-016 — Attendance-regularization workflow template type is inert

- **Tier / Severity / Confidence:** T2 / **P2** / CONFIRMED
- **Evidence:** `PlatformWorkflowDtos.java:50` allows `ATTENDANCE_REGULARIZATION`; `WorkflowTemplatesPage.tsx` offers it and lists it; DB has only `LEAVE_REQUEST` templates (2 rows: `SELECT entity_type`). Code search: `SysWorkflowTemplateRepository` is consumed only by `PlatformWorkflowService` (CRUD) and `LeaveWorkflowService` (`:155,:239,:265,:291`). Attendance regularization uses `AttendanceRegularizationService` with no workflow-template lookup.
- **Current:** Operator can create/edit attendance-regularization workflow templates that change nothing at runtime; only leave templates appear in the seeded list.
- **Expected:** Either implement the attendance-regularization workflow engine (multi-step approvals per template, escalation) and seed default templates, or remove the unsupported entity type from API/UI until supported. State which is chosen.
- **Impact:** False configuration capability; operator believes approval chains are configured when they are not.
- **Recommendation:** Prioritise a single supported type (leave) and hide/validate unsupported types; or wire the engine. Add tests proving a configured template changes approval routing.
- **Acceptance criteria:** (1) UI only offers entity types that have a runtime consumer; (2) if attendance is kept, an integration test shows a configured template changes regularization approval steps; (3) seeded default templates exist for every offered type.
- **Effort:** M (if engine) / S (if hidden)

### PADM-017 — Breach register gaps: no detected time, no affected tenant, partial notification and limited lifecycle

- **Tier / Severity / Confidence:** T1 / **P1** / CONFIRMED
- **Evidence:** Screenshot `clean-breach.png`: form fields only Title, Description, Category, Severity; note says "deadlines are calculated from the detected time" but no detected-at input (`BreachRegisterPage.tsx:169-243`). API accepts `detectedAt` (`BreachDtos.CreateBreachRequest`) defaulting to `Instant.now()` (`BreachRegisterService.java:228-229`). Platform incident has no affected-tenant selector/link (`BreachDtos`, entity `tenant_id` null for platform scope). `advance()` sends `boardNotified: true, affectedNotified: true` together for `NOTIFIED` (`BreachRegisterPage.tsx:124-130`), so partial notification cannot be recorded from UI. No UI inputs for `rootCause`, `remediation`, `assessedAt`/`containedAt` timestamps, or evidence attachments/timeline; only forward transitions `DETECTED→ASSESSED/CONTAINED→NOTIFIED→CLOSED` (`BreachRegisterService.java` TRANSITIONS). Platform list query returns all incidents incl. tenant rows (`findByIsDeletedFalseOrderByDetectedAtDesc`, `:143`) while platform update rejects tenant rows (404, `requirePlatformIncident`).
- **Current:** Deadlines can only be based on "now"; a platform incident cannot say which tenant was affected; partial board/affected notification cannot be recorded; root cause/remediation must be edited via API (and UI has no edit form); no evidence export; list mixes scopes without a scope filter.
- **Expected:** Detected-at field (required, no future), affected-tenant multi-select (+ "platform-wide"), separate board/affected notification recording, root cause/remediation fields, timeline of transitions with actor/time, re-open/annotate rules if allowed, evidence/timeline export, scope filter, clear separation of platform vs tenant rows; deadlines shown with timezone and statutory labels.
- **Impact:** Compliance register gives inaccurate deadlines and incomplete evidence; breach response cannot be demonstrated to auditors/board; affects DPDP/CERT-In duties.
- **Recommendation:** Extend form/DTO/UI for detectedAt, affected tenant(s), separate notification flags, root cause/remediation, scope filter; validate platform incidents cannot mutate tenant-owned incidents; add audit export (PADM-018); tests for transitions, deadlines, partial notification.
- **Acceptance criteria:** (1) User can enter detected time and deadlines derive from it; (2) platform incident links one or more affected tenants; (3) board and affected notifications are recorded independently with their own timestamps; (4) root cause/remediation editable in UI; (5) list filterable by scope; (6) transitions/validation tested, invalid transitions rejected.
- **Effort:** M

### PADM-018 — Breach reporting and log-retention duties are not aligned; legal review required

- **Tier / Severity / Confidence:** T1 / **P1** / CONFIRMED (legal interpretation flagged; current law status verified from official sources below)
- **Evidence:** Platform breach deadlines are configurable `board-notification-hours: 72` and `detailed-report-days: 30` (`application.yml`; `BreachRegisterService.java:234-237`). No CERT-In 6-hour reporting action/clock, no evidence export for regulatory submission, no 180-day log-retention control or India-jurisdiction note; audit retention defaults to 365 days (`app.audit.retention-days`, purge job `AuditRetentionJob`). `PlatformPrivacyController`/`RetentionController` expose notices/retention, but no cross-tenant data-principal request/erasure visibility or evidence pack for the platform.
- **Official sources checked:**
  - **DPDP Act 2023 / DPDP Rules 2025:** Gazette notification dated 13 November 2025 (published 14 November 2025). Rules 1, 2, 17–21 in force from publication; Rule 4 from 13 November 2026; **Rules 3, 5–16, 22, 23 (including Rule 7 breach intimation, security safeguards, notices, retention, rights, SDF) come into force 18 months after publication → 13 May 2027** (Gazette G.S.R. 846(E), Rule 1(4); MeitY/Gazette copies; PIB release 14 Nov 2025). Rule 7 requires intimation to each affected Data Principal **without delay**, initial intimation to the Data Protection Board **without delay**, and a detailed report **within 72 hours** of becoming aware (longer if the Board allows in writing). https://egazette.gov.in/WriteReadData/2025/267650.pdf ; https://www.meity.gov.in/static/uploads/2025/11/53450e6e5dc0bfa85ebd78686cadad39.pdf ; https://www.pib.gov.in/PressReleasePage.aspx?PRID=2190014
  - **CERT-In Directions (28 April 2022, under IT Act 70B):** report listed cyber incidents to CERT-In **within 6 hours** of noticing or being informed; **maintain logs of all ICT systems securely for a rolling 180 days within Indian jurisdiction** and provide on request. https://www.cert-in.org.in/PDF/CERT-In_Directions_70B_28.04.2022.pdf
- **Current:** The register models one 72-hour board deadline and one 30-day detailed deadline only; it does not distinguish CERT-In 6-hour clock, DPDP "without delay" notifications, affected-person intimation, or evidence export; platform retention floor is configurable but not linked to CERT-In 180-day log/audit duties; no legal-reviewed wording for deadlines or Data Principal notice; DPDP Rule 7 is not yet in force today (26 Dec 2026) but will be on ~13 May 2027.
- **Expected:** Configurable, documented regulatory clocks per incident (CERT-In 6 h, DPDP initial without delay + detailed 72 h from 13 May 2027, affected Data Principal without delay), reminders/escalation with named owners and contact channels, immutable timeline/evidence export, legal-reviewed texts and retain windows at least meeting CERT-In 180 days; explicit legal review of when/if each duty applies to Polar as Data Fiduciary and to tenant customers.
- **Impact:** Missed statutory deadlines and inability to evidence timely notification; penalty exposure (DPDP up to ₹200 crore for breach-reporting failure; CERT-In directions).
- **Recommendation:** Treat as product + legal workstream: confirm applicability with Indian counsel; add incident fields for CERT-In/DPDP clocks and evidence export; keep both 72 h and 6 h timers visible with timezone and escalation; test reminders; document in OPERATIONS and SECURITY.
- **Acceptance criteria:** (1) Each incident can track CERT-In 6 h due/reported and DPDP initial/72 h/affected-notified timestamps independently; (2) reminders escalate before each due time; (3) evidence export (timeline + notifications + root cause) is available and audited; (4) default audit/log retention and configurable floors meet 180-day minimum with a test; (5) legal review sign-off is recorded in docs; (6) wording/config matches the reviewed legal position, with effective dates noted.
- **Effort:** L

### PADM-019 — Platform audit view and API: ignored filters, raw UUID/JSON, no actor/tenant filter

- **Tier / Severity / Confidence:** T2 / **P2** / CONFIRMED
- **Evidence:** `AuditController.java:156-165` accepts only `from`, `to`, `page`, `size`; `action`/`entityType` are ignored. Live probe: `/platform/audit/events?action=NO_SUCH_ACTION&entityType=NO_SUCH_ENTITY` returned the same 21 rows as unfiltered, while tenant `/audit/events?action=NO_SUCH_ACTION` returned 0. UI renders Action/Entity type inputs (`AuditLogPage.tsx:127-150`) and sends them (`audit/api.ts`), so the controls appear functional but do nothing for platform audit. Screenshot `clean-platform-audit.png`: Entity column shows raw UUID, Request column raw UUID, Metadata JSON clipped (`max-w-xs`), dates `MM/DD/YYYY, h:mm:ss PM`. No actor filter or tenant filter; export sends only from/to.
- **Current:** Operator cannot filter by action, entity, actor or tenant; rows show unreadable IDs and clipped JSON; export has no action filter.
- **Expected:** Platform audit API accepts action, entityType, entityId, actorUserId, tenantId (platform events may reference a tenantId), free-text/safe metadata search; UI shows human-readable actor (name/email), entity label + link to tenant 360, expandable metadata with before/after, filters, pagination, CSV/JSON export honouring all filters; `DD-MM-YYYY` with timezone.
- **Impact:** Audit triage is slow/ineffective; control-evidence quality is weak; confusing UI.
- **Recommendation:** Extend query/audit service filters (with indexes), add actor/tenant lookup in DTO, expandable JSON viewer with copy, format dates, remove or implement the filter inputs, test filters and export parity.
- **Acceptance criteria:** (1) Platform audit filters by action, entity, actor and tenant return correct subsets; (2) export honours the same filters; (3) UI displays actor name/email, readable entity and expandable metadata, not raw UUIDs; (4) dates use shared format; (5) tests cover filter + export parity and authorization.
- **Effort:** M

### PADM-020 — Global-master writes are not audited; no deactivate or import; broadcast is limited

- **Tier / Severity / Confidence:** T1 / **P1** / CONFIRMED
- **Evidence:** `PlatformMasterDataService.java` has no `AuditService` dependency or call (grep `AuditService|auditService|record` → 0 matches) and updates hard-code active `true` (e.g., `createCountry`/`updateCountry`). No delete/deactivate endpoint exists for any master in `PlatformMasterDataController`. `PlatformMasterBroadcastController` accepts only `EMPLOYMENT_TYPES` and `LEAVE_TYPES` (`PlatformMasterBroadcastService.parseMaster`). No import endpoint. README §18 lists important actions to audit; platform master edits are global mutations across all tenants.
- **Current:** Changing the default country, timezone, state/city, employment type, document category, gender, marital status, leave category or punch type leaves no audit trail; records cannot be deactivated through the API/UI; bulk onboarding of e.g. Indian states/cities needs direct SQL/import scripts outside the product; broadcast only covers two masters.
- **Expected:** Every master create/update/deactivate emits a platform audit event with before/after; deactivation allowed only when no active tenant uses the row (or clearly documented cascade/fallback), blocked otherwise; search/paging on all lists; CSV import with validation+preview; broadcast for all shared masters with dry-run and per-tenant report; India defaults seeded.
- **Impact:** Cannot reconstruct who changed shared reference data; deactivation safety untested; operational scaling gaps.
- **Recommendation:** Inject `AuditService` into `PlatformMasterDataService`, record create/update/deactivate with diff metadata; add deactivate and safe reference checks; add import/broadcast coverage; tests for audit and deactivation rules.
- **Acceptance criteria:** (1) Every global-master write emits `PLATFORM_MASTER_CREATED/UPDATED/DEACTIVATED` with entity id and changed fields; (2) deactivation is blocked while referenced by active tenant data; (3) import validates and reports row errors without partial writes; (4) broadcast supports all master kinds with dry-run result; (5) tests cover audit, deactivation safety and broadcast idempotency.
- **Effort:** M

### PADM-021 — Health and Operations are too thin for an operator console

- **Tier / Severity / Confidence:** T2 / **P2** / CONFIRMED
- **Evidence:** Screenshot `clean-health.png`: page shows only "System is healthy", Status "Up", Service "polar-hrms", Refresh; no `<h1>`; axe flags serious `color-contrast` on the green status text. `HealthPage.tsx:82-91`; `HealthController.java` returns `status`, `service`, `disposable`. `/dashboard/operations` is gated by tenant permission `SCHEDULER_JOB_RUN` (`routes/index.tsx`), which platform admin lacks; platform admin gets `403` on `/scheduler/jobs`. No cross-tenant job runs, mail failure/outbox status, storage usage, backup/restore evidence, metrics link or alerts in console.
- **Current:** Operator sees "Up" but not DB connectivity details, scheduler state, last job runs/failures, mail outbox failures, storage usage, backup age/restore evidence or app version; cannot diagnose an incident from the console.
- **Expected:** Operator health/operations page showing component status (DB, Flyway version, scheduler enabled/last tick, mail provider/outbox failures, storage usage, last backup/verify time + restore-test evidence, app version/build), failed job runs across tenants with tenant links, alert thresholds; accessible heading and contrast; links to metrics/logs (not exposed publicly).
- **Impact:** Slow/no incident diagnosis; SOX-like operational evidence absent; operator depends on server access.
- **Recommendation:** Extend health endpoint for authenticated platform admin (details gated) or add `/platform/operations/health`; wire Actuator health details for platform only; add a platform cross-tenant job-run view (metadata only); fix contrast and heading; add ops checks.
- **Acceptance criteria:** (1) Platform health shows DB, scheduler, mail/outbox, storage, backup/restore last-verified and version; (2) axe passes with no serious/critical issues and page has an h1; (3) platform can view failed job runs across tenants without seeing tenant HR data; (4) endpoint is `403` for tenant roles; (5) tests cover details authz and rendering.
- **Effort:** M

### PADM-022 — Health and Security sit outside `/dashboard/platform/`; Security collapses the Platform menu and hides the active item

- **Tier / Severity / Confidence:** T2 / **P3** / CONFIRMED
- **Evidence:** `/dashboard/health` and `/dashboard/settings/security` are not under `/dashboard/platform/` (`routes/index.tsx:291,355`). On Platform Security the Platform group renders collapsed (`aria-expanded="false"`) and the active "Platform Security" item is not visible (`tmp/padm-shots/clean-security.png`). Root cause: both Settings → Security (`DashboardLayout.tsx:520-521`) and Platform → Platform Security (`:685-686`) share the same href; `groupKeyForPath` (`:743`) scans the unfiltered `NAVIGATION_GROUPS` and returns `settings` first, which is empty/hidden for a platform admin, so no visible group is expanded and the active item is not in the visible tree.
- **Current:** Inconsistent navigation; on Security the operator loses orientation; direct URLs bypass `/dashboard/platform` grouping.
- **Expected:** All platform routes under `/dashboard/platform/` (e.g., `/dashboard/platform/health`, `/dashboard/platform/security`), redirects for old paths, and `groupKeyForPath` scanning visible groups so the active group stays expanded.
- **Impact:** UX/wayfinding; future route guards/analytics harder to target platform routes consistently.
- **Recommendation:** Move routes under `/dashboard/platform/`, add redirects, update nav and tests, compute active group from `visibleGroups`.
- **Acceptance criteria:** (1) Every platform route lives under `/dashboard/platform/*`; (2) old URLs redirect; (3) on every platform route its Platform group is expanded and active item visible; (4) route/nav tests cover Security, Health and direct URLs.
- **Effort:** S

### PADM-023 — Support features are absent: announcements, tenant contact log, support requests

- **Tier / Severity / Confidence:** T2 / **P2** / CONFIRMED
- **Evidence:** No route/controller/table for announcements, support requests or tenant contact notes in `frontend/src` or `backend/src/main/java` (code searches for platform routes/controllers). "Master broadcast" is master-data seeding, not a message to tenants. No consented support-access feature (which is separately T3 and requires an owner decision per boundary rules).
- **Current:** Operator cannot announce maintenance/changes to tenants, cannot log support contacts or requests, and has no in-product support queue.
- **Expected:** Announcements (target by plan/status/all, schedule, in-app + email template, delivery log), tenant contact log, support request queue (tenant-created) with status/notes; any support access is a separate consent-based time-limited flow with tenant-visible audit (not silent impersonation).
- **Impact:** Communications and support happen over email outside the product with no audit; customer experience and traceability suffer.
- **Recommendation:** Build announcements (reuse notification templates) and a lightweight support inbox/link; decide support-access model via owner decision D7.
- **Acceptance criteria:** (1) Platform admin can draft, schedule and send an announcement to selected tenants with delivery log; (2) tenant admin sees announcements/notifications; (3) support requests and contact notes are stored and audited; (4) no employee HR content is exposed by support features; (5) tests cover targeting, delivery result and access control.
- **Effort:** L

### PADM-024 — Validation errors return 400 before authorization for tenant callers

- **Tier / Severity / Confidence:** T3 / **P3** / CONFIRMED
- **Evidence:** Tenant admin with empty/malformed body on `PATCH /platform/tenants/{id}/status`, `POST .../offboard`, `POST /platform/subscription-plans`, `POST /platform/features`, `POST /platform/countries`, `PUT /platform/privacy/retention` got `400`/`400 MALFORMED_REQUEST`, while valid-body calls got `403 FORBIDDEN` (`tmp/padm-probe2-console.log`). Validation/argument resolution runs before method-security interception; no write occurs.
- **Current:** Inconsistent authorization contract (`400` instead of `403`) leaks endpoint/schema existence to unauthorised roles.
- **Expected:** Authorization consistently evaluated before body validation (`403` for wrong role regardless of body), matching the API error contract.
- **Impact:** Low security impact; contract/automation tests can misclassify; minor information disclosure.
- **Recommendation:** Enforce role/path authorization in the security filter chain before MVC argument validation (or add a filter for `/api/v1/platform/**` restricting to PLATFORM_ADMIN, except documented shared master reads).
- **Acceptance criteria:** (1) Tenant/manager/employee/anonymous callers get `401`/`403` for every platform endpoint regardless of body validity; (2) shared master read exceptions still work; (3) contract tests cover wrong-role with malformed body.
- **Effort:** S

### PADM-025 — Billing depth (invoices, GST, payments, dunning, credits) is absent

- **Tier / Severity / Confidence:** T3 / **P3** / CONFIRMED
- **Evidence:** No invoice, tax, payment, dunning or credit entities/endpoints/screens (`grep` and schema migrations); only `tenant_subscriptions`, `sys_subscription_plans`, `tenant_subscription_history`, billing summary API. PRD §1.3 excludes payroll/recruitment/etc. and does not include billing; this is outside the recorded PRD scope.
- **Current:** The platform can represent plan/price/status but cannot invoice, collect GST, reconcile payments or run dunning.
- **Expected:** Per owner decision: either integrate an external billing/tax provider (recommended, keeps PRD scope) or build invoices/GST/payments/dunning; trial expiry and past-due transitions need a job.
- **Impact:** Cannot actually collect revenue in-product before selling; revenue operations manual.
- **Recommendation:** Owner decision D6: use external billing for invoicing/payments; in-app keep plan catalog, entitlements, subscription state and a read-only billing summary linked to the provider; add trial-expiry/past-due job only if in-app state is authoritative.
- **Acceptance criteria:** (1) Decision recorded; (2) if external, billing summary links to provider and state sync is documented/tested; (3) if in-app, invoices/GST/payments/dunning specified with migration and tests; (4) subscription status transitions are auditable and scheduled.
- **Effort:** L (if built)

---

## 5. Target console

### 5.1 Proposed navigation (PLATFORM_ADMIN only)

```text
Overview
  Dashboard           – KPIs, trials expiring, past due, near limit, failed jobs, open incidents, actions needed
  Tenants             – searchable/filterable registry, columns: tenant, plan, status, usage, created, last activity
  Billing             – summary (by status/by plan, MRR), trials, past due, external invoice links
Commercial
  Plans & Features    – plan catalog, feature catalog, limit matrix, versioning/effect preview
  Subscriptions       – (inside Tenant 360) plan, trial, usage, plan change + history
Compliance & Privacy
  Breach Register     – platform + per-tenant incidents, statutory clocks, evidence export
  Privacy Notices     – platform default versions, tenant overrides overview
  Retention Floors    – platform minimums, last run, dry-run
  Platform Audit      – filterable (action/entity/actor/tenant), readable, export
Operations
  Health & Jobs       – DB, Flyway, scheduler, mail/outbox, storage, backups/restore evidence, failed job runs, version
  Notification Templates – CRUD + preview/test send/variables/delivery log
  Workflow Templates  – supported types only, visual step editor
Configuration
  Global Masters      – all masters, search/paging/import, deactivate safety, broadcast, audit
  Platform Settings   – defaults, registration toggle, sender identity, maintenance banner, branding (secrets read-only)
  Team & Security     – operators, roles, invite/disable, MFA enforcement, sessions, IP allowlist, password policy
  Announcements & Support – announcements, tenant contact log, support requests (consented support access per D7)
```

### 5.2 Screen-by-screen specification

| Screen | Required content and controls | Data (metadata only) | Safety |
| --- | --- | --- | --- |
| Dashboard | Cards total/active/trial/past-due; trials expiring ≤7d; near-limit tenants (>80%); failed jobs 24h; open incidents; "Actions needed" list | Tenant metadata, subscription/usage, job runs, breach incident headers | No tenant HR content |
| Tenants | Server search (name/slug/email), filters (status, plan, trial, near limit, created range), sort, pagination with 100+; columns tenant/plan/status/usage/created; actions: view, suspend, activate, offboard | Registry metadata + plan/usage summary | Reason + confirmation + step-up; export removed/changed per PADM-001 |
| Tenant 360 | Tabs: Overview (profile, contacts, status, onboarding progress, last activity), Commercial (plan, trial, usage meters, plan change with guard feedback, history), Offboarding (requests, archive/purge), Audit (platform events for this tenant), Settings summary | Metadata only; never employees/attendance/leave | Reason required; purge step-up + typed confirmation; archive/purge disabled states explained |
| Billing | Summary by status and plan, MRR, trial/past-due lists, link to external invoices; no card data | Subscription/plan metadata | Read-only; generated-at timestamp |
| Plans & Features | Plan cards, limits matrix with validation, active/public flags, feature catalog CRUD, effect warning before edit | Catalog | Confirmation for deactivation; audit |
| Breach Register | Create/edit with detectedAt, affected tenants, category, severity, root cause, remediation; separate board/affected/CERT-In notification timestamps; statutory deadlines with timezone; timeline; evidence export; scope filter | Incident + affected tenant ids | Role-gated; immutable timeline; audit every transition |
| Privacy Notices / Retention | Publish versioned platform notice, view tenant overrides; edit floors with min/max validation, last run, dry-run | Notice versions, retention categories | Confirmation for floor change; audit |
| Platform Audit | Filters action/entity/actor/tenant/date; readable actor/entity; expandable metadata; export matching filters; `DD-MM-YYYY` + IST | Platform audit rows (tenant-linked ids only) | Read-only; export audited |
| Health & Jobs | Component cards (DB, Flyway version, scheduler enabled/last tick, mail/outbox failures, storage, backup/restore evidence, app version), cross-tenant failed job list with tenant link, re-run controls where permitted | Operational metadata, never HR rows | Platform-only; no secrets |
| Notification/Workflow Templates | Preview, test send, variable help, locale, version, activation; delivery log/retry (notifications); supported entity types only | Templates, delivery metadata | Confirmation on deactivation; audit |
| Global Masters | Tabs for all masters, server search/paging, import with preview, deactivate with reference guard, broadcast with dry-run/result | Global reference data | Every write audited; deactivate safety check |
| Platform Settings | Allow-listed settings forms (registration, defaults, sender identity, maintenance banner, branding); secrets shown as "configured in environment" | `sys_app_settings` | Audit before/after; validation |
| Team & Security | Operator list, invite, role, disable, reset MFA/unlock, sessions revoke, own password change, MFA enrollment status, IP allowlist, password policy | Operator accounts | Last-Owner guard; step-up for reset/disable; audit |
| Announcements & Support | Compose announcement (target plan/status), schedule, delivery log; support requests queue; tenant contact notes; consented support access request/approval (if D7 approved) | Announcements, support metadata | Tenant-visible audit; no silent impersonation |

### 5.3 Operator roles and permissions

| Capability | Owner | Billing | Compliance | Support (read-only) | Auditor |
| --- | --- | --- | --- | --- | --- |
| View dashboard/tenants/metadata | Yes | Yes | Yes | Yes | Yes |
| Tenant suspend/activate/offboard | Yes | No | No | No | No |
| Plan/feature/subscription changes | Yes | Yes (plans/prices) | No | No | No |
| Billing summary | Yes | Yes | No | Yes (read) | Yes (read) |
| Platform settings/branding | Yes | No | No | No | No |
| Global masters write/broadcast | Yes | No | No | No | No |
| Templates write | Yes | No | No | No | No |
| Breach register write | Yes | No | Yes | No | No |
| Privacy notices/retention floors | Yes | No | Yes | No | No |
| Platform audit read/export | Yes | No | Yes | No | Yes |
| Operations/health/jobs | Yes | No | No | Yes (read) | Yes (read) |
| Operator team management | Yes | No | No | No | No |
| Announcements/support | Yes | No | No | Yes (support queue) | No |

All checks server-side; UI hides only as a convenience. Anonymous/tenant users must get `401`/`403` before body validation (PADM-024).

### 5.4 User journeys

1. **Onboarding a new tenant:** Register → tenant appears in Dashboard "recent" → operator opens Tenant 360 → verifies metadata, plan/trial, contacts → contacts tenant or sends welcome announcement → tracks onboarding progress and first activity.
2. **Suspend for non-payment:** Dashboard "past due" list → Tenant 360 → Suspend with mandatory reason + step-up → confirmation shows consequence → status history/audit/tenant notification; reactivation reverses with reason.
3. **Offboarding:** Tenant 360 → Offboarding → schedule with reason/grace days → tenant notified → tenant self-exports data → after grace, operator archives metadata manifest → purge only when enabled, with typed confirmation, step-up and audit.
4. **Plan change with downgrade:** Tenant 360 → Commercial → select target plan, see usage vs limits; downgrade blocked with exact feature and numbers; enter reason → change succeeds, history row, audit, tenant notification; usage meters refresh.
5. **Breach response:** Breach Register → record incident with detected time and affected tenants → assess/contain → record board and affected notifications (and CERT-In 6 h report) separately → reminders escalate → close with root cause/remediation → export evidence pack.
6. **Incident triage:** Dashboard failed jobs/incidents → Health & Jobs → inspect failure, open affected tenant metadata, re-run permitted job, confirm remediation; audit records operator actions.
7. **Operator security:** First login forces MFA enrollment → owner invites Billing operator with role → operator changes own password → step-up required for destructive actions → owner disables leaver and revokes sessions.
8. **Global master update:** Global Masters → edit e.g. employment type (audit records diff) → preview broadcast → confirm → result per tenant; deactivation blocked if tenants reference it.

---

## 6. Roadmap

Order: P0 first, then wire existing APIs to UI, then new features. Every migration is forward-only (new Flyway version; never edit applied migrations). Tests listed per phase.

### Phase 0 — Contain the P0 data exposure (immediate; depends on none)

- **PADM-001:** Remove HR content from platform export/archive; metadata-only manifest; hide Export button; update `TenantOffboardingIT` and docs (`OPERATIONS.md`, `API_DESIGN.md`); add negative test for personal fields.
- API impact: `GET /platform/tenants/{id}/export` response schema change; no DB migration required. If an export record is needed, add a metadata manifest table in a new migration.
- Tests: integration test asserting no PII fields; UI test asserting Export is gone/replaced; authorization test.

### Phase 1 — Correctness & safety of existing flows (depends on Phase 0)

- **PADM-006:** Single subscription write path (guard, active plan, status enum, period, history, audit, notification) — S/M; tests update `SubscriptionPlanChangeIT`.
- **PADM-011:** Confirmations, mandatory reason, idempotent status changes, typed confirmation for offboard → M; frontend + backend validation + tests.
- **PADM-020:** Audit on all global-master writes, deactivation reference guard, import/broadcast scope → M; new audit action rows in a forward migration if needed (check constraint update).
- **PADM-024:** Platform URL authorization before validation → S; filter-based role gate; contract tests.
- **PADM-013:** Shared date/time formatter (DD-MM-YYYY, Asia/Kolkata) → S; frontend tests.
- **PADM-016:** Hide or support `ATTENDANCE_REGULARIZATION` templates → S/M.
- Migration impact: possibly extend audit action constraint; no destructive DDL.
- Tests: platform ITs + component tests; axe on touched routes.

### Phase 2 — Wire existing APIs to UI (depends on Phase 1)

- **PADM-009:** Tenant 360 Commercial/Offboarding tabs, Billing overview → M; uses existing endpoints + metadata tenant detail endpoint (new) + `GET /platform/tenants` query filters (PADM-012 backend).
- **PADM-010:** Feature catalog UI, broadcast action, platform privacy notices/retention UI → M.
- **PADM-012 (UI part):** search/filter/columns/tenant detail route; fix `?tenant=` fallback; seed 100+ tenants test.
- **PADM-014, PADM-015, PADM-022:** Role-aware search, SearchInput icon alignment, move Health/Security under `/dashboard/platform/*` with redirects and active-group fix → S each.
- **PADM-019:** Platform audit filters (API+UI), readable actor/entity, expandable metadata, export parity → M.
- Migration impact: indexes for tenant search/audit filters (new migration, forward-only); no data loss.
- Tests: frontend tests for new screens, backend IT for search/filters/100+ pagination, axe on all platform routes (extend accessibility gate).

### Phase 3 — Operator security & session (depends on none for backend; start early in parallel if resources allow)

- **PADM-002:** Platform refresh-token rotation + session list/revoke → M; new table/column + RLS migration, frontend interceptor, tests.
- **PADM-003:** Own password change, seed-only env bootstrap with audited force rotation, lockout/MFA reset via operator admin → M.
- **PADM-005:** Mandatory MFA for platform roles, step-up for destructive actions, optional IP allowlist → M.
- **PADM-004:** Multi-operator team, roles, invite/disable, least privilege → L; role/permission model migration, endpoint `@PreAuthorize` updates, guard last Owner.
- Migration impact: platform refresh tokens, operator roles/permissions, invite tokens, IP allowlist config; forward-only.
- Tests: MFA login first-time enforcement, refresh rotation/reuse detection, RBAC matrix per role × endpoint, step-up failure/success, last-Owner guard.

### Phase 4 — Operations, settings, dashboard, compliance & support (depends on Phases 2–3)

- **PADM-008:** Dashboard operational signals + billing summary split → M.
- **PADM-007:** Platform settings API/UI (allow-listed `sys_app_settings`) → M.
- **PADM-021:** Health details for platform, cross-tenant job runs, backup/restore evidence view, contrast/heading fix → M.
- **PADM-017 + PADM-018:** Breach register enhancements (detectedAt, affected tenants, separate notifications, root cause/remediation, scope filter, evidence export) and statutory clocks (CERT-In 6 h, DPDP without-delay/72 h from 13 May 2027) after legal review → L; new columns/tables migration.
- **PADM-023:** Announcements, support requests, contact log; support access per owner decision D7 → L; new tables migration.
- **PADM-025:** Billing decision implementation (external provider integration or in-app scope) → L / T3.
- Tests: compliance clock/reminder tests, export evidence tests, operations detail authz tests, announcement delivery tests.

### Dependency summary

```text
Phase 0 (PADM-001)
  └─ Phase 1 (PADM-006,011,020,024,013,016)
        └─ Phase 2 (PADM-009,010,012,014,015,019,022)
Phase 3 (PADM-002,003,004,005) can run in parallel; step-up needed by Phase 2 destructive UI
  └─ Phase 4 (PADM-007,008,017,018,021,023,025)
```

---

## 7. Owner decisions

1. **Platform export boundary (PADM-001).**
   - Options: (a) remove all platform export; (b) metadata-only manifest + tenant self-export; (c) separately consented, time-limited support access to specific records.
   - Trade-offs: (a) simplest and safest, may slow support; (b) keeps operational visibility without PII; (c) highest support capability, highest legal/complexity cost.
   - **Recommendation:** (b) now; consider (c) only as a separately approved feature with tenant consent, step-up, short TTL, least privilege and tenant-visible audit. Never silent impersonation.

2. **Platform operator model (PADM-004).**
   - Options: (a) keep single environment-configured operator; (b) multiple named operators with fixed roles (Owner/Billing/Compliance/Support-read-only/Auditor); (c) external SSO only.
   - Trade-offs: (a) simple but shared credentials and no offboarding; (b) clear accountability, more build; (c) strong security but needs IdP and still needs roles.
   - **Recommendation:** (b) with email invite, at least Owner/Billing/Compliance/Support-read-only/Auditor; SSO can be added later.

3. **Platform session model (PADM-002).**
   - Options: (a) longer-lived access token only; (b) rotated refresh-token family (HttpOnly cookie) + idle/absolute timeout; (c) server-side session table.
   - Trade-offs: (a) weaker, no revoke, larger theft window; (b) fits existing tenant mechanism and frontend interceptor; (c) explicit revocation but more state.
   - **Recommendation:** (b) for consistency with tenant auth, plus session list/revoke.

4. **Mandatory MFA and recovery (PADM-005).**
   - Options: (a) keep optional; (b) enforce enrollment at first login with recovery codes and break-glass second Owner; (c) enforce + hardware keys later.
   - **Recommendation:** (b) now; document break-glass in OPERATIONS; never allow MFA disable without code + step-up.

5. **Subscription write API consolidation (PADM-006).**
   - Options: (a) deprecate `POST /platform/tenants/{id}/subscription` (create-only), route changes through `/change`; (b) keep both but share one guarded service; (c) delete legacy endpoint.
   - Trade-offs: (b) least breaking; (a)/(c) cleaner but affects scripts.
   - **Recommendation:** (b) share one lifecycle service now, make `/subscription` create-only or reject when a live subscription exists; document deprecation in API_DESIGN.

6. **Billing depth (PADM-025).**
   - Options: (a) external billing/tax provider for invoices, GST, payments, dunning; (b) build in-app invoicing.
   - Trade-offs: (a) keeps PRD scope, faster, better tax correctness; (b) large build, legal/tax maintenance.
   - **Recommendation:** (a); in-app keeps catalog/entitlements/subscription state and a billing summary linked to provider.

7. **Support access / impersonation.**
   - Options: (a) none beyond metadata; (b) tenant-consented, time-limited, least-privilege, fully audited support access visible to tenant.
   - **Recommendation:** (a) for now; if tenants demand hands-on help, (b) only after owner/legal review, with explicit consent per tenant and expiry.

8. **Compliance timelines and legal review (PADM-018).**
   - Options: (a) implement CERT-In 6 h + log 180-day now and DPDP Rule 7 (72 h detailed report, no-delay initial/affected notice) ahead of 13 May 2027; (b) wait for DPDP commencement; (c) rely on tenant compliance only.
   - Trade-offs: (a) ready before duty bites, but needs counsel-confirmed applicability as Data Fiduciary/Processor; (b) risk if onboarding large customers sooner; (c) may breach platform-level duties and customer contract expectations.
   - **Recommendation:** (a), scoped by legal review of Polar's role per tenant contract; keep 72 h/6 h timers and evidence export.

9. **Platform settings scope (PADM-007).**
   - Options: (a) minimal defaults + registration toggle + maintenance banner; (b) full branding + sender + feature flags.
   - **Recommendation:** (a) first with allow-list and audit; expand later.

10. **Platform visibility of tenant breach rows (PADM-017).**
    - Options: (a) platform sees tenant incident headers read-only (current list behaviour) and cannot mutate; (b) platform sees platform-only incidents and tenant rows only via opt-in/escalation.
    - **Recommendation:** (a) with clear read-only indicator and scope filter, since compliance oversight is legitimate; keep mutation restricted to platform incidents.

---

## 8. Not verified and assumptions

### Not verified (needs follow-up)

- Pagination/filter behaviour with **100+ tenants** (code reviewed; only 3–4 tenants seeded). Sub-check of PADM-012.
- **Archive after grace expiry** and **purge with `OFFBOARDING_PURGE_ENABLED=true`** on the disposable stack (archive during grace correctly returned `409 OFFBOARDING_GRACE_ACTIVE`; purge returned `409 PURGE_DISABLED`). Integration tests cover the service path but were not re-executed end-to-end in the running stack.
- **MFA enrollment/verify/disable** performed live as PLATFORM_ADMIN (code inspected and `MfaLoginIT`/`SecuritySettingsPage` tests passed; enrollment was not completed on the disposable admin to keep the admin login usable for other probes).
- **Full backend `mvn test`**, **OpenAPI contract script**, and **Playwright clean-volume suite** were not run (time/script availability). Focused backend ITs, all frontend gates and a manual Playwright+axe probe were run.
- **Backup/restore evidence**, **mail delivery failures/outbox**, **storage usage**, **Prometheus metrics**, and **Actuator health details** were not exercised.
- **Cross-tenant DPDP data-principal rights** (platform view of erasure/export requests across tenants; breach evidence export) not exercised.
- **Scheduler cross-tenant runs**: scheduler was disabled on the disposable stack (`SCHEDULER_ENABLED=false`).
- **Legal applicability** of CERT-In Directions and DPDP Rules to Polar/tenant contracts: flagged for Indian counsel; official effective dates and rule text were checked (see PADM-018), not legal advice.
- **Production profile behaviour** (secure cookies, `TenantHeaderRejectionFilter`, prod startup guard) reviewed in code only, not run.

### Assumptions

- `dev` is the intended audit branch; `feat/frontend-design-overhaul` and `fix/gap-remediation` are identical commits, so no cross-branch mixing occurred.
- PRD = root `README.md`; recorded scope amendments in README §7.2 are considered part of the PRD. Billing/invoicing is outside the PRD and therefore T3.
- "API ONLY" means the capability has a backend endpoint but no screen, menu entry or control reachable by PLATFORM_ADMIN.
- An operator screen may show tenant **metadata** (name, slug, plan, usage counts, status) but never employee/attendance/leave/document content.
- Test tenants, plans and accounts were disposable and created only on the throwaway PostgreSQL container (`127.0.0.1:5439`) and backend (`127.0.0.1:8081`); the persistent dev stack on 8080/5173 was read-only (`/api/v1/health` only).
- Screenshots referenced in findings are under `tmp/padm-shots/` and are git-ignored; they were captured at 1440×900 unless stated.

## 9. Fix status

Status values: DONE = acceptance criteria implemented and covered by the tests
listed; DEFERRED = owner decision D6; BLOCKED = external/legal sign-off needed.

| ID | Status | Commit | Tests added | Evidence | Notes |
|---|---|---|---|---|---|
| PADM-001 | DONE | `06a2ce2` | `TenantOffboardingIT`, `TenantExportIT` | Metadata-only export manifest; grace-period offboarding and old archive report | Phase 0 |
| PADM-002 | DONE | `a8655ef` | `PlatformSecurityIT`, `AuthFlowIT` | Rotating platform refresh cookie (`HttpOnly`, `SameSite=Strict`, auth path), reuse detection revokes all, session list/revoke API/UI | V131 `sys_platform_refresh_tokens` |
| PADM-003 | DONE | `a8655ef` | `PlatformBootstrapIT`, `PlatformSecurityIT` | In-app platform password change revokes sessions, issues one fresh session, audits and notifies; bootstrap ignores env password after first change unless `APP_PLATFORM_ADMIN_FORCE_SYNC=true` | Documented in `docs/OPERATIONS.md`; break-glass through second Owner or explicit force-sync flag |
| PADM-004 | DONE | `a8655ef`, `74cc0a1` | `PlatformRolesMatrixTest`, `PlatformSecurityIT` (incl. concurrent last-Owner), updated platform ITs | Named roles OWNER/BILLING/COMPLIANCE/SUPPORT/AUDITOR, server-side §5.3 matrix, Owner operator-user API with last-Owner and self guards; last-Owner check serialized with a pessimistic lock | UI hides actions by role; server enforces; concurrent last-Owner removal test passes |
| PADM-005 | DONE | `a8655ef`, `6559537` | `PlatformSecurityIT`, `MfaLoginIT`, `PlatformRolesMatrixTest`, `PlatformConsoleIT` | Mandatory MFA pending token blocks platform APIs until enrolment; step-up tokens for destructive actions; MFA disable/reset require step-up; optional IP allowlist added (V134, off by default, lockout-protected, `403 IP_NOT_ALLOWED`) | 5-minute step-up token in `JwtService`; IP allowlist settings UI and filter |
| PADM-006 | DONE | `d4f1437` | `SubscriptionPlanChangeIT` | Create-only assignment, locked concurrent plan changes, downgrade guard, history and inactive-plan checks | Phase 1 |
| PADM-007 | DONE | `a8655ef` | `PlatformConsoleIT` | `GET/PUT /api/v1/platform/settings`, allow-listed typed validation, audit before/after, masked secret status, registration toggle affects provisioning; settings UI | V132 seeds; Owner + step-up |
| PADM-008 | DONE | `a8655ef` | `PlatformDashboardIT` (existing) plus new fields; frontend build | Dashboard adds trial/past-due counts, trials expiring 7 days, near-limit, failed jobs, open incidents, onboarding incomplete, actions needed; billing split `byStatus`/`byPlan` and suspended count | Frontend shows cards/lists and links |
| PADM-009 | DONE | `a8655ef` | Frontend typecheck/build; `PlatformConsoleIT` tenant 360 | Billing overview page; tenant detail route `/dashboard/platform/tenants/:tenantId` with commercial usage bars, plan change dialog, history, offboarding archive/purge confirmation and step-up | Metadata only |
| PADM-010 | DONE | `a8655ef` | Frontend typecheck/build | Feature catalog CRUD page, Global Masters broadcast preview/confirm/result, Privacy Notices & Retention Floors page | Uses existing audited APIs |
| PADM-011 | DONE | `66b0e8f` | `TenantSuspendIT`, `PlatformTenantsPage.test.tsx` | Confirmation dialogs, required reason, typed tenant name, consequence text, grace days, idempotent no-op, audit metadata | Phase 1 plus Phase 2 step-up |
| PADM-012 | DONE | `a8655ef`, `003ad39` | `PlatformConsoleIT` (105 tenants), `PlatformTenantsPage.test.tsx` | Server-side `q`, `status`, `planCode`, pagination; plan/onboarding columns; tenant 360; deep link uses server search; 100+ tenant pagination/search test | Sortable columns/near-limit/trial-expiring filters beyond status/plan remain future refinement |
| PADM-013 | NOT MET (visual regression) | `45af9e0` | `format.test.ts`, existing platform tests, `platform-layout.spec.ts` | Shared `DD-MM-YYYY` and IST date-time formatting on platform screens; responsive layout gate on every platform route | Format and layout are tested; a dedicated screenshot visual-regression baseline for dashboard, tenants, audit and breach is NOT MET |
| PADM-014 | DONE | `a8655ef` | `DashboardLayout.test.tsx` | Header search only calls employee search and uses employee placeholder when caller has `EMPLOYEE_READ`; platform operators see module/action search only | |
| PADM-015 | DONE | `a8655ef` | `SearchInput.test.tsx` | Search icon is vertically centred in the shared `SearchInput` used by Notification and Workflow templates | |
| PADM-016 | DONE | `2b5bc43` | Workflow template ITs | Attendance regularization workflow type hidden and rejected | Phase 1 |
| PADM-017 | NOT MET (multi-tenant link) | `a8655ef`, `53ca046` | `BreachRegisterIT`, `BreachRegisterPage.test.tsx` | Detected-at input, single affected-tenant field/column, independent board/affected notification recording, root cause/remediation editing, scope filter, separate notifications, full evidence pack export | Criterion for one-or-more affected tenants is only partially met: the schema/DTO/UI store one `affectedTenantId`, not a set |
| PADM-018 | BLOCKED (legal sign-off only) | `2780f2f`, `53ca046` | `AuditRetentionPropertiesTest`, `BreachRegisterIT`, `PlatformConsoleIT` | Audit retention default restored to 365 days with 180-day floor; V133 adds independent CERT-In 6 h/DPDP initial+72 h timestamps, escalation reminder levels and audited evidence export (`BREACH_EVIDENCE_EXPORTED`) | Code and tests complete; owner/legal sign-off remains BLOCKED |
| PADM-019 | DONE | `a8655ef` | `PlatformConsoleIT`, `AuditLogPage.test.tsx` | Platform audit native filters (`action`, `entityType`, `entityId`, `actorUserId`, `tenantId`, `q` metadata search, from/to), readable actor names, key/value metadata chips, export carries same filters | |
| PADM-020 | NOT MET (broadcast coverage) | `534d698`, `e7315c6` | `PlatformMasterDataIT` | Audited master writes, guarded deactivation, validated imports, dry-run broadcast; OpenAPI snapshot refreshed | Broadcast still supports only `EMPLOYMENT_TYPES` and `LEAVE_TYPES`: acceptance criterion 4 (all master kinds) is NOT MET |
| PADM-021 | DONE | `a8655ef`, `4e48512`, `27067b5` | `Health.test.tsx`, `PlatformConsoleIT`, `accessibility.spec.ts` | `/api/v1/platform/health` and `/operations`: DB, Flyway head, scheduler, mail/outbox, storage, backup evidence, version, failed/skipped jobs, open incidents, alerts; Health UI uses it with an h1 | Playwright axe and responsive checks pass on platform routes |
| PADM-022 | DONE | `a8655ef`, `428a50d`, `4e48512` | `DashboardLayout.test.tsx`, `routes/index.test.tsx`, `accessibility.spec.ts`, `platform-layout.spec.ts` | Platform routes under `/dashboard/platform/*`; old paths redirect; active group resolved from visible groups; axe and overflow checks cover old and new paths | `routes/index.test.tsx` re-run green; Playwright platform layout/axe pass |
| PADM-023 | NOT MET (tenant UI) | `a8655ef`, `412122c` | `PlatformConsoleIT`, `TenantIsolationSweepIT`, `PersonalDataClassificationTest` | Announcements (draft/schedule/send, targeting, delivery log), tenant announcement API, tenant contact log, support requests/notes, tenant-created support requests, personal-data warning; V135 adds forced RLS and platform/tenant transaction scopes | Tenant announcement API exists but no tenant-facing announcements screen: acceptance criterion 2 is NOT MET; no impersonation/support access (D7) |
| PADM-024 | DONE | `67f651a` | `PlatformAuthorizationIT` | Platform authorization gate runs before request validation | Phase 1 |
| PADM-025 | DEFERRED | — | — | Owner decision D6 | Not implemented: billing depth (invoices, GST, payments, dunning, credits) |

### Gate results

- **Phase 0/1:** `mvn test` (after updating migration-head expectation), OpenAPI contract script, frontend `tsc -b && lint && test && build` passed. Head after Phase 1: `e7315c6`.
- **Phase 2-4 backend targeted tests:** `PlatformSecurityIT` (6/6), `PlatformBootstrapIT`, `PlatformConsoleIT` (2/2), `MigrationHeadDocsTest`, `AuditActionUpgradeIT`, `PlatformDashboardIT` (4/4), `PlatformMasterDataIT`, `SubscriptionPlanChangeIT`, `TenantOffboardingIT`, `TenantSuspendIT`, `BreachRegisterIT`, `AuthFlowIT` passed. Earlier full `mvn test` attempt failed on migration-head documentation/tests expecting V127/V131 and V132 syntax; those causes were fixed, but the complete suite was not re-run to completion afterward.
- **Frontend gate:** `npx tsc -b && npm run lint && npm test && npm run build` passed after Phase 3/4: 90 test files, 373 tests, 0 warnings; `routes/index.test.tsx` re-run after PADM-022 redirect: 19/19.
- **OpenAPI contract:** `bash scripts/check-openapi-contract.sh` passed; snapshot updated (1427 insertions/170 deletions) for new platform endpoints.
- **Playwright/axe:** not run in this session; disposable stack browser/axe gate remains to be executed.
- **Counts after re-verification (see §10):** 19 DONE, 4 NOT MET (one limited criterion each: PADM-013 visual regression, PADM-017 multi-tenant affected set, PADM-020 broadcast coverage, PADM-023 tenant announcements UI), 1 BLOCKED (PADM-018 legal sign-off), 1 DEFERRED (PADM-025).
- **Migrations:** V131, V132, V133, V134 and V135 added; forward-only, audit CHECK constraint rebuilt as supersets of V129/V131/V132/V133.
- **Owner-only actions:** platform settings writes, operator-user management, tenant lifecycle/commercial writes, global master writes/broadcast, announcement/support writes per role matrix, and break-glass env force-sync.
- **Verdict history:** This section is retained as the pre-re-verification record. See §10 for the final re-verification result and current verdict.
---

## 10. Re-verification

Re-verification date: 2026-12-27. Branch: `feat/frontend-design-overhaul` (local commits only; no push, merge, rebase, reset or stash). Audit baseline: `b1ff162`; re-verification HEAD before the report commit: `27067b5`. The previous PADM commits (`06a2ce2`, `a8655ef`, `d4f1437`, `66b0e8f`, `45af9e0`, `2b5bc43`, `534d698`, `e7315c6`, `67f651a`, `428a50d`) are present in history.

Environment: disposable PostgreSQL 17 on `127.0.0.1:5439` (fresh container `polar-hrms-padm-reverify-pg`, clean database `polar_hrms` migrated V1–V135), backend on `127.0.0.1:8081` with `DISPOSABLE_STACK=true` and `EMAIL_VERIFICATION_REQUIRED=true`, frontend on `127.0.0.1:5174` with `VITE_API_BASE_URL=http://127.0.0.1:8081/api/v1`. No secret or personal data is printed in this report. The persistent dev stack on 5432/8080/5173 was not written to.

### 10.1 Step 1 defects confirmed and fixed

| # | Defect | Fix and commit | Evidence |
| --- | --- | --- | --- |
| 1 | Audit retention default had been lowered to 180 days; CERT-In 180 days is a minimum, not permission to delete sooner | `2780f2f` — default 365 days, lowest configurable floor 180 days, 0 disables, exempt actions unchanged | `AuditRetentionPropertiesTest` 3/3; `AuditRetentionIT` passed in full suite |
| 2 | PADM-018 regulatory clocks, reminder escalation and evidence export were incomplete | `53ca046` — V133 adds independent CERT-In 6 h, DPDP initial/72 h timestamps and `last_reminder_level`; reminders escalate; `GET /privacy/breach-incidents/{id}/evidence` and platform equivalent export timeline/evidence and audit `BREACH_EVIDENCE_EXPORTED` | `BreachRegisterIT`, `BreachRegisterPage.test.tsx`, OpenAPI snapshot; `AuditRetentionJob` exempts `BREACH_EVIDENCE_EXPORTED` |
| 3 | Docs contradicted code: platform refresh cookie, force-sync/MFA and roadmap branch | `27872b9` — corrected `docs/API_DESIGN.md`, `docs/DEPLOYMENT.md` (`APP_PLATFORM_ADMIN_FORCE_SYNC`, mandatory MFA enrolment), `docs/MASTER_ROADMAP.md`/`docs/MASTER_DEVELOPMENT.md` branch | docs aligned to V135 head; `MigrationHeadDocsTest` passes |
| 4 | PADM-005 optional IP allowlist was not built | `6559537` — V134 seeds `security.ip_allowlist_enabled=false` and empty allowlist; `PlatformAuthorizationFilter` enforces IP/CIDR after auth/MFA; empty lookup/error fails open with warning to prevent lockout; blocked requests return `403 IP_NOT_ALLOWED`; settings validation/UI added | `PlatformConsoleIT` IP allowlist test; `PlatformSettingsPage` UI labels |
| 5 | PADM-023 support tables had no RLS; also platform announcement targeting read cross-tenant subscriptions without the platform flag | `412122c` — V135 enables/forces RLS on deliveries, contact log, support requests and notes; platform methods run in `PlatformAdminTransactionCallback`; tenant reads/inserts use tenant transaction scope | `TenantIsolationSweepIT`, `PlatformConsoleIT`, `PersonalDataClassificationTest`, full suite |
| 6 | PADM-004 last-Owner race could leave no active Owner | `74cc0a1` — pessimistic write lock query `findAllForOwnerGuard()` in `PlatformUserRepository`, used by `PlatformOperatorService`; concurrent removal test added | `PlatformSecurityIT` 7/7 including concurrent last-Owner test; `PlatformRolesMatrixTest` 3/3 |

**Could the 180-day default already have purged data?** Local `.env` and `backend/.env` define no `AUDIT_RETENTION_DAYS` and no `SCHEDULER_ENABLED`; `.env.example`, `application-dev.yml` and `application-prod.yml` contain no shorter retention override. `ScheduledJobsProperties` defaults scheduler disabled. However, the committed `application.yml` default was 180 days before `2780f2f`; any deployed environment that enabled the scheduler without overriding `AUDIT_RETENTION_DAYS` could have run `AUDIT_RETENTION` with a 180-day window and deleted audit rows older than 180 days. No purge was run on non-disposable data during this re-verification; no local evidence of such a purge exists.

### 10.2 Acceptance criteria verification

Status key: `MET` = code and a failing-if-broken test/run observed; `FIXED NOW` = defect fixed in this run; `NOT MET` = at least one criterion not satisfied; `BLOCKED` = owner/legal action required; `DEFERRED` = owner decision.

| Finding | Criteria results | Evidence |
| --- | --- | --- |
| PADM-001 | 1 MET; 2 MET; 3 MET; 4 MET; 5 MET; 6 MET | `PlatformOffboardingService` metadata-only manifest; `TenantOffboardingIT`, `TenantExportIT`; platform export schema has counts/checksums/file references only; Tenants page no HR export; tenant `POST /tenant/export` still tested; full suite 460 pass |
| PADM-002 | 1 MET; 2 FIXED NOW; 3 MET; 4 MET; 5 MET; 6 MET; 7 MET | V131 `sys_platform_refresh_tokens`; `AuthFlowIT`/`PlatformSecurityIT` refresh rotation/reuse revoke; Playwright platform reload in axe/layout tests keeps session; session list/revoke API/UI; access TTL 15 min |
| PADM-003 | 1 FIXED NOW; 2 MET; 3 MET; 4 MET | `PlatformSecurityIT` password change/reset/unlock/operator management; `PlatformBootstrapIT` seed-only and force-sync; `AuthFlowIT` lockout/unlock; `docs/OPERATIONS.md` break-glass and force-sync documented |
| PADM-004 | 1 FIXED NOW; 2 MET; 3 MET; 4 MET; 5 FIXED NOW; 6 MET | Named roles and server matrix `PlatformRolesMatrixTest`; `PlatformSecurityIT` disable/login denial/session revoke, audit actor, concurrent last-Owner guard; operator UI/API tests |
| PADM-005 | 1 MET; 2 MET; 3 MET; 4 FIXED NOW; 5 MET | Pending platform token blocked until MFA enrol; `MfaLoginIT` blocked first login/enroll/recovery; step-up failure/success in `PlatformSecurityIT`; IP allowlist in `PlatformConsoleIT`; V134 |
| PADM-006 | 1 MET; 2 MET; 3 MET; 4 MET; 5 MET | `SubscriptionPlanChangeIT` create/guard/history/inactive plan/concurrent paths; full suite pass |
| PADM-007 | 1 MET; 2 MET; 3 MET; 4 MET; 5 MET; 6 MET | `PlatformSettingsService`/`PlatformConsoleIT` read/update/validation/audit/role denial; secrets env-only masked; settings UI tests |
| PADM-008 | 1 MET; 2 MET; 3 MET; 4 MET | `PlatformDashboardIT` SQL-backed counts and `byStatus`/`byPlan`; dashboard UI cards/filters links; frontend tests and full suite |
| PADM-009 | 1 MET; 2 MET; 3 MET; 4 MET; 5 MET | Billing overview, Tenant 360 commercial/offboarding, plan-change dialog; `PlatformConsolePages.test.tsx` and `PlatformConsoleIT`; axe/layout Playwright |
| PADM-010 | 1 MET; 2 MET; 3 MET; 4 MET | Feature catalog CRUD, broadcast preview/confirm/result, privacy notices/retention UI; `PlatformConsolePages.test.tsx`, `PlatformRolesMatrixTest`, backend ITs |
| PADM-011 | 1 MET; 2 MET; 3 MET; 4 MET; 5 MET | Confirmation/reason/typed tenant/grace days; `PlatformTenantsPage.test.tsx`, `TenantSuspendIT`, `TenantOffboardingIT`; full suite |
| PADM-012 | 1 MET; 2 MET; 3 MET; 4 MET; 5 FIXED NOW | `PlatformConsoleIT` seeds 105 tenants and verifies server search/filter/pagination/deep link; `PlatformTenantsPage.test.tsx`; tenant 360 metadata-only; layout/axe checks |
| PADM-013 | 1 MET; 2 MET; 3 MET; 4 **NOT MET** | Shared `format.ts` + `format.test.ts`; platform screens use DD-MM-YYYY/IST; no raw `toLocaleDateString` in platform pages; dedicated screenshot visual regression for dashboard/tenants/audit/breach is not present (layout overflow gate exists) |
| PADM-014 | 1 MET; 2 MET; 3 MET; 4 MET | `DashboardLayout.tsx` role-aware placeholder/search; `DashboardLayout.test.tsx` both roles; platform search does not call employee endpoint |
| PADM-015 | 1 MET; 2 MET | `SearchInput` wrapper/icon/clear classes assert vertical centring (`SearchInput.test.tsx`); shared component used by Notification and Workflow pages; Playwright layout at 360/768/1440 sees no overflow. A pixel-centre measurement assertion is not separately automated (CSS assertion covers the contract) |
| PADM-016 | 1 MET; 2 MET (hidden path); 3 MET | `ATTENDANCE_REGULARIZATION` rejected/hidden; workflow ITs verify only supported leave templates offered and seeded |
| PADM-017 | 1 MET; 2 **NOT MET**; 3 MET; 4 MET; 5 MET; 6 MET | Detected-at, independent board/affected notifications, root cause/remediation, scope filter, transitions/evidence tested in `BreachRegisterIT`; **affected tenant is one `affectedTenantId`, not a one-or-more set** |
| PADM-018 | 1 FIXED NOW; 2 FIXED NOW; 3 FIXED NOW; 4 FIXED NOW; 5 BLOCKED; 6 BLOCKED | V133 clocks/reminders/evidence, `BreachRegisterIT`; audit retention 365 with 180 floor, `AuditRetentionPropertiesTest`; owner/legal sign-off remains required (`BLOCKED`) |
| PADM-019 | 1 MET; 2 MET; 3 MET; 4 MET; 5 MET | Native audit filters and export parity in `PlatformConsoleIT`/`AuditLogPage.test.tsx`; readable actor/entity/metadata; shared date formatter; auth tests in full suite |
| PADM-020 | 1 MET; 2 MET; 3 MET; 4 **NOT MET**; 5 MET | Audited master writes, deactivation guard, import validation, dry-run broadcast tested in `PlatformMasterDataIT`; **broadcast still accepts only `EMPLOYMENT_TYPES` and `LEAVE_TYPES`, not all master kinds** |
| PADM-021 | 1 MET; 2 FIXED NOW; 3 MET; 4 MET; 5 MET | Platform health/operations details; h1 and contrast fixed; authz tests and `PlatformConsoleIT`; Playwright axe on `/dashboard/platform/health` passes; layout gate covers 360/768/1440 |
| PADM-022 | 1 MET; 2 MET; 3 MET; 4 MET | All platform routes under `/dashboard/platform/*`, old paths redirect, active group from visible groups; `routes/index.test.tsx`, `DashboardLayout.test.tsx`, Playwright axe/layout cover Security/Health |
| PADM-023 | 1 MET; 2 **NOT MET**; 3 MET; 4 MET; 5 MET | Announcements draft/schedule/send, targeting, delivery log; contact log; support requests/notes; tenant-created support API; V135 RLS and `TenantIsolationSweepIT`; **no tenant-facing announcements screen exists** (API only) |
| PADM-024 | 1 MET; 2 MET; 3 MET | `PlatformAuthorizationFilter`/`PlatformAuthorizationIT` reject wrong roles before validation with malformed bodies; shared master read exceptions preserved |
| PADM-025 | 1 MET (decision recorded); 2 DEFERRED; 3 DEFERRED; 4 DEFERRED | Owner decision D6 recorded; billing depth (invoices/GST/payments/dunning) deferred per owner instruction; billing overview read-only summary exists |

### 10.3 Additional defects found and fixed

| Defect | Commit | Evidence |
| --- | --- | --- |
| Role/UI/pagination coverage claimed DONE had no UI role tests or 100+ tenant test | `003ad39`, `4e48512` | `PlatformConsolePages.test.tsx` 6 tests; `SearchInput.test.tsx` alignment; `PlatformConsoleIT` 105-tenant test; Playwright axe platform routes |
| OpenAPI snapshot lacked new breach evidence endpoints and endpoint docs | `96247ea` | `scripts/check-openapi-contract.sh` passes; docs/API_DESIGN rows added |
| Platform e2e login did not handle mandatory MFA, and test MFA replay protection rejected same-step codes | `4e48512`, `61d3aeb` | `e2e/support/platform-auth.ts` enrols/challenges via TOTP with fresh step and temp cache; full Playwright 44/44 pass |
| Playwright tests expected verification links while dev default disabled verification; platform phase14 test missed `request` fixture | `61d3aeb` | Disposable backend started with `EMAIL_VERIFICATION_REQUIRED=true`; phase14 signature fixed; full suite pass |
| Sidebar CSS tokens drifted from DESIGN_SYSTEM 256/80 and sidebar e2e assertion; this made Playwright fail | `61d3aeb` | Tokens restored to 256px/80px; `sidebar-audit.spec.ts` passes |
| V135 head/test maintenance and platform data classification | `412122c` | Upgrade tests expect 135; `PersonalDataClassificationTest` classifies new platform tables; `SchedulerTenantIsolationIT` expects 13 jobs including `BREACH_DEADLINE_REMINDER` and `OFFBOARDING_GRACE_EXPIRY`; `RELEASE_CHECKLIST` corrected to thirteen |
| Every platform route needed an automated responsive layout check and h1 assertion | `27067b5` | `e2e/platform-layout.spec.ts` passes 16 platform routes at 360/768/1440 px |

### 10.4 PRD alignment and README amendments (owner approval required)

| Platform capability | PRD alignment | Notes |
| --- | --- | --- |
| Tenant registry, tenant status, activate/suspend, basic statistics | IN PRD | README §4.4 explicitly lists these. |
| Platform settings (defaults, registration toggle, support/sender identity, maintenance banner) | IN PRD | "Manage basic platform configuration" in §4.4. |
| Tenant 360 metadata, search/filter/pagination, metadata-only offboarding manifest | SUPPORTS PRD | Implements §4.4 boundary "must not automatically receive access to tenant employee records"; no employee/attendance/leave/document content. |
| Plans, subscriptions, features, tenant usage, billing summary | SUPPORTS PRD | Required to operate described tenant lifecycle; billing depth is OUTSIDE PRD and deferred (PADM-025). |
| Global masters, broadcast, notification/workflow templates | SUPPORTS PRD | Shared reference data/templates support tenant modules; not separately listed in §4.4. |
| Breach register, statutory clocks, evidence export, privacy notices, retention floors | SUPPORTS PRD | Supports README privacy/security obligations and legal duties; applicability and wording remain owner/legal decisions. |
| Platform audit, health, operations | SUPPORTS PRD | Operational security and auditability; not listed as separate §4.4 features. |
| Operator roles (Owner/Billing/Compliance/Support/Auditor), MFA enforcement, sessions, IP allowlist | SUPPORTS PRD / OUTSIDE PRD for multiple roles | README §5.2 currently names only `PLATFORM_ADMIN`; multi-role least privilege extends the role table and needs README amendment. |
| Announcements, tenant contact log, support requests | OUTSIDE PRD | Not named in §4.4; keep existing feature (owner instruction) and amend README as proposed below. No support access or impersonation. |
| Billing depth (invoices, GST, payments, dunning) | OUTSIDE PRD | PADM-025 deferred by owner decision D6. |

Proposed README amendment text for owner review (README was not edited):

1. Replace the Platform Level list in §5.2 with:
   > ### Platform Level
   > - Platform Owner — full platform administration and platform team management.
   > - Platform Billing — plans, subscriptions and billing summary.
   > - Platform Compliance — breach register, privacy notices, retention floors and audit read.
   > - Platform Support — read-only tenant metadata, support requests and announcements.
   > - Platform Auditor — read-only platform audit and operations/health.
   >
   > Platform roles are separate from tenant roles. Permissions are enforced server-side using the platform role matrix; hiding UI controls is not authorization.

2. Add after the §4.4 bullet list:
   > Platform administrators may view tenant metadata (name, slug, plan, status, usage counts, onboarding status) and maintain global masters, plans, features, templates, platform settings, breach register, privacy notices, retention floors, platform audit and platform health. They must never receive employee, attendance, leave or document content. Platform announcements, tenant contact notes and tenant support requests may be recorded, but those records must not contain employee HR content. Support access and impersonation are not provided without a separate owner-approved, tenant-consented, time-limited and audited process.

3. Add to §4.4 or the scope notes:
   > Billing depth (GST invoices, payment collection, dunning, credits) is outside the 1.0 PRD scope. The platform console may show a read-only subscription/billing summary linked to an external billing provider; in-app invoicing is not part of 1.0.

### 10.5 Layering, validation, audit, RLS, design and accessibility checks

- Backend layering: platform controllers stay thin, DTOs are records with Jakarta validation, services own platform transactions, errors use the shared envelope, pagination is server-side and capped, and audit events carry actor/entity metadata. New V135 work fixes a real RLS gap instead of weakening the sweep test.
- Platform boundary: platform export is metadata-only; platform metadata screens do not call tenant employee/attendance/leave/document APIs; support features warn against personal data and do not include impersonation.
- Dates/IST: shared platform formatter is used on platform screens; `format.test.ts` asserts `DD-MM-YYYY` and IST; platform layout and axe tests pass.
- States/keyboard/WCAG: shared components, confirmations and forbidden/error/loading/empty states are covered by component tests; Playwright axe checks serious/critical WCAG 2.1 AA rules on all 16 platform routes, and `platform-layout.spec.ts` checks every route at 360/768/1440 px. This is automated coverage; manual visual review of every screen at every width was not performed and is listed as an owner/reviewer action.
- Remaining limitations: PADM-013 visual-regression baseline, PADM-017 multi-tenant affected set, PADM-020 broadcast coverage and PADM-023 tenant announcements UI are `NOT MET` in the acceptance table and are not claimed as done. No new product features were added beyond fixing existing acceptance gaps and tests.

### 10.6 Gate results

All commands were run on the final code state (`27067b5` plus the report-only commit). Logs stay in git-ignored `tmp/`.

| Gate | Command | Result |
| --- | --- | --- |
| Backend full suite, clean disposable DB | `cd backend && mvn test` | **PASS** — 460 tests, 0 failures, 0 errors, 0 skipped, `BUILD SUCCESS` (32:17; log `tmp/padm-full-mvn2.log`) |
| Clean database startup (V1–V135) | disposable PostgreSQL 17 on 5439 + backend jar/classes on 8081 | **PASS** — fresh container migrated to V135; `/api/v1/health` returned `{"status":"UP","disposable":"true"}` |
| Upgrade from pre-V131 schema | `AuditActionUpgradeIT` (V99→V135), `V83UpgradeIT`, `DuplicateEmailUpgradeIT`, `EmptyUpgradeIT` | **PASS** — 4/4 upgrade tests pass to V135 (`tmp/padm-upgrade.log`) |
| OpenAPI contract | `bash scripts/check-openapi-contract.sh` | **PASS** — snapshot matches committed contract (`tmp/padm-openapi2.log`) |
| Frontend gate | `cd frontend && npx tsc -b && npm run lint && npm test && npm run build` | **PASS** — 91 test files, 380 tests, 0 failures; typecheck, lint and build pass (`tmp/padm-fe-tsc2.log`, `tmp/padm-fe-lint2.log`, `tmp/padm-fe-test2.log`, `tmp/padm-fe-build2.log`) |
| Playwright + axe + responsive layouts | `npx playwright test` on disposable stack with `EMAIL_VERIFICATION_REQUIRED=true` | **PASS** — 44/44 tests (4.1 min; log `tmp/padm-pw-final.log`), including axe on platform routes and `platform-layout.spec.ts` at 360/768/1440 px |
| Head docs/migration guard | `MigrationHeadDocsTest` | **PASS** (part of full suite) |

### 10.7 Owner actions and final verdict

Owner/legal actions before general availability or production billing:

1. Legal review and sign-off for PADM-018 (CERT-In 6 h and DPDP Rule 7 applicability, legal wording, effective dates, retention basis). Code support is complete; legal sign-off stays `BLOCKED`.
2. Decide PADM-025 billing depth (recommended external provider); keep in-app billing read-only summary until decided.
3. Approve or adjust the README amendments in §10.4 for platform roles and announcements/support/contact log.
4. Review the four `NOT MET` limitations (PADM-013 visual-regression baseline, PADM-017 one-or-more affected tenants, PADM-020 broadcast for all master kinds, PADM-023 tenant announcements UI) and schedule follow-up scope; they are not silently counted as done.
5. Perform a manual visual review of every platform screen at 360/768/1440 px and with keyboard/reduced motion, in addition to the automated axe/layout gates.

**Final verdict: NOT READY** — All required gates pass, but four acceptance criteria are `NOT MET` (PADM-013 criterion 4, PADM-017 criterion 2, PADM-020 criterion 4, PADM-023 criterion 2), PADM-018 legal sign-off is `BLOCKED`, and PADM-025 is `DEFERRED` by owner decision. Fix the four `NOT MET` items and obtain legal sign-off before changing the verdict to READY FOR REVIEW.
## 11. Final fixes

Date: 2026-12-28. Branch: `feat/frontend-design-overhaul` (local commits only; nothing pushed). This section records the Task 1–3 work after §10. Earlier sections are unchanged and remain the before-state record.

### 11.1 Task 1 — platform operator MFA policy and onboarding

Commit `9dd1b80` (`fix` follow-ups `e1c4a41`, `c085931`).

- `APP_PLATFORM_MFA_REQUIRED` is required by default (`true`). A first-time platform operator gets a pending session that can only call MFA enrollment/verify, then sees the setup screen with QR code, manual key, confirmation code and eight recovery codes before entering the console. A pending token cannot call other platform APIs.
- With `APP_PLATFORM_MFA_REQUIRED=false`, the operator signs in and steps up with the password directly; startup writes one `PLATFORM_MFA_OPTIONAL` audit event (V136). Existing enrolled operators still receive the TOTP challenge, and step-up for destructive actions still accepts a password only when the flag is off.
- Tests: `PlatformMfaRequiredIT` (1 test), `PlatformMfaOptionalIT` (3 tests); `platform-mfa.spec.ts` passed against the disposable stack with `PLAYWRIGHT_PLATFORM_MFA_REQUIRED=true` (`tmp/task1-mfa-true.log` and the full Playwright run) and with `PLAYWRIGHT_PLATFORM_MFA_REQUIRED=false` (`tmp/task1-mfa-false.log`). The recovery-code list now has an accessible label, and the spec timeout allows for the TOTP step wait.

### 11.2 Task 2 — trial expiry enforcement and tenant plan requests

Commit `a904c3d`; migration V137.

- Every authenticated tenant request evaluates the live subscription in IST (`Asia/Kolkata`). An expired trial without an `ACTIVE` subscription returns `403 SUBSCRIPTION_REQUIRED`, records `SUBSCRIPTION_TRIAL_EXPIRED` once, and deletes no tenant data.
- While locked, only login/logout, account security, notifications, tenant announcements, viewing/requesting a plan, profile, privacy export and erasure rights stay available. The Free plan cannot be requested after expiry; paid plans are listed through `GET /api/v1/tenant/subscription/plans`.
- Tenant admins submit a plan request. Platform Owner/Billing list and approve or reject it with step-up; approval activates the paid plan for 30 days with no gateway, invoice or GST handling. Approval/rejection writes audit events and notifies tenant admins.
- Added the days-remaining banner, locked screen, plan-request panel, platform pending-request queue, 7/3/1-day `SUBSCRIPTION_TRIAL_REMINDER` emails sent once per stage, scheduled-report skip for locked tenants, 14-day notice for already-expired tenants, and demo tenant activation.
- Tests: `SubscriptionEnforcementIT` (4 test methods covering IST boundary and plan `trial_days`, reminders/report skip, request/approve/reject, and every tenant route in locked/trial/active/suspended states); frontend `PlanRequestPanel.test.tsx`, `SubscriptionPage.test.tsx`, `PlatformBillingPage` tests and updated layout tests; all 402 frontend tests pass.

### 11.3 Task 3 — remaining acceptance gaps

| Finding | Commit | Fix and tests | Final status |
| --- | --- | --- | --- |
| PADM-013 | `55c7380` | `frontend/e2e/platform-visual.spec.ts` captures the dashboard, tenants, audit and breach register at 1440 px with fixed API fixtures and a fixed clock; the sidebar clock and dashboard "As of" timestamp are masked. Four PNG baselines are committed under `frontend/e2e/__screenshots__/`. `npx playwright test` passes, including the visual spec. | DONE — criteria 1–4 MET |
| PADM-023 | `a46d71a` | Added `/dashboard/announcements` (`TenantAnnouncementsPage.tsx`) for tenant users, guarded by `RequireTenantUser` and linked under My Workspace; it reads the existing announcements API. `TenantAnnouncementsPage.test.tsx` (3 tests), `DashboardLayout.test.tsx` and the axe route gate pass. | DONE — criteria 1–5 MET |
| PADM-020 | `76ef944` | `GET /api/v1/platform/masters/broadcast-capabilities` lists every global master kind with supported/reason fields. `EMPLOYMENT_TYPES` and `LEAVE_TYPES` (`LEAVE_CATEGORIES` alias) broadcast; the other eight live-reference kinds are rejected with `400 VALIDATION_ERROR` and their reason. The Global Masters page shows the same matrix. `PlatformMasterDataIT` includes `broadcastCapabilitiesCoverEveryGlobalMasterKindAndRejectUnsupportedWithReason` (5 tests pass). | DONE — criteria 1–5 MET; unsupported live-reference masters cannot have per-tenant copies and are listed as not applicable |
| PADM-017 | `b545079` | V138 adds `priv_breach_incident_affected_tenants` with RLS/grants, backfills existing `affected_tenant_id` values and drops the old column. The API uses `affectedTenantIds` (validated; tenant incidents may list only their own tenant); the platform form accepts comma-separated tenant IDs and displays every linked tenant. `BreachRegisterIT` includes `platformIncidentLinksOneOrMoreAffectedTenants` (2 tests pass); `BreachRegisterPage.test.tsx` passes. Docs and OpenAPI snapshot updated to V138. | DONE — criteria 1–6 MET |

Supporting test fixes from the full gate (`8e4f146`): four upgrade tests expected V135 and now expect the V138 head; the two dashboard query-count bounds include the two new constant subscription-enforcement queries per request; `PersonalDataClassificationTest` classifies the V138 join table as non-personal. The first full suite run exposed these stale assumptions (7 failures); the final run passes.

### 11.4 Documentation and owner decisions

- `CHANGELOG.md` records Task 1, Task 2 and each Task 3 item (`PADM-013/017/020/023`).
- `docs/API_DESIGN.md` documents MFA policy (V136), trial enforcement and plan requests (V137), broadcast capabilities/aliases, and the `affectedTenantIds` change (V138). `docs/DATABASE_DESIGN.md` covers V136–V138.
- `README.md` Scope Amendments records the platform MFA default/opt-out and the Task 2 trial-expiry, allowlist and offline plan-request decisions.
- `RELEASE_CHECKLIST.md` points to this branch, migrations V1–V138, the 14 job types and `SUBSCRIPTION_TRIAL_REMINDER`; `docs/OPERATIONS.md` lists all 14 job rows including `OFFBOARDING_GRACE_EXPIRY`.
- Migration-head docs updates pass `MigrationHeadDocsTest`. The OpenAPI snapshot matches the committed contract.

### 11.5 Gate results

All commands ran on the final code state (`c085931`, plus this report-only commit). Logs stay in git-ignored `tmp/`.

| Gate | Command | Result |
| --- | --- | --- |
| Backend full suite | `cd backend && mvn -B -ntp test` | **PASS** — 470 tests, 0 failures, 0 errors, 0 skipped, `BUILD SUCCESS` (33:12; log `tmp/padm-final-mvn2.log`) |
| Targeted recheck of corrected tests | 7 affected test classes | **PASS** — upgrade tests, dashboard bounds, `PersonalDataClassificationTest`; included in the full run (`tmp/padm-final-mvn2.log`) |
| Clean database startup (V1–V138) | disposable PostgreSQL 17 on 55433 + backend classes on 8081 | **PASS** — `flyway_schema_history` latest successful version `138`; `/api/v1/health` returned `{"status":"UP","disposable":"true"}` |
| Upgrade tests | `AuditActionUpgradeIT`, `V83UpgradeIT`, `DuplicateEmailUpgradeIT`, `EmptyUpgradeIT` | **PASS** — 4/4 upgrade tests reach V138 in the full suite |
| OpenAPI contract | `bash scripts/check-openapi-contract.sh` | **PASS** — "OpenAPI snapshot matches the committed contract." (`tmp/padm-final-openapi.log`) |
| Frontend gate | `cd frontend && npx tsc -b && npm run lint && npm test && npm run build` | **PASS** — 95 test files, 402 tests, 0 failures; typecheck, lint and build pass; `dist/assets/index-*.js` is 148.96 kB (36.34 kB gzip) (`tmp/padm-final-fe-*.log`) |
| Playwright + axe + layouts + visual | `npx playwright test` on disposable stack, `EMAIL_VERIFICATION_REQUIRED=true`, `PLAYWRIGHT_PLATFORM_MFA_REQUIRED=true` | **PASS** — 46/46 tests (5.9 min; log `tmp/padm-final-pw2.log`), including axe on platform routes and new tenant announcements/subscription routes, layout at 360/768/1440, MFA setup, and the four visual baselines |
| MFA flag-off Playwright | `platform-mfa.spec.ts` with backend `APP_PLATFORM_MFA_REQUIRED=false` | **PASS** — 1/1 (`tmp/task1-mfa-false.log`) |
| Head docs/migration guard | `MigrationHeadDocsTest` | **PASS** (part of full suite) |

### 11.6 Final acceptance status and verdict

| Finding | Final status | Note |
| --- | --- | --- |
| PADM-013 | DONE | Visual baselines now cover dashboard, tenants, audit and breach. |
| PADM-017 | DONE | One or more affected tenants are linked and validated. |
| PADM-020 | DONE | Every master kind is in the capability matrix; supported kinds broadcast, live-reference kinds are rejected with a reason and listed as not applicable. |
| PADM-023 | DONE | Tenant announcements screen added. |
| PADM-018 | BLOCKED | Code and tests are complete; legal sign-off is still required. |
| PADM-025 | PARTIAL | Owner decision D6 is recorded; invoices, GST, payments and dunning are not built. |

All other findings keep their §9/§10 statuses. No acceptance criterion is `NOT MET` in this pass.

**Final verdict: READY FOR REVIEW** — every required gate passes and no acceptance criterion remains `NOT MET`. `PADM-018` still needs legal sign-off, and `PADM-025` remains `PARTIAL` by owner decision; close both before general availability or production billing. A manual visual review of every platform screen at 360/768/1440 px with keyboard and reduced motion remains a reviewer action alongside the automated axe/layout gates.

## 12. Billing and legal

Date: 2026-12-28. Branch `feat/frontend-design-overhaul`, starting from `7764f28`. Implementation commit `8a82c89` (`feat(billing,compliance): add prepaid tenant billing and legal review sign-off`); this report is a separate commit. Migrations V139 (tenant billing) and V140 (compliance review sign-off and corrected breach clocks) follow V138. No migration was edited.

### 12.1 Status

| Finding | Status | Reason |
| --- | --- | --- |
| PADM-025 | PARTIAL | Full prepaid billing, GST invoices, credit notes, Razorpay TEST checkout and signed webhook, offline transfer entry with TDS, refunds, overdue/grace lifecycle, tenant and platform screens, tests and Playwright are built and pass the gate. Real Razorpay test-mode payment is **NOT VERIFIED** because no TEST keys were supplied. CA confirmations are absent for the GST rate, SAC code, supplier legal name/address/state/GSTIN, invoice prefix and record-retention period. E-invoicing (IRN) and auto-debit/e-mandate are not built by Owner decision. Live payments stay disabled until `billing.settings_confirmed=true` and supplier settings and keys are complete. |
| PADM-018 | BLOCKED | Official sources were re-checked, breach clocks were corrected, `docs/LEGAL_REVIEW_PACK.md` was created and the Owner-only append-only sign-off record is built and tested. No real Owner/counsel signed review is recorded. Awaiting counsel. |

### 12.2 Part A: Billing evidence

- Schema `polar_billing` (V139): `billing_profiles`, `billing_orders`, `billing_payments`, `billing_invoices`, `billing_credit_notes` with RLS; `billing_document_sequences` and `billing_webhook_events` in `polar_sys`; subscription billing columns; billing settings and audit actions. All money is integer paise. Existing CHECK values are kept and the V139 audit-action constraint is a superset.
- `backend/src/main/java/com/polar/hrms/billing/`: server-side pricing (`Pricing`), settings (`BillingSettingsService`), billing service (profile, quote, order, simulated and Razorpay Checkout, verification, offline transfer with reference/date/amount/TDS, refund with step-up and credit note, invoices with gapless per-FY serial of at most 16 characters, CGST+SGST or IGST by place of supply, Rule 46 particulars, signature field and PDF), HMAC-SHA256 raw-body webhook verification with event-ID dedupe, out-of-order tolerance and reconciliation, and the tenant/platform/webhook controllers. No card, bank or UPI credentials are stored.
- No supplier GSTIN means zero tax and the document title is not "Tax Invoice". Gateway use is `RAZORPAY` only when billing settings are confirmed, supplier settings are complete and TEST keys are present; otherwise the signed SIMULATED flow is used. Razorpay keys are read from environment variables only and are never logged or committed.
- Lifecycle: upgrades are pro-rated and immediate; downgrades apply at period end. After the paid period, reminders run at 7, 3 and 1 days through the existing `SUBSCRIPTION_TRIAL_REMINDER` job; `PAST_DUE` with 7 days' grace and the `SUBSCRIPTION_REQUIRED` lock are computed on each request by `TenantSubscriptionService` and `SubscriptionEnforcementFilter`, not only by the scheduler. `/api/v1/tenant/billing` stays reachable while locked so the tenant can pay and restore access.
- Records: tenant offboarding, erasure and purge do not delete invoices and payment records (statutory retention to be confirmed by the CA).
- Platform role matrix: `/api/v1/platform/billing` read for OWNER/BILLING/AUDITOR and write for OWNER/BILLING; offline-payment entry, refunds and compliance sign-off POST require step-up. `/api/v1/platform/compliance/reviews` read for OWNER/COMPLIANCE/AUDITOR and sign-off POST for OWNER only.
- Frontend: `TenantBillingPage` at `/dashboard/settings/billing` with nav item "Billing & Invoices"; expanded `PlatformBillingPage` console (MRR from real paid ACTIVE subscriptions, overdue tenants, payments, invoices, offline entry with TDS, refunds, GST register export, reconcile, RBAC write gating); `PlatformCompliancePage` legal sign-off panel. Platform screens: payments, offline entry, invoices, refunds, overdue, GST register and MRR are all present.
- Tests: `BillingPricingTest` (8: tax, rounding, proration, IST and FY boundaries), `BillingIT` (9: concurrent numbering, duplicate/forged webhooks, amount tampering, cross-tenant access, lock/unlock, paid-once, role matrix, offline/refund, records kept after offboarding), `ComplianceReviewIT`, extended `PlatformRolesMatrixTest`, `SubscriptionEnforcementIT`, `BreachRegisterIT`, and upgrade tests at V140. Evidence: `tmp/billing-fix-tests*.log`, `tmp/billing-full-mvn3.log`.

### 12.3 Part B: PADM-018 evidence

- Official sources re-checked on 2026-12-28: CERT-In Directions No. 20(3)/2022-CERT-In dated 28 April 2022 (effective June 2022) require a 6-hour report and 180-day in-India log retention; DPDP Rules 2025 (G.S.R. 846(E), notified 13 November 2025, Rule 7 in force 13 May 2027) require notice to the Data Protection Board and Data Principal without delay and a detailed report within 72 hours. Citations and effective dates are recorded in `docs/LEGAL_REVIEW_PACK.md`.
- Breach clocks corrected: board notification default `0h` (detected time), detailed report default `3 days` (detected + 72h), clock source `OFFICIAL_SOURCES_VERIFIED_2026-12-28_PENDING_COUNSEL`. `BreachRegisterService.LEGAL_NOTICE`, `BreachNotificationProperties`, `application.yml` and `BreachRegisterIT` match.
- `docs/LEGAL_REVIEW_PACK.md`: each duty, how the app implements it with evidence, breach notice templates, retention periods, open questions for counsel, and a blank sign-off block. The pack is not a legal opinion and gives no sign-off.
- Owner-only sign-off record: V140 `polar_sys.compliance_review_signoffs` is append-only (audited trigger, no update/delete path), stores reviewer name, organisation, date, version reviewed, wording hash and uploaded signed document; API is multipart upload and document download with role and step-up checks; JSON never returns document content. A change to the reviewed wording or breach clocks changes the hash and returns the status to `pending_review`. `ComplianceReviewIT` covers this.

### 12.4 Gate results

All commands ran on branch `feat/frontend-design-overhaul` after `8a82c89`. Logs stay in git-ignored `tmp/`.

| Gate | Command | Result |
| --- | --- | --- |
| Backend full suite | `cd backend && mvn -B -ntp test` | **PASS** — 488 tests, 0 failures, 0 errors, 0 skipped, `BUILD SUCCESS` (32:06; log `tmp/billing-full-mvn3.log`). The first full run exposed two stale assumptions, now fixed: `HealthEndpointIT` expects 13 schemas with `polar_billing`, and `PersonalDataClassificationTest` classifies the eight new V139/V140 tables. |
| Clean migrations V1–V140 | fresh Testcontainers PostgreSQL 17 in the full suite and upgrade IT classes (`AuditActionUpgradeIT`, `V83UpgradeIT`, `DuplicateEmailUpgradeIT`, `EmptyUpgradeIT`) | **PASS** — every fresh database migrates to V140; the four upgrade tests reach V140. |
| Upgrade migrations V138 → V140 | disposable PostgreSQL 17 on port 55433 with rebuilt backend classes on 8081 | **PASS** — Flyway applied V139 and V140 on the existing V138 database in 0.53 s (`Successfully applied 2 migrations ... now at version v140`, log `tmp/padm-stack-backend-false.log`). |
| OpenAPI contract | `bash scripts/check-openapi-contract.sh` | **PASS** — exit 0; the snapshot changed in the same commit as `docs/API_DESIGN.md`. |
| Frontend full gate | `cd frontend && npx tsc -b && npm run lint && npm test && npm run build` | **PASS** — typecheck and build pass; lint 0 errors (2 warnings: impure `Date` in platform initial state and profile-fill effect in tenant billing); 97 test files, 407 tests, 0 failures. |
| Playwright + axe + layouts + keyboard | `npx playwright test` on the disposable stack (`PLAYWRIGHT_DISPOSABLE_STACK=true`, backend `APP_PLATFORM_MFA_REQUIRED=true`, backend 127.0.0.1:8081, Vite 127.0.0.1:5174, PostgreSQL 55433) | **PASS** — 48/48 tests (8.8 min; log `tmp/billing-full-pw.log`), including the new `billing-legal.spec.ts` (2/2, serial mode for shared single-use TOTP steps): tenant simulated signed payment flow, platform billing and compliance screens, axe with no serious/critical violations, no overflow at 360/768/1440 px, and keyboard access to billing write controls. |
| New screens visual check | automated overflow check at 360/768/1440 px and keyboard checks in `billing-legal.spec.ts` | **PASS (automated)** — manual visual review of the new screens at 360/768/1440 px remains an Owner/reviewer action. |
| Head docs / migration guard | `MigrationHeadDocsTest` and documentation updates | **PASS** — part of the full suite; docs now cite V1–V140 as the current head. |

### 12.5 Unverified items and owner actions

Unverified for PADM-025 (why it is `PARTIAL`, not `DONE`):

- Real Razorpay test-mode payment — **NOT VERIFIED**: no TEST keys were present; the signed simulated flow was tested instead.
- CA confirmations — not present: GST rate (default 18%), SAC code, supplier legal name, address, state, GSTIN, invoice prefix and record-retention period are settings to be confirmed by a CA.
- Auto-debit / e-mandate — not built (Owner decision: prepaid only).
- E-invoicing / IRN — not built (Owner decision: CA to confirm whether turnover requires it).
- Manual visual review of the two new screens at 360/768/1440 px — automated checks passed; a human review is still open.

Owner actions:

1. Ask the CA to confirm the GST rate, SAC code, supplier legal name, address, state, GSTIN, invoice prefix and invoice/payment retention period. Enter them in Platform Settings. Set `billing.settings_confirmed=true` only after that confirmation; live payments stay disabled until then.
2. To verify the real gateway path, set Razorpay TEST keys in backend environment variables only (never commit or log them), confirm the supplier settings, and run one Razorpay test-mode payment. Until then, mark Razorpay test-mode payment **NOT VERIFIED**.
3. Have counsel review `docs/LEGAL_REVIEW_PACK.md`; then an Owner records the real signed review in Compliance with reviewer name, organisation, date, reviewed version and the uploaded signed document. PADM-018 stays `BLOCKED` until that record exists. Any later change to the reviewed wording or breach clocks returns it to `pending_review`.
4. Decide e-invoicing after CA turnover advice, and decide later whether to add auto-debit/e-mandate.
5. Manually view `/dashboard/settings/billing`, `/dashboard/platform/billing` and `/dashboard/platform/compliance` at 360, 768 and 1440 px with keyboard navigation.

## 13. Billing security and test mode

Date: 2026-12-28. Branch `feat/frontend-design-overhaul`, from a clean tree at `5ebeede`; no push, merge or rebase. Work commits: `b114582` (simulation blocker), `d34437d` (test mode and V141), `d362ac4` and `206b7a8` (env loading and billing screen), `7d90962` (webhook events), `f337fba` and `7e20444` (CSP), `0fe1b8f` (cloudflared runbook), `b12d7b2` (lint warnings and README checklist line) and `1401583` (upgrade tests at V141). This report is a separate commit. Logs stay in git-ignored `tmp/`.

### 13.1 Status

| Finding | Status | Reason |
| --- | --- | --- |
| PADM-025 | PARTIAL | Billing security, Razorpay test mode, webhook filtering, CSP, env-key loading, tests and gates pass. Real Razorpay test-mode payment and real webhook delivery are **NOT VERIFIED** because no Razorpay keys were present in any env file. CA confirmations are absent. E-invoicing/IRN and auto-debit are not built. Live keys stay refused. |
| PADM-018 | BLOCKED | No real Owner/counsel signed legal review is recorded in Compliance. |

### 13.2 Task evidence

1. **Simulation blocker.** `BillingSimulationDisabledIT` first failed before the fix: `/orders/{id}/simulate` returned `200 OK`, expected `403 FORBIDDEN` (`tmp/task1-failing-test.log`). `BillingProperties` now defaults simulation off and has no default simulated secret. Simulation requires `BILLING_SIMULATION_ENABLED=true` and a non-blank `BILLING_SIMULATED_SECRET`; `StartupConfigValidator` refuses simulation under `prod`. `/simulate` and simulated `/verify` return `403 SIMULATION_DISABLED` unless enabled. With no gateway, gateway mode is `NONE` and the screen offers offline bank transfer only. Existing SIMULATED paid orders were reported read-only from the persistent dev database `polar-hrms-postgres` and nothing was deleted: 1 PAID order (`65b601a7-f12e-4ec9-a764-4cff2ccbe502`, tenant `cb6e1a61-65c1-4768-8dbf-5c7efb382f8a`, `STARTER`/`MONTHLY`, 140229 paise, 2026-12-28 12:18:08 UTC) and 1 SIMULATED captured payment.
2. **Razorpay test mode.** V141 adds `test_mode` to billing orders, invoices, credit notes and subscriptions, plus TEST document sequences and titles (`TEST Invoice`, `TEST Tax Invoice`) without changing existing CHECK values. `rzp_test_` keys enable Checkout without `billing.settings_confirmed` or CA/supplier details. Orders, payments and documents are marked TEST; test invoices and credit notes use TEST serials and stay out of real invoice sequences, MRR and the GST register. The `prod` profile refuses test keys and simulation; `rzp_live_` and other non-test keys are refused. `BillingTestModeIT` covers checkout/verify activation, TEST marking, refund credit note, MRR/GST exclusion and reconciliation without a webhook; `StartupConfigValidatorTest` covers the startup rules.
3. **Configuration.** `backend/.env.example` contains `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `BILLING_SIMULATION_ENABLED=false` and the commented simulated-secret placeholder; the root `.env.example` now holds the shared backend/database settings (§17). The start scripts load root `.env` and `backend/.env` into the backend process; key status is logged by name only, never by value. `LocalEnvLoader` loads optional root `.env` and `backend/.env` at application startup (precedence: process environment, then `backend/.env`, then root `.env`) so direct runs work without overriding existing environment variables, and automated tests never read local `.env` files (`LocalEnvLoaderTest`). §16 was superseded by §17, which restored root `.env`. The tenant billing screen says clearly when gateway keys are missing and hides the pay button for offline-only mode (`TenantBillingPage.test.tsx`).
4. **Webhook.** `POST /api/v1/billing/webhooks/razorpay` requires no login and verifies HMAC-SHA256 over the raw request body before JSON parsing. The handler processes `order.paid` and `payment.captured` (activate once; duplicate event IDs return `DUPLICATE`; late captures are ignored), `payment.failed` (failure audit only; a stale failure after payment is ignored because PAID is checked first), and records all other events as ignored. Checkout verification (`/orders/{id}/verify`) and reconciliation both activate without a webhook; `BillingTestModeIT` and `BillingIT` cover these paths.
5. **CSP.** The production API CSP keeps `default-src 'self'`, `frame-ancestors 'none'` and `object-src 'none'` while allowing `checkout.razorpay.com` scripts, the `api.razorpay.com` frame, `api.razorpay.com`/`lumberjack.razorpay.com` connections, `*.razorpay.com` images and Google Fonts (`SecurityHeadersIT`). The Vite production build injects the same meta CSP into `dist/index.html` (dev keeps HMR unrestricted). The tenant billing frontend test opens mocked Razorpay Checkout and verifies the payment to show the TEST invoice.
6. **Runbook.** `docs/OPERATIONS.md` has a Windows PowerShell cloudflared walkthrough with the quick-tunnel command, webhook URL path `https://<random>.trycloudflare.com/api/v1/billing/webhooks/razorpay`, the three subscribed events, and a warning to stop the tunnel with Ctrl+C and close the window.
7. **Lint and checklist.** `npm run lint` reports 0 warnings and 0 errors; the profile form now uses a keyed child instead of an effect and the platform offline-payment default date is computed at module scope. `RELEASE_CHECKLIST.md` now describes the actual README differences (owner-decision scope amendments, disposable-stack Playwright instructions and documentation links).
8. **Real Razorpay check.** No `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET` or `RAZORPAY_WEBHOOK_SECRET` value is present in `.env`, `backend/.env` or `frontend/.env`. Real Razorpay test-mode success, failure, duplicate webhook and reconcile are **NOT VERIFIED**. Real webhook delivery is **NOT VERIFIED** because no public URL or tunnel was used. Local stub coverage passes (`BillingTestModeIT`).

### 13.3 Gate results

All commands ran on the final code state (`1401583`, plus this report-only commit).

| Gate | Command | Result |
| --- | --- | --- |
| Backend full suite | `cd backend && mvn -B -ntp test` | **PASS** — 499 tests, 0 failures, 0 errors, 0 skipped, `BUILD SUCCESS` (30:54; log `tmp/gate-mvn-test2.log`). The first full run failed 4 stale upgrade assertions expecting V140; fixed in `1401583`; focused upgrade tests passed (`tmp/gate-upgrade-tests.log`). |
| OpenAPI contract | `bash scripts/check-openapi-contract.sh` | **PASS** — exit 0, "OpenAPI snapshot matches the committed contract." (`tmp/gate-openapi.log`). |
| Frontend gate | `cd frontend && npx tsc -b && npm run lint && npm test && npm run build` | **PASS** — 97 test files, 409 tests, 0 failures; lint 0 warnings, 0 errors; `dist/assets/index-*.js` 149.40 kB (36.41 kB gzip) (`tmp/gate-fe-tsc.log`, `tmp/gate-fe-lint.log`, `tmp/gate-fe-test.log`, `tmp/gate-fe-build.log`). |
| Clean migrations V1–V141 | fresh disposable PostgreSQL 17 on `127.0.0.1:55434` with the rebuilt jar | **PASS** — 143 migrations applied, now at V141; `/api/v1/health` returned `{"status":"UP","disposable":"true"}` (`tmp/gate-stack-backend2.log`). |
| Upgrade migrations V140 → V141 | fresh disposable PostgreSQL 17 on `127.0.0.1:55435` migrated to V140, then latest jar | **PASS** — Flyway applied 142 migrations to V140, then V141 in 0.027 s (`tmp/gate-upgrade-v140.log`, `tmp/gate-upgrade-v141.log`). |
| Playwright + axe + layouts + keyboard | `npx playwright test` on disposable stack: backend `127.0.0.1:8082`, Vite `127.0.0.1:5175`, PostgreSQL `127.0.0.1:55434`, `BILLING_SIMULATION_ENABLED=true` for the existing billing spec | **PASS** — 48/48 tests (7.5 min; log `tmp/gate-playwright.log`), including the tenant simulated billing flow, platform billing/compliance checks and axe/layout checks. |
| Migration head guard | `MigrationHeadDocsTest`, `MigrationConstraintGuardTest` | **PASS** — part of the full suite. |

### 13.4 Manual test steps (Owner)

1. Put Razorpay TEST credentials in the untracked `backend/.env` only: `RAZORPAY_KEY_ID` (`rzp_test_...`), `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`. Keep `BILLING_SIMULATION_ENABLED=false`. Do not commit, print or log the values.
2. Restart the backend with the local launcher. Confirm `/dashboard/settings/billing` shows the Razorpay test-mode message and the backend log reports keys present without values.
3. Register a test tenant, complete the billing profile, choose a paid plan and open Razorpay Checkout with a Razorpay test card. Test a successful payment, a failed payment and a duplicate webhook. Confirm success activates the plan and shows a TEST invoice, while failure leaves the order pending and reconciliation can activate a captured order.
4. For webhook testing on Windows PowerShell, run `cloudflared tunnel --url http://localhost:8080` (assuming the backend is on 8080). Register `https://<random>.trycloudflare.com/api/v1/billing/webhooks/razorpay` in the Razorpay test dashboard with the same webhook secret and subscribe to `order.paid`, `payment.captured` and `payment.failed`. Press Ctrl+C and close the tunnel window when finished.
5. For local-only simulation, set `BILLING_SIMULATION_ENABLED=true` and a strong untracked `BILLING_SIMULATED_SECRET`; never use simulation under `prod`.

### 13.5 Unverified items and owner actions

- Real Razorpay test-mode success, failure, duplicate webhook and reconcile — **NOT VERIFIED** (no TEST keys present).
- Real webhook delivery — **NOT VERIFIED** (no public URL; cloudflared tunnel not run).
- PADM-018 stays **BLOCKED** until a real signed counsel review is recorded in Platform → Compliance.
- PADM-025 stays **PARTIAL**: CA confirmations for GST rate, SAC code, supplier details, invoice prefix and retention are absent; e-invoicing/IRN and auto-debit are not built; live `rzp_live_` keys remain refused by design; manual visual review of the billing screens remains an Owner action.

Owner actions: add the Razorpay TEST keys and run the manual steps above; record real test-mode evidence before claiming real gateway verification; get CA confirmations; record the real signed legal review (PADM-018); decide e-invoicing and auto-debit later; and review the billing screens visually at 360/768/1440 px.
## 14. Environment configuration

This section records the environment-template rebuild, startup hardening and
verification for the Freebuff task on branch `feat/frontend-design-overhaul`.
It supersedes the "NOT VERIFIED" test-mode statements in §13.2 item 8 and
§13.5; real Razorpay dashboard webhook delivery remains not verified.
No real `.env` file was edited, and no secret value is printed, logged or
committed here. Work commits: `6cf6493` (templates and CSV ignore), `1130692`
(startup validation), `7f6d581` (launcher password-match check), `3fc7157`
(template guard test), `92b03c6` (deployment, operations and release docs),
plus this report-only commit.

### 14.1 Status and scope

| Item | Status | Notes |
| --- | --- | --- |
| Backend template (`backend/.env.example`) | **DONE** | 64 variables in 12 groups. Required entries are active and empty or use a `change-me` placeholder; optional entries are commented with their real default. Every template variable has a consumer; `EnvironmentTemplateGuardTest` fails on drift. |
| Database and backup template (`database/.env.example`) | **DONE** | Database-only and backup settings (`PGHOST`, `PGPORT`, `PGDATABASE`, `BACKUP_DIR`, `RESTORE_STORAGE_DIR`); shared values live in root `.env`, and `PGPASSWORD`/`PGUSER` are derived (§17). |
| Frontend template (`frontend/.env.example`) | **DONE** | One variable, `VITE_API_BASE_URL`. No non-`VITE_` variable is allowed. |
| Root template (`.env.example`) | **DONE** | Lists exactly the shared backend/database variables: `DB_USERNAME`, `DB_PASSWORD`, `APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD`, `APP_STORAGE_ROOT` (§17). |
| Startup fail-fast and prod placeholder refusal | **DONE** | Missing required values fail with variable names only. `prod` refuses placeholders for `JWT_SECRET`, `DB_PASSWORD`, `APP_DB_RUNTIME_PASSWORD`, `APP_PLATFORM_ADMIN_PASSWORD`, `MAIL_PASSWORD` and `APP_ENCRYPTION_MASTER_KEY` (including the committed dev-only local key). Encryption errors name `APP_ENCRYPTION_MASTER_KEY`. |
| Launcher match checks | **DONE** | `scripts/polar-hrms-start.sh` and `.ps1` fail with the variable name only when a shared variable has conflicting values across root, backend or database env files, and require shared settings in root `.env` (§17). |
| Guard automation | **DONE** | `EnvironmentTemplateGuardTest` runs in `mvn test`. It checks missing and unused variables, duplicate entries, frontend `VITE_` naming, real-looking secret patterns and root-template scope. `StartupConfigValidatorTest` covers missing/short JWT messages, prod placeholder refusal and dev allowance. |
| Docs | **DONE** | `docs/DEPLOYMENT.md`, `docs/OPERATIONS.md` and `RELEASE_CHECKLIST.md` match the templates, match rules, prod refusal and Razorpay status. |
| Fresh-template setup | **DONE** | `tmp/fresh-template-check.sh` passed all 5 checks from copied templates. |
| Razorpay real test-key checks | **DONE for test mode** | Success, failure and reconciliation passed with real TEST keys. Real dashboard webhook delivery is **NOT VERIFIED**. |
| PADM-018 | **BLOCKED** | Real signed counsel review is still not recorded in Platform → Compliance. |
| PADM-025 | **PARTIAL** | Test-mode evidence is now recorded below; CA confirmations, e-invoicing/IRN, auto-debit and visual review remain open. |

### 14.2 Environment variable inventory

Rules that apply across groups:

- `dev` is the default profile when `SPRING_PROFILES_ACTIVE` is unset. `prod`
  hardening, secure cookies and SMTP activation depend on the literal active
  profile `prod`; do not enable TLS or the secure refresh cookie under another
  profile (startup refuses that combination).
- Automated tests and disposable stacks use disposable databases and
  throwaway credentials only. The test harness variables in 14.2.3 are not in
  production templates and must not be set in production.
- A placeholder means a documented placeholder such as `change-me`,
  `change-me-...`, `replace-me`, `<...>`, `your_secure...`, `password`,
  `secret`, `ci-only...`, any value containing `placeholder`, or the committed
  dev local AES key. Startup errors list variable names only.

#### 14.2.1 Backend runtime (`backend/.env.example`, 64 variables)

| Variable | Consumer / effect | Required? | Default | Dev / test / prod rule |
| --- | --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | Launcher and Spring profile | Optional | `dev` | `prod` must be set explicitly for production hardening. |
| `CORS_ALLOWED_ORIGINS` | Backend CORS filter | Optional | `http://localhost:5173` | Set the deployed frontend origin(s) in prod. |
| `FRONTEND_BASE_URL` | Email links and auth redirects | Optional | `http://localhost:5173` | Set the public frontend origin in prod. |
| `DISPOSABLE_STACK` | Disposable-stack guard and health detail | Optional | `false` | Disposable tests only; never enable on a persistent stack. |
| `OFFBOARDING_PURGE_ENABLED` | Tenant offboarding purge | Optional | `false` | Keep `false` until legal and backup checks are approved. |
| `EMPLOYEE_JOINING_LOOKAHEAD_DAYS` | Employee date-of-joining validation | Optional | `30` | Set the tenant policy in prod. |
| `SHIFT_AUTO_CLOSE_PREVIOUS_ON_REASSIGN` | Shift reassignment | Optional | `true` | Leave default unless policy requires otherwise. |
| `LEAVE_MAX_REQUEST_DAYS` | Leave request validation | Optional | `30` | Set policy in prod. |
| `LEAVE_MAX_LOOKBACK_DAYS` | Leave request validation | Optional | `90` | Set policy in prod. |
| `LEAVE_ALLOW_SELF_APPROVAL` | Leave approval guard | Optional | `false` | Keep `false` in prod unless approved. |
| `DB_URL` | Flyway, JPA and Hikari | **Required** | none | Must point to PostgreSQL 17 in all profiles. |
| `DB_USERNAME` | Owner/migration database role | **Required** | none | Must differ from the runtime role. |
| `DB_PASSWORD` | Owner/migration database password | **Required** | none | Must equal `DB_PASSWORD` in `database/.env`; prod placeholder refused. |
| `APP_DB_RUNTIME_USERNAME` | Restricted application database role | **Required** | none | Must differ from `DB_USERNAME` (RLS). |
| `APP_DB_RUNTIME_PASSWORD` | Runtime database password | **Required** | none | Must equal `APP_DB_RUNTIME_PASSWORD` in `database/.env`; prod placeholder refused. |
| `JWT_SECRET` | HS256 token signing | **Required** | none | At least 32 bytes; prod placeholder refused. |
| `APP_ENCRYPTION_MASTER_KEY` | AES-256 encryption for stored secrets | Required outside `dev` | Committed dev-only local key in `application-dev.yml` | Set a real base64 32-byte key in test/staging/prod; prod refuses empty, placeholder and the dev key. |
| `EMAIL_VERIFICATION_REQUIRED` | Registration email verification | Optional | `false` in dev, `true` in prod | Prod forces `true`; `false` is refused in prod. |
| `APP_PLATFORM_ADMIN_EMAIL` | Seeded platform administrator email | Optional | `platform.admin@polar.local` | Set the real operator address in prod. |
| `APP_PLATFORM_ADMIN_PASSWORD` | Platform administrator bootstrap/login | Required for platform login | none | Strong value; prod placeholder refused. Never commit it. |
| `APP_PLATFORM_ADMIN_FORCE_SYNC` | One-restart break-glass admin re-sync | Optional | `false` | Keep `false` except during a deliberate recovery. |
| `APP_PLATFORM_MFA_REQUIRED` | Platform-operator MFA enrolment | Optional | `true` | Dev/test may set `false`; keep `true` in prod. |
| `EMAIL_PROVIDER` | Email sender selection | Optional | `logging` (dev) | Prod profile forces `smtp`; `logging` is local/test only. |
| `MAIL_FROM` | SMTP sender address | **Required in prod** | none | Set a real sender in prod. |
| `MAIL_HOST` | SMTP server host | **Required in prod** | none | Set a real SMTP host in prod. |
| `MAIL_PORT` | SMTP server port | **Required in prod** | `587` | Default `587` is valid once real mail values are set. |
| `MAIL_USERNAME` | SMTP user name | **Required in prod** | none | Set a real SMTP user in prod. |
| `MAIL_PASSWORD` | SMTP password | **Required in prod** | none | Strong value; prod placeholder refused. Never commit it. |
| `APP_STORAGE_ROOT` | Stored-file root | **Required in prod** | Temp directory in non-prod | Prod requires a persistent path outside the system temp directory. Must match `database/.env`. |
| `APP_STORAGE_MAX_BYTES` | Maximum upload size in bytes | Optional | `5242880` (5 MB) | Set per policy. |
| `AUDIT_RETENTION_DAYS` | Tenant audit retention purge | Optional | `365` | `0` disables purge; set per retention policy in prod. |
| `DATA_RETENTION_DRY_RUN` | Destructive data-retention mode | Optional | `true` | Set `false` only after review. |
| `DATA_RETENTION_BATCH_SIZE` | Data-retention batch size | Optional | `500` | Tune with database capacity. |
| `BREACH_BOARD_NOTIFICATION_HOURS` | Board breach deadline | Optional | `0` (without delay) | Set per legal policy. |
| `BREACH_DETAILED_REPORT_DAYS` | Detailed breach report deadline | Optional | `3` | Set per legal policy. |
| `BREACH_CERT_IN_HOURS` | CERT-In breach deadline | Optional | `6` | Set per legal policy. |
| `BREACH_DPDP_DETAILED_HOURS` | DPDP detailed breach deadline | Optional | `72` | Set per legal policy. |
| `SCHEDULER_ENABLED` | Background scheduled jobs | Optional | `false` | Enable in prod only after backup and restore checks. |
| `SCHEDULER_AUTO_ABSENT_CRON` | Auto-absent job | Optional | `0 15 2 * * *` | Valid cron required when scheduler runs. |
| `SCHEDULER_LEAVE_ACCRUAL_CRON` | Monthly leave accrual | Optional | `0 30 2 1 * *` | Same. |
| `SCHEDULER_RETENTION_CRON` | Audit-retention purge | Optional | `0 0 3 * * *` | Same. |
| `SCHEDULER_DATA_RETENTION_CRON` | Data-retention processing | Optional | `0 30 3 * * *` | Same. |
| `SCHEDULER_BREACH_REMINDER_CRON` | Breach deadline reminders | Optional | `0 0 8 * * *` | Same. |
| `SCHEDULER_DOCUMENT_EXPIRY_CRON` | Document expiry alerts | Optional | `0 0 7 * * *` | Same. |
| `SCHEDULER_LEAVE_ESCALATION_CRON` | Leave escalation scan | Optional | `0 */30 * * * *` | Same. |
| `SCHEDULER_LEAVE_CARRY_FORWARD_CRON` | Annual leave carry-forward | Optional | `0 45 2 1 1 *` | Same. |
| `SCHEDULER_OVERTIME_CALCULATION_CRON` | Overtime calculation | Optional | `0 10 1 * * *` | Same. |
| `SCHEDULER_MISSING_PUNCH_DETECTION_CRON` | Missing-punch detection | Optional | `0 5 1 * * *` | Same. |
| `SCHEDULER_SUBSCRIPTION_TRIAL_REMINDER_CRON` | Subscription trial reminders | Optional | `0 0 9 * * *` | Same. |
| `RATE_LIMIT_ENABLED` | Per-IP fixed-window rate limits | Optional | `true` | Disable only for automated tests. |
| `RATE_LIMIT_TRUSTED_PROXIES` | Trusted proxy IPs for `X-Forwarded-For` | Optional | empty (socket peer) | Set only to known proxy addresses. |
| `MANAGEMENT_PORT` | Prod management listener port | Optional | `9090` | Loopback metrics/health port in prod. |
| `MANAGEMENT_ADDRESS` | Management bind address | Optional | `127.0.0.1` | Keep loopback unless an authenticated scrape path exists. |
| `TLS_ENABLED` | Spring TLS termination | Optional | `false` | `true` only under `prod`; keep `false` behind a TLS reverse proxy. |
| `TLS_CERT_PATH` | TLS certificate path | Required when `TLS_ENABLED=true` | empty | Set only when Spring terminates TLS. |
| `TLS_KEY_PATH` | TLS private-key path | Required when `TLS_ENABLED=true` | empty | Set only when Spring terminates TLS. |
| `RAZORPAY_KEY_ID` | Razorpay test-mode key id | Optional | empty | Only `rzp_test_...`; test keys and real-looking keys are refused in prod; live keys refused everywhere. |
| `RAZORPAY_KEY_SECRET` | Razorpay test-mode key secret | Optional | empty | Required with a key id; never commit, log or print it. |
| `RAZORPAY_WEBHOOK_SECRET` | Razorpay webhook HMAC secret | Optional | empty | Webhooks are rejected until set; never commit or log it. |
| `RAZORPAY_API_BASE` | Razorpay API base URL | Optional | `https://api.razorpay.com/v1` | Keep the production/test gateway URL unless a deliberate test stub is used. |
| `BILLING_SIMULATION_ENABLED` | Offline simulated billing | Optional | `false` | Refused in prod; disposable tests only. |
| `BILLING_SIMULATED_SECRET` | Required when simulation is enabled | Required with simulation | empty (no default) | Strong untracked value for disposable tests only. |
| `DEMO_SEED_ENABLED` | Demo tenant seeding | Optional | `false` | Prod forces `false`; launcher enables it only for non-prod convenience. |
| `DEMO_ADMIN_PASSWORD` | Demo tenant admin password | Required when demo seeding runs | empty | Never use a known value in prod; launcher warns when missing. |

#### 14.2.2 Database and backup tooling (`database/.env.example`, 10 variables)

| Variable | Consumer | Required? | Default | Rule |
| --- | --- | --- | --- | --- |
| `DB_PASSWORD` | Docker Compose PostgreSQL, launcher | **Required** (template and Compose) | none | Must equal `DB_PASSWORD` in `backend/.env`; launcher fails on mismatch; prod placeholder refused in backend. |
| `APP_DB_RUNTIME_PASSWORD` | Launcher and Flyway runtime-role setup | **Required** (template) | none | Must equal `APP_DB_RUNTIME_PASSWORD` in `backend/.env`; launcher fails on mismatch. |
| `PGPASSWORD` | `database/backup.sh`, `database/restore.sh` | **Required for backup/restore** | none | Must equal `DB_PASSWORD`, or use `~/.pgpass`. Never commit it. |
| `PGHOST` | Backup/restore | Optional | `localhost` | Set for a remote or non-default host. |
| `PGPORT` | Backup/restore | Optional | `5432` | Must match the actual database port. |
| `PGDATABASE` | Backup/restore | Optional | `polar_hrms` (`restore.sh` defaults target to `polar_hrms_restore`) | Set for a non-default database name. |
| `PGUSER` | Backup/restore | Optional | `polar_app` | Must equal `DB_USERNAME` in `backend/.env`. |
| `APP_STORAGE_ROOT` | `database/backup.sh` stored-file archive | **Required for backup** | none | Must equal `APP_STORAGE_ROOT` in `backend/.env`. |
| `BACKUP_DIR` | `database/backup.sh` output directory | Optional | `./backups` | Relative paths resolve from the current directory. |
| `RESTORE_STORAGE_DIR` | `database/restore.sh` restore target | Optional | `./restored-storage` | Empty target directory required at restore time. |

#### 14.2.3 Frontend bundle and test harness

| Variable | Consumer | Required? | Default | Rule |
| --- | --- | --- | --- | --- |
| `VITE_API_BASE_URL` | Frontend API client / Vite build | **Required for a deployed build** (template) | `http://localhost:8080/api/v1` in the template | Public browser value only. Never put a secret in `VITE_` variables. |
| `PLAYWRIGHT_START_WEB_SERVER` | Playwright config | Optional test harness | `true` | Set `false` when the gate already runs Vite. |
| `PLAYWRIGHT_APP_BASE_URL` | Playwright config | Optional test harness | `http://127.0.0.1:5175` | Disposable stack only. |
| `PLAYWRIGHT_API_BASE_URL` | Playwright API helpers | Optional test harness | `http://127.0.0.1:8082/api/v1` | Disposable stack only. |
| `PLAYWRIGHT_DISPOSABLE_STACK` | Playwright safety guard | Optional test harness | unset/`false` | Must be `true` for disposable E2E runs. |
| `PLAYWRIGHT_DEMO_ADMIN_EMAIL` | Playwright demo tenant login | Optional test harness | seeded demo admin email | Disposable stack only. |
| `PLAYWRIGHT_PLATFORM_MFA_REQUIRED` | Playwright MFA helper | Optional test harness | unset | Mirrors the test stack setting. |
| `APP_PLATFORM_ADMIN_EMAIL` | Playwright platform login helper | Optional test harness | `platform.admin@polar.local` | Must match the test backend value. |
| `APP_PLATFORM_ADMIN_PASSWORD` | Playwright platform login helper | Optional test harness | none | Must match the test backend value; never commit a real one. |
| `APP_PLATFORM_ADMIN_MFA_SECRET` | Playwright MFA cache override | Optional test harness | local cache file | Test-only; do not store in a template. |
| `DEMO_ADMIN_PASSWORD` | Playwright demo tenant login | Optional test harness | none | Must match the disposable backend value. |
| `CI` | Playwright and frontend tooling | Optional test harness | unset | CI runs set `true`. |
| `BASE_URL` | Playwright/audit helper | Optional test harness | Playwright base URL | Disposable stack only. |
| `SCREENSHOT_STATE` | Playwright screenshot helper | Optional test harness | unset | Capture-only helper. |
| `AUDIT_EMAIL`, `AUDIT_PASSWORD` | Playwright audit helper | Optional test harness | unset | Disposable stack only; never commit real credentials. |

#### 14.2.4 Launchers, CI and root `.env`

| Variable | Consumer | Rule |
| --- | --- | --- |
| `DB_PASSWORD`, `APP_DB_RUNTIME_PASSWORD`, `APP_DB_RUNTIME_USERNAME`, `DB_URL`, `DB_USERNAME`, `JWT_SECRET`, `APP_PLATFORM_ADMIN_EMAIL`, `APP_PLATFORM_ADMIN_PASSWORD`, `DEMO_ADMIN_PASSWORD`, `DEMO_SEED_ENABLED`, `CORS_ALLOWED_ORIGINS`, `SPRING_PROFILES_ACTIVE`, `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `BILLING_SIMULATION_ENABLED` | `scripts/polar-hrms-start.sh` and `.ps1` | Launchers load `backend/.env`, `database/.env` and `frontend/.env`; they check required values, both password matches, prod placeholder refusal via backend startup, and log billing key status by name only. |
| Root `.env` (§17) | Backend and database shared settings | Holds `DB_USERNAME`, `DB_PASSWORD`, `APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD` and `APP_STORAGE_ROOT` only. Loaded as the fallback after the module file; launchers let file values replace stale process environment values. Conflicting shared values fail with the variable name only. |
| `SPRING_PROFILES_ACTIVE`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD`, `JWT_SECRET`, `APP_PLATFORM_ADMIN_EMAIL`, `APP_PLATFORM_ADMIN_PASSWORD`, `APP_STORAGE_ROOT`, `EMAIL_VERIFICATION_REQUIRED`, `DEMO_SEED_ENABLED`, `DEMO_ADMIN_PASSWORD`, `RATE_LIMIT_ENABLED`, `CI` | `.github/workflows/ci.yml` and `e2e.yml` | CI uses `dev` profile and `ci-only...` placeholders only; CI placeholders are refused by the new prod check. |
| `OPENAPI_BASE_REF`, `OPENAPI_PUSH_BEFORE`, `GIT_CONFIG_GLOBAL`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | CI and `scripts/check-openapi-contract.sh` | CI/helper metadata only; not application runtime settings. `scripts/check-openapi-contract.sh` also uses dev defaults for `SPRING_PROFILES_ACTIVE`, `JWT_SECRET` and `APP_PLATFORM_ADMIN_PASSWORD` when not set. |

### 14.3 Real `.env` file report (variable names only)

No real `.env` file was changed. These are the current findings by variable
name; no values are recorded.

| File | Variables present | Missing or should change |
| --- | --- | --- |
| Root `.env` (restored in §17) | `DB_USERNAME`, `DB_PASSWORD`, `APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD`, `APP_STORAGE_ROOT` | Shared settings now live only here. `backend/.env` and `database/.env` no longer copy them; `PGPASSWORD`/`PGUSER` are derived. |
| `backend/.env` | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD`, `CORS_ALLOWED_ORIGINS`, `SPRING_PROFILES_ACTIVE`, `JWT_SECRET`, `RATE_LIMIT_ENABLED`, `APP_PLATFORM_ADMIN_PASSWORD`, `APP_PLATFORM_ADMIN_EMAIL`, `DEMO_ADMIN_PASSWORD`, `DEMO_SEED_ENABLED`, `RAZORPAY_KEY_ID` (test key confirmed), `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` (empty), `BILLING_SIMULATION_ENABLED` | For production, add real `APP_ENCRYPTION_MASTER_KEY`, `APP_STORAGE_ROOT`, `MAIL_FROM`, `MAIL_HOST`, `MAIL_USERNAME` and `MAIL_PASSWORD`. Set `RAZORPAY_WEBHOOK_SECRET` before real webhook delivery. The six required startup variables are present; dev defaults cover encryption, storage and logging mail. Optional retention, scheduler, management and TLS variables are not set; defaults apply. |
| `database/.env` | `DB_PASSWORD` | Add `APP_DB_RUNTIME_PASSWORD` (must match `backend/.env`), `PGPASSWORD` (must equal `DB_PASSWORD`) and `APP_STORAGE_ROOT` (must match `backend/.env`) for backup/restore. `DB_PASSWORD` must match `backend/.env`; the launcher checks both password pairs. Optional `PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER`, `BACKUP_DIR` and `RESTORE_STORAGE_DIR` use defaults. |
| `frontend/.env` | `VITE_API_BASE_URL` | No missing or changed variable. Keep secrets out of this file. |

### 14.4 Verification evidence

#### 14.4.1 Fresh setup from templates

`bash tmp/fresh-template-check.sh` copied the templates into
`tmp/fresh-env` (it never edits a real `.env`), filled placeholders, and
passed all 5 checks (`tmp/env-fresh-check.log`):

1. Copied templates fill and match rules hold.
2. Database template drives Docker Compose interpolation.
3. Disposable PostgreSQL starts from filled template credentials.
4. Fresh backend is healthy after Flyway migration, and no secret value is
   present in the backend log.
5. `database/backup.sh` works with the copied database template.

#### 14.4.2 Razorpay test-key checks (disposable stack, real TEST keys)

The real `RAZORPAY_KEY_ID` and `RAZORPAY_KEY_SECRET` values from the untracked
`backend/.env` were loaded into the disposable backend process only. No key or
secret value appears in any log. A throwaway, process-only
`RAZORPAY_WEBHOOK_SECRET` was used for local signed webhook checks; the real
`backend/.env` webhook secret is empty.

| Check | Result | Evidence |
| --- | --- | --- |
| Gateway probe, config and real order with TEST keys | **PASS** — HTTP 200 probe, config `RAZORPAY`/testMode `true`/settingsConfirmed `false`, order HTTP 201 `PENDING`, `testMode=true`, no secret in log. | `tmp/rzp-real-check.log` |
| Real Checkout success | **PASS** — test card success; plan `ACTIVE`, `TEST Invoice TEST262700000001`, payment `CAPTURED`/`RAZORPAY`, `testMode=true`. | `tmp/rzp-checkout-success.log` |
| Real Checkout failure | **PASS** — test failure card; order stays `PENDING`, 0 invoices and 0 payments; failure screen captured. | `tmp/rzp-checkout-failure.log`, `tmp/rzp-checkout-failure.png` |
| Reconcile after aborted local verify | **PASS** — Checkout success with `/orders/*/verify` aborted left 0 local invoices; platform `POST /platform/billing/reconcile` checked 1, activated 1, failed 0; `TEST Invoice TEST262700000002`, payment `CAPTURED`/`RAZORPAY`. | `tmp/rzp-reconcile.log` |
| Signed local webhook events | **PASS** — `payment.failed` returned `IGNORED` then `DUPLICATE` and the order stayed `PENDING`; `order.paid` returned `PROCESSED` then `DUPLICATE` and activated the order; paid-order `payment.captured` returned `IGNORED` then `DUPLICATE`; bad signature returned HTTP 400 `INVALID_SIGNATURE`; 4 webhook rows recorded. | `tmp/rzp-webhook-check.log` |
| Real Razorpay dashboard webhook delivery through a public tunnel | **NOT VERIFIED** — no public tunnel or dashboard registration was used; no real webhook secret is in `backend/.env`. | — |

#### 14.4.3 Gate results

All gates ran on the final code state (`92b03c6`, before this report-only
commit).

| Gate | Command | Result |
| --- | --- | --- |
| Backend full suite | `cd backend && mvn -B -ntp test` | **PASS** — 509 tests, 0 failures, 0 errors, 0 skipped, `BUILD SUCCESS` (38:48; log `tmp/env-gate-mvn-test.log`). Includes `EnvironmentTemplateGuardTest`, `StartupConfigValidatorTest` and `LocalEnvLoaderTest`. |
| Frontend typecheck | `cd frontend && npx tsc -b` | **PASS** — exit 0 (`tmp/env-gate-tsc.log`). |
| Frontend lint | `cd frontend && npm run lint` | **PASS** — 0 warnings, 0 errors (`tmp/env-gate-lint.log`). |
| Frontend unit tests | `cd frontend && npm test` | **PASS** — 97 files, 409 tests (`tmp/env-gate-vitest.log`). |
| Frontend build | `cd frontend && npm run build` | **PASS** — exit 0; `dist/assets/index-*.js` 149.40 kB (36.41 kB gzip) (`tmp/env-gate-build.log`). |
| OpenAPI contract | `bash scripts/check-openapi-contract.sh` | **PASS** — snapshot matches (`tmp/env-gate-openapi.log`). |
| Playwright + axe + layouts + keyboard | `bash tmp/run-env-gate-playwright.sh` on disposable stack: backend `127.0.0.1:8082`, Vite `127.0.0.1:5175`, PostgreSQL `127.0.0.1:55434`, `BILLING_SIMULATION_ENABLED=true`, no real Razorpay keys loaded | **PASS** — 48/48 tests (7.8 min; log `tmp/env-gate-playwright.log`). The script uses throwaway database passwords and does not load local billing keys into the JVM. |
| Ignore and history check | `git check-ignore`, `git ls-files`, `git log --all --name-only` for `.env` and `.csv` | **PASS** — `.env`, `backend/.env`, `database/.env`, `frontend/.env` and `*.csv` are ignored; only `.env.example` templates are tracked; no `.env` or `.csv` exists in Git history. |

### 14.5 Unverified items and owner actions

- Real Razorpay dashboard webhook delivery through a public URL — **NOT
  VERIFIED**. Owner action: add a real `RAZORPAY_WEBHOOK_SECRET` to the
  untracked `backend/.env`, run the cloudflared walkthrough in
  `docs/OPERATIONS.md`, register
  `https://<random>.trycloudflare.com/api/v1/billing/webhooks/razorpay` in the
  Razorpay test dashboard for `order.paid`, `payment.captured` and
  `payment.failed`, and confirm a real delivery and duplicate response. Never
  paste or commit the secret.
- Align the untracked env files as listed in 14.3: add
  `APP_DB_RUNTIME_PASSWORD`, `PGPASSWORD` and `APP_STORAGE_ROOT` to
  `database/.env`; add production values to `backend/.env`; clean the legacy
  root `.env` duplicates.
- PADM-018 stays **BLOCKED** until a real signed counsel review is recorded in
  Platform → Compliance.
- PADM-025 stays **PARTIAL**: test-mode success, failure, reconcile and local
  signed webhook handling are verified above; CA confirmations for GST rate,
  SAC code, supplier details, invoice prefix and retention are absent;
  e-invoicing/IRN and auto-debit are not built; live `rzp_live_` keys remain
  refused by design; manual visual review of the billing screens remains an
  Owner action.
- Before production, confirm the operator sets all `prod` values named in 14.3,
  uses real secrets (placeholder values are refused), and never copies the
  committed dev-only local encryption key.

## 15. Real environment correction

This section records the autonomous correction of the four untracked real env
files and the checks added so the same problems cannot recur. No secret value is
recorded here; variable names and non-secret paths only. A temporary backup of
the four files was made outside the repository before editing and deleted after
verification passed.

### 15.1 Per-file corrections

| File | Variable names changed | Why |
| --- | --- | --- |
| Root `.env` | Removed legacy `DB_PASSWORD`, `DB_USERNAME`, `DB_URL`, `VITE_API_BASE_URL`; replaced the file with pointer-only comments (same as `.env.example`); deleted in §16 after confirming it had no `KEY=value` lines | `DB_PASSWORD` in root did not equal `backend/.env`; `DB_URL` lacked `stringtype=unspecified&TimeZone=Asia%2FKolkata`; `DB_USERNAME` and `VITE_API_BASE_URL` already matched their proper files. The legacy duplicates were stale and misleading. No needed value was lost. |
| `backend/.env` | Added `APP_ENCRYPTION_MASTER_KEY` (empty in dev), `APP_STORAGE_ROOT` (absolute persistent path), `RAZORPAY_WEBHOOK_SECRET` (generated strong random value, not printed) | `APP_ENCRYPTION_MASTER_KEY` was absent. Existing encrypted rows decrypt with the documented dev-only default key in `application-dev.yml`; that was proven before changing anything, so no new key was invented and the variable is left empty in dev so the dev default applies. `APP_STORAGE_ROOT` was absent, which caused uploads to land in the system temp folder. `RAZORPAY_WEBHOOK_SECRET` was empty; a strong 43-character URL-safe value was written directly to the ignored file. |
| `database/.env` | Added `APP_DB_RUNTIME_PASSWORD`, `PGPASSWORD`, `APP_STORAGE_ROOT`; kept `DB_PASSWORD` | `APP_DB_RUNTIME_PASSWORD` matches `backend/.env` and was verified by logging in as `polar_runtime`. `PGPASSWORD` matches `DB_PASSWORD` and was verified by `database/backup.sh`. `APP_STORAGE_ROOT` matches `backend/.env`. No `ALTER ROLE` was needed. |
| `frontend/.env` | Unchanged | `VITE_API_BASE_URL` matches the frontend template and the value used by the running frontend. The single line without a trailing newline parses correctly in Vite. |

Kept working values: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`,
`APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD`, `CORS_ALLOWED_ORIGINS`,
`SPRING_PROFILES_ACTIVE`, `JWT_SECRET`, `RATE_LIMIT_ENABLED`,
`APP_PLATFORM_ADMIN_EMAIL`, `APP_PLATFORM_ADMIN_PASSWORD`,
`DEMO_ADMIN_PASSWORD`, `DEMO_SEED_ENABLED`, `RAZORPAY_KEY_ID` (test mode),
`RAZORPAY_KEY_SECRET` and `BILLING_SIMULATION_ENABLED` were retained. No fake
`MAIL_*` values were added; local dev uses the logging mail provider.

### 15.2 Database roles, encryption and stored files

- Both database roles connect on `localhost:5432` / `polar_hrms`:
  `polar_app` (owner/migration role, superuser and `BYPASSRLS`) with
  `backend/.env` and `database/.env` `DB_PASSWORD`, and `polar_runtime`
  (`NOSUPERUSER NOBYPASSRLS`) with `backend/.env` and `database/.env`
  `APP_DB_RUNTIME_PASSWORD`. No role password was changed.
- Existing encryption data: one wrapped tenant DEK in
  `polar_emp.emp_tenant_data_keys` and two active MFA credentials
  (`polar_auth.auth_mfa_credentials.secret_encrypted`). A read probe using the
  documented dev-only master key default from `application-dev.yml` unwrapped
  the 32-byte DEK and decrypted both MFA secrets (platform and tenant) without
  printing plaintext. No employee bank/statutory/family encrypted field currently
  has a non-null value, so those rows were not part of the read test. The
  platform MFA secret was also decrypted live during the platform login below.
- Existing stored files were under the system temp folder
  `C:\Users\Rajata Swain\AppData\Local\Temp\polar-hrms-storage` (176 files;
  the database references two: an employee document of 648 bytes and an
  employee photo of 1,542,477 bytes). All 176 files were copied to
  `D:/POLAR/HRMS/storage`; every copied file matched the source SHA-256 and
  size. The original temp files were kept. `APP_STORAGE_ROOT` is now the same
  absolute path in `backend/.env` and `database/.env`; `storage/` was added to
  `.gitignore`.

### 15.3 Code and check changes

- `LocalEnvLoader` now ignores blank `.env` values (matching both launchers), so
  an empty `APP_ENCRYPTION_MASTER_KEY=` line does not override the dev default.
  This was found during verification: the first launcher start failed with
  `APP_ENCRYPTION_MASTER_KEY is required` because the empty value became an
  empty system property. Added `LocalEnvLoaderTest` coverage.
- `StartupConfigValidator` now validates `APP_ENCRYPTION_MASTER_KEY` when set
  (base64, exactly 32 bytes), fails when it is blank in `prod`, warns when it is
  blank in non-prod, warns when `APP_STORAGE_ROOT` is blank in non-prod, and
  refuses an explicit system-temp storage path in every profile. Error messages
  name variables only. Tests added in `StartupConfigValidatorTest`.
- Both launchers (`scripts/polar-hrms-start.sh` and `.ps1`) now check the env
  files directly for required backend/database entries, `DB_PASSWORD` and
  `APP_DB_RUNTIME_PASSWORD` matches, `PGPASSWORD = DB_PASSWORD`, matching
  absolute `APP_STORAGE_ROOT`. Added the `check-env` action. Root `.env`
  legacy rejection was later superseded by §16, which ignores and deletes root
  `.env`. New `LauncherEnvChecksTest` runs the real bash and PowerShell
  launchers against temporary env copies (10 cases, including missing keys,
  mismatches, relative path and ignored root `.env`).
- `backend/.env.example` storage comment now states the launcher and prod
  requirement. No template variable was added or removed; `EnvironmentTemplateGuardTest`
  still passes.

### 15.4 Verification results

| Check | Result |
| --- | --- |
| Normal launcher with real files (`scripts/polar-hrms-start.sh --no-menu --action start-all`) | **PASS** on second run after the blank-value loader fix. PostgreSQL healthy; Flyway applied V141 (`Current schema version: 141`); runtime role password valid; backend started and health passed; Vite ready on 5173. |
| Health endpoints | **PASS** — `/api/v1/health` returned `{"status":"UP","service":"polar-hrms","disposable":"false"}`; `/actuator/health` returned `UP`. |
| Platform login | **PASS** — password + MFA challenge with a one-time code from the decrypted existing secret returned 200 and roles `PLATFORM_ADMIN`, `PLATFORM_OWNER`; `/auth/me` confirmed the platform email. This is also a live read of an encrypted field (`secret_encrypted`). |
| Demo login | **PASS** — `asha.rao@polar.org` login returned 200 (`TENANT_ADMIN`, tenant `polar-demo`); `/auth/me` returned `polar-demo`. Demo admin MFA credential is unconfirmed, so password login succeeded. |
| Uploaded file open | **PASS** — employee document download returned 200 with 648 bytes and matching database SHA-256; employee photo returned 200 with 1,542,477 bytes; both served from the new persistent storage root. |
| Billing screen test mode | **PASS** — `/tenant/billing/config` returned `testMode: true`, `gatewayMode: RAZORPAY`, `razorpayConfigured: true`, `webhookConfigured: true`, `simulationEnabled: false`; headless browser on `/dashboard/settings/billing` showed `Test mode: Razorpay Checkout uses test keys. Payments and invoices are marked TEST and are not real.` with 0 page errors. |
| `database/backup.sh` | **PASS** — owner backup dump created and verified readable; stored-file archive created from `D:/POLAR/HRMS/storage` and verified (`tmp/section15-backups/`). |
| Template/guard/config/launcher tests | **PASS** — 45 tests, 0 failures, 0 errors, 0 skipped: `EnvironmentTemplateGuardTest` 5, `LauncherEnvChecksTest` 10, `LocalEnvLoaderTest` 3, `StartupConfigValidatorTest` 27. Backend `mvn -DskipTests package` passed. |
| Git env check | **PASS** — `git status` lists no `.env` files; `.env`, `backend/.env`, `database/.env`, `frontend/.env` and `storage/` are ignored; only `.env.example` templates are tracked. |

### 15.5 What the owner must still do

- **Production secrets/values (not added here):** set real
  `APP_ENCRYPTION_MASTER_KEY` (base64 32-byte key; do not reuse the committed
  dev-only default and do not reuse it for existing dev data), `MAIL_FROM`,
  `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, production
  `APP_STORAGE_ROOT` (persistent path outside temp), `SPRING_PROFILES_ACTIVE=prod`,
  `CORS_ALLOWED_ORIGINS`, `FRONTEND_BASE_URL`, and production
  `DB_URL`/`DB_USERNAME`/`DB_PASSWORD`/`APP_DB_RUNTIME_USERNAME`/`APP_DB_RUNTIME_PASSWORD`/`JWT_SECRET`/`APP_PLATFORM_ADMIN_PASSWORD`.
  The prod profile refuses documented placeholders.
- **Weak or reused passwords:** `APP_PLATFORM_ADMIN_PASSWORD` and
  `DEMO_ADMIN_PASSWORD` are currently the same 14-character value (not a
  documented placeholder, but shared between two accounts). They were kept
  unchanged. Replace them with separate stronger values before sharing the
  stack. Changing the admin password in env does not change the seeded admin
  without one restart using `APP_PLATFORM_ADMIN_FORCE_SYNC=true`; that flag was
  not enabled and must be used only on your explicit approval.
- **Still NOT VERIFIED:** production-profile startup with real production
  secrets; live SMTP delivery (local dev intentionally uses the logging mail
  provider); real Razorpay dashboard webhook delivery through a public URL
  (`RAZORPAY_WEBHOOK_SECRET` is now set in the ignored `backend/.env`, and local
  signed webhook handling was verified in §14, but no public tunnel or dashboard
  registration was used here); employee bank/statutory/family encrypted field
  reads (no non-null rows exist in the current database).

## 16. Root .env reading removed

> Superseded by §17: root `.env` was restored as the shared backend/database settings file.

Date: 2026-12-29. Branch: `feat/frontend-design-overhaul`.

### 16.1 Changes

- **Root `.env`:** deleted after confirming it had no `KEY=value` lines
  (comments only; 0 assignments). Root `.env.example` now states that root
  `.env` is not read and must not be created; it contains no assignments.
- **`LocalEnvLoader`:** reads only `backend/.env`. It resolves `backend/.env`
  from the repository root, or `backend/.env` when the backend starts with
  `backend/` as the working directory and that directory has `pom.xml`. The
  root `.env` is never read. Process environment variables and existing system
  properties still take precedence; blank values are still ignored.
- **Launchers (`scripts/polar-hrms-start.sh`, `.ps1`):** removed `ROOT_ENV`, the
  root billing-key fallback, and root legacy-key rejection. They load only
  `backend/.env`, `database/.env` and `frontend/.env`; any root `.env` is
  ignored. Backend settings now come only from `backend/.env` or the process
  environment.
- **Docker Compose and database scripts:** checked with no changes needed.
  `database/docker-compose.yml` uses `${DB_PASSWORD}` from the process
  environment or `database/.env` in its project directory; it has no
  `env_file` or root `.env` path. `database/backup.sh` and `restore.sh` read
  `PG*` and `APP_STORAGE_ROOT` from the process environment and do not read
  `database/.env` or root `.env`. `database/README.md` now records this.
- **Tests:**
  - `LocalEnvLoaderTest` (5 tests) proves that a conflicting root `.env` is
    ignored, that a root-only `.env` yields no values, and that `backend/.env`
    loads from both the repository root and the `backend/` working directory.
  - `LauncherEnvChecksTest` (10 tests) proves both real launchers pass with a
    conflicting root `.env` present and do not print its values.
  - `EnvironmentTemplateGuardTest` (5 tests) now fails if root `.env.example`
    defines any assignment.
- **Docs updated:** `.env.example`, `docs/DEPLOYMENT.md`, `docs/OPERATIONS.md`,
  `RELEASE_CHECKLIST.md`, `scripts/README.md`, `database/README.md` and earlier
  root `.env` statements in this audit file.

### 16.2 Verification

| Check | Result |
| --- | --- |
| Guard, loader and launcher tests | **PASS** — 20 tests, 0 failures, 0 errors, 0 skipped: `EnvironmentTemplateGuardTest` 5, `LauncherEnvChecksTest` 10, `LocalEnvLoaderTest` 5. |
| Backend package | **PASS** — `mvn -B -ntp -DskipTests clean package` finished `BUILD SUCCESS` after stopping the locked JAR. |
| Real-env launcher check | **PASS** — `check-env` passed in bash and PowerShell with root `.env` absent. |
| Normal launcher start | **PASS** — `polar-hrms-start.sh --no-menu --action start-all` reached `STACK READY`: database healthy, Flyway at 141 (0 new migrations), backend health passed, Vite ready on 5173. |
| Live health | **PASS** — `GET http://localhost:8080/api/v1/health` returned `{"status":"UP","service":"polar-hrms","disposable":"false"}`. |
| Root `.env` deletion | **PASS** — root `.env` is absent; no `.env` file appears in `git status`. |

### 16.3 Notes

- The first package attempt failed with `spring-boot:repackage` unable to rename
  the JAR because the running backend locked it on Windows. The backend and
  frontend were stopped through the launcher, a leftover Vite listener on 5173
  (PID 15796) was stopped, and `mvn clean package` then passed. No database data
  or volumes were changed.

## 17. Root env restored

Date: 2026-12-29. Branch: `feat/frontend-design-overhaul`.

### 17.1 Variable names per file

No values are recorded here.

| File | Variable names |
| --- | --- |
| Root `.env` | `DB_USERNAME`, `DB_PASSWORD`, `APP_DB_RUNTIME_USERNAME`, `APP_DB_RUNTIME_PASSWORD`, `APP_STORAGE_ROOT` |
| `backend/.env` | `DB_URL`, `SPRING_PROFILES_ACTIVE`, `CORS_ALLOWED_ORIGINS`, `JWT_SECRET`, `RATE_LIMIT_ENABLED`, `APP_PLATFORM_ADMIN_EMAIL`, `APP_PLATFORM_ADMIN_PASSWORD`, `DEMO_ADMIN_PASSWORD`, `DEMO_SEED_ENABLED`, `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `BILLING_SIMULATION_ENABLED`, `APP_ENCRYPTION_MASTER_KEY` |
| `database/.env` | No active settings (comments only). Optional database-only template names: `PGHOST`, `PGPORT`, `PGDATABASE`, `BACKUP_DIR`, `RESTORE_STORAGE_DIR`. `PGPASSWORD` and `PGUSER` are derived, not stored. |
| `frontend/.env` | `VITE_API_BASE_URL` |

### 17.2 Changes

- **Value move.** The five shared variables were moved from `backend/.env`
  and `database/.env` to root `.env` with byte-for-byte value equality checked
  against the external backup. `PGPASSWORD` was removed from `database/.env`
  and is derived from `DB_PASSWORD`. No database password, encryption key or
  data was changed; no database volume was reset. The backup copy was made
  outside the repository before edits and deleted after verification.
- **Templates.** Root `.env.example` now lists the five shared variables with
  placeholders. `backend/.env.example` lists backend-only variables;
  `database/.env.example` lists database-only/backup variables and documents
  derived `PGPASSWORD`/`PGUSER`; `frontend/.env.example` is `VITE_` only.
- **`LocalEnvLoader`.** Loads root `.env` followed by `backend/.env`; precedence
  is process environment/system property, then `backend/.env`, then root `.env`.
  Resolves the repository root from the repository root, `backend/` or any
  subfolder. Conflicting shared values fail with the variable name only.
- **Launchers (`scripts/polar-hrms-start.sh`, `.ps1`).** Load all module files and
  root `.env` with module > root precedence; file values replace stale process
  environment values so leftover shell variables cannot override the files;
  detect conflicting
  shared values by name only; require shared keys in root `.env` and backend
  keys in `backend/.env`; pass `--env-file` root and database files to Docker
  Compose for every Compose call. Both launchers resolve the repository from
  their own script path, so they work from subfolders.
- **Database scripts (`database/backup.sh`, `restore.sh`).** Load
  `database/.env` then root `.env` from the script path (any subfolder),
  preserve process environment precedence, fail on conflicting shared values by
  name only, and derive/export `PGPASSWORD` from `DB_PASSWORD` and `PGUSER` from
  `DB_USERNAME`.
- **Tests.** `EnvironmentTemplateGuardTest` (6 tests) checks per-file and
  cross-file template ownership. `LocalEnvLoaderTest` (9 tests) covers root +
  backend loading, subfolder/backend cwd, blank values, module precedence and
  shared conflict failure naming only the variable. `LauncherEnvChecksTest`
  (12 tests) covers both real launchers: valid root layout, missing root and
  backend keys, shared conflicts without values, subfolder execution and
  process-environment precedence.
- **Docs updated.** `docs/DEPLOYMENT.md`, `docs/OPERATIONS.md`,
  `RELEASE_CHECKLIST.md`, `scripts/README.md`, `database/README.md` and earlier
  root `.env` statements in this audit file.

### 17.3 Verification

| Check | Result |
| --- | --- |
| External env backup and value equality | **PASS** — copy made outside the repository before edits; all moved and retained values matched; `PGPASSWORD` removed from `database/.env`; copy deleted after verification. |
| Bash and PowerShell `check-env` | **PASS** — both exited 0 with root `.env` loaded (inherited tool-shell `DB_*` variables were removed so the file values were used; process precedence is covered by launcher tests). |
| Guard, loader and launcher tests | **PASS** — 27 tests, 0 failures, 0 errors, 0 skipped: `EnvironmentTemplateGuardTest` 6, `LocalEnvLoaderTest` 9, `LauncherEnvChecksTest` 12. |
| Docker Compose configuration | **PASS** — `docker compose --env-file ../.env --env-file .env config --quiet` from `database/` and `docker compose --env-file .env --env-file database/.env -f database/docker-compose.yml config --quiet` from the root both exited 0. |
| Full backend package | **PASS** — `mvn -B -ntp -DskipTests clean package` finished `BUILD SUCCESS` after stopping the stack. |
| Normal `start-all` | **PASS** — `polar-hrms-start.sh --no-menu --action start-all` reached `STACK READY`: PostgreSQL healthy, Flyway at 141 (0 new migrations), runtime role valid, backend health passed, Vite ready on 5173. First attempt failed only because the tool shell exported stale `DB_PASSWORD`/`DB_USERNAME`/`DB_URL` that correctly took precedence over the files; rerunning with those variables unset started normally and recreated the container with the unchanged root password without resetting data. |
| Live health | **PASS** — `GET /api/v1/health` returned `{"status":"UP","service":"polar-hrms","disposable":"false"}`; frontend responded on 5173. |
| Platform login | **PASS** — password login returned 200 with MFA challenge; TOTP challenge returned 200 with roles `PLATFORM_ADMIN`, `PLATFORM_OWNER`; `/auth/me` returned 200 for the platform user. |
| Demo login | **PASS** — `asha.rao@polar.org` returned 200 (`TENANT_ADMIN`, token issued); `/auth/me` returned 200 with tenant `polar-demo`. |
| `database/backup.sh` | **PASS** — run from the `scripts/` subfolder with only `BACKUP_DIR` overridden; root `.env` and derived `PGPASSWORD`/`PGUSER` were used; dump created and verified readable (`1.2M`) and storage archive created and verified (`1.6M`). Temporary dump/archive were deleted after verification. |
| Git env check | **PASS** — `git status --short` lists no real `.env` file; root `.env`, `backend/.env`, `database/.env` and `frontend/.env` remain ignored/untracked, and only `.env.example` templates are tracked. |

### 17.4 NOT VERIFIED

- Production-profile startup with real production secrets.
- Live SMTP delivery (local dev still uses the logging mail provider).
- Real Razorpay dashboard webhook delivery through a public URL/tunnel.
- Employee bank/statutory/family encrypted field reads (no non-null rows).
- Full PowerShell `start-all` (PowerShell `check-env` passed; `start-all` was verified with bash).
- Full `database/restore.sh` restore drill (syntax checked and env loading wired; no restore was run in this section).
- Direct `docker compose` without `--env-file ../.env --env-file .env` from `database/` does not read the root file; the supported command and launcher flags were verified.
