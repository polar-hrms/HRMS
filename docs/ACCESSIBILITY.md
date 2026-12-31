# Accessibility (WCAG 2.1 AA)

POLAR HRMS targets **WCAG 2.1 Level AA** for its web UI.

## Automated gate

- Tooling: `@axe-core/playwright` (axe-core WCAG 2.0/2.1 A and AA rule tags).
- Spec: `frontend/e2e/accessibility.spec.ts`, tagged `@a11y`.
- Blocking rule: zero **serious** or **critical** violations on the tested routes.
- Routes covered: `/login`, `/register`, `/dashboard`, `/dashboard/employees`,
  `/dashboard/employees/new`, `/dashboard/leave/my`, `/dashboard/audit-log`,
  `/dashboard/notifications`, `/dashboard/my-profile`.
- Keyboard checks: visible focus on the first Tab stop and Email -> Password tab order on login.
  Dialog, drawer, menu and confirmation focus/Escape behaviour is covered by the frontend unit tests
  (`ConfirmDialog.test.tsx`, `Drawer.test.tsx`, `Menu.test.tsx`, `DashboardLayout.test.tsx`).
- CI: `.github/workflows/e2e.yml` runs the axe gate as a dedicated step before the rest of the
  Playwright suite (`--grep-invert @a11y`).

## Local run

```bash
cd frontend
PLAYWRIGHT_APP_BASE_URL=http://127.0.0.1:15174 \
PLAYWRIGHT_API_BASE_URL=http://127.0.0.1:18081/api/v1 \
PLAYWRIGHT_START_WEB_SERVER=false \
DEMO_ADMIN_PASSWORD='<disposable demo admin password>' \
npx playwright test e2e/accessibility.spec.ts
```

The authenticated test is skipped when `DEMO_ADMIN_PASSWORD` is not set; CI sets it for the demo tenant.

## Known exceptions

None currently approved. Any future exception must list the rule, route, reason and expiry date here.
