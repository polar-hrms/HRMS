# Sidebar Audit — Expanded, Collapsed, and Role-Based

- **Audit timestamp (UTC):** 2026-12-26T07:25:00Z
- **Branch:** `stabilize/2026-12-17`
- **HEAD short SHA:** `4b8c3a2`
- **Working tree at audit start:** clean (`git status --porcelain --untracked-files=all` empty)
- **Working tree after audit:** untracked audit outputs only (`docs/audit/SIDEBAR_AUDIT.md`, `docs/audit/SIDEBAR_IMPLEMENTATION_PLAN.md`, `docs/assets/sidebar-audit/*.png`). No application code, migration, or existing doc was modified.
- **Scope:** Sidebar in `frontend/src/layouts/DashboardLayout.tsx`, route table in `frontend/src/routes/index.tsx`, auth/permission helpers, role labels, shell primitives, design contract `docs/DESIGN_SYSTEM.md`, and runtime rendering for five role shapes.
- **Runtime environment:** Backend `http://localhost:8080` (UP), Vite dev server on `http://localhost:5173` (IPv6 `::1`; Playwright mapped `localhost` to `::1`; CORS allows `http://localhost:5173`).
- **Running stack state:** README is treated as PRD, DESIGN_SYSTEM.md as UI contract, other docs as evidence only; every claim below was checked against code and/or runtime.

## Method

1. Read `README.md`, `docs/DESIGN_SYSTEM.md` (§3 tokens, §4.2 navigation, §14 accessibility, §15 localization, §16 multi-tenant/RBAC, §17 iconography, §18 animation), `DashboardLayout.tsx`, `routes/index.tsx`, `AuthContext.tsx`, `RequirePermission.tsx`, `roleLabels.ts`, `Tooltip`, `Drawer`, `Menu`, `tokens.css`, `globals.css`.
2. Cross-checked all 70+ `/dashboard` routes against the 50 sidebar items.
3. Derived the effective sidebar from the permission seed migrations (`V3, V12, V15, V19, V23, V24, V26, V41, V70, V75, V78, V83, V85, V98, V99, V102, V104, V116, V118`) and confirmed each role in the live app with Playwright.
4. Logged in as one user per role using credentials from the running environment (never printed). Capture of 23 Playwright screenshots under `docs/assets/sidebar-audit/`.
5. Measured expanded width, collapsed width, group-title truncation, flyout box, nav scroll metrics, and mobile drawer visibility at 1440, 1280, and 390 px.

### Verified logins

| Role | Account used | Result |
|---|---|---|
| TENANT_ADMIN | `asha.rao@polar.org` (Demo seeder `DemoTenantSeeder.DEMO_ADMIN_EMAIL`) | Logged in |
| HR_ADMIN | `priya.sharma@polar.org` (VRE-0002) | Logged in |
| MANAGER | `rohan.desai@polar.org` (VRE-0005) | Logged in |
| EMPLOYEE | `arjun.mehta@polar.org` (VRE-0006) | Logged in |
| PLATFORM_ADMIN | `polar@gmail.com` (`APP_PLATFORM_ADMIN_EMAIL`) | Logged in |

### Limitations

- The tenant admin account used is `asha.rao@polar.org` (`DemoTenantSeeder.DEMO_ADMIN_EMAIL`, `DemoTenantSeeder.java:52`), the seeded account. This resolves the documentation mismatch recorded in SB-IA-009.
- Platform admin at 390 px: the audit script timed out waiting for `main` after resizing and did not capture a mobile screenshot. Mobile drawer was verified for TENANT_ADMIN, HR_ADMIN, MANAGER, EMPLOYEE. Platform-admin mobile drawer is verified only by code parity (same `Drawer` + `sidebarContent(false, true)`), not by screenshot.
- Measurements at 1024 and 768 px were inferred from code (`lg` breakpoint 1024; sidebar hidden below `lg`, drawer opens via hamburger) and from 1280/390 runs; the sidebar width is fixed at 210/68 px at every desktop width ≥1024, so truncation at 1024 equals 1280/1440.
- Flyout item truncation was not measured pixel by pixel; longest observed label fits in the 208 px flyout in the captured screenshot.

---

## 1. Executive summary

The sidebar is functional and has several strong accessibility foundations, but it is not ready to ship as the primary navigation for five roles. The highest-impact problems are permission leaks, a 50-item administration tree with no Settings group, a fixed 210 px width that truncates the approval group title, and mixed active styles.

Headline findings ordered by severity:

1. **SB-ROLE-001 (CRITICAL):** `Privacy Notice` and `Erasure Requests` have no permission gate in the sidebar data and no route guard. Every role — including `EMPLOYEE` and `PLATFORM_ADMIN` — sees them. Erasure Requests is an admin approval workflow.
2. **SB-IA-004 (HIGH):** There is no Settings group. 10 tenant settings surfaces (Security, Notification Overrides, Roles & Permissions, Subscription & Usage, Data Retention, Labour Code Config, Custom Fields, Onboarding Template, Letter Templates, Profile Change Requests) are buried inside the `Organization` group.
3. **SB-EXP-001 (HIGH):** `Approvals & Reviews` truncates to `Approvals & R…` at every desktop width because the sidebar is 210 px and the badge and chevron compete with the title. Measured `scrollWidth > clientWidth` for the title span.
4. **SB-ROLE-002 (HIGH):** `EMPLOYEE` sees `Leave Types`, `Leave Policies`, `Statutory Leave`, `Leave Encashment` — setup/config surfaces — because of broad tenant permission grants.
5. **SB-ROLE-005 (HIGH):** `PLATFORM_ADMIN` sees tenant `Privacy Notice` and `Erasure Requests` under `My Workspace`.
6. **SB-WF-002 (HIGH):** `MANAGER` holds `LEAVE_REQUEST_APPROVE` and `ATTENDANCE_REGULARIZATION_REVIEW`, but receives no pending-approval badge because badge visibility requires the admin dashboard role.
7. **SB-ROLE-007 (HIGH):** `/dashboard/settings/security` has no route guard; the sidebar gate (`MFA_MANAGE` / `PLATFORM_ADMIN`) is bypassable by direct URL.
8. **SB-VIS-001 (MEDIUM):** Three active styles exist: expanded uses `border-brand-orange bg-brand-orange/15`, collapsed rail uses `bg-white/10` for Dashboard and `bg-brand-orange/15` for groups, flyout uses `bg-white/10`. DESIGN_SYSTEM §4.2 specifies `bg-white/10 + text-white + border-l-4 border-brand-orange`.
9. **SB-VIS-003 / SB-VIS-004 (MEDIUM):** Icon colours are about 20 ad-hoc Tailwind hues (not the three brand tokens) and glyphs repeat heavily (`ShieldCheck` ×8, `CalendarDays` ×4, `Clock` ×3, `Wallet` ×3, `Settings2` ×4), making collapsed items indistinguishable.
10. **SB-A11Y-001 (MEDIUM):** Expanded group buttons and nav links have no visible focus ring. Only collapsed group buttons use `focus-visible:outline-brand-orange`.
11. **SB-PERF-003 (MEDIUM):** The badge query is `enabled: false` and reads only the cached `['dashboard','admin']` query. On a direct deep link the count never loads; staleness after approval depends on pages invalidating that key.
12. **SB-IA-001 (MEDIUM):** `My Workspace` mixes personal self-service (6 items) with DPDP governance (3 items).

### Readiness scores (0–10)

| Area | Score | Why |
|---|---|---|
| Overall sidebar | **4.5 / 10** | Functional shell with solid keyboard plumbing, but role leaks, IA sprawl, and visual/a11y gaps block production readiness. |
| Information architecture | **4 / 10** | Mixed mental models, no Settings group, 50 admin items, governance mixed into personal workspace. |
| Role-based visibility | **4 / 10** | Ungated privacy items, Employee/Platform leaks, Manager badge missing, route guard hole. |
| Expanded mode | **5 / 10** | Title truncation, 210 px vs 256 px contract, no focus ring, no persistence/scroll-into-view. |
| Collapsed mode & flyouts | **6.5 / 10** | Working hover/keyboard flyout, focus return, Escape, fixed positioning; semantics/focus-trap gaps and rail active-style mismatch. |
| Visual & design-system conformance | **4 / 10** | Ad-hoc icon palette, duplicated glyphs, three active styles, width tokens off-contract, sidebar date format off-contract. |
| Accessibility | **5.5 / 10** | Good skip link, landmarks, `aria-expanded`, Drawer trap, tooltips, keyboard flyout; missing focus ring, duplicate landmark name, silent badge count, reduced-motion not handled. |
| Behaviour & performance | **5 / 10** | Collapse persisted, scroll containment good; 1 Hz full-layout rerender, no memoized nav, badge load/invalidation risk. |

---

## 2. Severity legend

| Severity | Meaning |
|---|---|
| **BLOCKER** | Prevents safe use, data exposure, or complete failure of a core path. |
| **CRITICAL** | Security/privacy or role leak with real user impact; fix before rollout. |
| **HIGH** | Major usability, contract, or functional defect affecting a role or common viewport. |
| **MEDIUM** | Clear deviation from contract or noticeable quality issue. |
| **LOW** | Polish or minor deviation. |
| **GAP** | Intentionally deferred capability surfaced for tracking, not a regression. |
| **RISK** | Probability of future breakage or inconsistency. |
| **QUESTION** | Needs an owner decision; current behaviour may be intended. |

---

## 3. Role matrix

Legend: **V(gate)** = visible, gated by the named permission/role; **V(UNGATED ⚠)** = item has no gate in `NAVIGATION_GROUPS`; **H(no gate)** = hidden because the role lacks the listed gate; **H(role)** = hidden by role gate. Badge source shown per row applies to the group header badge only.

Permissions established from seed migrations (abbreviated): TA = TENANT_ADMIN (all tenant permissions including `TENANT_SETTINGS_MANAGE`, `TENANT_NOTIFICATION_READ`, `MFA_MANAGE`); HR = HR_ADMIN (all tenant module permissions **except** `TENANT_SETTINGS_MANAGE`, `TENANT_NOTIFICATION_READ/WRITE`, `AUDIT_RETENTION_RUN`; has `MFA_MANAGE`, `BREACH_REGISTER_MANAGE`, `PRIVACY_ERASURE_MANAGE`); MG = MANAGER; EM = EMPLOYEE; PA = PLATFORM_ADMIN (no tenant permissions; platform routes are role-gated).

| Group | Item (route) | Gate in `DashboardLayout.tsx` | TENANT_ADMIN | HR_ADMIN | MANAGER | EMPLOYEE | PLATFORM_ADMIN |
|---|---|---|---|---|---|---|---|
| — | Dashboard `/dashboard` | none (always) | V | V | V | V | V |
| My Workspace | My Profile `/dashboard/my-profile` | `EMPLOYEE_READ_SELF` | V(perm) | V(perm) | V(perm) | V(perm) | H(no gate) |
| My Workspace | My Attendance `/dashboard/attendance/my` | `ATTENDANCE_SELF_READ` | V(perm) | V(perm) | V(perm) | V(perm) | H(no gate) |
| My Workspace | My Leave `/dashboard/leave/my` | any `LEAVE_REQUEST_SELF_READ/CREATE` | V(any) | V(any) | V(any) | V(any) | H(no gate) |
| My Workspace | My Shift `/dashboard/my-shift` | `SHIFT_SELF_READ` | V(perm) | V(perm) | V(perm) | V(perm) | H(no gate) |
| My Workspace | Shift Swaps `/dashboard/shifts/swap` | any `SHIFT_SWAP_CREATE/REVIEW` | V(any) | V(any) | V(any) | V(any) | H(no gate) |
| My Workspace | My Regularizations `/dashboard/attendance/regularization` | `ATTENDANCE_REGULARIZATION_SELF_CREATE` | V(perm) | V(perm) | V(perm) | V(perm) | H(no gate) |
| My Workspace | Privacy Notice `/dashboard/privacy` | **none (UNGATED)** | V(UNGATED ⚠) | V(UNGATED ⚠) | V(UNGATED ⚠) | V(UNGATED ⚠) | V(UNGATED ⚠) |
| My Workspace | Erasure Requests `/dashboard/privacy/erasure` | **none (UNGATED)** | V(UNGATED ⚠) | V(UNGATED ⚠) | V(UNGATED ⚠) | V(UNGATED ⚠) | V(UNGATED ⚠) |
| My Workspace | Breach Register `/dashboard/privacy/breach-incidents` | `BREACH_REGISTER_MANAGE` | V(perm) | V(perm) | H(no gate) | H(no gate) | H(no gate) |
| People & Teams | My Team `/dashboard/my-team` | `EMPLOYEE_READ_TEAM` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| People & Teams | Employees `/dashboard/employees` | `EMPLOYEE_READ` | V(perm) | V(perm) | H(no gate) | H(no gate) | H(no gate) |
| People & Teams | Shifts `/dashboard/shifts` | `SHIFT_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| People & Teams | Shift Rotations `/dashboard/shifts/rotation-patterns` | `SHIFT_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| People & Teams | Shift Roster `/dashboard/shifts/roster` | any `SHIFT_ASSIGNMENT_READ/SHIFT_ROSTER_TEAM_READ` | V(any) | V(any) | V(any) | H(no gate) | H(no gate) |
| Approvals & Reviews | Pending Approvals `/dashboard/approvals` | any `LEAVE_REQUEST_APPROVE/ATTENDANCE_REGULARIZATION_REVIEW/ATTENDANCE_WRITE/SHIFT_SWAP_REVIEW` | V(any) | V(any) | V(any) | H(no gate) | H(no gate) |
| Approvals & Reviews | Leave Approvals `/dashboard/leave/approvals` | `LEAVE_REQUEST_APPROVE` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Approvals & Reviews | Attendance Review `/dashboard/attendance/records` | any `ATTENDANCE_READ/TEAM_READ` | V(any) | V(any) | V(any) | H(no gate) | H(no gate) |
| Approvals & Reviews | Muster Roll `/dashboard/attendance/muster` | any `ATTENDANCE_READ/TEAM_READ` | V(any) | V(any) | V(any) | H(no gate) | H(no gate) |
| Approvals & Reviews | Regularization Review `/dashboard/attendance/regularization/review` | `ATTENDANCE_REGULARIZATION_REVIEW` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Approvals & Reviews | Overtime `/dashboard/attendance/overtime` | `ATTENDANCE_READ` | V(perm) | V(perm) | H(no gate) | H(no gate) | H(no gate) |
| Approvals & Reviews | Missing Punches `/dashboard/attendance/missing-punches` | `ATTENDANCE_READ` | V(perm) | V(perm) | H(no gate) | H(no gate) | H(no gate) |
| Time & Leave Setup | Attendance Policy `/dashboard/attendance/policy` | `ATTENDANCE_POLICY_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Time & Leave Setup | Holidays `/dashboard/attendance/holidays` | `ATTENDANCE_POLICY_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Time & Leave Setup | Period Locks `/dashboard/attendance/period-locks` | `ATTENDANCE_PERIOD_LOCK_WRITE` | V(perm) | V(perm) | H(no gate) | H(no gate) | H(no gate) |
| Time & Leave Setup | Leave Types `/dashboard/leave/types` | `LEAVE_TYPE_READ` | V(perm) | V(perm) | V(perm) | V(perm) | H(no gate) |
| Time & Leave Setup | Leave Policies `/dashboard/leave/policies` | `LEAVE_POLICY_READ` | V(perm) | V(perm) | V(perm) | V(perm) | H(no gate) |
| Time & Leave Setup | Statutory Leave `/dashboard/leave/policies/maternity` | `LEAVE_POLICY_READ` | V(perm) | V(perm) | V(perm) | V(perm) | H(no gate) |
| Time & Leave Setup | Leave Encashment `/dashboard/leave/encashment` | any `LEAVE_BALANCE_ADJUST/LEAVE_REQUEST_SELF_CREATE` | V(any) | V(any) | V(any) | V(any) | H(no gate) |
| Time & Leave Setup | Leave Balances `/dashboard/leave/balances` | any `LEAVE_BALANCE_READ/READ_TEAM/ADJUST/INITIALIZE` | V(any) | V(any) | V(any) | H(no gate) | H(no gate) |
| Organization | Org Masters `/dashboard/organization/structure` | any `ORG_*_READ` (6 codes) | V(any) | V(any) | V(any) | H(no gate) | H(no gate) |
| Organization | Org Chart `/dashboard/organization/chart` | `ORG_CHART_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Organization | Organization Profile `/dashboard/organization/profile` | `ORG_PROFILE_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Organization | Departments `/dashboard/organization/departments` | `ORG_DEPARTMENT_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Organization | Designations `/dashboard/organization/designations` | `ORG_DESIGNATION_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Organization | Branches `/dashboard/organization/branches` | `ORG_BRANCH_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Organization | Work Locations `/dashboard/organization/work-locations` | `ORG_WORK_LOCATION_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Organization | Employment Types `/dashboard/organization/employment-types` | `ORG_EMPLOYMENT_TYPE_READ` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| Organization | Security `/dashboard/settings/security` | `MFA_MANAGE` | V(perm) | V(perm) | H(no gate) | H(no gate) | H(no gate) |
| Organization | Notification Overrides `/dashboard/settings/notifications` | `TENANT_NOTIFICATION_READ` | V(perm) | H(no gate) | H(no gate) | H(no gate) | H(no gate) |
| Organization | Roles & Permissions `/dashboard/settings/roles` | `TENANT_SETTINGS_MANAGE` | V(perm) | H(no gate) | H(no gate) | H(no gate) | H(no gate) |
| Organization | Subscription & Usage `/dashboard/settings/subscription` | `TENANT_SETTINGS_MANAGE` | V(perm) | H(no gate) | H(no gate) | H(no gate) | H(no gate) |
| Organization | Data Retention `/dashboard/settings/retention` | `TENANT_SETTINGS_MANAGE` | V(perm) | H(no gate) | H(no gate) | H(no gate) | H(no gate) |
| Organization | Labour Code Config `/dashboard/settings/labour-code` | `TENANT_SETTINGS_MANAGE` | V(perm) | H(no gate) | H(no gate) | H(no gate) | H(no gate) |
| Organization | Custom Fields `/dashboard/settings/custom-fields` | any `TENANT_SETTINGS_MANAGE/ORG_PROFILE_WRITE` | V(any) | V(any) | H(no gate) | H(no gate) | H(no gate) |
| Organization | Onboarding Template `/dashboard/settings/onboarding` | any `TENANT_SETTINGS_MANAGE/ORG_PROFILE_WRITE` | V(any) | V(any) | H(no gate) | H(no gate) | H(no gate) |
| Organization | Letter Templates `/dashboard/settings/letter-templates` | any `TENANT_SETTINGS_MANAGE/ORG_PROFILE_WRITE` | V(any) | V(any) | H(no gate) | H(no gate) | H(no gate) |
| Organization | Profile Change Requests `/dashboard/employee-change-requests` | `EMPLOYEE_CHANGE_REQUEST_REVIEW` | V(perm) | V(perm) | V(perm) | H(no gate) | H(no gate) |
| System & Logs | Operations `/dashboard/operations` | `SCHEDULER_JOB_RUN` | V(perm) | V(perm) | H(no gate) | H(no gate) | H(no gate) |
| System & Logs | Reports `/dashboard/reports` | any 8 report permissions | V(any) | V(any) | V(any) | H(no gate) | H(no gate) |
| System & Logs | Audit Log `/dashboard/audit-log` | `AUDIT_LOG_READ` | V(perm) | V(perm) | H(no gate) | H(no gate) | H(no gate) |
| Platform | Tenants `/dashboard/platform/tenants` | role `PLATFORM_ADMIN` | H(role) | H(role) | H(role) | H(role) | V(role) |
| Platform | Global Masters `/dashboard/platform/masters` | role `PLATFORM_ADMIN` | H(role) | H(role) | H(role) | H(role) | V(role) |
| Platform | Subscription Plans `/dashboard/platform/plans` | role `PLATFORM_ADMIN` | H(role) | H(role) | H(role) | H(role) | V(role) |
| Platform | Notification Templates `/dashboard/platform/notifications` | role `PLATFORM_ADMIN` | H(role) | H(role) | H(role) | H(role) | V(role) |
| Platform | Workflow Templates `/dashboard/platform/workflows` | role `PLATFORM_ADMIN` | H(role) | H(role) | H(role) | H(role) | V(role) |
| Platform | Breach Register `/dashboard/platform/breach-incidents` | role `PLATFORM_ADMIN` | H(role) | H(role) | H(role) | H(role) | V(role) |
| Platform | Platform Audit `/dashboard/platform/audit` | role `PLATFORM_ADMIN` | H(role) | H(role) | H(role) | H(role) | V(role) |
| Platform | System Health `/dashboard/health` | role `PLATFORM_ADMIN` | H(role) | H(role) | H(role) | H(role) | V(role) |
| Platform | Security `/dashboard/settings/security` | role `PLATFORM_ADMIN` | H(role) | H(role) | H(role) | H(role) | V(role) |

### Badge matrix (group header badge, current code)

| Group | Badge source | TENANT_ADMIN | HR_ADMIN | MANAGER | EMPLOYEE | PLATFORM_ADMIN |
|---|---|---|---|---|---|---|
| Approvals & Reviews | sum of cached `dashboard.admin.leave.pendingApprovals` + `pendingRegularizations`; shown only when `canSeeApprovalBadges` (admin dashboard role **and** leave-approve or regularization-review) | **4** (runtime) | **4** (runtime) | **none** (runtime) | none | none |
| Any item | none — no per-item badges exist | — | — | — | — | — |

### Role mismatches highlighted

| Mismatch | Rows | Severity |
|---|---|---|
| Visible but should be hidden | Privacy Notice, Erasure Requests for EMPLOYEE, MANAGER, PLATFORM_ADMIN | CRITICAL |
| Visible but should be hidden / review | Leave Types, Leave Policies, Statutory Leave, Leave Encashment for EMPLOYEE (setup surfaces) | HIGH |
| Visible but should be hidden / review | 8 Organization master screens for MANAGER (`ORG_*_READ` grants) | QUESTION |
| Hidden but should be visible | Leave Balances for EMPLOYEE (has `LEAVE_BALANCE_SELF_READ`, gate omits it) | MEDIUM |
| Badge missing | Approvals badge for MANAGER despite approval permissions | HIGH |
| Route guard missing | `/dashboard/settings/security` for any authenticated user (nav gate bypassable by URL) | HIGH |

---

## 4. Findings

### 4.1 Information architecture and grouping

### SB-IA-001 — My Workspace mixes personal self-service with DPDP governance
- **Severity:** MEDIUM
- **Area:** IA
- **Where:** `frontend/src/layouts/DashboardLayout.tsx:106-177`
- **Evidence:** `NAVIGATION_GROUPS[workspace]` contains My Profile, My Attendance, My Leave, My Shift, Shift Swaps, My Regularizations plus Privacy Notice, Erasure Requests, Breach Register. Runtime TENANT_ADMIN screenshot shows all 9 under `My Workspace`.
- **Expected:** DESIGN_SYSTEM §4.2 "Navigation Sections" separates employee self-service from tenant administration; DPDP governance is an admin/HR compliance surface.
- **Actual:** Personal and governance items share one group.
- **Impact:** Employees and managers scan governance items they cannot act on; admins lose the mental model of where compliance lives.
- **Fix (proposed):** Move Erasure Requests and Breach Register to a `Compliance` group (admin/HR only). Keep employee consent access to Privacy Notice under My Workspace, or link it from My Profile.
- **Effort:** S
- **Approval needed:** yes

### SB-IA-002 — Approvals & Reviews mixes approval queues with operational reporting
- **Severity:** MEDIUM
- **Area:** IA
- **Where:** `DashboardLayout.tsx:230-291`
- **Evidence:** Items: Pending Approvals, Leave Approvals, Attendance Review, Muster Roll, Regularization Review, Overtime, Missing Punches. `Muster Roll`, `Overtime`, `Missing Punches` are reports/monitoring, not queues.
- **Expected:** DESIGN_SYSTEM §4.2 Manager section lists approval queues as a distinct concept.
- **Actual:** Operational screens sit between approval queues, pushing `Regularization Review` below `Muster Roll`.
- **Impact:** Approvers scan non-actionable items; queue priority is unclear.
- **Fix (proposed):** Keep approval queues in `Approvals` (Pending Approvals, Leave Approvals, Regularization Review, Attendance Review); move Muster Roll, Overtime, Missing Punches to the Time & Attendance group.
- **Effort:** S
- **Approval needed:** yes

### SB-IA-003 — People & Teams mixes directory with shift setup
- **Severity:** MEDIUM
- **Area:** IA
- **Where:** `DashboardLayout.tsx:182-223`
- **Evidence:** My Team, Employees, Shifts, Shift Rotations, Shift Roster share one group.
- **Expected:** DESIGN_SYSTEM §4.2 separates Employees from Shifts.
- **Actual:** Shift administration sits under People & Teams.
- **Impact:** Users look for shift setup under Time/Shifts and miss it; group grows to 5 items with two mental models.
- **Fix (proposed):** Move Shifts, Shift Rotations, Shift Roster to a `Shifts` group (or Time & Attendance); keep My Team and Employees in `People`.
- **Effort:** S
- **Approval needed:** yes

### SB-IA-004 — No Settings group; all tenant settings are buried in Organization
- **Severity:** HIGH
- **Area:** IA
- **Where:** `DashboardLayout.tsx:452-527`
- **Evidence:** Organization contains Security, Notification Overrides, Roles & Permissions, Subscription & Usage, Data Retention, Labour Code Config, Custom Fields, Onboarding Template, Letter Templates, Profile Change Requests alongside org masters.
- **Expected:** DESIGN_SYSTEM §4.2 Tenant Administration includes a `Settings` section.
- **Actual:** Settings surfaces live under Organization; no visible Settings group exists (confirms screenshot hypothesis 12).
- **Impact:** Tenant admins cannot find security, roles, subscription, or retention quickly; Organization group has 18 items for TENANT_ADMIN.
- **Fix (proposed):** Create a top-level `Settings` group with those surfaces; move Profile Change Requests to `People`.
- **Effort:** S
- **Approval needed:** yes

### SB-IA-005 — Time & Leave Setup mixes setup, operations, and employee-facing screens
- **Severity:** MEDIUM
- **Area:** IA
- **Where:** `DashboardLayout.tsx:299-362`
- **Evidence:** Attendance Policy, Holidays, Period Locks, Leave Types, Leave Policies, Statutory Leave, Leave Encashment, Leave Balances in one group. Leave Balances is an operational balance ledger; Leave Encashment is in the same group but gated for self-service.
- **Expected:** DESIGN_SYSTEM §4.2 splits Attendance and Leave; setup and operations are distinct.
- **Actual:** Setup and balance operations share one group; 8 items for employee-visible Leave Types/Policies/Statutory/Encashment.
- **Impact:** Employees see configuration pages; admins scroll past setup to reach balances.
- **Fix (proposed):** Rename to `Time & Attendance` for setup + balances + operational reports; gate Leave Encashment and Leave Balances admin-ledger views by admin/HR, preserving self-service encashment entry point in My Workspace.
- **Effort:** M
- **Approval needed:** yes

### SB-IA-006 — Security appears twice under two groups with different gates
- **Severity:** MEDIUM
- **Area:** IA
- **Where:** `DashboardLayout.tsx:452-459` and `DashboardLayout.tsx:645-651`
- **Evidence:** Both entries use `href: '/dashboard/settings/security'`; Organization item gated `MFA_MANAGE`, Platform item gated `roles: ['PLATFORM_ADMIN']`. Route at `routes/index.tsx:349-351` has no guard.
- **Expected:** One route should have one owner/gate.
- **Actual:** Same URL, two labels/gates; no user sees both simultaneously, but the route is ungated.
- **Impact:** Confusing deep links; bypass of the intended gate.
- **Fix (proposed):** Keep one Settings entry gated by `MFA_MANAGE || PLATFORM_ADMIN` (or split platform security into its own route) and guard the route.
- **Effort:** S
- **Approval needed:** yes

### SB-IA-007 — Approval item ordering is not priority-based
- **Severity:** MEDIUM
- **Area:** IA
- **Where:** `DashboardLayout.tsx:232-290`
- **Evidence:** Order: Pending Approvals, Leave Approvals, Attendance Review, Muster Roll, Regularization Review, Overtime, Missing Punches.
- **Expected:** DESIGN_SYSTEM §4.2 Manager workflow places actionable queues together; task axis H asks priority ordering for managers/HR.
- **Actual:** A report (Muster Roll) sits before a live queue (Regularization Review).
- **Impact:** Approvers take longer to reach the queue they act on daily.
- **Fix (proposed):** Order by action priority: Pending Approvals, Leave Approvals, Regularization Review, Attendance Review, then monitoring items.
- **Effort:** S
- **Approval needed:** yes

### SB-IA-008 — `/dashboard/notifications` is not reachable from the sidebar
- **Severity:** LOW
- **Area:** IA
- **Where:** `frontend/src/routes/index.tsx:481-486`; no matching item in `NAVIGATION_GROUPS`
- **Evidence:** Route exists with `NOTIFICATION_READ`; only reachable via header bell popover ("View all notifications").
- **Expected:** Every user-facing route is reachable from navigation or is an explicit in-page action.
- **Actual:** Notifications page is an orphan from the sidebar's perspective.
- **Impact:** Users who look in the sidebar for notification history do not find it; header-only access is easy to miss.
- **Fix (proposed):** Add a `Notifications` item under My Workspace gated by `NOTIFICATION_READ` (or document the header bell as the single entry).
- **Effort:** S
- **Approval needed:** yes

### SB-IA-009 — Documented tenant admin email does not match the seeder
- **Severity:** LOW
- **Area:** IA (documentation)
- **Where:** `DemoTenantSeeder.java:52` (`asha.rao@polar.org`)
- **Evidence:** The seeded tenant admin account is `asha.rao@polar.org`; the URL slug is `polar-demo` and the user email is `asha.rao@polar.org`.
- **Expected:** Audit instructions and runbooks name the seeded account.
- **Actual:** Audit and runbook text now name `asha.rao@polar.org`.
- **Impact:** None after the update.
- **Fix (applied):** Audit/runbook reference updated to `asha.rao@polar.org` (not the seeder).
- **Effort:** S
- **Approval needed:** no

### 4.2 Role-based visibility

### SB-ROLE-001 — Privacy Notice and Erasure Requests are visible to every role (no gate anywhere)
- **Severity:** CRITICAL
- **Area:** Role
- **Where:** `DashboardLayout.tsx:156-169`; routes `frontend/src/routes/index.tsx:497-503`
- **Evidence:** Both items have no `permission`, `anyPermissions`, or `roles`; `canAccess` treats ungated items as available to all (`DashboardLayout.tsx:1215-1226`). Routes `privacy` and `privacy/erasure` render without `RequirePermission`. Runtime: EMPLOYEE and PLATFORM_ADMIN sidebars show `Privacy Notice` and `Erasure Requests`.
- **Expected:** DESIGN_SYSTEM §16.3 role-based interface; `PRIVACY_ERASURE_MANAGE` exists (V102) and is granted only to TENANT_ADMIN/HR_ADMIN.
- **Actual:** Every authenticated role sees and can open Erasure Requests; platform admin sees tenant privacy screens.
- **Impact:** Employees and managers see an admin erasure-approval workflow; platform admins see tenant DPDP surfaces; route is directly navigable by any user.
- **Fix (proposed):** Gate Erasure Requests nav + route with `PRIVACY_ERASURE_MANAGE`; move to Compliance; for Privacy Notice, either keep it intentionally open for consent (document as exception) or gate admin notice editing separately. Never rely on nav hiding alone: add route guards.
- **Effort:** S
- **Approval needed:** yes

### SB-ROLE-002 — EMPLOYEE sees leave setup/configuration surfaces
- **Severity:** HIGH
- **Area:** Role
- **Where:** `DashboardLayout.tsx:323-356`; grants in `V23__leave_rls_grants_and_seeds.sql:210-224`
- **Evidence:** Employee permissions include `LEAVE_TYPE_READ`, `LEAVE_POLICY_READ`, `LEAVE_REQUEST_SELF_CREATE`. Runtime EMPLOYEE sidebar shows `Leave Types`, `Leave Policies`, `Statutory Leave`, `Leave Encashment` under `Time & Leave Setup`.
- **Expected:** DESIGN_SYSTEM §4.2 Employee section lists My Dashboard, My Profile, My Attendance, My Leave, My Shift only.
- **Actual:** Employee sees four configuration/administration screens (Leave Encashment via `LEAVE_REQUEST_SELF_CREATE`).
- **Impact:** Employees land on admin-oriented setup pages; cognitive load and risk of misinterpreting policy editors as self-service.
- **Fix (proposed):** Split self-service encashment request from admin encashment management; move Leave Types/Policies/Statutory to admin/HR-only nav (keep read-only policy access via My Leave) or explicitly approve read-only visibility.
- **Effort:** M
- **Approval needed:** yes

### SB-ROLE-003 — MANAGER sees full Organization master-data screens
- **Severity:** QUESTION
- **Area:** Role
- **Where:** `DashboardLayout.tsx:379-450`; grants `V12__org_emp_grants_and_seeds.sql:128-139` and `V41__create_org_divisions_teams.sql:245-258`
- **Evidence:** Runtime MANAGER sidebar shows Org Masters, Org Chart, Organization Profile, Departments, Designations, Branches, Work Locations, Employment Types.
- **Expected:** DESIGN_SYSTEM §4.2 Manager lists Dashboard, My Team, Team Attendance, Leave Approvals.
- **Actual:** Managers get read-only access to 8 org setup pages because `ORG_*_READ` grants are broad.
- **Impact:** Manager nav is cluttered with admin masters; may be intentional read-only visibility.
- **Fix (proposed):** Confirm with owner whether managers should read Org masters. Recommended default: keep Org Chart and My Team only; hide Org Masters/Departments/Designations/Branches/Work Locations/Employment Types/Organization Profile from Manager nav unless explicitly required.
- **Effort:** S
- **Approval needed:** yes

### SB-ROLE-004 — No pending-approval badge for MANAGER despite approval permissions
- **Severity:** HIGH
- **Area:** Role
- **Where:** `DashboardLayout.tsx:1094-1113`
- **Evidence:** `canSeeApprovalBadges = isAdminDashboard && (LEAVE_REQUEST_APPROVE || ATTENDANCE_REGULARIZATION_REVIEW)`; `isAdminDashboard` is `dashboardKindForRoles(roles) === 'admin'`, which excludes MANAGER. Runtime MANAGER: Approvals group shows no badge (title only), TENANT_ADMIN/HR_ADMIN show `4`.
- **Expected:** Badge counts must be permission-gated and scoped for the right role; managers are primary approvers.
- **Actual:** Manager sees approval queues but never a pending count.
- **Impact:** Managers miss new approvals; workflow entry point is silent.
- **Fix (proposed):** Compute badge visibility from permissions only (`LEAVE_REQUEST_APPROVE`, `ATTENDANCE_REGULARIZATION_REVIEW`, `SHIFT_SWAP_REVIEW`), not from the admin dashboard role; fetch the count endpoint when the badge is visible.
- **Effort:** S
- **Approval needed:** yes

### SB-ROLE-005 — PLATFORM_ADMIN sees tenant Privacy/Erasure items
- **Severity:** HIGH
- **Area:** Role
- **Where:** `DashboardLayout.tsx:156-169`; runtime PLATFORM_ADMIN sidebar
- **Evidence:** PLATFORM_ADMIN has no tenant permissions, yet runtime sidebar shows `My Workspace` with `Privacy Notice` and `Erasure Requests`; all other tenant items are hidden.
- **Expected:** DESIGN_SYSTEM §4.2 "Do not expose platform-level functionality to tenant users" (and inversely platform admin should not get tenant governance screens).
- **Actual:** Ungated items leak into platform admin's workspace.
- **Impact:** Platform admin sees tenant-specific DPDP surfaces with no tenant context; empty/error states likely.
- **Fix (proposed):** Fixed by gating SB-ROLE-001 and moving governance to Compliance; additionally hide tenant-only groups when `roles.includes('PLATFORM_ADMIN')` unless the user also holds a tenant role.
- **Effort:** S
- **Approval needed:** yes

### SB-ROLE-006 — EMPLOYEE cannot see Leave Balances
- **Severity:** MEDIUM
- **Area:** Role
- **Where:** `DashboardLayout.tsx:357-370`
- **Evidence:** Gate is any of `LEAVE_BALANCE_READ`, `LEAVE_BALANCE_READ_TEAM`, `LEAVE_BALANCE_ADJUST`, `LEAVE_BALANCE_INITIALIZE`. Employee holds `LEAVE_BALANCE_SELF_READ` (V23:220) which is not in the list. Runtime EMPLOYEE sidebar hides Leave Balances.
- **Expected:** Employee self-service should expose own balances (DESIGN_SYSTEM Employee section; `LEAVE_BALANCE_SELF_READ` exists).
- **Actual:** Employee has the permission but no sidebar entry (the route also gates on the same four permissions, so the page is unreachable directly too).
- **Impact:** Employees cannot reach their balance ledger except via My Leave if that page embeds it.
- **Fix (proposed):** Add `LEAVE_BALANCE_SELF_READ` to the gate for a self-service balances entry (or confirm My Leave covers balances and document it).
- **Effort:** S
- **Approval needed:** yes

### SB-ROLE-007 — Security settings route has no guard
- **Severity:** HIGH
- **Area:** Role
- **Where:** `frontend/src/routes/index.tsx:349-351`
- **Evidence:** `<SecuritySettingsPage />` is rendered directly with no `RequirePermission` / `RequireRole`, while nav entries require `MFA_MANAGE` or `PLATFORM_ADMIN` (`DashboardLayout.tsx:458,645`).
- **Expected:** Frontend filtering is not a security boundary; every route should also enforce its access gate for UX and defense in depth (DESIGN_SYSTEM §16.3).
- **Actual:** Any authenticated user can type `/dashboard/settings/security` and load the page shell.
- **Impact:** Role gate bypass at UI layer; backend may reject data, but the user sees an unauthorized settings surface or errors.
- **Fix (proposed):** Wrap the route in an `anyPermission` guard allowing `MFA_MANAGE` OR a role guard for `PLATFORM_ADMIN`; align nav and route guards.
- **Effort:** S
- **Approval needed:** yes

### 4.3 Expanded mode

### SB-EXP-001 — Approvals group title truncates at every desktop width
- **Severity:** HIGH
- **Area:** Expanded
- **Where:** `DashboardLayout.tsx:1603-1614` (title span `flex-1 truncate`), width `DashboardLayout.tsx:1742`
- **Evidence:** Runtime measurement at 1440 and 1280: sidebar width **210 px**; title span width 194 px; for `Approvals & Reviews` `scrollWidth > clientWidth` = true; screenshot `docs/assets/sidebar-audit/TENANT_ADMIN-expanded-1440.png` shows `Approvals & R…` with badge `4` and chevron. `Time & Leave Setup` measured not truncated at 210 px.
- **Expected:** DESIGN_SYSTEM §4.2 expanded width 256 px; navigation labels must remain readable and not clipped.
- **Actual:** Only the approval group title truncates because the badge (`4`), chevron, and title share a 194 px row. Hypothesis 1 partially confirmed; hypothesis 15 confirmed.
- **Impact:** Admins cannot read the full group name; the primary workflow group is the least legible.
- **Fix (proposed):** Widen the sidebar to the 256 px contract (or shorten the label to "Approvals") and reserve fixed space for badge + chevron; verify no group title truncates at 1024–1440.
- **Effort:** S
- **Approval needed:** yes

### SB-EXP-002 — Sidebar widths deviate from design tokens
- **Severity:** MEDIUM
- **Area:** Expanded
- **Where:** `DashboardLayout.tsx:1742` (`lg:w-[68px]` / `lg:w-[210px]`), content padding `DashboardLayout.tsx:1798`
- **Evidence:** Runtime expanded width = 210 px; collapsed = 68 px. DESIGN_SYSTEM §4.2: Expanded 256 px, Collapsed 80 px.
- **Expected:** 256 px / 80 px per contract.
- **Actual:** 210 px / 68 px.
- **Impact:** Contract drift; title truncation; collapsed icons and flyout offset (`left: 4.75rem = 76px`) are calibrated to the off-contract width.
- **Fix (proposed):** Choose one: restore 256/80 px or formally amend DESIGN_SYSTEM §4.2 after owner approval. Update flyout `left` and content `lg:pl-*` in the same change.
- **Effort:** S
- **Approval needed:** yes

### SB-EXP-003 — No default-open group on Dashboard and open state is not persisted
- **Severity:** MEDIUM
- **Area:** Expanded
- **Where:** `DashboardLayout.tsx:1079-1081`, `1132-1133`
- **Evidence:** `expandedGroup` = recorded toggle for current history entry, else `groupKeyForPath('/dashboard')` = null. Runtime `/dashboard` screenshot: all 6 groups closed. `polar.sidebar.collapsed` persists only collapse; open group is lost on navigation and reload.
- **Expected:** Predictable default: active route group auto-opens (works) and optionally the first group opens by default; open state persistence is desirable but not required.
- **Actual:** On Dashboard no group is open; on any route the owning group opens automatically. No persistence of open group or scroll position.
- **Impact:** On long trees admins must reopen groups after each search/navigation; muscle memory breaks.
- **Fix (proposed):** Persist the last open group key (per user) alongside collapse; keep active-route auto-open precedence. Add `scrollIntoView({ block: 'nearest' })` for the active item when the group opens.
- **Effort:** S
- **Approval needed:** yes

### SB-EXP-004 — Active group is not scrolled into view
- **Severity:** MEDIUM
- **Area:** Expanded
- **Where:** `DashboardLayout.tsx:1445-1453` (nav scroll), no `scrollIntoView` in file
- **Evidence:** Grep shows no `scrollIntoView`; nav scroll container `overflow-y-auto`. On 1280×720 with a deep route (e.g. Organization item), the opened group can sit below the fold.
- **Expected:** Active route/item must be visible after navigation.
- **Actual:** Group opens in DOM but scroll position stays at previous offset.
- **Impact:** User lands on a page but the sidebar highlight is off-screen.
- **Fix (proposed):** On route change, after group open, scroll active item into view within the nav container.
- **Effort:** S
- **Approval needed:** no

### SB-EXP-005 — Top brand block consumes substantial vertical space without tenant name
- **Severity:** LOW
- **Area:** Expanded
- **Where:** `DashboardLayout.tsx:1413-1439`
- **Evidence:** Expanded header has `px-4 py-4`, logo `h-10`, plus date + time block (`mt-2.5`). Screenshot: brand/date/time block is ~122 px tall. It shows logo, date, time only — no tenant name.
- **Expected:** DESIGN_SYSTEM §16.1 requires org context in header or appropriate nav location; §4.2 does not require a sidebar clock.
- **Actual:** Date/time consumes vertical space; tenant context appears in the header only for users with `ORG_PROFILE_READ` (or in the account menu).
- **Impact:** On 1280×720, ~18% of the sidebar height is branding/clock before navigation starts; tenant identity is absent for managers/employees in the sidebar.
- **Fix (proposed):** Compact the top block (logo + one-line date/time, or move clock to tooltip/header), and show the tenant name under the logo for tenant users (with badge/truncation).
- **Effort:** S
- **Approval needed:** yes

### SB-EXP-006 — Group headers are not sticky; long tree loses context
- **Severity:** LOW
- **Area:** Expanded
- **Where:** `DashboardLayout.tsx:1580-1660`
- **Evidence:** Group `<li>` contains button + content div; no `sticky` class. Tenant Admin tree has 50 items; Organization group alone has 18.
- **Expected:** Long lists should remain navigable; initial task hypothesis 10 asks about scroll-heavy layout on 1280×720.
- **Actual:** Scrolling through an 18-item Organization group moves the group header out of view.
- **Impact:** Users lose track of which group they are in.
- **Fix (proposed):** Make group headers `sticky top-0` within the nav scroll container with navy background and subtle border (optional after IA split reduces group sizes).
- **Effort:** S
- **Approval needed:** no

### SB-EXP-007 — Scrollbar is custom and applied; no overscroll containment
- **Severity:** LOW
- **Area:** Expanded
- **Where:** `frontend/src/styles/globals.css:11-51`; `DashboardLayout.tsx:1445`
- **Evidence:** `.sidebar-scrollbar` defines 5 px white thumb (`rgba(255,255,255,0.2)`), transparent track, hover state. Applied to nav and flyout. No `overscroll-behavior` utility on nav.
- **Expected:** Custom thin scrollbar retained; scroll containment desirable.
- **Actual:** Hypothesis 9 refuted — custom scrollbar is still applied. Scroll container does not set `overscroll-behavior: contain`.
- **Impact:** At the end of the nav list, wheel scroll can chain to the page beneath (minor).
- **Fix (proposed):** Add `overscroll-contain` to the nav scroll container.
- **Effort:** S
- **Approval needed:** no

### 4.4 Collapsed mode and flyouts

### SB-COL-001 — Flyout uses `role="group"` and does not contain focus
- **Severity:** MEDIUM
- **Area:** Collapsed
- **Where:** `DashboardLayout.tsx:801-806` (flyout container); trigger `DashboardLayout.tsx:1493-1497`
- **Evidence:** Flyout has `role="group" aria-labelledby=...`; trigger has `aria-haspopup="true"`, `aria-expanded`, `aria-controls` only when open. Keys handled inside flyout: Escape, ArrowUp/Down, Home/End. No Tab trap; Tab moves into the page behind the fixed flyout.
- **Expected:** Accessible menu pattern (`role="menu"`/`menuitem`) or a focus-contained disclosure; `aria-haspopup="menu"`; task axis F asks for `role="menu"`/`menuitem`.
- **Actual:** Group semantics, arrow-key control works, Escape closes and restores focus to trigger (verified test + code), outside click closes, nav scroll closes; Tab escapes the popup.
- **Impact:** Screen-reader users hear a labelled group, not a menu; keyboard users can tab to hidden page controls while popup is open.
- **Fix (proposed):** Adopt menu semantics (`role="menu"`, links as `menuitem`, `aria-haspopup="menu"`) or trap Tab inside the flyout and return focus; keep existing arrow/Escape behaviour.
- **Effort:** S
- **Approval needed:** yes

### SB-COL-002 — Rail has two active styles
- **Severity:** MEDIUM
- **Area:** Collapsed
- **Where:** `DashboardLayout.tsx:1466-1470` (Dashboard `bg-white/10`), `DashboardLayout.tsx:1529-1535` (group `bg-brand-orange/15`)
- **Evidence:** Code and collapsed screenshot (`TENANT_ADMIN-collapsed-flyout-1280.png`): Dashboard active uses white/10; open/active group uses teal tint; flyout active item uses `bg-white/10` (`DashboardLayout.tsx:827`).
- **Expected:** One canonical active style across expanded, collapsed, and flyout (DESIGN_SYSTEM §4.2: `bg-white/10`, `text-white`, 4 px teal left border).
- **Actual:** Mixed white/10 and teal/15 fills; no teal left border in collapsed/flyout.
- **Impact:** Users cannot tell whether teal fill means "hovered", "open", or "current page".
- **Fix (proposed):** Define one active token pair (e.g., `bg-white/10` + teal left accent/ring) and reuse in expanded item, collapsed rail button, and flyout item; active group can use a subdued variant documented as such.
- **Effort:** S
- **Approval needed:** yes

### SB-COL-003 — Flyout for long groups needs internal scroll and lacks filtering
- **Severity:** LOW
- **Area:** Collapsed
- **Where:** `DashboardLayout.tsx:804` (`max-h-[calc(100vh-1rem)] w-52 overflow-y-auto`), clamp `DashboardLayout.tsx:1150-1160`
- **Evidence:** `Organization` has 18 items; flyout max-height fits viewport and scrolls. Runtime flyout measured width 208 px, left 76 px, top 140 px for My Workspace (7 items).
- **Expected:** Flyout should show a tall group completely or make scrolling obvious.
- **Actual:** Tall groups scroll within a 208 px flyout; no search; top clamp reserves 320 px (`innerHeight - 320`).
- **Impact:** Collapsed admins must scroll a narrow flyout to reach lower Organization items.
- **Fix (proposed):** After IA split (Settings/Organization/Compliance) groups are shorter; ensure flyout top clamps to measured height instead of a fixed 320 px reserve.
- **Effort:** S
- **Approval needed:** yes

### 4.5 Visual and design-system conformance

### SB-VIS-001 — Three active styles exist; expanded style deviates from tokens
- **Severity:** MEDIUM
- **Area:** Visual
- **Where:** `DashboardLayout.tsx:1560-1563` and `1635-1640` (expanded), `1468-1470` and `1531-1533` (collapsed), `826-828` (flyout)
- **Evidence:** Expanded active: `border-brand-orange bg-brand-orange/15 text-white` (links) and `font-medium` (items only; Dashboard link lacks font-medium). DESIGN_SYSTEM §4.2 specifies `bg-white/10 text-white border-l-4 border-brand-orange`. Collapsed and flyout use `bg-white/10`.
- **Expected:** Exactly one active style per contract, consistent across modes (task hypothesis 6).
- **Actual:** Two fills, differing font weights, and no left border in collapsed/flyout. Screenshots confirm a dark teal pill in expanded vs grey-white pill in flyout.
- **Impact:** Inconsistent state language; WCAG "do not rely on colour alone" is only met in expanded mode via the left border.
- **Fix (proposed):** Tokenize active state (`--sidebar-active-bg`, `--sidebar-active-accent`) and apply uniformly; keep left accent or a non-colour indicator in collapsed/flyout.
- **Effort:** S
- **Approval needed:** yes

### SB-VIS-002 — Icon colour palette is ad-hoc (about 20 Tailwind hues)
- **Severity:** MEDIUM
- **Area:** Visual
- **Where:** `DashboardLayout.tsx:105-645` (every `iconClassName`)
- **Evidence:** Group icons use emerald, purple, amber, pink, indigo, slate, rose. Items use blue, emerald, amber, purple, indigo, pink, teal, rose, sky, violet, fuchsia, cyan, green, orange, lime, red, slate, amber-300, rose-300, violet-300 (20+ variants). DESIGN_SYSTEM §3.1 defines only `brand-navy`, `brand-orange`, `brand-orange-strong`, `brand-sidebar`; §3 says developers must not introduce arbitrary colours.
- **Expected:** Token-based palette; no more than a small defined hue set.
- **Actual:** Inline Tailwind colour classes per item, not tokens.
- **Impact:** Visual noise, inconsistent contrast, harder theming; violates §3.
- **Fix (proposed):** Define a sidebar accent token set (≤6 hues) keyed by group; apply one accent per group to its items or neutral slate icons with group accent; remove per-item arbitrary hues.
- **Effort:** M
- **Approval needed:** yes

### SB-VIS-003 — Repeated glyphs make collapsed items and groups indistinguishable
- **Severity:** MEDIUM
- **Area:** Visual
- **Where:** `DashboardLayout.tsx:25-45` imports and item definitions
- **Evidence:** `ShieldCheck` used for Privacy Notice, Erasure Requests, Breach Register, Attendance Policy, Leave Policies, Statutory Leave, Security, Roles & Permissions, Data Retention, Labour Code Config, Platform Breach, Platform Audit, Platform Security, System Health, System & Logs group; `CalendarDays` for My Leave, Shift Roster, Holidays; `Clock` for My Shift, Shifts, Overtime; `Wallet` for Leave Encashment, Leave Balances, Subscription & Usage, Subscription Plans; `Settings2` for Custom Fields, Onboarding Template, Letter Templates, Profile Change Requests.
- **Expected:** DESIGN_SYSTEM §17.2 "Use consistent icons for similar actions" and distinct semantic glyphs; task hypothesis 7.
- **Actual:** Many identical glyphs per group; in collapsed group icons, My Workspace and People & Teams could collide; rail shows only group icons so group glyphs should be unique.
- **Impact:** Collapsed users rely on flyout text; group icons do not identify groups reliably.
- **Fix (proposed):** Assign one unique icon per group and distinct icons per item within a group; cap repeated glyphs to intentional family pairs; verify in collapsed rail at 68–80 px.
- **Effort:** M
- **Approval needed:** yes

### SB-VIS-004 — Badge does not use Badge/StatusBadge and fails contrast at small size
- **Severity:** MEDIUM
- **Area:** Visual
- **Where:** `DashboardLayout.tsx:1606-1611`
- **Evidence:** Inline span `rounded-full bg-red-500 px-1.5 py-0.5 text-[10px] text-white`; no Badge component. White on Tailwind red-500 (`#ef4444`) is ~3.76:1 contrast, below WCAG AA 4.5:1 for 10 px text. `99+` handling present for group badge only; no item badges.
- **Expected:** DESIGN_SYSTEM §3.3 semantic colors (Error = red-100 bg / red-800 text) and shared `Badge`; WCAG 2.2 AA contrast.
- **Actual:** Low-contrast white-on-red pill at 10 px; not using shared component.
- **Impact:** Count is hard to read for low-vision users; inconsistent with status badges elsewhere.
- **Fix (proposed):** Use the shared Badge component with an AA-compliant token pair (e.g., red-600/700 background or light surface with dark text), keep 99+ cap, reserve fixed width to avoid layout shift.
- **Effort:** S
- **Approval needed:** no

### SB-VIS-005 — Brand assets differ from design-system asset names
- **Severity:** LOW
- **Area:** Visual
- **Where:** `DashboardLayout.tsx:1393-1401` (expanded `/brand/polar-hrms-logo-transparent.png`), `DashboardLayout.tsx:1376-1383` (collapsed `/brand/polar-hrms-icon.png`)
- **Evidence:** DESIGN_SYSTEM §2 says expanded uses `logo-lockup.png`, collapsed uses `logo-icon.png`. `frontend/public/brand/` contains `polar-hrms-logo-transparent.png` and `polar-hrms-icon.png`.
- **Expected:** Documented asset names.
- **Actual:** Different file names; rendering works and alt text/link to `/dashboard` are correct (verified in code and screenshots).
- **Impact:** Future asset swaps may target the wrong filename; minor drift.
- **Fix (proposed):** Either rename assets to contract names or update DESIGN_SYSTEM §2 after approval.
- **Effort:** S
- **Approval needed:** yes

### SB-VIS-006 — Sidebar date format contradicts the DD-MM-YYYY convention
- **Severity:** LOW
- **Area:** Visual
- **Where:** `DashboardLayout.tsx:662-677` (`en-GB`, `weekday: short, day: 2-digit, month: short, year: numeric`)
- **Evidence:** Expanded block renders `Sat, 26 Dec 2026`; DESIGN_SYSTEM §15.2 requires `DD-MM-YYYY` presentation (example `06-12-2026`).
- **Expected:** Consistent localisation; task hypothesis 11 notes the top block height and content.
- **Actual:** Short month name format; also clock updates every second (see SB-PERF-001).
- **Impact:** Minor localization inconsistency.
- **Fix (proposed):** Use the shared date utility with `DD-MM-YYYY` (or approve the current readable format) and refresh the clock at a lower cadence (minute boundary).
- **Effort:** S
- **Approval needed:** yes

### SB-VIS-007 — Sign-out label casing is inconsistent between menu and sidebar
- **Severity:** LOW
- **Area:** Visual
- **Where:** `DashboardLayout.tsx:1275` ("Sign out" menu), `DashboardLayout.tsx:1707-1720` ("Sign Out" sidebar), header menu `DashboardLayout.tsx:1299`
- **Evidence:** Sidebar button text "Sign Out"; account menu item "Sign out".
- **Expected:** DESIGN_SYSTEM §4.2 rule 8: navigation labels must remain consistent across modules.
- **Actual:** Different casing.
- **Impact:** Minor polish.
- **Fix (proposed):** Standardize on "Sign out" in sentence case.
- **Effort:** S
- **Approval needed:** no

### 4.6 Accessibility

### SB-A11Y-001 — Expanded group buttons and nav links have no visible focus ring
- **Severity:** MEDIUM
- **Area:** A11y
- **Where:** `DashboardLayout.tsx:1580-1650` (expanded buttons/links), `1460-1465` (collapsed Dashboard link)
- **Evidence:** Only collapsed group button has `focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-orange` (`DashboardLayout.tsx:1530`). Expanded group button, expanded NavLinks, collapsed Dashboard NavLink, flyout links have no focus-visible classes.
- **Expected:** DESIGN_SYSTEM §14.3 visible focus indicators on all interactive elements; §14.2 keyboard navigation.
- **Actual:** Keyboard focus is invisible or browser-default on most sidebar controls.
- **Impact:** Keyboard users lose their place; fails WCAG 2.2.7/2.4.7.
- **Fix (proposed):** Apply one shared focus-visible ring token to every sidebar control (expanded/collapsed/flyout/drawer), using brand-orange with offset on navy.
- **Effort:** S
- **Approval needed:** no

### SB-A11Y-002 — Duplicate landmark names "Main navigation"
- **Severity:** LOW
- **Area:** A11y
- **Where:** `DashboardLayout.tsx:1446` (`<nav aria-label="Main navigation">`), `DashboardLayout.tsx:1740` (`<aside aria-label="Main navigation">`)
- **Evidence:** Both the `<aside>` and inner `<nav>` expose the same accessible name. The Drawer dialog also uses `aria-labelledby="sidebar-title"` whose text is "Main navigation".
- **Expected:** Landmarks should have unique, meaningful labels (e.g., aside "Sidebar", nav "Main navigation").
- **Actual:** Screen readers list two identical "Main navigation" landmarks.
- **Impact:** Harder landmark navigation for screen-reader users.
- **Fix (proposed):** Name the aside "Primary sidebar" or remove its aria-label; keep one navigation landmark.
- **Effort:** S
- **Approval needed:** no

### SB-A11Y-003 — Pending badge count is not announced semantically; rail dot is hidden from AT
- **Severity:** MEDIUM
- **Area:** A11y
- **Where:** `DashboardLayout.tsx:1606-1611` (expanded badge), `DashboardLayout.tsx:1541-1548` (collapsed dot `aria-hidden="true"`)
- **Evidence:** Expanded badge text `4` is read as part of the button name ("Approvals & Reviews 4") with no "pending" context; collapsed rail shows a purely visual red dot with `aria-hidden="true"`. No `aria-live` region.
- **Expected:** Screen-reader-friendly status messages (§14.1); badge count announced as "4 pending"; hidden when zero; live announcement on change.
- **Actual:** Context-free number in expanded mode; no count at all in collapsed mode.
- **Impact:** Screen-reader users do not know what the number means or miss it entirely when collapsed.
- **Fix (proposed):** Add `aria-label` on the group button including "N pending approvals" (or `sr-only` text) and an `sr-only` count on the rail trigger; add a polite live region for count changes.
- **Effort:** S
- **Approval needed:** no

### SB-A11Y-004 — Group titles are not exposed as section headings
- **Severity:** LOW
- **Area:** A11y
- **Where:** `DashboardLayout.tsx:1580-1598`
- **Evidence:** Each group is a `<li><button>` with a `<span>` title; the only heading in the nav is the sr-only `<h2 id="sidebar-title">`.
- **Expected:** Task axis F: group titles announced as section headings (or equivalent structure).
- **Actual:** No `role="heading"`/`<h3>` per group.
- **Impact:** Screen-reader users cannot jump between groups by heading.
- **Fix (proposed):** Expose group headers with `role="heading" aria-level="3"` on the button wrapper or use `<h3><button>`. Ensure the label is not duplicated.
- **Effort:** S
- **Approval needed:** no

### SB-A11Y-005 — Reduced-motion preference is not respected
- **Severity:** LOW
- **Area:** A11y
- **Where:** `DashboardLayout.tsx:1739-1743` (`transition-all duration-300`), `1618-1622` (accordion `transition-all duration-200`)
- **Evidence:** No `motion-safe:`/`motion-reduce:` variants or `prefers-reduced-motion` media query in globals.css.
- **Expected:** DESIGN_SYSTEM §18.2: respect the user's reduced-motion preferences.
- **Actual:** Sidebar width and accordion transitions always animate.
- **Impact:** Discomfort for motion-sensitive users; contract gap.
- **Fix (proposed):** Add `motion-reduce:transition-none` to sidebar/collapse/accordion transitions or a global `prefers-reduced-motion` rule.
- **Effort:** S
- **Approval needed:** no

### 4.7 Behaviour and performance

### SB-PERF-001 — 1 Hz clock ticks re-render the whole layout
- **Severity:** MEDIUM
- **Area:** Perf
- **Where:** `DashboardLayout.tsx:1114-1118` (`setInterval(..., 1000)` updating `now`)
- **Evidence:** `now` state lives in `DashboardLayout`; every tick re-renders the sidebar, nav filter, search index, badges, and header.
- **Expected:** Navigation shell should not rerender once per second; clock should be isolated or use minute granularity.
- **Actual:** Full shell render every second. `visibleGroups` and `canAccess` are recomputed each render (SB-PERF-002).
- **Impact:** Wasted CPU on every screen, including low-power devices; interacts with event listeners/timeouts.
- **Fix (proposed):** Move the clock into a small `SidebarClock` component or update only at minute boundaries (`setTimeout` aligned to next minute); memoize nav derivation.
- **Effort:** S
- **Approval needed:** no

### SB-PERF-002 — Permission filtering is recomputed on every render
- **Severity:** LOW
- **Area:** Perf
- **Where:** `DashboardLayout.tsx:1215-1233`
- **Evidence:** `canAccess` defined inline; `visibleGroups = NAVIGATION_GROUPS.map(...).filter(...)` runs on each render; no `useMemo` on `visibleGroups`, `visibleItems`, `searchEntries`, `actionEntries`.
- **Expected:** Nav list derivation memoized on `user.permissions` / `user.roles`.
- **Actual:** O(items × permissions) each render, amplified by 1 Hz clock.
- **Impact:** Minor CPU on route change and clock ticks; scales as nav grows.
- **Fix (proposed):** Wrap permission derivation in `useMemo` keyed on user id/permissions/roles; extract gating into a pure helper.
- **Effort:** S
- **Approval needed:** no

### SB-PERF-003 — Badge query is disabled and depends on cached dashboard data
- **Severity:** MEDIUM
- **Area:** Perf
- **Where:** `DashboardLayout.tsx:1100-1113`
- **Evidence:** `useQuery({ queryKey: ['dashboard','admin'], queryFn: fetchAdminDashboard, enabled: false, staleTime: 60_000 })`. The badge reads `badgeQuery.data` only. Only `LeaveApprovalsPage.tsx:113` and `RegularizationReviewPage.tsx:81` invalidate `['dashboard','admin']`; `AdminDashboard.tsx:76` fetches the same key. If a user deep-links to another page, the query never runs; badge is absent until the admin dashboard mounts.
- **Expected:** Pending counts load wherever the sidebar renders for an approver and refresh after approval actions (task axis G).
- **Actual:** Badge appears only after the admin dashboard query populates; deep links show no count until visiting Dashboard; shift-swap review and other actions do not invalidate.
- **Impact:** Stale or missing approval counts; task hypothesis 14 and axis G confirmed.
- **Fix (proposed):** Enable the query when `canSeeApprovalBadges` (or a dedicated lightweight counts endpoint), set an appropriate `refetchInterval`/focus refetch, and invalidate on every approval mutation (leave, regularization, shift swap, attendance).
- **Effort:** M
- **Approval needed:** yes

### SB-PERF-004 — Collapse persists; open group and scroll position do not
- **Severity:** LOW
- **Area:** Perf
- **Where:** `DashboardLayout.tsx:1075-1077` (`readCollapsed`), `1119-1125` (localStorage), `1079-1081` (openGroup)
- **Evidence:** `polar.sidebar.collapsed` is read on init and written on change. Open group stores `{ entryKey, key }` per history entry only; no storage key for it or scroll offset.
- **Expected:** Task axis G: persistence of collapsed state (verified), active group and last scroll (not present).
- **Actual:** Collapse survives reload; open group resets to active route group; scroll resets.
- **Impact:** Minor UX inconsistency for long trees.
- **Fix (proposed):** Persist last open group; restore scroll for the active group if it fits.
- **Effort:** S
- **Approval needed:** no

### 4.8 Workflow awareness

### SB-WF-001 — No per-item pending badges on approval queues
- **Severity:** MEDIUM
- **Area:** Workflow
- **Where:** `DashboardLayout.tsx:230-291`; only `group.key === 'approvals'` renders a badge (`1606`, `1541`)
- **Evidence:** Leave Approvals and Regularization Review rows have no badge; the group badge sums `pendingApprovals + pendingRegularizations`.
- **Expected:** Task axis H: approval items surface pending counts per item and/or group.
- **Actual:** Group-level aggregate only; users cannot see which queue holds the work.
- **Impact:** Approvers open queues blindly; badge is not actionable by queue.
- **Fix (proposed):** Add per-item counts (`Leave Approvals`: leave pending, `Regularization Review`: reg pending) when data exists; keep group sum for collapsed mode; hide zeros.
- **Effort:** M
- **Approval needed:** yes

### SB-WF-002 — Manager approver receives no pending count
- **Severity:** HIGH (cross-ref SB-ROLE-004)
- **Area:** Workflow
- **Where:** `DashboardLayout.tsx:1094-1099`
- **Evidence:** Runtime MANAGER sidebar has no badge on Approvals group while TENANT_ADMIN and HR_ADMIN show 4.
- **Expected:** Any user with approval queues sees their pending count; "Pending Approvals" is the primary workflow entry.
- **Actual:** Manager workflow entry point has no count.
- **Impact:** Managers miss approvals; inconsistent workflow awareness across roles.
- **Fix (proposed):** Gate badge on permissions, not `isAdminDashboard`; scope counts to the approver's data.
- **Effort:** S
- **Approval needed:** yes

### SB-WF-003 — Badge aggregates two queues without scope/meaning
- **Severity:** LOW
- **Area:** Workflow
- **Where:** `DashboardLayout.tsx:1106-1113`
- **Evidence:** `pendingApprovalBadge = pendingLeaveBadge + pendingRegularizationBadge`; no label distinguishing sources.
- **Expected:** Badge count has a clear scope (leave + regularization) and is permission-gated per queue.
- **Actual:** Sum shown whenever the user has either permission; if a user has only regularization review but cached leave count is present, leave count is still added.
- **Impact:** Misleading count for single-queue reviewers.
- **Fix (proposed):** Sum only counts for permissions the user holds; expose a tooltip/aria-label "3 leave, 1 regularization pending".
- **Effort:** S
- **Approval needed:** no

### SB-WF-004 — Approvals ordering does not follow approval priority
- **Severity:** MEDIUM (cross-ref SB-IA-007)
- **Area:** Workflow
- **Where:** `DashboardLayout.tsx:232-290`
- **Evidence:** Muster Roll precedes Regularization Review; Overtime and Missing Punches follow it.
- **Expected:** Highest-priority actionable queues first for managers and HR.
- **Actual:** Reporting items interleaved with queues.
- **Impact:** Daily approver path is longer.
- **Fix (proposed):** Apply approved IA order (Pending Approvals → Leave Approvals → Regularization Review → Attendance Review → monitoring items).
- **Effort:** S
- **Approval needed:** yes

### SB-WF-005 — Badge refresh depends on page-level invalidation
- **Severity:** MEDIUM (cross-ref SB-PERF-003)
- **Area:** Workflow
- **Where:** `frontend/src/modules/leave/LeaveApprovalsPage.tsx:113`, `frontend/src/modules/attendance/RegularizationReviewPage.tsx:81`, `DashboardLayout.tsx:1100-1113`
- **Evidence:** Only leave and regularization review pages invalidate `['dashboard','admin']`. Shift swap review, approval inbox, and attendance actions were not found to invalidate the key.
- **Expected:** Supporting `ApprovalInboxPage` (any of 4 permissions) and shift-swap review refresh the sidebar count.
- **Actual:** Count can remain stale after actions performed outside Leave Approvals or Regularization Review.
- **Impact:** Users see outdated counts after acting on approvals, eroding trust in the badge.
- **Fix (proposed):** Centralize pending-count query invalidation in a shared mutation hook or invalidate `['dashboard','admin']` from every approval mutation.
- **Effort:** S
- **Approval needed:** no

---

## 5. Verified-good checklist

- **Every group is permission-filtered through item gates:** `visibleGroups` filters items with `canAccess` then drops empty groups (`DashboardLayout.tsx:1228-1233`). The historic `System` group bypass is fixed: System items (Operations, Reports, Audit Log) are individually gated and System disappears for roles without them (verified: EMPLOYEE/MANAGER screenshots show no System group; existing tests assert HR/manager/employee/platform visibility).
- **Collapse persistence:** `polar.sidebar.collapsed` read/write with try/catch (`DashboardLayout.tsx:653-659`, `1119-1125`).
- **Drawer accessibility:** closed drawer uses `hidden` + `aria-hidden`; open drawer locks body scroll, traps Tab, closes on Escape/backdrop, restores focus to trigger (`Drawer.tsx:37-104`). Runtime drawer visible at 390 px for 4 roles; `DashboardLayout.test.tsx` covers mobile drawer open/toggle.
- **Collapsed keyboard flyout:** ArrowUp/ArrowDown from trigger opens flyout and focuses first/last link; Home/End/Arrows inside; Escape closes and returns focus to trigger; outside click and nav scroll dismiss (`DashboardLayout.tsx:735-790`, `1490-1520`, tests).
- **Tooltip on hover and focus:** `Tooltip` opens on mouse enter and focus, uses fixed positioning for the right side so the scroll container does not clip it (`Tooltip.tsx:37-96`), used on Dashboard rail item with `delay=200`.
- **Custom thin scrollbar retained:** `.sidebar-scrollbar` in `globals.css:11-51` applied to nav and flyout (hypothesis 9 refuted).
- **Header/footer pinned:** aside is `flex-col`; nav is `min-h-0 flex-1 overflow-y-auto`; brand block and account footer are `shrink-0` (`DashboardLayout.tsx:1444-1445`, `1676-1677`, `1734-1743`).
- **Role label is dynamic:** bottom block uses `primaryRoleLabel(user.roles)` from `roleLabels.ts:27-30`; not hardcoded. Header account menu uses the same `roleLabel` variable (single source) (`DashboardLayout.tsx:1291`, `1679-1695`, `1812-1830`). Hypothesis 13 confirmed good.
- **Brand link/alt:** logo links to `/dashboard` with `aria-label`, image has `alt="POLAR HRMS"` in both expanded and collapsed headers.
- **`aria-expanded` on group buttons and rail triggers; `aria-controls` present in expanded mode; `aria-current` provided by React Router `NavLink` for active links.**
- **`aria-label` on nav landmark and rail triggers; `aria-haspopup` on rail triggers and account menu; account menu uses `role="menu"`/`menuitem` with Arrow/Home/End/Escape/outside click and focus return (`Menu.tsx`).**
- **Skip link to `#main` present and focus-visible (`DashboardLayout.tsx:1736-1739`).**
- **Flyout not clipped:** uses `position: fixed`, `z-50`, max-height calc, top clamped (`DashboardLayout.tsx:798-806`, `1145-1160`); runtime flyout box 208×? at left 76, top 140.
- **Only one group open at a time (accordion)** and active route auto-opens its owning group (`DashboardLayout.tsx:1079-1081`, `1132-1133`); hypothesis 10 verified for default/active behaviour.
- **Tests cover role visibility, mobile drawer, keyboard flyout, badges, account menu, skip link, search (Ctrl+K)** in `DashboardLayout.test.tsx`.

---

## 6. Open questions for the owner

| # | Question | Recommended default |
|---|---|---|
| Q1 | Should Privacy Notice stay visible to all roles (for consent capture) while admin notice editing is gated? | Yes — keep consent page accessible to all; gate notice editing and move Erasure/Breach to Compliance (admin/HR). |
| Q2 | Should EMPLOYEE see read-only Leave Types/Policies/Statutory pages, or only via My Leave? | Hide from sidebar; keep read-only policy view linked from My Leave. |
| Q3 | Should MANAGER see Organization master-data screens? | Keep only Org Chart (and My Team); hide masters unless business requires read access. |
| Q4 | Should the sidebar keep 210 px/68 px or move to DESIGN_SYSTEM's 256 px/80 px? | Move to 256/80 px to fix truncation and match contract. |
| Q5 | Should a `Shifts` group be created, or should Shifts live under Time & Attendance? | Create a `Shifts` group (clear setup mental model, short flyouts). |
| Q6 | Should the sidebar clock be kept at all? | Compact it to a single line or move to the header; refresh per minute. |
| Q7 | Should `Notifications` be added to the sidebar? | Add under My Workspace gated by `NOTIFICATION_READ`. |
| Q8 | Is role-based badge scope self/team/tenant per role intentional? | Manager = team scope, HR/Tenant = tenant scope; document per role. |
| Q9 | Should active state use white/10 + teal left border (contract) or teal/15 pill (current)? | Contract style: `bg-white/10`, left accent; add token for active. |

---

## 7. Appendix

### Commands run

- `git rev-parse --short HEAD` → `4b8c3a2`
- `git status --porcelain --untracked-files=all` → empty at audit start; after audit shows only `docs/audit/*` and `docs/assets/sidebar-audit/*` (untracked)
- `git branch --show-current` → `stabilize/2026-12-17`
- `curl http://localhost:8080/api/v1/health` → `{"status":"UP","service":"polar-hrms",...}`
- `curl http://[::1]:5173` → 200
- `npx playwright --version` → 1.65.2
- Temporary Playwright audit scripts were run then removed; they logged in as each role, expanded all groups, measured widths/truncation/flyout/mobile, and captured screenshots. No secrets printed.

### Screenshots captured (`docs/assets/sidebar-audit/`)

- Per role `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE`, `PLATFORM_ADMIN`:
  - `<ROLE>-expanded-1440.png`
  - `<ROLE>-expanded-all-1440.png`
  - `<ROLE>-collapsed-1280.png`
  - `<ROLE>-collapsed-flyout-1280.png`
- Mobile drawer at 390 px: `TENANT_ADMIN`, `HR_ADMIN`, `MANAGER`, `EMPLOYEE` (platform admin capture timed out; see Limitations).

### Files inspected

- `README.md` (PRD), `docs/DESIGN_SYSTEM.md` (§2, §3, §4, §14–§18), `docs/ARCHITECTURE.md`, `docs/API_DESIGN.md`, `docs/CHANGELOG.md` (via search/headers)
- `frontend/src/layouts/DashboardLayout.tsx`, `DashboardLayout.test.tsx`
- `frontend/src/routes/index.tsx`
- `frontend/src/auth/AuthContext.tsx`, `frontend/src/auth/roleLabels.ts`
- `frontend/src/components/RequirePermission.tsx`
- `frontend/src/components/ui/Tooltip.tsx`, `Drawer.tsx`, `Menu.tsx`
- `frontend/src/modules/dashboard/dashboardRoles.ts`
- `frontend/src/styles/globals.css`, `tokens.css`
- `frontend/e2e/support/sidebar.ts`, `frontend/package.json`
- Backend seeder and role grants: `DemoTenantSeeder.java`, `DemoTenantBaselineProvisioner.java`, `V3__create_iam_module.sql`, `V12`, `V15`, `V19`, `V23`, `V24`, `V26`, `V41`, `V70`, `V75`, `V78`, `V83`, `V85`, `V98`, `V99`, `V102`, `V104`, `V116`, `V118`
- `frontend/src/modules/privacy/PrivacyNoticePage.tsx`, `ErasureRequestsPage.tsx` (intent check: consent capture + admin erasure workflow)
- `frontend/src/modules/leave/LeaveApprovalsPage.tsx`, `frontend/src/modules/attendance/RegularizationReviewPage.tsx`, `frontend/src/modules/dashboard/AdminDashboard.tsx` (badge cache/invalidation)

### Assumptions

- Route guards are frontend UX gates; backend authorization remains the security boundary. Findings about ungated routes describe UI exposure/navigation, not backend enforcement.
- Permission sets used in the role matrix are derived from the current Flyway seed chain on a clean database; custom tenant roles (V121) may alter effective sets at runtime.
- Widths are fixed by Tailwind classes (`lg:w-[210px]`/`lg:w-[68px]`), so measurements at 1440/1280 apply to 1024 and 768 desktop widths.
- The seeded tenant admin email `asha.rao@polar.org` was used.

---

## Implementation plan

The numbered, approval-ready change plan is in [`docs/audit/SIDEBAR_IMPLEMENTATION_PLAN.md`](./SIDEBAR_IMPLEMENTATION_PLAN.md).

---

## 8. Final remediation status (2026-12-26)

Status legend: **Fixed** = the change is in place with the named test or fresh
screenshot; **Partial** = only part of the finding is addressed; **Not verified**
= no proof. Line numbers refer to the final working tree. All screenshots are in
`docs/assets/sidebar-audit/` unless stated otherwise.

| ID | File and line changed | Test name or screenshot that proves it | Status |
|---|---|---|---|
| SB-IA-001 | `frontend/src/layouts/DashboardLayout.tsx:183-253,517-538` | `shows the exact TENANT_ADMIN sidebar`; `keeps Erasure Requests once: in Compliance for erasure managers, in My Workspace otherwise`; `EMPLOYEE-expanded-1440.png` | Fixed |
| SB-IA-002 | `DashboardLayout.tsx:313-354,356-443` | `shows the exact MANAGER sidebar`; `shows the exact HR_ADMIN sidebar`; `TENANT_ADMIN-expanded-all-1440.png` | Fixed |
| SB-IA-003 | `DashboardLayout.tsx:255-311` | `shows the exact MANAGER sidebar`; `MANAGER-expanded-1440.png` | Fixed |
| SB-IA-004 | `DashboardLayout.tsx:540-609,275-281` | `shows the exact TENANT_ADMIN sidebar`; `TENANT_ADMIN-expanded-all-1440.png` | Fixed |
| SB-IA-005 | `DashboardLayout.tsx:356-443` | `shows the exact EMPLOYEE sidebar`; `shows the exact HR_ADMIN sidebar`; `EMPLOYEE-expanded-1440.png` | Fixed |
| SB-IA-006 | `DashboardLayout.tsx:546-551,711-716`; `frontend/src/routes/index.tsx:355-359`; `frontend/src/components/RequirePermission.tsx:67-76` | `refuses /dashboard/settings/security without MFA_MANAGE or PLATFORM_ADMIN`; `allows /dashboard/settings/security for a platform administrator`; `shows the exact PLATFORM_ADMIN sidebar`; `PLATFORM_ADMIN-expanded-1440.png` | Fixed |
| SB-IA-007 | `DashboardLayout.tsx:319-354` | `shows the exact HR_ADMIN sidebar`; `shows the exact TENANT_ADMIN sidebar`; `HR_ADMIN-expanded-1440.png` | Fixed |
| SB-IA-008 | `DashboardLayout.tsx:231-236`; `routes/index.tsx:491-495` | `shows the exact EMPLOYEE sidebar`; `EMPLOYEE-expanded-1440.png` | Fixed |
| SB-IA-009 | `docs/audit/SIDEBAR_AUDIT.md:24,32,838` | Login matrix rows use `asha.rao@polar.org`; all Playwright login helpers use it; `authenticated key pages have no serious or critical axe violations` passed | Fixed |
| SB-ROLE-001 | `DashboardLayout.tsx:148-176,238-250,530-534`; `routes/index.tsx:507-520`; `RequirePermission.tsx:58-65` | `keeps Erasure Requests once...`; `lets an employee open Erasure Requests and hides approval controls`; `refuses %s for PLATFORM_ADMIN` | Fixed |
| SB-ROLE-002 | `DashboardLayout.tsx:383-419` | `shows the exact EMPLOYEE sidebar`; `refuses %s without the write permission even with read permissions`; `EMPLOYEE-expanded-1440.png` | Fixed |
| SB-ROLE-003 | `DashboardLayout.tsx:452-515` | `shows the exact MANAGER sidebar`; `MANAGER-expanded-1440.png` | Fixed |
| SB-ROLE-004 | `DashboardLayout.tsx:1253-1271` | `shows a manager badge from team-scoped manager dashboard counts`; `MANAGER-expanded-all-1440.png` | Fixed |
| SB-ROLE-005 | `DashboardLayout.tsx:148-151,167-169,238-250,530-534` | `shows the exact PLATFORM_ADMIN sidebar`; `refuses %s for PLATFORM_ADMIN`; `PLATFORM_ADMIN-expanded-1440.png` | Fixed |
| SB-ROLE-006 | No sidebar entry added (`DashboardLayout.tsx:411-421` unchanged); balances stay on My Leave (`frontend/src/modules/leave/MyLeavePage.tsx:110-112`); documented here | `shows balances and own requests`; `My Leave shows balances and no stale seeded request for the admin`; `shows the exact EMPLOYEE sidebar` | Fixed (accepted alternative: My Leave covers balances) |
| SB-ROLE-007 | `routes/index.tsx:355-359`; `RequirePermission.tsx:67-76` | `refuses /dashboard/settings/security without MFA_MANAGE or PLATFORM_ADMIN`; `allows /dashboard/settings/security for a platform administrator` | Fixed |
| SB-EXP-001 | `DashboardLayout.tsx:1814,1953-1957`; `frontend/src/styles/tokens.css:35-36` | `TENANT_ADMIN-expanded-1440.png`; `HR_ADMIN-expanded-1440.png`; measured no group-title truncation at 1024/1280/1440 | Fixed |
| SB-EXP-002 | `DashboardLayout.tsx:1953-1957,1967-1972`; `tokens.css:35-36` | Same screenshots; measured 256 px expanded / 80 px collapsed at 1024/1280/1440 | Fixed |
| SB-EXP-003 | `DashboardLayout.tsx:721-755,1333-1337,1800-1804` | `remembers the open group per user and restores it on reload` | Fixed |
| SB-EXP-004 | `DashboardLayout.tsx:1339-1342` | `scrolls the active sidebar link into view on a deep link` | Fixed |
| SB-EXP-005 | `DashboardLayout.tsx:1564-1613,1600-1606` | `shows the tenant name in the expanded sidebar top block and falls back to the slug`; `shows the date as DD-MM-YYYY in the sidebar top block`; `TENANT_ADMIN-expanded-1440.png` | Fixed |
| SB-EXP-006 | `DashboardLayout.tsx:1794` | `keeps group headers sticky and contains scroll inside the sidebar nav`; `TENANT_ADMIN-expanded-all-1440.png` | Fixed |
| SB-EXP-007 | `DashboardLayout.tsx:955,1645` | `keeps group headers sticky and contains scroll inside the sidebar nav` (asserts `overscroll-contain`); `EMPLOYEE-collapsed-flyout-1280.png` | Fixed |
| SB-COL-001 | `DashboardLayout.tsx:848-930,951-958,1700-1712` | `keeps Tab inside the collapsed flyout and uses group semantics, not menu semantics`; `opens the collapsed rail flyout with the keyboard and restores focus on Escape`; e2e `traps Tab inside the collapsed flyout and restores focus on Escape` | Fixed |
| SB-COL-002 | `DashboardLayout.tsx:111-112,983-986,1739-1741,1805-1808` | `EMPLOYEE-collapsed-flyout-1280.png`; `TENANT_ADMIN-expanded-1440.png`; `TENANT_ADMIN-collapsed-1280.png` | Fixed |
| SB-COL-003 | `DashboardLayout.tsx:832-836,920-925` | e2e `keeps the longest collapsed flyout inside a 720px viewport and scrolls to every item`; `EMPLOYEE-collapsed-flyout-1280.png`; `TENANT_ADMIN-collapsed-flyout-1280.png` | Fixed |
| SB-VIS-001 | `DashboardLayout.tsx:111-112,983-986,1739-1741,1805-1808` | `TENANT_ADMIN-expanded-1440.png`; `TENANT_ADMIN-collapsed-flyout-1280.png`; one `ACTIVE_ITEM` style in all modes | Fixed |
| SB-VIS-002 | `DashboardLayout.tsx:98-107,183-716`; `tokens.css:37-42` | `TENANT_ADMIN-collapsed-1280.png`; `TENANT_ADMIN-expanded-all-1440.png`; six accent tokens, one per group | Fixed |
| SB-VIS-003 | `DashboardLayout.tsx:174-716` | `TENANT_ADMIN-collapsed-1280.png`; `TENANT_ADMIN-expanded-all-1440.png`; unique group icons, unique icons inside each group | Fixed |
| SB-VIS-004 | `frontend/src/components/ui/Badge.tsx:11`; `DashboardLayout.tsx:811-823,996,1816` | `caps a large badge at 99+`; `shows per-item counts on Leave Approvals and Regularization Review`; `TENANT_ADMIN-expanded-1440.png` | Fixed |
| SB-VIS-005 | `DashboardLayout.tsx:1569,1586`; `docs/DESIGN_SYSTEM.md:114-125,156,162,166` | `documents every referenced /brand asset in DESIGN_SYSTEM section 2 and ships each file`; `TENANT_ADMIN-expanded-1440.png`; `PLATFORM_ADMIN-collapsed-1280.png` | Fixed |
| SB-VIS-006 | `DashboardLayout.tsx:763-805` | `shows the date as DD-MM-YYYY in the sidebar top block` | Fixed |
| SB-VIS-007 | `DashboardLayout.tsx:1443,1466,1922-1928` | `exposes a skip link and an account menu with sign out`; `HR_ADMIN-expanded-1440.png` | Fixed |
| SB-A11Y-001 | `DashboardLayout.tsx:109-116,1596,1611,1624,1672,1739,1770,1805,1848,1899,1923,1976,1985,2042`; `frontend/src/components/ui/Menu.tsx:144` | `gives every expanded sidebar control the shared teal focus ring`; `gives every collapsed rail and flyout control the shared teal focus ring`; `uses brand-navy focus rings on light header controls and keeps teal on the navy sidebar`; `uses the darker brand-navy focus ring on menu items on the light panel`; e2e `shows visible focus rings on expanded, collapsed and flyout sidebar controls` | Fixed |
| SB-A11Y-002 | `DashboardLayout.tsx:1646,1952` | `names the sidebar landmark Primary sidebar and the nav Main navigation` | Fixed |
| SB-A11Y-003 | `DashboardLayout.tsx:811-829,1657-1661,1691-1697,1816` | `announces pending approval counts in a polite live region`; e2e `announces approval counts in a polite live region`; `shows per-item counts on Leave Approvals and Regularization Review` | Fixed |
| SB-A11Y-004 | `DashboardLayout.tsx:1699,1794` | Exact-role tests read `heading` level 3 via `visibleSidebarGroups`; e2e `collapsed sidebar and open flyout have no serious or critical axe violations` | Fixed |
| SB-A11Y-005 | `DashboardLayout.tsx:983,1672,1739,1770,1805,1819,1829,1848,1923,1953,1967` | `turns off sidebar transitions when reduced motion is preferred`; e2e `honours reduced motion for sidebar transitions` | Fixed |
| SB-PERF-001 | `DashboardLayout.tsx:777-805,1604,1639` | `ticks the sidebar clock at minute cadence, not once per second` | Fixed |
| SB-PERF-002 | `DashboardLayout.tsx:1280-1293`; `frontend/src/layouts/sidebarAccess.ts:18-46` | `does not recompute permission filtering on unrelated re-renders` (asserts item gating runs once on mount and not again after unrelated group/collapse re-renders) | Fixed |
| SB-PERF-003 | `DashboardLayout.tsx:1253-1271,2021` | `loads approval counts on a deep link without visiting the dashboard page`; `shows a manager badge from team-scoped manager dashboard counts` | Fixed |
| SB-PERF-004 | `DashboardLayout.tsx:721-755,1297-1303,1333-1337` | `remembers the open group per user and restores it on reload`; `scrolls the active sidebar link into view on a deep link` | Fixed |
| SB-WF-001 | `DashboardLayout.tsx:331-345,970-996,1852-1860` | `shows per-item counts on Leave Approvals and Regularization Review`; `TENANT_ADMIN-expanded-all-1440.png` | Fixed |
| SB-WF-002 | `DashboardLayout.tsx:1253-1271` | `shows a manager badge from team-scoped manager dashboard counts` | Fixed |
| SB-WF-003 | `DashboardLayout.tsx:1277-1293,1691-1697` | `sums only permitted queues and labels each queue in the group count` | Fixed |
| SB-WF-004 | `DashboardLayout.tsx:319-354` | `shows the exact HR_ADMIN sidebar`; `shows the exact TENANT_ADMIN sidebar`; `HR_ADMIN-expanded-1440.png` | Fixed |
| SB-WF-005 | `frontend/src/modules/dashboard/dashboardCache.ts:6-9`; `LeaveApprovalsPage.tsx:114`; `RegularizationReviewPage.tsx:82`; `ShiftSwapPage.tsx:108`; `OvertimePage.tsx:319`; `EmployeeChangeRequestsPage.tsx:48`; `LeaveEncashmentPage.tsx:125`; `ErasureRequestsPage.tsx:287`; `MissingPunchesPage.tsx:102`; `AttendanceDetailPage.tsx:166` | `invalidates both admin and manager dashboard count caches`; `refreshes sidebar approval counts after approve and reject` (`LeaveApprovalsPage`, `RegularizationReviewPage`, `OvertimePage`, `EmployeeChangeRequestsPage`, `LeaveEncashmentPage`); `refreshes sidebar approval counts after approve, reject, accept, decline and cancel` (`ShiftSwapPage`); `refreshes sidebar approval counts after erasure approve, reject and execute` (`ErasureRequestsPage`); `refreshes sidebar approval counts after regularizing a missing punch` (`MissingPunchesPage`); `refreshes sidebar approval counts after saving a correction` (`AttendanceDetailPage`) | Fixed |
