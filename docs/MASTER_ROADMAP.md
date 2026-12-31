# Master Roadmap

This file was recreated during the 2026-12-17 stabilization consolidation from
the former archived master roadmap (last synced at Phase 10-G) and the
consolidated phase record in
[`MASTER_DEVELOPMENT.md`](MASTER_DEVELOPMENT.md). Current gaps, old-report
closure status and the ordered fix plan live in
[`audit/GAP_AUDIT_AND_FIX_PLAN.md`](audit/GAP_AUDIT_AND_FIX_PLAN.md).

## Current State

| Field | Value |
|---|---|
| Branch | `feat/frontend-design-overhaul` |
| Latest product phase | Phase 16 — Tenant admin auto-provisioning and RBAC UI |
| Stabilization | S0–S4 delivered locally; PA-13 closed by Spring Boot 4.2.1 upgrade; PA-15 owner secret actions deferred (GAP-M12-03) |
| Migrations | V1–V145 |
| Standard gate | `mvn test`, `tsc -b`, `lint`, `npm test`, `npm run build`, OpenAPI contract, Playwright clean volume |
| Scheduler | `SCHEDULER_ENABLED=false` by default (D-64); staging scheduler run not yet verified |

## Phase Progress

| Phase | Name | Migrations | Status | Key outcome |
|---|---|---|---|---|
| 1 | Project Foundation | V1 | Done | PostgreSQL 17 + Flyway, 11 module schemas, health endpoint, error envelope, CI |
| 2 | SaaS Multi-Tenant Foundation | V2–V6 | Done | Tenant registration/provisioning, transaction-local tenant context, forced RLS, restricted runtime role, IAM roles/permissions |
| 3 | Authentication and Authorization | V7–V8 | Done | JWT access, rotating refresh cookies, lockout, email verification/reset, lookup-role functions, platform tenant list/suspend/activate |
| 4 | Organization and Core HR | V9–V12 | Done | Org profile, masters, employees, addresses/contacts/documents, code generator, field-level privacy |
| 4.5 | Core HR Hardening | V13 | Done | Append-only employee history, read-only history endpoint/timeline, Indian mobile CHECK |
| 5 | Shift Management | V14–V16 | Done | Working days, overnight flag, effective-dated assignments, GiST overlap guard, work-location scope, auto-close |
| 6 | Attendance Management | V17–V20 | Done | Check-in/out, D-33 overnight derivation, history, regularization with cancel, manual period locks, holidays |
| 7 | Leave Management | V21–V23 | Done | Types/policies/requests/balances/ledger/approvals, atomic `ON_LEAVE` sync, cross-year rejection |
| 8 | Dashboards and Final Integration | — | Done | Admin, manager, employee, platform read-only dashboards; role-to-endpoint gating; constant queries |
| 9 | Security and Production Readiness | V24–V27 | Done | Append-only audit log with dual-audience RLS, employee provisioning/onboarding, scheduled jobs, SMTP, security headers/rate limits, observability, backup/restore |
| 10 A–G | Frontend Design & Module Polish | V28–V30 | Done | Error/security contract, contract alignment, 15 UI primitives and shell, dashboards v2, module polish, OpenAPI gate/index/range cap/code splitting, audit retention and release artifacts |
| 11 | Global Foundation | V31–V40.1 | Verified | Platform-owned global masters, code sets, subscription catalogue, tenant subscriptions/usage, onboarding defaults, V40.1 billing read policies |
| 12 | Org & Core HR Depth | V41–V55.1 | Verified | Divisions, teams, grades, cost centers, positions, org chart MV, employee 360°, envelope encryption with mask-only responses |
| 13 | Advanced Time & Leave | V56–V70 | Verified | Overtime, missing punches, comp-off, encashment, multi-stage workflows, maternity/paternity, rotation/swap, three new scheduler jobs |
| 14 | Global Master Synchronization | V72–V74 | Verified | Provisioning defaults, Pattern A copy provenance, Pattern B live validation, import/broadcast, locale-aware templates |
| 15 | Finalization & CI Hardening | V75–V77 | Delivered | Notification overrides, branch/location geography, code-set labels, statutory provisioning check, Playwright CI workflow |
| 16 | Admin Auto-Provisioning & RBAC UI | V78 | Verified | Admin employee provisioned at registration, read-only roles/permissions API and page, tenant admin permission parity |
| After 16 | Demo tenant and gap fixes | V79–V81 | See audit | 25-employee demo tenant, global unique login email, audited leave-approval override |
| Stabilization | S0–S4 | V82–V83 | Complete locally; PA-15 deferred | Credential removal/bootstrap, demo seeding opt-in, trusted-proxy rate limiting, leave stage/override enforcement, attendance/demo correctness, persona journeys, docs/chunks/date picker |
| Gap remediation | P0/P1 complete; M12-03/M12-04 blocked; approved P2 scope complete | V84–V145 | Complete except deferred/blocked | Truthful 1.0 surfaces, MFA, audit retention permission, tenant session epoch, privacy notice/export/erasure/retention/breach register, labour-code config, holiday scope, MFA audit-action restore, bulk employee import, workflow notification coverage, shift auto-end on termination, muster roll, safe CSV/XLSX export helper and standard reports hub, document file storage/expiry alerts, audit-retention exemptions, platform plan changes, feature retirement, tenant offboarding, leave sandwich rule/delegation/approved cancellation/escalation job and storage/backup/export hardening, change own password, custom fields, shift roster with bulk assignment and unified pending approvals inbox, onboarding checklist, profile change requests, letter templates/PDF acknowledgement, PWA shell and axe accessibility gate; see `audit/GAP_AUDIT_AND_FIX_PLAN.md` §9 |

## Decisions

Architecture decisions D-01–D-64 are recorded in
[`ARCHITECTURE.md`](ARCHITECTURE.md) §Decisions (D-63 audit retention, D-64
scheduler disabled at 1.0.0 were added during consolidation). Phase 10–16
decisions without D numbers are summarized in
[`ARCHITECTURE.md`](ARCHITECTURE.md) §Phase 10–16 — Consolidated Architecture Notes and
in [`MASTER_DEVELOPMENT.md`](MASTER_DEVELOPMENT.md).

## Deferred / Owner Actions

- **PA-13 — Spring Boot line:** closed by GAP-M12-01; backend is on Spring Boot
  4.2.1 (see `MASTER_DEVELOPMENT.md` and `CHANGELOG.md`).
- **PA-15 — owner secret/data actions (GAP-M12-03, BLOCKED):** rotate
  credentials previously present in `.env`, move database dumps (`backups/`)
  outside the project folder, delete `tmp/`, and share code with `git archive`
  or git. The tracked tree contains no `.env`, dumps, or `tmp/`.
- **Staging scheduler run (GAP-M12-04, BLOCKED):** start a staging backend with
  `SCHEDULER_ENABLED=true` and confirm each of the fifteen job types runs and
  records health; local integration tests pass.
- **Mobile visual review:** Phase 14 screenshots exist in history; new
  stabilization screenshots were not manually reviewed.
- **Remaining gap/owner decisions:** tracked per row in
  `audit/GAP_AUDIT_AND_FIX_PLAN.md` §9 (deferred owner decisions, excluded
  class C items and blocked environment actions).

## Documentation Index

| Document | Purpose |
|---|---|
| `README.md` | Product requirements (PRD) — not modified by stabilization |
| `MASTER_DEVELOPMENT.md` | What was built, per phase, and consolidated historical phase record |
| `ARCHITECTURE.md` | System shape, modules, flows, decisions, consolidated Phase 10–16 notes |
| `DATABASE_DESIGN.md` | Schemas, tables, constraints, RLS, migrations, encryption |
| `API_DESIGN.md` | Endpoint contract, permissions, errors, sorting, contract snapshot |
| `SECURITY.md` | Security model, phases 7–16, secrets, hardening, rules |
| `MASTER_ROADMAP.md` | This file — phase list, decisions pointer, deferred work |
| `audit/GAP_AUDIT_AND_FIX_PLAN.md` | Current gap audit, old-report closure ledger and ordered fix plan |
| `DEPLOYMENT.md`, `OPERATIONS.md` | Deployment, backups, restore drill, scheduler enablement, incident runbooks |
| `DESIGN_SYSTEM.md` | UI/UX contract and component status |
| `CHANGELOG.md`, `RELEASE_CHECKLIST.md` | Release history and pre-flight checklist |
