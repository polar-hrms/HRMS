# Sidebar Implementation Plan — For Owner Approval

- **UTC timestamp:** 2026-12-26T07:25:00Z
- **Branch:** `stabilize/2026-12-17`
- **HEAD short SHA:** `4b8c3a2`
- **Working tree at plan creation:** clean at audit start; audit outputs (`docs/audit/*`, `docs/assets/sidebar-audit/*`) are the only untracked files.
- **Source audit:** [`docs/audit/SIDEBAR_AUDIT.md`](./SIDEBAR_AUDIT.md)

> **Banner: FOR OWNER APPROVAL BEFORE ANY CODE CHANGE.** This plan is a proposal only. No application code, migration, or existing doc has been modified. Each numbered `CHANGE-xx` below is an independent approval item; approve, reject, or amend each one separately. Items marked **Owner decision required: yes** change information architecture, role gating, or visual tokens and must be approved explicitly before implementation.
>
> **SUPERSEDED (2026-12-26 implementation):** Erasure gating, read-permission gates, and flyout menu roles in this proposal were superseded by the implemented code. See §15 for the superseded rules and the status of acceptance criteria 1–16.

---

## 1. North star

The sidebar is the application's primary workflow entry point. A **good sidebar** for POLAR HRMS is a role-aware, compact navigation rail that: shows each role only the surfaces it can act on; groups items by a single mental model (personal workspace, people, approvals, time & attendance, organization, compliance, settings, system, platform); makes pending work obvious at group and item level without layout jump; works identically in expanded, collapsed-flyout, and mobile-drawer modes; meets WCAG 2.2 AA with visible focus and announced counts; and uses one icon set with one documented accent palette and one canonical active style derived from design tokens.

---

## 2. Approval summary

| ID | Title | Closes findings | Scope | Effort | Owner decision required |
|---|---|---|---|---|---|
| CHANGE-01 | Define sidebar tokens and one canonical active/hover/focus style across modes | SB-VIS-001, SB-COL-002, SB-A11Y-001, SB-A11Y-005 | Visual / A11y | S | **Yes** (recommended: approve contract style `bg-white/10` + teal left accent, tokenized) |
| CHANGE-02 | Fix sidebar width and group-header layout so no group title truncates | SB-EXP-001, SB-EXP-002 | Expanded / Visual | S | **Yes** (recommended: move to 256 px expanded / 80 px collapsed per DESIGN_SYSTEM §4.2) |
| CHANGE-03 | Adopt a token-based icon palette (≤6 hues) and de-duplicate glyphs | SB-VIS-002, SB-VIS-003 | Visual | M | **Yes** (recommended: one accent per group, neutral default for items, unique group glyphs) |
| CHANGE-04 | Gate every nav item and route; close Privacy/Erasure/Security leaks **(Erasure gating superseded — see §15)** | SB-ROLE-001, SB-ROLE-005, SB-ROLE-007, SB-IA-006 | Role | S | **Yes** (recommended: gate Erasure with `PRIVACY_ERASURE_MANAGE`; guard Security route; keep consent notice open) |
| CHANGE-05 | Correct Employee/Manager scope (leave setup, org masters, leave balances) **(read-permission gates superseded — see §15)** | SB-ROLE-002, SB-ROLE-003, SB-ROLE-006 | Role | M | **Yes** (recommended: hide setup screens from Employee; Manager sees Org Chart only; add self balances entry) |
| CHANGE-06 | Restructure to proposed IA: Compliance, People, Shifts groups and Workspace cleanup | SB-IA-001, SB-IA-003, SB-ROLE-001 | IA | M | **Yes** |
| CHANGE-07 | Move operational items out of Approvals and fix approval ordering | SB-IA-002, SB-IA-007, SB-WF-004 | IA / Workflow | S | **Yes** |
| CHANGE-08 | Extract Settings group from Organization | SB-IA-004 | IA | S | **Yes** |
| CHANGE-09 | Add Notifications entry (or document header-only access) | SB-IA-008 | IA | S | **Yes** (recommended: add Notifications under My Workspace gated by `NOTIFICATION_READ`) |
| CHANGE-10 | Collapsed flyout semantics, focus containment, and long-group handling **(flyout menu roles superseded — see §15)** | SB-COL-001, SB-COL-003 | Collapsed / A11y | S | **Yes** (recommended: `role="menu"`/`menuitem`, trap Tab, keep arrow keys and Escape) |
| CHANGE-11 | Event badges: per-item counts, Manager inclusion, permission-scoped sum, AA badge, live region | SB-ROLE-004, SB-WF-001, SB-WF-002, SB-WF-003, SB-A11Y-003, SB-VIS-004 | Workflow / Visual / A11y | M | **Yes** (recommended: approvals = permission-gated; per-item badges; shared Badge) |
| CHANGE-12 | Pending-count query: enable for approvers, refresh and invalidate on every approval action | SB-PERF-003, SB-WF-005 | Workflow / Perf | M | **Yes** (recommended: dedicated lightweight counts request + invalidation) |
| CHANGE-13 | Persist open group, scroll active item into view, sticky group headers | SB-EXP-003, SB-EXP-004, SB-EXP-006, SB-PERF-004 | Expanded | S | No |
| CHANGE-14 | Clock/runtime performance: memoize nav, minute-boundary clock, fix date format | SB-PERF-001, SB-PERF-002, SB-VIS-006 | Perf / Visual | S | **Yes** (recommended: `DD-MM-YYYY` date per §15, minute refresh) |
| CHANGE-15 | Compact top block, show tenant context, align brand assets | SB-EXP-005, SB-VIS-005 | Expanded / Visual | S | **Yes** (recommended: show tenant name under logo; single-line date/time; confirm asset names) |
| CHANGE-16 | Accessibility landmarks, group headings, sign-out casing, notifications | SB-A11Y-002, SB-A11Y-004, SB-VIS-007, SB-IA-009 | A11y / Visual | S | No (except doc update for SB-IA-009) |

---

## 3. Proposed new information architecture

Canonical tree. **Every item keeps its existing route.** No new routes, permissions, or modules are invented. Proposed new groups (`Compliance`, `Shifts`, `Settings`) are marked **NEW (proposal)** and require owner approval. `Badge source` lists only counts that exist today; no new backend fields are invented (per-item badges reuse counts already returned by the admin dashboard endpoint: `leave.pendingApprovals`, `pendingRegularizations`).

| Group | Item | Route | Permission / role gate | Icon | Badge source |
|---|---|---|---|---|---|
| (standalone) | Dashboard | `/dashboard` | none (all authenticated) | LayoutDashboard | — |
| My Workspace | My Profile | `/dashboard/my-profile` | `EMPLOYEE_READ_SELF` | User | — |
| My Workspace | My Attendance | `/dashboard/attendance/my` | `ATTENDANCE_SELF_READ` | CalendarCheck | — |
| My Workspace | My Leave | `/dashboard/leave/my` | any `LEAVE_REQUEST_SELF_READ`, `LEAVE_REQUEST_SELF_CREATE` | CalendarDays | — |
| My Workspace | My Shift | `/dashboard/my-shift` | `SHIFT_SELF_READ` | Clock | — |
| My Workspace | Shift Swaps | `/dashboard/shifts/swap` | any `SHIFT_SWAP_CREATE`, `SHIFT_SWAP_REVIEW` | ArrowLeftRight | — |
| My Workspace | My Regularizations | `/dashboard/attendance/regularization` | `ATTENDANCE_REGULARIZATION_SELF_CREATE` | FileClock | — |
| My Workspace | Privacy Notice & Consent | `/dashboard/privacy` | none (employee consent; document as intentional exception) or `EMPLOYEE_READ_SELF` | ShieldCheck | — |
| My Workspace | Notifications *(CHANGE-09)* | `/dashboard/notifications` | `NOTIFICATION_READ` | Bell | unread count optional (existing notifications API) |
| People | My Team | `/dashboard/my-team` | `EMPLOYEE_READ_TEAM` | Users | — |
| People | Employees | `/dashboard/employees` | `EMPLOYEE_READ` | UsersRound | — |
| People | Profile Change Requests | `/dashboard/employee-change-requests` | `EMPLOYEE_CHANGE_REQUEST_REVIEW` | ClipboardCheck | count if API exists; otherwise none |
| Approvals | Pending Approvals | `/dashboard/approvals` | any `LEAVE_REQUEST_APPROVE`, `ATTENDANCE_REGULARIZATION_REVIEW`, `ATTENDANCE_WRITE`, `SHIFT_SWAP_REVIEW` | CheckSquare | sum of leave + regularization |
| Approvals | Leave Approvals | `/dashboard/leave/approvals` | `LEAVE_REQUEST_APPROVE` | CheckCheck | `leave.pendingApprovals` |
| Approvals | Regularization Review | `/dashboard/attendance/regularization/review` | `ATTENDANCE_REGULARIZATION_REVIEW` | ClipboardCheck | `pendingRegularizations` |
| Approvals | Attendance Review | `/dashboard/attendance/records` | any `ATTENDANCE_READ`, `ATTENDANCE_TEAM_READ` | ClipboardList | — |
| Shifts *(NEW — proposal)* | Shifts | `/dashboard/shifts` | `SHIFT_READ` | Clock | — |
| Shifts *(NEW — proposal)* | Shift Rotations | `/dashboard/shifts/rotation-patterns` | `SHIFT_READ` | Layers | — |
| Shifts *(NEW — proposal)* | Shift Roster | `/dashboard/shifts/roster` | any `SHIFT_ASSIGNMENT_READ`, `SHIFT_ROSTER_TEAM_READ` | CalendarDays | — |
| Time & Attendance | Attendance Policy | `/dashboard/attendance/policy` | `ATTENDANCE_POLICY_READ` | ShieldCheck | — |
| Time & Attendance | Holidays | `/dashboard/attendance/holidays` | `ATTENDANCE_POLICY_READ` | CalendarDays | — |
| Time & Attendance | Period Locks | `/dashboard/attendance/period-locks` | `ATTENDANCE_PERIOD_LOCK_WRITE` | Lock | — |
| Time & Attendance | Leave Types | `/dashboard/leave/types` | `LEAVE_TYPE_READ` | FileText | — |
| Time & Attendance | Leave Policies | `/dashboard/leave/policies` | `LEAVE_POLICY_READ` | ShieldCheck | — |
| Time & Attendance | Statutory Leave | `/dashboard/leave/policies/maternity` | `LEAVE_POLICY_READ` | ShieldCheck | — |
| Time & Attendance | Leave Balances | `/dashboard/leave/balances` | any `LEAVE_BALANCE_READ`, `LEAVE_BALANCE_READ_TEAM`, `LEAVE_BALANCE_ADJUST`, `LEAVE_BALANCE_INITIALIZE`, plus `LEAVE_BALANCE_SELF_READ` for self entry | Wallet | — |
| Time & Attendance | Leave Encashment | `/dashboard/leave/encashment` | any `LEAVE_BALANCE_ADJUST`, `LEAVE_REQUEST_SELF_CREATE` | Wallet | — |
| Time & Attendance | Muster Roll | `/dashboard/attendance/muster` | any `ATTENDANCE_READ`, `ATTENDANCE_TEAM_READ` | CalendarCheck | — |
| Time & Attendance | Overtime | `/dashboard/attendance/overtime` | `ATTENDANCE_READ` | Clock | — |
| Time & Attendance | Missing Punches | `/dashboard/attendance/missing-punches` | `ATTENDANCE_READ` | FileClock | — |
| Organization | Org Masters | `/dashboard/organization/structure` | any `ORG_DEPARTMENT_READ`, `ORG_DIVISION_READ`, `ORG_TEAM_READ`, `ORG_JOB_GRADE_READ`, `ORG_COST_CENTER_READ`, `ORG_POSITION_READ` | Layers | — |
| Organization | Org Chart | `/dashboard/organization/chart` | `ORG_CHART_READ` | GitBranch | — |
| Organization | Organization Profile | `/dashboard/organization/profile` | `ORG_PROFILE_READ` | Building2 | — |
| Organization | Departments | `/dashboard/organization/departments` | `ORG_DEPARTMENT_READ` | Layers | — |
| Organization | Designations | `/dashboard/organization/designations` | `ORG_DESIGNATION_READ` | Briefcase | — |
| Organization | Branches | `/dashboard/organization/branches` | `ORG_BRANCH_READ` | MapPin | — |
| Organization | Work Locations | `/dashboard/organization/work-locations` | `ORG_WORK_LOCATION_READ` | Building2 | — |
| Organization | Employment Types | `/dashboard/organization/employment-types` | `ORG_EMPLOYMENT_TYPE_READ` | FileText | — |
| Compliance *(NEW — proposal)* | Privacy Notice (admin configuration) | `/dashboard/privacy` | see note below | ShieldCheck | — |
| Compliance *(NEW — proposal)* | Erasure Requests | `/dashboard/privacy/erasure` | `PRIVACY_ERASURE_MANAGE` (new route guard + nav gate) | ShieldCheck | — |
| Compliance *(NEW — proposal)* | Breach Register | `/dashboard/privacy/breach-incidents` | `BREACH_REGISTER_MANAGE` | ShieldAlert | — |
| Settings *(NEW — proposal)* | Security | `/dashboard/settings/security` | `MFA_MANAGE` (route guard must also accept `PLATFORM_ADMIN`, see CHANGE-04) | ShieldCheck | — |
| Settings *(NEW — proposal)* | Roles & Permissions | `/dashboard/settings/roles` | `TENANT_SETTINGS_MANAGE` | ShieldCheck | — |
| Settings *(NEW — proposal)* | Notification Overrides | `/dashboard/settings/notifications` | `TENANT_NOTIFICATION_READ` | Bell | — |
| Settings *(NEW — proposal)* | Subscription & Usage | `/dashboard/settings/subscription` | `TENANT_SETTINGS_MANAGE` | Wallet | — |
| Settings *(NEW — proposal)* | Custom Fields | `/dashboard/settings/custom-fields` | any `TENANT_SETTINGS_MANAGE`, `ORG_PROFILE_WRITE` | Settings2 | — |
| Settings *(NEW — proposal)* | Onboarding Template | `/dashboard/settings/onboarding` | any `TENANT_SETTINGS_MANAGE`, `ORG_PROFILE_WRITE` | Settings2 | — |
| Settings *(NEW — proposal)* | Letter Templates | `/dashboard/settings/letter-templates` | any `TENANT_SETTINGS_MANAGE`, `ORG_PROFILE_WRITE` | Settings2 | — |
| Settings *(NEW — proposal)* | Data Retention | `/dashboard/settings/retention` | `TENANT_SETTINGS_MANAGE` | ShieldCheck | — |
| Settings *(NEW — proposal)* | Labour Code Config | `/dashboard/settings/labour-code` | `TENANT_SETTINGS_MANAGE` | ShieldCheck | — |
| System & Logs | Operations | `/dashboard/operations` | `SCHEDULER_JOB_RUN` | Activity | — |
| System & Logs | Reports | `/dashboard/reports` | any `EMPLOYEE_READ`, `EMPLOYEE_READ_TEAM`, `ATTENDANCE_READ`, `ATTENDANCE_TEAM_READ`, `LEAVE_BALANCE_READ`, `LEAVE_BALANCE_READ_TEAM`, `SHIFT_ASSIGNMENT_READ`, `AUDIT_LOG_READ` | FileText | — |
| System & Logs | Audit Log | `/dashboard/audit-log` | `AUDIT_LOG_READ` | ScrollText | — |
| Platform | Tenants | `/dashboard/platform/tenants` | role `PLATFORM_ADMIN` | Building2 | — |
| Platform | Global Masters | `/dashboard/platform/masters` | role `PLATFORM_ADMIN` | Layers | — |
| Platform | Subscription Plans | `/dashboard/platform/plans` | role `PLATFORM_ADMIN` | Wallet | — |
| Platform | Notification Templates | `/dashboard/platform/notifications` | role `PLATFORM_ADMIN` | Bell | — |
| Platform | Workflow Templates | `/dashboard/platform/workflows` | role `PLATFORM_ADMIN` | GitBranch | — |
| Platform | Breach Register | `/dashboard/platform/breach-incidents` | role `PLATFORM_ADMIN` | ShieldAlert | — |
| Platform | Platform Audit | `/dashboard/platform/audit` | role `PLATFORM_ADMIN` | ScrollText | — |
| Platform | System Health | `/dashboard/health` | role `PLATFORM_ADMIN` | ShieldCheck | — |
| Platform | Platform Security | `/dashboard/settings/security` | role `PLATFORM_ADMIN` | ShieldCheck | — |

### Rationale for every move, rename, merge, and removal

| Change | From → To | Rationale |
|---|---|---|
| Move Erasure Requests | My Workspace → Compliance | Admin/HR erasure workflow; not personal self-service. Gate with `PRIVACY_ERASURE_MANAGE`. |
| Move Breach Register | My Workspace → Compliance | DPDP governance register; admin/HR only (already gated). |
| Privacy Notice | Stays in My Workspace (rename "Privacy Notice & Consent") | Page is employee consent capture + admin notice config (`PrivacyNoticePage.tsx:151-152`, tenant notice editor at line 366). Keep consent reachable for all; do not duplicate in Compliance; gate admin edits in-page. **Owner Q1.** |
| Move Profile Change Requests | Organization → People | It is an employee lifecycle approval/review queue, not org setup. |
| Move Shifts / Shift Rotations / Shift Roster | People & Teams → Shifts (new group) | Shifts are a time setup mental model; People group becomes a clean directory. Alternative: place under Time & Attendance. **Owner Q5.** |
| Move Muster Roll, Overtime, Missing Punches | Approvals & Reviews → Time & Attendance | They are operational monitoring/report screens, not approval queues. |
| Reorder approval queues | Pending Approvals → Leave Approvals → Regularization Review → Attendance Review | Priority order for daily approver workflow; reports no longer interleave. |
| Move Leave Balances | Time & Leave Setup → Time & Attendance | Operational ledger, kept with time/leave operations group; add Employee self-read path (CHANGE-05). |
| Rename Time & Leave Setup | → Time & Attendance | Covers setup + balances + operational reports; clearer mental model. |
| Move all tenant settings out of Organization | Security, Roles, Notifications, Subscription, Custom Fields, Onboarding, Letter Templates, Data Retention, Labour Code → Settings | DESIGN_SYSTEM §4.2 Tenant Administration includes Settings; Organization becomes org data only. |
| Platform Security label | Security → Platform Security | Distinguishes the platform-admin use of `/dashboard/settings/security` from tenant Settings → Security; same route, one gate per role. |
| Add Notifications | New item under My Workspace | Closes orphan route `/dashboard/notifications` (SB-IA-008); gate `NOTIFICATION_READ`. |
| Shifts group added | New group | Groups shift setup separately; approval needed. |
| No removals | All existing functionality stays reachable | Every current sidebar route remains in the tree; in-page routes (`employees/new`, `employees/import`, `employees/:id`, `employees/:id/edit`, `shifts/new`, `shifts/:shiftId`, `shifts/:shiftId/edit`, `leave/policies/:id/workflow`, `attendance/records/:id`) remain in-page actions reached from list/detail pages. |

---

## 4. Expanded-mode spec

- **Width:** 256 px expanded (DESIGN_SYSTEM §4.2) with matching content `lg:pl-[256px]`; replace hardcoded `lg:w-[210px]` (`DashboardLayout.tsx:1742`). If owner rejects width change, shorten the group label to "Approvals" and reserve fixed badge/chevron space.
- **Padding / type:** nav `px-2 py-4` (keep); group header 13 px medium; child item 12–13 px; row height: group header ≥36 px, item ≥32 px; single-line truncation only on child items, never on group titles. Group title span keeps `flex-1 min-w-0 truncate`; badge and chevron `shrink-0`.
- **Group header style:** neutral `text-slate-300`, active/open `text-white`; icon 18 px, stroke 2; chevron 14 px rotates 180° on open; `aria-expanded`/`aria-controls` retained; `role="heading" aria-level="3"` on header wrapper (CHANGE-16).
- **Active style (one canonical pill):** token `--sidebar-active-bg: rgb(255 255 255 / 0.10)` + `--sidebar-active-accent: #FD6E09`; item: `bg-[var(--sidebar-active-bg)] text-white border-l-4 border-brand-orange font-medium`; Dashboard link uses the same style and weight; hover: `bg-white/5 text-white`; focus-visible: 2 px outline `brand-orange`, offset 2 px on every group button, link, flyout link, rail button, drawer control.
- **Badge style:** shared Badge component with AA pair (e.g., error background `#B91C1C` with white text, or red-100 bg / red-800 text per §3.3), height 16–18 px, `min-w` fixed so count changes do not shift title; cap `99+`; hidden at 0; `aria-label` "N pending approvals" and `sr-only` count; `aria-live="polite"` announcement region outside the button.
- **Chevron/accordion:** single-open accordion retained; 200 ms `grid-rows` transition; add `motion-reduce:transition-none`; group container retains `inert` when closed.
- **Default open/closed per role:** on `/dashboard`, open the first visible group for that role (Dashboard has no group; recommended default: keep all closed except last-persisted group); on any module route, the active route's group auto-opens and overrides persisted state for that history entry. Persist last manual open group per user in `polar.sidebar.openGroup` (CHANGE-13). Role-specific group defaults follow the role matrix (e.g., Employee sees My Workspace only).
- **Auto-open + scroll:** on route change, open owning group and call `scrollIntoView({ block: 'nearest' })` on the active link after expansion (CHANGE-13).
- **Scroll:** nav is the only scroll container (`min-h-0 flex-1 overflow-y-auto`); custom `.sidebar-scrollbar` retained; add `overscroll-contain`; header and footer remain pinned (`shrink-0`); group headers sticky within nav after CHANGE-13.
- **Top block compaction:** keep logo link + alt text; reduce vertical padding to one compact row; show **tenant display name** under logo for tenant users (truncate with tooltip), date as `DD-MM-YYYY` and time 12-hour; show tenant context in sidebar so Manager/Employee also see their organization (DESIGN_SYSTEM §16.1). Clock updates at minute boundary in an isolated component.
- **Bottom block:** avatar + name + role label from `primaryRoleLabel(user.roles)` (single source with header menu); Sign out text standardized to "Sign out"; version text optional; consistent with header account menu.

---

## 5. Collapsed-mode spec

- **Rail width:** 80 px per DESIGN_SYSTEM §4.2 (or 72 px if owner approves a compact variant; must be a single token shared by aside, content padding, and flyout `left`). Icons centered; 40×40 px hit targets; icon size 20 px, stroke 2.
- **Icon-only rendering:** one unique group glyph per group (after CHANGE-03); Dashboard item and every group trigger has an accessible name (`aria-label` = group/title, already present; keep). Active route's owning group shows active state on the rail; active item state appears inside flyout.
- **Accessible name / tooltip:** every icon-only control has a visible tooltip on hover and focus; Dashboard uses existing `Tooltip`. For group triggers, the flyout title is the label; add a hover/focus tooltip with the group title before flyout or make flyout appear on both hover and focus (current: hover, click, Arrow keys). Trigger keeps `aria-expanded`, `aria-controls` when open, `aria-haspopup="menu"`.
- **Flyout menus:** open on hover, click, Enter/Space, ArrowDown (first item), ArrowUp (last item); close on Escape (return focus to trigger), outside click, navigation, nav scroll; width `min 12rem / max 16rem` sized to longest label (e.g., "Profile Change Requests") with no clipping: `position: fixed`, `z-50`, top clamped to measured flyout height (not fixed 320 px), `max-h-[calc(100vh-1rem)] overflow-y-auto`; `role="menu"` with links as `role="menuitem"` and Tab contained within the popup; arrow/Home/End navigation retained.
- **Active state on rail:** canonical white/10 fill + 4 px teal left accent/ring (or a left-edge accent bar in rail) consistent with expanded; active group uses same treatment; remove the separate teal/15 fill.
- **Footer at rail width:** avatar-only account menu trigger remains focusable with `Account menu` accessible name; menu opens upward (`placement="top"`), includes My profile (if permitted), My team (if permitted), Sign out; visible Sign Out button and version text stay hidden on desktop rail (`lg:hidden`) as today.
- **Mobile drawer parity:** same tree via `Drawer`; closed drawer `hidden` + `aria-hidden`; Escape, focus trap, body scroll lock, focus return (already implemented, keep); no nested scrollbar duplication (only nav scrolls inside drawer); verify at 390 px for all five roles including PLATFORM_ADMIN.

---

## 6. Role-based gating spec and role matrix

### Enforced invariant

1. **Filter every group:** keep `visibleGroups = NAVIGATION_GROUPS.map(g => ({...g, items: g.items.filter(canAccess)})).filter(g => g.items.length > 0)` (`DashboardLayout.tsx:1228-1233`) — no group may bypass item filtering. Add a unit test that asserts no group renders when its items are all denied for any role (regression guard for the historic `System` group bypass).
2. **Every item must carry at least one explicit gate** (`permission`, `anyPermissions`, or `roles`), except the single Dashboard item. Add a type-level or test-level assertion that no other nav item is ungated. `Privacy Notice` is the only documented exception if owner approves Q1; record the exception inline with a comment and test.
3. **Every route mirrors its nav gate** with `RequirePermission` / `RequireAnyPermission` / `RequireRole` (add guards for `privacy/erasure` and `settings/security`; verify all routes in `routes/index.tsx` against nav gates). Nav hiding is never the only control.
4. **Platform vs tenant separation:** when `user.roles` includes `PLATFORM_ADMIN` and no tenant role, hide tenant-only groups even if an item is ungated or a stray permission exists; Platform group is visible only to `PLATFORM_ADMIN`.
5. **Badge gating:** badge visibility derives from permissions, not `dashboardKindForRoles`:
   - Leave badge if `LEAVE_REQUEST_APPROVE`.
   - Regularization badge if `ATTENDANCE_REGULARIZATION_REVIEW`.
   - Group sum = sum of permitted queues only; no badge when zero.
   - Scope: Manager = team-scoped endpoint data; HR/Tenant = tenant-scoped data; backend must enforce scope (UI shows returned counts only).
6. **Counts must never be shown to a role without the corresponding permission,** and never on the collapsed rail as an unlabelled visual dot.

### Icon/palette recommendation (required in both files)

- **One icon set:** `lucide-react` only (already the case).
- **Palette strategy:** define sidebar accent tokens for **at most 6 hues**: brand-navy, brand-orange, brand-orange-strong, brand-sidebar (existing tokens) plus 3 supporting hues from DESIGN_SYSTEM §3.3 semantic families (e.g., amber/warning, violet/info, rose/error) as named CSS variables (`--sidebar-accent-1..6`). Assign **one accent per group** to its items (or neutral slate for non-accented items); no per-item arbitrary Tailwind hues. Group glyph uses the same group accent. Contrast-check each accent on `#061A40` ≥ 4.5:1 for text and ≥ 3:1 for non-text icons.
- **Distinct glyphs:** unique icon per group (`My Workspace` User, `People` Users, `Approvals` CheckSquare, `Shifts` Clock, `Time & Attendance` CalendarClock, `Organization` Building2, `Compliance` ShieldAlert, `Settings` Settings, `System & Logs` Activity/ScrollText, `Platform` Layers); within a group, no two items share the same glyph. Replace repeated `ShieldCheck` and `Settings2` assignments.

### Role matrix (current effective sidebar; mirrors audit §3)

Legend: V(g) = visible via gate g; V(U) = visible ungated; H = hidden; badge shown only on Approvals group.

| Group | Item | TENANT_ADMIN | HR_ADMIN | MANAGER | EMPLOYEE | PLATFORM_ADMIN |
|---|---|---|---|---|---|---|
| — | Dashboard | V | V | V | V | V |
| My Workspace | My Profile | V(EMPLOYEE_READ_SELF) | V(EMPLOYEE_READ_SELF) | V(EMPLOYEE_READ_SELF) | V(EMPLOYEE_READ_SELF) | H |
| My Workspace | My Attendance | V(ATTENDANCE_SELF_READ) | V(ATTENDANCE_SELF_READ) | V(ATTENDANCE_SELF_READ) | V(ATTENDANCE_SELF_READ) | H |
| My Workspace | My Leave | V(any self leave) | V(any self leave) | V(any self leave) | V(any self leave) | H |
| My Workspace | My Shift | V(SHIFT_SELF_READ) | V(SHIFT_SELF_READ) | V(SHIFT_SELF_READ) | V(SHIFT_SELF_READ) | H |
| My Workspace | Shift Swaps | V(any swap) | V(any swap) | V(any swap) | V(any swap) | H |
| My Workspace | My Regularizations | V(REG_SELF_CREATE) | V(REG_SELF_CREATE) | V(REG_SELF_CREATE) | V(REG_SELF_CREATE) | H |
| My Workspace | Privacy Notice | V(U ⚠) | V(U ⚠) | V(U ⚠) | V(U ⚠) | V(U ⚠) |
| My Workspace | Erasure Requests | V(U ⚠) | V(U ⚠) | V(U ⚠) | V(U ⚠) | V(U ⚠) |
| My Workspace | Breach Register | V(BREACH_REGISTER_MANAGE) | V(BREACH_REGISTER_MANAGE) | H | H | H |
| People & Teams | My Team | V(EMPLOYEE_READ_TEAM) | V(EMPLOYEE_READ_TEAM) | V(EMPLOYEE_READ_TEAM) | H | H |
| People & Teams | Employees | V(EMPLOYEE_READ) | V(EMPLOYEE_READ) | H | H | H |
| People & Teams | Shifts | V(SHIFT_READ) | V(SHIFT_READ) | V(SHIFT_READ) | H | H |
| People & Teams | Shift Rotations | V(SHIFT_READ) | V(SHIFT_READ) | V(SHIFT_READ) | H | H |
| People & Teams | Shift Roster | V(any roster) | V(any roster) | V(any roster) | H | H |
| Approvals & Reviews | Pending Approvals | V(any approval) | V(any approval) | V(any approval) | H | H |
| Approvals & Reviews | Leave Approvals | V(LEAVE_REQUEST_APPROVE) | V(LEAVE_REQUEST_APPROVE) | V(LEAVE_REQUEST_APPROVE) | H | H |
| Approvals & Reviews | Attendance Review | V(any attendance read) | V(any attendance read) | V(any attendance read) | H | H |
| Approvals & Reviews | Muster Roll | V(any attendance read) | V(any attendance read) | V(any attendance read) | H | H |
| Approvals & Reviews | Regularization Review | V(REG_REVIEW) | V(REG_REVIEW) | V(REG_REVIEW) | H | H |
| Approvals & Reviews | Overtime | V(ATTENDANCE_READ) | V(ATTENDANCE_READ) | H | H | H |
| Approvals & Reviews | Missing Punches | V(ATTENDANCE_READ) | V(ATTENDANCE_READ) | H | H | H |
| Time & Leave Setup | Attendance Policy | V(ATT_POLICY_READ) | V(ATT_POLICY_READ) | V(ATT_POLICY_READ) | H | H |
| Time & Leave Setup | Holidays | V(ATT_POLICY_READ) | V(ATT_POLICY_READ) | V(ATT_POLICY_READ) | H | H |
| Time & Leave Setup | Period Locks | V(PERIOD_LOCK_WRITE) | V(PERIOD_LOCK_WRITE) | H | H | H |
| Time & Leave Setup | Leave Types | V(LEAVE_TYPE_READ) | V(LEAVE_TYPE_READ) | V(LEAVE_TYPE_READ) | V(LEAVE_TYPE_READ) | H |
| Time & Leave Setup | Leave Policies | V(LEAVE_POLICY_READ) | V(LEAVE_POLICY_READ) | V(LEAVE_POLICY_READ) | V(LEAVE_POLICY_READ) | H |
| Time & Leave Setup | Statutory Leave | V(LEAVE_POLICY_READ) | V(LEAVE_POLICY_READ) | V(LEAVE_POLICY_READ) | V(LEAVE_POLICY_READ) | H |
| Time & Leave Setup | Leave Encashment | V(any encash) | V(any encash) | V(any encash) | V(any encash) | H |
| Time & Leave Setup | Leave Balances | V(any balance) | V(any balance) | V(any balance) | H | H |
| Organization | Org Masters | V(any ORG_READ) | V(any ORG_READ) | V(any ORG_READ) | H | H |
| Organization | Org Chart | V(ORG_CHART_READ) | V(ORG_CHART_READ) | V(ORG_CHART_READ) | H | H |
| Organization | Organization Profile | V(ORG_PROFILE_READ) | V(ORG_PROFILE_READ) | V(ORG_PROFILE_READ) | H | H |
| Organization | Departments | V(ORG_DEPARTMENT_READ) | V(ORG_DEPARTMENT_READ) | V(ORG_DEPARTMENT_READ) | H | H |
| Organization | Designations | V(ORG_DESIGNATION_READ) | V(ORG_DESIGNATION_READ) | V(ORG_DESIGNATION_READ) | H | H |
| Organization | Branches | V(ORG_BRANCH_READ) | V(ORG_BRANCH_READ) | V(ORG_BRANCH_READ) | H | H |
| Organization | Work Locations | V(ORG_WORK_LOCATION_READ) | V(ORG_WORK_LOCATION_READ) | V(ORG_WORK_LOCATION_READ) | H | H |
| Organization | Employment Types | V(ORG_EMPLOYMENT_TYPE_READ) | V(ORG_EMPLOYMENT_TYPE_READ) | V(ORG_EMPLOYMENT_TYPE_READ) | H | H |
| Organization | Security | V(MFA_MANAGE) | V(MFA_MANAGE) | H | H | H |
| Organization | Notification Overrides | V(TENANT_NOTIFICATION_READ) | H | H | H | H |
| Organization | Roles & Permissions | V(TENANT_SETTINGS_MANAGE) | H | H | H | H |
| Organization | Subscription & Usage | V(TENANT_SETTINGS_MANAGE) | H | H | H | H |
| Organization | Data Retention | V(TENANT_SETTINGS_MANAGE) | H | H | H | H |
| Organization | Labour Code Config | V(TENANT_SETTINGS_MANAGE) | H | H | H | H |
| Organization | Custom Fields | V(any settings/profile write) | V(any settings/profile write) | H | H | H |
| Organization | Onboarding Template | V(any settings/profile write) | V(any settings/profile write) | H | H | H |
| Organization | Letter Templates | V(any settings/profile write) | V(any settings/profile write) | H | H | H |
| Organization | Profile Change Requests | V(CHANGE_REQUEST_REVIEW) | V(CHANGE_REQUEST_REVIEW) | V(CHANGE_REQUEST_REVIEW) | H | H |
| System & Logs | Operations | V(SCHEDULER_JOB_RUN) | V(SCHEDULER_JOB_RUN) | H | H | H |
| System & Logs | Reports | V(any report) | V(any report) | V(any report) | H | H |
| System & Logs | Audit Log | V(AUDIT_LOG_READ) | V(AUDIT_LOG_READ) | H | H | H |
| Platform | Tenants / Global Masters / Subscription Plans / Notification Templates / Workflow Templates / Breach Register / Platform Audit / System Health / Security | H | H | H | H | V(role) |

**Badge matrix:** Approvals group badge currently: TENANT_ADMIN yes (4), HR_ADMIN yes (4), MANAGER **no** (bug), EMPLOYEE no, PLATFORM_ADMIN no. Target after CHANGE-11: TENANT_ADMIN/HR_ADMIN group + item badges; MANAGER team-scoped group + item badges; EMPLOYEE/PLATFORM_ADMIN none; no per-item badges on other groups unless a count exists.

**Mismatches to fix (from audit):** Privacy/Erasure ungated; Employee setup screens; Manager org masters (owner decision); Employee hidden from Leave Balances; Security route unguarded; Manager badge absent.

---

## 7. Visual tokens and iconography spec

- **Tokens (add to `frontend/src/styles/tokens.css`, no arbitrary inline colors in nav data):**
  - `--sidebar-bg: #061A40` (existing `brand-navy`)
  - `--sidebar-text: #CBD5E1` (slate-300; contrast on navy ≈ 11.4:1)
  - `--sidebar-text-active: #FFFFFF`
  - `--sidebar-hover-bg: rgb(255 255 255 / 0.05)`
  - `--sidebar-active-bg: rgb(255 255 255 / 0.10)`
  - `--sidebar-active-accent: #FD6E09` (`brand-orange`)
  - `--sidebar-focus-ring: #FD6E09`
  - `--sidebar-width-expanded: 256px`, `--sidebar-width-collapsed: 80px`
  - `--sidebar-accent-1..6`: teal, blue, green (existing brand tokens) + amber, violet, rose (semantic supporting hues); each must pass ≥ 4.5:1 on `#061A40` for text and ≥ 3:1 for icon strokes.
- **Contrast check:** `text-slate-300` on navy passes; white/50 flyout title on navy ≈ 5.2:1 passes; current badge red-500/white fails (~3.76:1) → replace with AA badge pair; focus ring brand-orange on navy passes non-text contrast.
- **Active/hover tokens:** expanded item and Dashboard: active `bg var(--sidebar-active-bg)` + `border-l-4 var(--sidebar-active-accent)` + `text-white` + `font-medium`; hover `bg var(--sidebar-hover-bg)` + `text-white`; collapsed rail: active `bg var(--sidebar-active-bg)` + left accent bar/ring; flyout: active `bg var(--sidebar-active-bg)` + left accent; non-colour indicator present in all modes.
- **Iconography:** one set (`lucide-react`), 18 px group icons (20 px in rail), 14–16 px item icons, 16–18 px flyout item icons if desired, stroke width 2; unique group glyph per group; unique glyph per item within a group; no emojis; decorative icons `aria-hidden="true"`.
- **Badge semantics:** use shared `Badge` / `StatusBadge` shape and semantic error tokens; do not rely on colour alone for the count context (text + aria-label); count hidden at zero; 99+ cap; fixed min-width to prevent layout shift.
- **Brand block:** expanded uses contract lockup asset (or update contract §2 to the actual `polar-hrms-logo-transparent.png`); collapsed icon; alt text "POLAR HRMS"; links to `/dashboard`; on navy no invert filter needed (current transparent logo works); compact single-row layout with tenant name.
- **Motion:** respect `prefers-reduced-motion` for collapse/accordion; durations 200 ms max.

---

## 8. Accessibility spec

- **Keyboard:** Tab reaches skip link → sidebar toggle → brand link → each visible group button → expanded links → account menu → Sign out; Enter/Space toggles groups; Escape closes flyout/account menu and returns focus to trigger; ArrowDown/ArrowUp open flyout at first/last; Home/End/arrows navigate flyout; Tab trapped in flyout (CHANGE-10) and Drawer; focus ring visible on every control.
- **ARIA:** one navigation landmark (aside labelled "Primary sidebar" or unlabelled; inner `<nav aria-label="Main navigation">`); group toggles `aria-expanded` + `aria-controls`; active links `aria-current="page"` (Router `NavLink`); collapsible group containers `inert` when closed; rail triggers `aria-label` (group title), `aria-haspopup="menu"`, `aria-expanded`, `aria-controls` when open; flyout `role="menu"` with `aria-labelledby`, items `role="menuitem"` with `tabIndex` roving; account menu retains `role="menu"`/`menuitem`; group headers exposed as headings (`role="heading" aria-level="3"` or `<h3>`).
- **Contrast:** all sidebar text ≥ 4.5:1 on navy; icons ≥ 3:1; badge AA; focus ring 3:1 minimum; active state uses fill + accent + weight, not colour alone.
- **Screen readers:** group titles announced as headings/buttons; icon-only rail controls have accessible names; badge announced as "N pending approvals" (expanded and collapsed rail); zero hidden; live region `aria-live="polite"` announces count changes without stealing focus.
- **Motion:** `motion-reduce` on all transitions; no autoplaying animations beyond subtle collapse accordion.

---

## 9. Workflow-awareness spec

- **Pending-approval surfacing:** group badge on `Approvals` (sum of permitted queues); per-item badges on `Leave Approvals` (`leave.pendingApprovals`) and `Regularization Review` (`pendingRegularizations`); hide when zero; `99+` cap; stable width (no title truncation or layout jump); collapsed rail trigger includes `sr-only` count and `aria-label`; group flyout shows per-item badges too.
- **Hub:** `Pending Approvals` (`/dashboard/approvals`) remains the aggregate hub reachable from the sidebar and header bell; no new hub required. Verify hub covers leave + regularization + shift-swap review (route already allows all four permissions).
- **Ordering:** `Pending Approvals` → `Leave Approvals` → `Regularization Review` → `Attendance Review` → monitoring items under Time & Attendance (CHANGE-07).
- **Refresh/invalidate strategy:** dedicated pending-count query enabled whenever badge permissions are held (not only when AdminDashboard is mounted); `staleTime 60s`; refetch on window focus and after any approval mutation; centralize invalidation of `['dashboard','admin']` or a new `['sidebar','pending']` in shared approval hooks used by Leave Approvals, Regularization Review, Approval Inbox, and Shift Swap review.
- **Scope by role:** Manager = team-scoped counts (backend-provided); HR/Tenant = tenant-scoped; Employee/Platform = none. Never display a count without the matching permission.
- **Path to action:** sidebar badge → queue page → action row; keep queue pages' existing mutation invalidation so return to sidebar reflects new counts.

---

## 10. Test strategy

### Vitest (`DashboardLayout.test.tsx` + new focused cases)

- **Permission gating for 5 roles:** assert exact visible groups/items per role using the matrix in §6; assert no group renders when all items denied (System bypass regression test); assert every non-Dashboard item has a gate (`permission`/`anyPermissions`/`roles`).
- **Privacy/Erasure gating:** Employee/Manager/Platform see neither; HR/Tenant see both under Compliance (after CHANGE-04/06).
- **Security route guard:** direct render returns AccessDenied for roles without `MFA_MANAGE`/`PLATFORM_ADMIN`.
- **Badge rendering:** Tenant/HR show group + item counts; Manager shows team-scoped counts; zero hidden; 99+ cap; `aria-label` contains "pending"; badge visible with only regularization permission and sums only permitted queues.
- **Active state:** exactly one active class set on active item; Dashboard active parity; collapsed rail active parity; flyout active parity.
- **No truncation contract:** unit/DOM measure of group-title span not possible in jsdom; assert label layout classes (`min-w-0`, `shrink-0` on badge/chevron) and cover pixel truncation in Playwright.
- **Keyboard nav:** expanded group Enter/Space, flyout Arrow/Home/End/Escape focus return, menu arrow keys, Drawer Tab trap/Escape/scroll lock/focus return (existing tests extended for menu semantics).
- **Clock/memo:** assert layout does not reset a timer/rerender every second (isolated clock component test); fake timers for minute boundary.
- **Open-group persistence:** reload restores last open group; route change auto-opens active group; scrollIntoView called with active link.

### Playwright (`frontend/e2e/sidebar-audit.spec.ts` or similar)

- For each of the 5 roles: login, capture expanded 1440, 1280, 1024 and collapsed 1280; assert no group title truncates (`scrollWidth <= clientWidth` for every group title span); assert active style tokens; assert expected groups/items per matrix.
- Collapsed flyout: hover open, keyboard ArrowDown open, Tab containment, Escape focus return, outside click close, `role="menu"`/`menuitem`, no clipping at 720 px height, longest label fits.
- Mobile drawer at 390 px for all 5 roles: hidden when closed, focus trap, Escape, body scroll lock, focus return, no duplicate scrollbar.
- Badge counts: assert Manager badge appears, per-item counts, zero hidden, stable layout (title not truncated after count change), live region update.
- **Screenshot regeneration rule:** every screenshot in `docs/assets/sidebar-audit/` must be regenerated after the change and re-checked; the PR that changes sidebar UI includes the refreshed set (same filenames plus new role/state files).
- Accessibility scan (axe via `@axe-core/playwright` is already a dependency): run on expanded and collapsed sidebar for tenant admin and employee; no serious/critical violations.

---

## 11. Acceptance criteria

1. No group title truncates at 1440, 1280, 1024, or 768 px (`scrollWidth <= clientWidth` for every group title span in every role).
2. Every navigation group is permission-filtered through item gates; no group bypass exists; no non-Dashboard item is ungated (except an owner-approved, documented Privacy Notice consent exception).
3. Privacy Notice and Erasure Requests are hidden from EMPLOYEE, MANAGER (for Erasure), and PLATFORM_ADMIN as approved; `/dashboard/privacy/erasure` is guarded by `PRIVACY_ERASURE_MANAGE`; `/dashboard/settings/security` is guarded.
4. Every route in `routes/index.tsx` is reachable from the sidebar, is an in-page action from a reachable page, or is explicitly documented (e.g., auth routes, `notifications` header path if owner chooses header-only).
5. Sidebar widths match the approved contract (256/80 px or approved amended tokens) in one token, with content padding and flyout offset updated.
6. The active item has exactly one visual style across expanded, collapsed rail, and flyout; active state is not conveyed by colour alone.
7. Collapsed rail gives every item and group trigger an accessible name; flyout uses approved menu semantics, contains Tab focus, closes on Escape with focus returned to trigger, and is not clipped by the scroll container.
8. Every interactive sidebar control has a visible focus ring meeting 3:1 non-text contrast.
9. Badge: AA contrast, `aria-label` includes "pending", `aria-live` announcements on change, hidden at zero, `99+` cap, no layout shift when count changes; MANAGER sees team-scoped counts if approvals permission held.
10. Icon set is `lucide-react` only; group glyphs are unique; no per-item ad-hoc Tailwind hue classes remain; ≤ 6 accent tokens defined and documented; each accent passes contrast on navy.
11. Pending counts load on deep links for approvers and refresh/invalidate after leave, regularization, attendance, and shift-swap approval actions.
12. Open group persists; active group auto-opens and scrolls into view; collapsed state persists; nav scroll has `overscroll-behavior: contain`.
13. Sidebar clock/date uses the approved format and does not rerender the shell every second; nav derivation memoized.
14. Tenant users see their organization context in the sidebar top block; role label in the sidebar footer matches the header account menu (single source).
15. Vitest and Playwright suites in §10 pass; all audit screenshots regenerated; axe scan has no serious/critical violations in sidebar.
16. No application code, migration, or pre-existing doc is modified outside the approved changes; no new modules/routes introduced except the approved IA grouping and Notifications link (existing route).

---

## 12. Sequencing (independently shippable PRs)

| PR | Contents (CHANGE IDs) | Closes findings | Why first |
|---|---|---|---|
| PR-1 | CHANGE-01, CHANGE-02: tokens + canonical active/hover/focus style + width/header layout | SB-VIS-001, SB-COL-002, SB-A11Y-001, SB-A11Y-005, SB-EXP-001, SB-EXP-002 | Pure visual/token foundation; fixes truncation; low functional risk; screenshots establish baseline. |
| PR-2 | CHANGE-04, CHANGE-05: filter/gate fix for every item + route guards + Employee/Manager scope | SB-ROLE-001, SB-ROLE-002, SB-ROLE-003, SB-ROLE-005, SB-ROLE-006, SB-ROLE-007, SB-IA-006 | Security/role correctness before IA moves; regression tests lock the invariant. |
| PR-3 | CHANGE-06, CHANGE-07, CHANGE-08, CHANGE-09: approved IA restructure (Compliance, People, Shifts, Time & Attendance, Approvals, Settings, Notifications) | SB-IA-001, SB-IA-002, SB-IA-003, SB-IA-004, SB-IA-007, SB-IA-008, SB-WF-004 | Owner-approved IA; depends on stable gates from PR-2; pure data/group reorder. |
| PR-4 | CHANGE-03, CHANGE-10, CHANGE-16: icon palette/glyphs, collapsed flyout semantics/focus, landmarks/headings/casing/doc email | SB-VIS-002, SB-VIS-003, SB-COL-001, SB-COL-003, SB-A11Y-002, SB-A11Y-004, SB-VIS-007, SB-IA-009 | Visual/a11y polish after IA settles; no further group churn. |
| PR-5 | CHANGE-11, CHANGE-12, CHANGE-13, CHANGE-14, CHANGE-15: workflow badges/ordering, query refresh/invalidation, persistence/scroll, performance/clock/date, top block/brand | SB-ROLE-004, SB-WF-001, SB-WF-002, SB-WF-003, SB-A11Y-003, SB-VIS-004, SB-PERF-003, SB-WF-005, SB-EXP-003, SB-EXP-004, SB-EXP-006, SB-PERF-001, SB-PERF-002, SB-VIS-006, SB-EXP-005, SB-VIS-005 | Workflow and perf features on the final tree; badge changes need stable IA order. |

---

## 13. Rollback and risk register

| Risk | Impact | Mitigation |
|---|---|---|
| IA muscle memory (users and tests look for old group names/order) | Support tickets, failed e2e tests | Ship PR-3 alone behind owner approval; update e2e/support/sidebar.ts and docs in the same PR; keep routes unchanged; announce in CHANGELOG (separate approved doc PR). |
| Permission regression (over-hiding or re-leaking) | Users lose access or see admin surfaces | Add matrix tests for all 5 roles before PR-2; assert every item has a gate; feature-flag-free rollback by reverting PR-2 only (PR-3+ depend on fixed gates; sequence prevents mixed states). |
| Route guard added without matching backend permission | AccessDenied for legitimate users | Verify backend permission for each route before guarding (already documented in routes/migrations); route guards mirror existing nav gates exactly except approved fixes. |
| Width change (210 → 256) shifts header/content | Layout regressions on 1024–1440 | Change aside width + content `lg:pl-*` + flyout `left` in one token/PR-1; snapshot 1024/1280/1440; verify 768/390 unaffected (`lg` only). |
| Screenshot/test churn | Review noise, stale audit evidence | Regenerate all `docs/assets/sidebar-audit/*` in the PR that changes sidebar; update PR template note; per rule every screenshot in the audit must be regenerated after the change. |
| Badge query change increases network calls | Extra load | Use one lightweight count request with `staleTime 60s`, refetch on focus only, enable only for approvers; reuse existing dashboard endpoint if a dedicated endpoint is not approved (no backend change needed). |
| Flyout menu focus trap regressions | Keyboard users blocked | Keep existing Arrow/Escape tests; add Playwright Tab/Trap test; retain `inert` on closed groups. |
| Role label/tenant context changes affect header | Duplication or mismatch | Keep `primaryRoleLabel` as single source; add test asserting header and sidebar display the same label. |

---

## 14. Out of scope

- No new modules, pages, routes, or backend endpoints, except optional read-only count endpoint only if owner approves CHANGE-12 (otherwise reuse existing `fetchAdminDashboard` cache).
- No backend permission changes unless an owner-approved role gate is proven wrong (none proposed as broken backend grants in this plan; EMPLOYEE/Manager grants are treated as a product-scope decision).
- No edits to `README.md`, `docs/DESIGN_SYSTEM.md`, `docs/ARCHITECTURE.md`, `docs/API_DESIGN.md`, `docs/CHANGELOG.md`, `docs/MASTER_DEVELOPMENT.md`, or existing audit docs. If tokens/assets deviate from DESIGN_SYSTEM, the change is flagged for a separate owner-approved doc PR.
- No in-app notification center redesign, no multi-stage leave approval changes, no global search redesign, no header redesign beyond sidebar-adjacent tenant/role consistency.
- No theme switching (dark/light) for the sidebar; navy remains the single sidebar surface.
- No data migration or seeder changes (the stale email finding SB-IA-009 is a documentation note only).

---

## 15. Superseded parts and acceptance-criteria status (2026-12-26)

Implementation closed the audit with the code and evidence in
`docs/audit/SIDEBAR_AUDIT.md` §8. Three parts of this proposal were superseded
and must not be re-applied:

1. **Erasure gating (CHANGE-04, CHANGE-06; criterion 3).** Erasure Requests is
   not gated by `PRIVACY_ERASURE_MANAGE` at nav and route level. Every tenant
   user can open `/dashboard/privacy/erasure` and submit their own erasure
   request; approval, dry-run and execute controls are shown only with
   `PRIVACY_ERASURE_MANAGE`. Privacy Notice and Erasure Requests are
   tenant-only (`RequireTenantUser`) and hidden from `PLATFORM_ADMIN`. The
   nav entry appears once: under Compliance for erasure managers and under My
   Workspace for other tenant users. Tests: `keeps Erasure Requests once: in
   Compliance for erasure managers, in My Workspace otherwise`; `lets an
   employee open Erasure Requests and hides approval controls`; `refuses %s
   for PLATFORM_ADMIN`.
2. **Read-permission gates (CHANGE-05, role matrix §6; criterion 2/3).** Setup
   and administration surfaces now gate on write/manage permissions rather
   than read permissions: Attendance Policy (`ATTENDANCE_POLICY_WRITE`),
   Holidays (`ATTENDANCE_HOLIDAY_WRITE`), Leave Types (`LEAVE_TYPE_WRITE`),
   Leave Policies and Statutory Leave (`LEAVE_POLICY_WRITE`), Leave Encashment
   (`LEAVE_BALANCE_ADJUST`), Org Masters (`ORG_*_WRITE`), Organization Profile
   (`ORG_PROFILE_WRITE`), and Departments, Designations, Branches, Work
   Locations and Employment Types (`ORG_*_WRITE`). Read-only role grants no
   longer expose those setup screens. Tests: `refuses %s without the write
   permission even with read permissions`; exact-role sidebar tests.
3. **Flyout menu roles (CHANGE-10, §5; criterion 7).** The collapsed flyout
   stays a labelled `role="group"` disclosure, not `role="menu"` with
   `menuitem` links. It has `aria-expanded`/`aria-controls` on the trigger
   only when open, contains Tab inside the popup, closes on Escape with focus
   returned to the trigger, and clamps its top from its measured height.
   Tests: `keeps Tab inside the collapsed flyout and uses group semantics, not
   menu semantics`; `opens the collapsed rail flyout with the keyboard and
   restores focus on Escape`; e2e `traps Tab inside the collapsed flyout and
   restores focus on Escape`; e2e `keeps the longest collapsed flyout inside
   a 720px viewport and scrolls to every item`.

### Acceptance criteria 1–16

| # | Criterion (short) | Status | Evidence or reason |
|---|---|---|---|
| 1 | No group title truncates at 1440, 1280, 1024, 768 px in every role | Met | e2e `keeps 256px expanded and 80px collapsed widths and untruncated group titles at 1024, 1280 and 1440` measures every tenant group title; 768 px e2e checks the mobile drawer group titles. TENANT_ADMIN has every tenant group label; Platform labels are shorter. |
| 2 | Every group permission-filtered; no bypass; no ungated non-Dashboard item | Met | Every non-Dashboard item carries `permission`, `anyPermissions`, `roles`, or `tenantOnly`; exact-role sidebar tests and 19 RBAC route-guard tests pass. |
| 3 | Privacy/Erasure hidden per plan; Erasure route guarded by `PRIVACY_ERASURE_MANAGE`; Security route guarded | **Not met** | Security route guard is met. Erasure gating is superseded (§15.1): tenant users can open Erasure Requests to submit their own request; approval controls require `PRIVACY_ERASURE_MANAGE`. |
| 4 | Every route reachable from sidebar, in-page action, or documented | Met | Full inventory of all 77 route entries in `frontend/src/routes/index.tsx` is in §15.4. Every dashboard route is a sidebar item or an in-page action from a reachable page; auth routes are linked or documented email links; the 404 fallback is documented. |
| 5 | Widths match approved contract (256/80) in one token, with padding and flyout offset updated | Met | e2e width check passes at 1024/1280/1440; `--sidebar-width-expanded` / `--sidebar-width-collapsed` drive aside, content padding, and flyout left offset. |
| 6 | One active style across expanded, rail, and flyout; not colour alone | Met | Shared `ACTIVE_ITEM` with `border-l-4 border-brand-orange` used in all three modes; refreshed screenshots show the same treatment. |
| 7 | Rail accessible names; flyout uses approved menu semantics, Tab containment, Escape focus return, not clipped | **Not met** | Accessible names, Tab containment, Escape focus return, and measured clamping are met. Menu roles are superseded (§15.3): the flyout uses labelled group disclosure semantics. |
| 8 | Every interactive sidebar control has a visible focus ring meeting 3:1 non-text contrast | Met | Unit checks every expanded, collapsed, rail and flyout control class; e2e checks computed outline style and width on visible controls. Follow-up contrast measurement: teal `#FD6E09` on white is ~1.8:1 (fails 3:1), so header toggles, the header account trigger and shared Menu items use brand-navy `#013D94` (~6.6:1 on white, ~6.4:1 on `#F8FAFC`); teal stays on the navy sidebar (~10.2:1). Tests: `uses brand-navy focus rings on light header controls and keeps teal on the navy sidebar` (includes the contrast calculation); `uses the darker brand-navy focus ring on menu items on the light panel` |
| 9 | Badge AA contrast, `aria-label` includes pending, live announcements, hidden at zero, 99+ cap, no layout shift; Manager team counts | Met | Tests cover permission-scoped labels, live region, 99+ cap, Manager team counts, and zero hiding via `count <= 0`; badge uses `#B91C1C` with white text and fixed min width. Layout shift is guarded by the fixed min width, not pixel-measured. |
| 10 | `lucide-react` only; unique group glyphs; no ad-hoc hues; six accent tokens documented and contrast-checked on navy | Met | Navigation uses six `--sidebar-accent-*` tokens in `tokens.css`, unique group glyphs and per-group item glyphs; no item-level Tailwind hue classes remain; all six accents exceed 4.5:1 on `#061A40`. |
| 11 | Counts load on deep links and refresh after leave, regularization, attendance, and shift-swap approvals | Met | `loads approval counts on a deep link without visiting the dashboard page`; new refresh tests cover every page listed in `SIDEBAR_AUDIT.md` §8, including all shift-swap actions. |
| 12 | Open group persists; active group auto-opens and scrolls into view; collapse persists; nav uses `overscroll-behavior: contain` | Met | `remembers the open group per user and restores it on reload`; `scrolls the active sidebar link into view on a deep link`; `persists the collapsed sidebar preference across unmount and reload`; `keeps group headers sticky and contains scroll inside the sidebar nav` asserts `overscroll-contain`. |
| 13 | Clock uses approved format and minute cadence; nav derivation memoized | Met | `shows the date as DD-MM-YYYY in the sidebar top block`; `ticks the sidebar clock at minute cadence, not once per second`; `does not recompute permission filtering on unrelated re-renders`. |
| 14 | Tenant context in top block; sidebar role label matches header account menu | Met | `shows the tenant name in the expanded sidebar top block and falls back to the slug`; `shows the same role label in the sidebar footer and the header account menu`; both use `primaryRoleLabel`. |
| 15 | Vitest and Playwright suites pass; screenshots regenerated; axe scan clean | Met | Final tree: tsc, lint, full Vitest (368 tests), build, and full Playwright (42 tests) pass; all axe checks pass; sidebar screenshots refreshed. |
| 16 | No migration, new module, or new route outside approved changes; no unrelated existing doc changes | Met | No migration or route added; changes are the approved sidebar/RBAC code, tests, `DESIGN_SYSTEM.md` asset names, `CHANGELOG.md`, audit/plan docs, and refreshed sidebar screenshots. Screenshot changes outside `docs/assets/sidebar-audit/` were reverted. |

### 15.4 Route reachability inventory (criterion 4, 2026-12-26)

Every route entry in `frontend/src/routes/index.tsx`, in route-table order,
with how a user reaches it. `Sidebar` means the named group and item; `in-page`
means a link or action on a reachable page; `documented` means an external or
fallback entry with no in-app link.

| Route | How a user reaches it |
|---|---|
| `/` | Direct URL; redirects to `/dashboard` |
| `/login` | Direct URL; links from register, forgot/reset password, verify-email and onboarding pages; redirect after logout |
| `/register` | "Register your organization" link on `/login` |
| `/forgot-password` | "Forgot password?" link on `/login`; "Back to sign in" and reset-page link |
| `/reset-password` | Documented: password-reset email link (token in URL); link back to `/forgot-password` |
| `/verify-email` | Documented: verification email link (token in URL); resend action on `/login` when unverified |
| `/onboarding` | Documented: employee onboarding email link (token in URL); account-created notice points to email |
| `/dashboard` | Sidebar: Dashboard; `/` redirect; default after login |
| `/dashboard/health` | Sidebar: Platform → System Health |
| `/dashboard/platform/tenants` | Sidebar: Platform → Tenants; platform dashboard links |
| `/dashboard/platform/masters` | Sidebar: Platform → Global Masters |
| `/dashboard/platform/plans` | Sidebar: Platform → Subscription Plans |
| `/dashboard/platform/notifications` | Sidebar: Platform → Notification Templates |
| `/dashboard/platform/workflows` | Sidebar: Platform → Workflow Templates |
| `/dashboard/settings/subscription` | Sidebar: Settings → Subscription & Usage |
| `/dashboard/settings/roles` | Sidebar: Settings → Roles & Permissions |
| `/dashboard/settings/security` | Sidebar: Settings → Security (tenant) or Platform → Platform Security (platform admin) |
| `/dashboard/settings/retention` | Sidebar: Settings → Data Retention |
| `/dashboard/settings/labour-code` | Sidebar: Settings → Labour Code Config |
| `/dashboard/settings/custom-fields` | Sidebar: Settings → Custom Fields |
| `/dashboard/settings/onboarding` | Sidebar: Settings → Onboarding Template |
| `/dashboard/settings/letter-templates` | Sidebar: Settings → Letter Templates |
| `/dashboard/employee-change-requests` | Sidebar: People → Profile Change Requests |
| `/dashboard/approvals` | Sidebar: Approvals → Pending Approvals |
| `/dashboard/settings/notifications` | Sidebar: Settings → Notification Overrides |
| `/dashboard/platform/breach-incidents` | Sidebar: Platform → Breach Register |
| `/dashboard/platform/audit` | Sidebar: Platform → Platform Audit |
| `/dashboard/operations` | Sidebar: System & Logs → Operations |
| `/dashboard/audit-log` | Sidebar: System & Logs → Audit Log; dashboard Quick Actions and Recent Activity; header search quick action; notification deep links |
| `/dashboard/reports` | Sidebar: System & Logs → Reports |
| `/dashboard/notifications` | Sidebar: My Workspace → Notifications; header bell "View all notifications"; notification deep links |
| `/dashboard/my-profile` | Sidebar: My Workspace → My Profile; header account menu Profile / Account Settings |
| `/dashboard/privacy` | Sidebar: My Workspace → Privacy Notice; link on My Profile |
| `/dashboard/privacy/erasure` | Sidebar: My Workspace → Erasure Requests (non-managers) or Compliance → Erasure Requests (erasure managers) |
| `/dashboard/privacy/breach-incidents` | Sidebar: Compliance → Breach Register |
| `/dashboard/my-team` | Sidebar: People → My Team; header account menu My team |
| `/dashboard/my-shift` | Sidebar: My Workspace → My Shift |
| `/dashboard/attendance/my` | Sidebar: My Workspace → My Attendance |
| `/dashboard/attendance/regularization` | Sidebar: My Workspace → My Regularizations; in-page link on My Attendance |
| `/dashboard/attendance/records` | Sidebar: Approvals → Attendance Review; header search quick action Attendance Records; dashboard Quick Actions; back link from Attendance detail |
| `/dashboard/attendance/records/:attendanceId` | In-page: row link on Attendance Records; Recent Activity deep link |
| `/dashboard/attendance/muster` | Sidebar: Time & Attendance → Muster Roll |
| `/dashboard/attendance/regularization/review` | Sidebar: Approvals → Regularization Review; dashboard admin/manager links; header notification link |
| `/dashboard/attendance/policy` | Sidebar: Time & Attendance → Attendance Policy |
| `/dashboard/attendance/holidays` | Sidebar: Time & Attendance → Holidays |
| `/dashboard/attendance/overtime` | Sidebar: Time & Attendance → Overtime |
| `/dashboard/attendance/missing-punches` | Sidebar: Time & Attendance → Missing Punches |
| `/dashboard/attendance/period-locks` | Sidebar: Time & Attendance → Period Locks |
| `/dashboard/leave/my` | Sidebar: My Workspace → My Leave; dashboard Employee Dashboard and Quick Actions links |
| `/dashboard/leave/approvals` | Sidebar: Approvals → Leave Approvals; dashboard admin/manager links; header notifications; header search and Quick Actions quick actions; notification deep links |
| `/dashboard/leave/types` | Sidebar: Time & Attendance → Leave Types; dashboard Setup checklist; Quick Actions fallback |
| `/dashboard/leave/policies` | Sidebar: Time & Attendance → Leave Policies; link on Leave Types; back links from Statutory Leave and Leave Workflow |
| `/dashboard/leave/policies/maternity` | Sidebar: Time & Attendance → Statutory Leave; back link to Leave Policies |
| `/dashboard/leave/policies/:leavePolicyId/workflow` | In-page: Workflow link on Leave Policies |
| `/dashboard/leave/encashment` | Sidebar: Time & Attendance → Leave Encashment |
| `/dashboard/leave/balances` | Sidebar: Time & Attendance → Leave Balances |
| `/dashboard/shifts/rotation-patterns` | Sidebar: Shifts → Shift Rotations |
| `/dashboard/shifts/roster` | Sidebar: Shifts → Shift Roster |
| `/dashboard/shifts/swap` | Sidebar: My Workspace → Shift Swaps |
| `/dashboard/shifts` | Sidebar: Shifts → Shifts |
| `/dashboard/shifts/new` | In-page: "New shift" and empty-state links on Shifts; dashboard Setup checklist and Quick Actions |
| `/dashboard/shifts/:shiftId` | In-page: row link on Shifts |
| `/dashboard/shifts/:shiftId/edit` | In-page: Edit link on Shift detail |
| `/dashboard/organization/structure` | Sidebar: Organization → Org Masters; dashboard Quick Actions / header search Organization Setup fallback |
| `/dashboard/organization/chart` | Sidebar: Organization → Org Chart |
| `/dashboard/organization/profile` | Sidebar: Organization → Organization Profile; header tenant-name link; dashboard Quick Actions / header search Organization Setup |
| `/dashboard/organization/departments` | Sidebar: Organization → Departments; dashboard Department Overview link; Setup checklist |
| `/dashboard/organization/designations` | Sidebar: Organization → Designations; dashboard Setup checklist |
| `/dashboard/organization/branches` | Sidebar: Organization → Branches |
| `/dashboard/organization/work-locations` | Sidebar: Organization → Work Locations; dashboard Setup checklist |
| `/dashboard/organization/employment-types` | Sidebar: Organization → Employment Types |
| `/dashboard/employees` | Sidebar: People → Employees; dashboard KPI cards; back links from Employee detail, form and import |
| `/dashboard/employees/new` | In-page: Add Employee link on Employees; dashboard Quick Actions, admin dashboard and header search Add Employee; Setup checklist |
| `/dashboard/employees/import` | In-page: Import link on Employees |
| `/dashboard/employees/:employeeId` | In-page: row link on Employees and My Team; "View full profile" in Org Chart drawer |
| `/dashboard/employees/:employeeId/edit` | In-page: Edit action on Employee detail |
| `*` | Documented: unknown URL fallback (404 page); no in-app link |
