# POLAR HRMS

# PRODUCT DESIGN SYSTEM & FRONTEND DESIGN GUIDELINES

**Product:** POLAR HRMS
**Organization:** POLAR
**Product Category:** Multi-Tenant SaaS Human Resource Information System
**Target Market:** India
**Document:** `docs/DESIGN_SYSTEM.md`
**Version:** 1.0
**Status:** Initial Product Design Standard
**Design Approach:** Professional Enterprise SaaS
**Theme:** Light-First
**Frontend:** React + TypeScript + Tailwind CSS

---

# 1. DESIGN VISION

## 1.1 Product Design Objective

POLAR HRMS must deliver a clean, professional, modern, intuitive and reliable SaaS experience for Indian businesses.

The application must communicate:

- Professionalism and business trust.
- Operational efficiency.
- Data accuracy and clarity.
- Modern technology.
- Security and reliability.
- Consistent user experience.
- Simplicity in everyday HR operations.

The interface must feel like a mature commercial SaaS product rather than a generic administration dashboard or an ordinary CRUD application.

Every screen must be designed around the actual business activity performed by its users.

## 1.2 Design Philosophy

Follow these principles throughout frontend development:

1. Simplicity over unnecessary complexity.
2. Consistency over individual screen creativity.
3. Usability over decorative elements.
4. Clear information hierarchy.
5. Minimal clicks for frequently performed tasks.
6. Predictable navigation and interactions.
7. Consistent component behavior.
8. Responsive layouts across devices.
9. Accessibility by default.
10. Professional enterprise appearance.
11. Clear feedback for every user action.
12. Accurate representation of business data.

## 1.3 Product Design Personality

POLAR HRMS should feel:

- Professional.
- Modern.
- Minimal.
- Premium.
- Reliable.
- Friendly.
- Structured.
- Efficient.
- Intelligent without unnecessary visual complexity.

## 1.4 Visual Design Restrictions

The following design practices must be avoided:

- Excessive gradients.
- Too many unrelated colors.
- Unnecessary animations.
- Oversized dashboard statistics.
- Excessively rounded containers.
- Decorative charts without business value.
- Unnecessary illustrations.
- Excessive whitespace.
- Crowded interfaces.
- Random icon styles.
- Inconsistent button placement.
- Unnecessary modal dialogs.
- Excessive nested cards.
- Inconsistent typography.
- Different visual styles between modules.
- Placeholder functionality presented as completed functionality.

**Design principle:** Every visual element must have a clear purpose.

---

# 2. BRAND IDENTITY

## 2.1 Official Brand Identity

**Official Brand:** POLAR
**Product Name:** POLAR HRMS
**Product Description:** Human Resource Information System

The official visual identity is based on the POLAR logo and its established brand colors.

## 2.2 Official Brand Assets

All official brand assets must be maintained in:

`frontend/public/brand/`

Required assets:

| Asset                      | Purpose                    |
| -------------------------- | -------------------------- |
| `polar-hrms-icon.png` | Standalone Polar mark, 252x226 transparent (collapsed sidebar and favicon) |
| `polar-hrms-logo-transparent.png` | Complete logo, 962x226 transparent, white wordmark for dark surfaces (expanded sidebar) |
| `polar-hrms-logo-on-light.png` | Complete logo, 962x226 transparent, navy wordmark for light surfaces (authentication screens) |

Additional brand files referenced by the app (also kept in `frontend/public/brand/`):

| Asset | Purpose |
| -------------------------- | -------------------------- |
| `auth-workspace.jpg` | Sign-in and registration workspace image |
| `polar-org-logo.png` | Organization logo on authentication screens, 400x400 square |
| `pwa-icon-192.png` | Apple touch icon and PWA manifest icon, 192x192 opaque white |
| `pwa-icon-512.png` | PWA manifest and service-worker icon, 512x512 opaque white |

Both horizontal lockups are exactly 962x226 with a transparent background.
Build them from the Polar master with uniform scaling only; never stretch.
The PWA icons have an opaque white background, a centred mark, and the mark
stays inside the central 80% circle for maskable use. The legacy helper
`scripts/make-transparent-logo.mjs` refuses to overwrite these shipped lockups.

### Logo Implementation Rules

1. Never recreate the official logo using text, CSS, SVG approximations or alternative artwork.
2. Always use the supplied PNG assets.
3. Never distort the original logo proportions.
4. Maintain sufficient clear space around the logo.
5. Avoid unnecessary filters, shadows or visual modifications.
6. Use the appropriate logo variation according to the background.

### Authentication Screens

Use the complete logo:

```tsx
<img
  src="/brand/polar-hrms-logo-on-light.png"
  alt="POLAR HRMS"
  className="h-10 w-auto object-contain"
/>
```

### Expanded Sidebar

Use `polar-hrms-logo-transparent.png` (white wordmark for the `#061A40` sidebar).

Never apply brightness, invert or other colour filters to the Polar logo. The
white wordmark and recoloured navy elements keep the logo visible on the dark
sidebar without a filter.

### Collapsed Sidebar

Use `polar-hrms-icon.png`.

### Browser Favicon

Use `polar-hrms-icon.png`.

Configure the favicon through the frontend HTML document.

---

# 3. DESIGN TOKENS

All visual design values must be centralized and reusable.

Developers must not independently introduce arbitrary colors, shadows, spacing values or typography styles.

## 3.1 Primary Brand Colors

| Token           | Hex Value   | Usage                                    |
| --------------- | ----------- | ---------------------------------------- |
| `brand-navy`  | `#013D94` | Primary buttons, links and focus rings   |
| `brand-orange` | `#FD6E09` | Accent, active nav indicator, highlights |
| `brand-orange-strong` | `#C2410C` | Orange buttons or text on white surfaces |
| `brand-sidebar` | `#061A40` | Sidebar and dark surfaces              |
| `surface-bg`  | `#F8FAFC` | Main application background              |

Contrast rules: never put white or small text on `brand-orange` (#FD6E09).
Use `brand-orange-strong` (#C2410C) for orange text on white and for orange
buttons with white text. `brand-orange` stays on dark surfaces and as a
non-text accent/indicator.

## 3.2 Supporting Colors

| Token              | Hex Value   | Usage                              |
| ------------------ | ----------- | ---------------------------------- |
| `text-primary`   | `#0F172A` | Main content text                  |
| `text-secondary` | `#475569` | Supporting text                    |
| `text-muted`     | `#64748B` | Metadata and secondary information |
| `border-default` | `#E2E8F0` | Standard borders                   |
| `border-subtle`  | `#F1F5F9` | Subtle separators                  |
| `surface-white`  | `#FFFFFF` | Cards, forms and panels            |
| `surface-muted`  | `#F1F5F9` | Secondary surfaces                 |
| `surface-hover`  | `#F8FAFC` | Hover backgrounds                  |

## 3.3 Semantic Colors

Semantic colors must communicate business states consistently.

| Semantic Token | Background | Text      | Usage                     |
| -------------- | ---------- | --------- | ------------------------- |
| Success        | Green 100  | Green 800 | Active, Present, Approved |
| Warning        | Amber 100  | Amber 800 | Pending, On Notice        |
| Error          | Red 100    | Red 800   | Absent, Rejected, Failed  |
| Information    | Blue 100   | Blue 800  | Informational states      |
| Neutral        | Slate 100  | Slate 700 | Inactive, Not Marked      |

Standard Tailwind implementation:

```tsx
const statusStyles = {
  success: "bg-green-100 text-green-800 border border-green-200",
  warning: "bg-amber-100 text-amber-800 border border-amber-200",
  error: "bg-red-100 text-red-800 border border-red-200",
  info: "bg-blue-100 text-blue-800 border border-blue-200",
  neutral: "bg-slate-100 text-slate-700 border border-slate-200",
};
```

Status must never be communicated through color alone. Always display meaningful status text.

## 3.4 Primary Brand Gradient

Official gradient:

```css
linear-gradient(90deg, #013D94 0%, #C2410C 100%);
```

Tailwind implementation:

```tsx
bg-gradient-to-r from-brand-navy to-brand-orange-strong
```

Usage is restricted to important primary call-to-action buttons, including:

- Sign In.
- Register Organization.
- Save Employee.
- Create Organization.
- Important confirmation actions.

Rules:

- Do not use gradients on cards.
- Do not use gradients on tables.
- Do not use gradients on ordinary page backgrounds.
- Do not apply gradients to every button.
- Maintain readable white text and adequate contrast.
- Use a subtle hover opacity transition.

## 3.5 Typography

**Primary Font:** Plus Jakarta Sans
**Fallback:** System UI / Segoe UI / Sans-serif

Recommended font stack:

```css
font-family: 'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont,
  'Segoe UI', sans-serif;
```

Typography standards (compact density, 100% browser zoom):

| Element         | Size   | Weight | Usage                 |
| --------------- | -----: | -----: | --------------------- |
| Page Heading    | 17px   |    600 | Main page title       |
| Section Heading | 14px   |    600 | Page sections         |
| Card Heading    | 12px   |    600 | Card titles           |
| Body Text       | 12px   |    400 | General content       |
| Supporting Text | 11px   |    400 | Descriptions          |
| Table Header    | 10px   |    600 | Column headings       |
| Metadata        | 10px   |    400 | Secondary information |
| Button Text     | 11px   |    500 | Actions               |
| Form Label      | 11px   |    500 | Input labels          |

Typography rules:

1. Maintain consistent font sizes throughout the application.
2. Avoid unnecessarily large headings.
3. Use font weight to establish hierarchy.
4. Use muted colors for secondary information.
5. Maintain comfortable line heights.
6. Use tabular numbers for financial or numerical summaries where appropriate.
7. Never shrink meaningful text below 10px; the shared scale stops at 10px (`text-xs`).

The Tailwind font-size scale in `frontend/tailwind.config.js` is the single
source for these sizes (`text-xs` 10px, `text-sm` 11px, `text-base` 12px,
`text-lg` 13px, `text-xl` 14px, `text-2xl` 17px, `text-3xl` 20px,
`text-4xl` 25px). Global base headings in `src/styles/typography.css` match.

## 3.6 Spacing System

Use a consistent compact spacing system. One Tailwind spacing unit is 2.88px
(0.72x the Tailwind default), which is 0.9x of the earlier 0.8x compact pass,
so every spacing utility renders at compact density without page-level
overrides or a CSS `zoom`/`transform: scale` hack.

| Token        | Value |
| ------------ | ----: |
| `space-1`  |  2.88px |
| `space-2`  |  5.76px |
| `space-3`  |  8.64px |
| `space-4`  | 11.52px |
| `space-5`  | 14.4px |
| `space-6`  | 17.28px |
| `space-8`  | 23.04px |
| `space-10` |  28.8px |
| `space-12` | 34.56px |
| `space-16` | 46.08px |

Standard page spacing:

- Desktop: 14px (`sm:p-5`).
- Tablet: 13px.
- Mobile: 11px (`p-4`).

### Compact Density Contract

The application is tuned so that 100% browser zoom matches the density of the
previous compact pass viewed at 90% browser zoom (the 0.9x refinement of the
0.8x scale, i.e. 0.72x of the original Tailwind scale). All values live in the
Tailwind theme and CSS tokens; do not use `zoom` or `transform: scale` on
`body`/`#root`.

- Page padding: 14px desktop, 13px tablet, 11px mobile.
- Card padding: 10-12px (`p-4` = 11.52px); card gaps 8.6-11.5px.
- Form rhythm: field gaps ~9-11px; label to input ~4.3px (`mb-1`).
- Controls: buttons and inputs about 29px tall; table rows about 34-36px.
- Sidebar expanded 188px, collapsed 64px; nav item height about 31-34px.
- Header top row 48px plus the compact breadcrumb row.
- Main content max-width 1800px (`--content-max-width`).
- Dashboard uses a 12-column grid from `xl`; KPI grids stay 5-column at `lg`.
- KPI/stat values 18-20px bold; icon bubbles about 26px; chart minimum
  heights 162-198px; Drawers/Modals use compact 10-14px padding.
- Typography uses the 0.9x scale above; small labels stop at 10px.

Avoid arbitrary spacing unless a genuine layout requirement exists.

## 3.7 Border Radius

| Component     | Radius       |
| ------------- | ------------ |
| Inputs        | 8px          |
| Buttons       | 8px          |
| Dropdowns     | 8px          |
| Cards         | 12px         |
| Modals        | 12px         |
| Status Badges | Full rounded |
| Avatars       | Full rounded |

Avoid excessively rounded cards and controls.

## 3.8 Shadows

| Component     | Shadow                       |
| ------------- | ---------------------------- |
| Standard Card | `shadow-sm`                |
| Dropdown      | `shadow-lg`                |
| Modal         | `shadow-2xl`               |
| Header        | Border preferred over shadow |

Shadows must remain subtle and consistent.

---

# 4. APPLICATION LAYOUT ARCHITECTURE

## 4.1 Standard Dashboard Layout

All authenticated application screens must follow one consistent layout architecture.

The layout consists of:

1. Left Sidebar.
2. Top Header.
3. Main Content Area.
4. Optional Page-Level Actions.
5. Optional Contextual Panels.

The layout must be reusable across all modules.

## 4.2 Sidebar Navigation

The sidebar is the primary navigation component.

### Visual Standards

| Property          | Standard             |
| ----------------- | -------------------- |
| Background        | `#061A40`          |
| Expanded Width    | 188px                |
| Collapsed Width   | 64px                 |
| Text              | Slate 300            |
| Active Text       | White                |
| Active Background | White / 10%          |
| Active Indicator  | 4px Orange Left Border |

### Active Navigation Item

```tsx
bg-white/10
text-white
border-l-4 border-brand-orange
```

### Navigation Behavior

1. Navigation must be role-aware.
2. Only authorized modules should appear.
3. Active navigation must be clearly visible.
4. Sidebar collapse and expansion must work consistently.
5. Tooltips must appear for collapsed icon-only navigation.
6. Navigation must support keyboard interaction.
7. Sidebar must become a drawer on mobile devices.
8. Navigation labels must remain consistent across modules.

### Sidebar Brand Header and Date/Time

- Expanded brand logo: use `polar-hrms-logo-transparent.png` sized to the
  sidebar content width (`w-full max-w-[164px] h-auto object-contain`) with
  clear space, preserving the original aspect ratio; never crop, squish or
  recreate the logo. No tenant name text is shown in the brand header; the
  logo goes straight to the Date/Time block.
- Collapsed brand logo: use `polar-hrms-icon.png` centered at
  `h-10 w-auto object-contain`.
- Live clock: reuse the shared tenant formatters with the tenant timezone
  (Indian default `Asia/Kolkata`). Tick at each second boundary (timeout to the
  next second, then a 1s interval) and clean up both timers on unmount.
  Do not announce ticks with an `aria-live` region.
- Expanded clock: a centered block (`flex flex-col items-center
  justify-center text-center gap-1`) placed `mt-3` below the logo. Two
  centered iconized rows (`inline-flex items-center justify-center gap-1.5
  whitespace-nowrap`) with uniform `text-[12px] font-medium text-slate-100
  tabular-nums` and 10px Lucide icons in `text-slate-300`:
  - Line 1: `Calendar` + `Thu, 24 Dec 2026` (`weekday, DD Mon YYYY`).
  - Line 2: `Clock` + `11:21:05 AM` (12-hour with seconds and AM/PM).
  - Add a `title` tooltip with the full date and time.
- Collapsed clock: center the logo icon and every date/time element
  horizontally. Show centered, non-wrapping lines with `tabular-nums` and
  tight leading; never let a token wrap:
  - Line 1: `DD-MM-YY` at 10px (for example `29-12-26`).
  - Line 2: `hh:mm:ss` at 10px (for example `11:21:05`), live every second.
  - Line 3: `AM`/`PM` at 9px.
  - Each line uses `block w-full text-center whitespace-nowrap`; add a
    `title` tooltip with the full date and time for hover and assistive access.
- Preserve the collapsed state across modules and page reloads through
  `localStorage` (`polar.sidebar.collapsed`).

### Header Sidebar Toggle

- Use Lucide `Menu` (three horizontal bars) for the header sidebar toggle in
  both expanded and collapsed states.
- Keep it an accessible icon button: `aria-label` and `title` of
  `Collapse sidebar` / `Expand sidebar`, `aria-expanded` reflecting the
  expanded state, a visible `brand-navy` focus ring on light surfaces, hover
  state and about a 32-36px hit area. On mobile the same `Menu` icon is the
  drawer trigger labelled `Open navigation`.

### Navigation Sections

Organize navigation logically.

**Platform Administration**

- Platform Dashboard.
- Tenant Management.
- Platform Settings.

**Tenant Administration**

- Dashboard.
- Organization.
- Employees.
- Attendance.
- Leave.
- Shifts.
- Settings.

**Manager**

- Dashboard.
- My Team.
- Team Attendance.
- Leave Approvals.

**Employee**

- My Dashboard.
- My Profile.
- My Attendance.
- My Leave.
- My Shift.

Display navigation items according to authenticated permissions and product access.

Do not expose platform-level functionality to tenant users.

## 4.3 Header

Standard header height: 48px (plus the compact breadcrumb row).

Visual standards:

- Background: White.
- Bottom Border: `border-border-default`.
- Left: Sidebar toggle and breadcrumb.
- Right: Notifications, organization context and user account.

### Header Elements

1. Sidebar toggle.
2. Breadcrumb navigation.
3. Current organization name.
4. Notification icon.
5. User avatar.
6. User display name where space permits.
7. Account dropdown.

### Header Interaction Rules

- Breadcrumbs must represent the current navigation hierarchy.
- Notifications must indicate unread items where applicable.
- Account dropdown must contain relevant account actions.
- Logout must use the application's actual logout functionality.
- Organization context must be visible to tenant users.
- Unauthorized tenant switching must never be offered.

## 4.4 Main Content Area

Standard background:

`#F8FAFC`

Recommended implementation:

```tsx
<main className="min-h-screen bg-surface-bg">
  <div className="mx-auto w-full max-w-[1800px] p-4 sm:p-5">
    {/* Page Content */}
  </div>
</main>
```

Rules:

- Maintain consistent page padding (14px desktop, 13px tablet, 11px mobile).
- Use a maximum content width of 1800px (1440px at the former 80% zoom).
- Avoid unnecessarily narrow layouts.
- Allow wide tables to use available horizontal space.
- Keep important actions visible.
- Maintain predictable page scrolling.

---

# 5. PAGE DESIGN STANDARDS

## 5.1 Standard Page Header

Every major application page must have a consistent page header.

### Required Elements

**Page Title**

```tsx
text-2xl font-semibold text-text-primary
```

**Page Description**

```tsx
text-sm text-text-secondary mt-1
```

**Primary Action**

Position the main action on the right side of the page header on desktop.

Examples:

- Add Employee.
- Create Department.
- Create Shift.
- Apply for Leave.
- Configure Policy.

### Example Layout

```tsx
<div className="flex flex-col gap-4 sm:flex-row
  sm:items-center sm:justify-between">

  <div>
    <h1 className="text-2xl font-semibold text-text-primary">
      Employees
    </h1>

    <p className="mt-1 text-sm text-text-secondary">
      Manage employee information and employment records.
    </p>
  </div>

  <button className="btn-primary">
    Add Employee
  </button>
</div>
```

## 5.2 Page Content Organization

Use consistent content hierarchy:

1. Page Header.
2. Summary Information (when useful).
3. Search and Filters.
4. Primary Content.
5. Pagination or Supporting Information.

Do not add statistics to every page unnecessarily.

## 5.3 Page Consistency

All modules must follow the same:

- Header alignment.
- Button placement.
- Search behavior.
- Filter presentation.
- Table structure.
- Form spacing.
- Empty states.
- Loading states.
- Error handling.
- Pagination behavior.

Individual modules must not introduce unrelated visual conventions.

---

# 6. DASHBOARD DESIGN STANDARDS

Dashboards must communicate useful business information without overwhelming users.

Dashboard content must be based on actual backend data and authenticated user permissions.

## 6.1 Tenant Administrator Dashboard

### Main Column + Right Rail Dashboard Layout

- Desktop (`xl`, >=1280px): the top section is a two-column layout with a
  `minmax(0, 1fr)` main column and a 288px right rail. The rail is bounded to the
  top section (Welcome, KPI rows, operational strip and the Employee Trend +
  Employee Status chart row). It never crosses into the lower dashboard rows.
- Left main column, from top to bottom:
  1. Compact Welcome banner sized to its content (`h-auto`, no `h-full` or row
     stretch). Target height about 90-120px on desktop.
  2. Five primary KPI cards directly below the Welcome banner in one row
     (`grid-cols-1 sm:grid-cols-2 lg:grid-cols-5`), inside the main column.
  3. Secondary HR operational metric strip.
  4. Employee Trend 7 + Employee Status 5 in a 12-column grid (the top chart
     row).
- Right rail: Quick Actions at top, Recent Activity directly below it. The rail
  starts at the same top edge as the Welcome banner and does not force the
  Welcome banner or the KPI row down. Recent Activity fills the remaining rail
  height and scrolls its list internally when items exceed it, so its bottom
  aligns with the bottom of the Employee Trend + Employee Status row.
- Lower dashboard section (full width, no persistent right column or gutter):
  1. Optional setup checklist.
  2. Full-width 3-column row (`grid-cols-1 md:grid-cols-3`): Department
     Overview, Upcoming Leaves, HR Alerts.
  3. Attendance Today (full width, Title Case). A compact blue calendar icon
     tile and the title sit in the card header. Eight compact status tiles
     (`grid-cols-2 sm:grid-cols-4 xl:grid-cols-8`, equal-width `w-full` items)
     each show a semantic Lucide icon tile, a Title Case label and a bold count:
     Present (green user-check), Work from Home (blue home), Half Day (amber
     sun), Absent (red X), On Leave (blue umbrella), Weekly Off (grey
     calendar-off), Holiday (violet gift) and Not Marked (grey help). Helper
     captions appear only for real derived values (`includes N WFH`, `subset of
     present`). A right-side green check summary block shows `X of Y Accounted`
     from real marked vs total counts plus `N not marked`; never fabricate
     accounted values.
  4. Attendance Trend 7 + Leave by Type 5 in a full-width 12-column grid. Both
     widgets follow the compact widget standards in §6.4.
  5. Review links and Upcoming Holidays (full width).
- Cards in the same row share a row height; chart containers shrink without
  page-level horizontal overflow.
- Below `xl`: single column. The rail stacks after the Welcome banner, primary
  KPI cards and operational strip, before the chart row; all lower sections
  stack in one column.
- At 390px there must be no page-level horizontal overflow.
- Quick Actions and Recent Activity appear once each; do not repeat them as
  full-width blocks at the bottom of the page.

Recommended sections:

### Section 1: Welcome

Example:

"Good morning, [Name]"

Include a short contextual description.

### Section 2: Key Statistics

Recommended information:

- Total Employees.
- Active Employees.
- Present Today.
- Absent Today.
- Employees on Leave.
- Pending Approvals.

Use compact white cards with subtle borders.

Statistic values:

```tsx
text-2xl font-bold text-brand-navy
```

Do not make cards unnecessarily large.

### Section 3: Attendance Overview

Display:

- Present.
- Absent.
- Half Day.
- On Leave.
- Not Marked.

Use consistent semantic badges.

Do not classify unmarked attendance as absent unless the backend has actually calculated that status.

### Section 4: Pending Actions

Examples:

- Pending Leave Approvals.
- Attendance Regularization Requests.
- Important HR Tasks.

Provide direct navigation to the relevant records.

### Section 5: Upcoming Events

Display:

- Upcoming Holidays.
- Relevant Organization Events.
- Important HR Dates.

Only display event categories supported by the application.

### Section 6: Recent Activity

Display meaningful recent activities, subject to role permissions.

Avoid displaying sensitive employee information unnecessarily.

## 6.2 Employee Dashboard

Prioritize:

1. Welcome message.
2. Today's assigned shift.
3. Check-in / Check-out action.
4. Current attendance status.
5. Monthly attendance summary.
6. Leave balances.
7. Pending leave requests.
8. Recent activity.

The check-in/check-out functionality must be prominent and must reflect actual backend state.

## 6.3 Manager Dashboard

Prioritize:

- Team size.
- Team attendance.
- Pending leave approvals.
- Attendance regularization requests.
- Team leave calendar.
- Assigned employees.

Managers must only see information they are authorized to access.

## 6.4 Dashboard Chart Rules

Charts must provide meaningful business information.

Rules:

1. Do not use decorative charts.
2. Use clear titles and labels.
3. Use consistent colors.
4. Provide meaningful empty states.
5. Avoid unnecessary 3D effects.
6. Avoid excessive chart animations.
7. Ensure charts are responsive.
8. Do not misrepresent unavailable data as zero.
9. Use actual backend statistics.
10. Provide accessible labels or equivalent summaries.

### Compact Dashboard Widget Standards

- **Attendance Today**: compact icon-tile status strip as described in §6.1.
  Use semantic Lucide icons only, no emoji. The accounted summary is derived
  from the payload (`present + halfDays + absent + onLeave + weeklyOff +
  holiday` of `total = marked + notMarked`); show real values only.
- **Attendance Trend – Last 7 Days**: Title Case card title. Left-side y-axis
  tick labels with subtle horizontal gridlines; the axis ceiling is the data
  maximum rounded up to four equal integer intervals. Stacked daily bars for
  the seven tenant-local days with compact x-axis labels (`Thu, 18 Dec`). A
  vertical legend sits on the right inside the card at `sm` and above, and
  wraps below the chart on mobile. The backend trend payload returns `present`,
  `absent`, `onLeave` and `notMarked` only, so the legend and bars show only
  those categories (Present green, Absent red, On Leave blue, Not Marked
  grey); do not invent a Half Day series. Every bar carries an accessible
  label and the card keeps its screen-reader summary.
- **Leave by Type – This Month**: Title Case card title with a compact blue
  leave icon tile. Left-side SVG donut with the approved leave day total in the
  centre; right-side vertical legend with a coloured dot, real leave type name,
  right-aligned days and percentage (for example `6 (100.0%)`) and the real
  request count. Handle zero total days, single-category 100%, half-day
  decimals and long names (truncate) without breaking layout. Show the existing
  `No approved leave this month.` empty state when there are no items. Data
  keeps the approval-month semantics in `docs/API_DESIGN.md`.

---

# 7. REUSABLE COMPONENT SYSTEM

Reusable components must be developed before creating duplicate implementations across pages.

All shared components should reside in:

`frontend/src/components/ui/`

## 7.1 Buttons

### Primary Button

Used for the main action.

```tsx
bg-gradient-to-r from-brand-navy to-brand-orange-strong
text-white rounded-lg px-4 py-2
text-sm font-medium hover:opacity-90
transition-opacity
```

### Secondary Button

```tsx
bg-white border border-border-default
text-text-primary hover:bg-surface-hover
rounded-lg px-4 py-2 text-sm font-medium
```

### Destructive Button

```tsx
bg-red-50 text-red-700 border border-red-200
hover:bg-red-100 rounded-lg px-4 py-2
text-sm font-medium
```

### Ghost Button

```tsx
text-text-secondary hover:bg-surface-hover
rounded-lg px-4 py-2 text-sm font-medium
```

### Button Rules

- Use clear action labels.
- Maintain consistent heights.
- Provide disabled states.
- Provide loading states.
- Prevent duplicate submissions.
- Use tooltips for icon-only buttons.
- Avoid multiple primary buttons competing within the same section.

## 7.2 Input Fields

### Label

```tsx
block text-sm font-medium text-text-secondary mb-1.5
```

### Input

```tsx
w-full border border-border-default rounded-lg
px-3 py-2 text-sm text-text-primary
placeholder:text-text-muted
focus:outline-none focus:ring-2
focus:ring-brand-navy focus:border-transparent
transition-shadow
```

### Input Requirements

Every input must support:

- Default state.
- Focus state.
- Disabled state.
- Read-only state where appropriate.
- Validation error state.
- Helper text where necessary.

Inputs must use appropriate HTML types and accessible labels.

## 7.3 Cards

Standard card:

```tsx
bg-white rounded-xl border border-border-default
shadow-sm p-5
```

Cards should group related information.

Examples:

- Employee Information.
- Attendance Summary.
- Leave Balance.
- Organization Profile.
- Shift Details.

Do not create unnecessary nested cards.

## 7.4 Status Badges

Base:

```tsx
inline-flex items-center rounded-full
px-2.5 py-0.5 text-xs font-semibold
```

Supported status categories:

- Success.
- Warning.
- Error.
- Information.
- Neutral.

Use consistent status labels throughout the product.

Do not create a different badge style for each module.

## 7.5 Tables

Tables are a major component of HR operations and must be consistent.

### Table Header

```tsx
bg-surface-bg text-text-muted
text-xs font-semibold uppercase tracking-wider
```

### Table Rows

```tsx
border-b border-border-subtle
hover:bg-surface-hover transition-colors
```

### Table Cells

```tsx
px-3 py-2 text-[12.5px] text-text-primary
```

Table headers use 11px uppercase text; rows are about 36-40px tall (compact density).

### Table Requirements

Standard tables must support, where relevant:

- Search.
- Pagination.
- Sorting.
- Filtering.
- Row actions.
- Empty states.
- Loading states.
- Error states.
- Responsive overflow.
- Clear column headings.

### Table Design Rules

1. Avoid excessive columns.
2. Keep important information toward the left.
3. Keep action menus consistent.
4. Use consistent date formatting.
5. Display meaningful status badges.
6. Maintain predictable row heights.
7. Avoid unnecessary row decoration.
8. Confirm destructive actions.
9. Preserve filters and pagination where practical.
10. Never display records outside the authenticated tenant.

## 7.6 Modal and Dialog Components

Use dialogs for:

- Important confirmations.
- Small contextual forms.
- Simple record actions.

Avoid using modals for large or complicated forms.

Large forms should use dedicated pages.

Dialog requirements:

- Clear title.
- Contextual description.
- Primary and secondary actions.
- Keyboard accessibility.
- Escape-key behavior where appropriate.
- Focus management.
- Proper loading and error states.

## 7.7 Dropdowns and Menus

All dropdowns must:

- Use consistent positioning.
- Support keyboard navigation.
- Close appropriately after selection.
- Provide visible focus states.
- Avoid clipping within application layouts.
- Display only authorized actions.

## 7.8 Organization Tree and Employee Detail Drawer

The organization chart (`/dashboard/organization/chart`) uses a centered tree canvas with CSS connectors:

- Root cards are centered at the top; each generation centers its children under the parent. Multiple roots sit side by side and do not connect.
- The chart canvas scrolls horizontally inside its card. The page itself must never overflow horizontally, including at 390px.
- Nodes use a circular avatar (photo when returned, otherwise deterministic two-letter initials), full name, employee code, designation, department, a status badge and a direct-reports count pill.
- Connector chevrons use `aria-expanded` and labels `Expand reports of <name>` / `Collapse reports of <name>`. Cards open the detail drawer on click or keyboard (Tab, Enter/Space).
- Search filters by name or employee code, highlights matches, auto-expands ancestors and shows `Showing results for "…"` with a reset action.
- Loading uses a centered skeleton tree; empty and error states reuse `EmptyState` and `ErrorState`; missing `ORG_CHART_READ` shows the shared access-denied state.

Employee detail drawer:

- Right-side `Drawer` (focus-trapped, Escape/backdrop/close, focus restored to the node card).
- Shows chart-safe fields immediately (designation, department, reporting manager, direct reports) and fetches `GET /api/v1/employees/{id}` for official email, contact number, work location and joining date.
- `403` shows a permission note (not an error wall); `404` shows a not-found note; loading shows inline `SkeletonText`; other errors use compact `ErrorState`.
- `View full profile` is shown only when the viewer holds `EMPLOYEE_READ`.
- Missing values render as `—`; sensitive fields stay out of the chart list payload.

---

# 8. MODULE-SPECIFIC DESIGN GUIDELINES

## 8.1 Authentication Module

Authentication screens must provide a clean and trustworthy first impression.

### Layout

- Light background.
- Subtle brand accent where appropriate.
- Centered authentication card.
- Maximum card width around 448px.
- Official POLAR logo.
- Clear form labels.
- Minimal distractions.

### Supported Screens

- Organization Registration.
- Login.
- Email Verification.
- Forgot Password.
- Reset Password.

### Design Rules

1. Use `logo-lockup.png`.
2. Use the standard primary button.
3. Provide clear validation messages.
4. Display authentication errors without exposing sensitive details.
5. Provide password visibility controls where appropriate.
6. Prevent duplicate form submissions.
7. Maintain responsive behavior.
8. Do not introduce unnecessary promotional content.

## 8.2 Organization Module

The organization module must provide simple organization configuration.

### Organization Profile

Display and manage:

- Organization Name.
- Legal Name.
- Organization Logo.
- Business Email.
- Contact Number.
- Website.
- Address.
- State.
- City.
- PIN Code.
- Country.
- Time Zone.
- Date Format.
- Financial Year Start.
- Default Working Days.

### Layout Rules

- Two-column form on desktop.
- Single-column form on mobile.
- Logical form sections.
- Consistent field spacing.
- Clear save and cancel actions.

### Master Data

Departments, designations, branches and work locations must use consistent table layouts.

## 8.3 Core HR Module

Employee management is one of the most important areas of POLAR HRMS.

### Employee Listing

Provide:

- Employee Name.
- Employee Code.
- Official Email.
- Department.
- Designation.
- Reporting Manager.
- Employment Status.
- Joining Date.
- Actions.

Support search, filtering and pagination.

### Employee Profile

Profile header must display:

- Profile Photograph or Initials Avatar.
- Employee Name.
- Employee Code.
- Designation.
- Department.
- Employment Status.

### Employee Profile Tabs

1. Overview.
2. Personal Information.
3. Employment Information.
4. Documents.

Keep employee information structured and easy to navigate.

Do not expose sensitive personal information to unauthorized roles.

## 8.4 Attendance Module

Attendance interfaces must prioritize accuracy and clarity.

### Important Information

- Attendance Date.
- Check-in Time.
- Check-out Time.
- Working Duration.
- Assigned Shift.
- Late Arrival.
- Early Departure.
- Attendance Status.

### Attendance Status

- Present.
- Absent.
- Half Day.
- Weekly Off.
- Holiday.
- On Leave.
- Work From Home.
- Not Marked.

### Design Rules

1. Use clear time formatting.
2. Highlight check-in/check-out actions.
3. Display working duration clearly.
4. Distinguish unmarked attendance from absent attendance.
5. Display regularization requests separately.
6. Make attendance corrections traceable.
7. Respect locked attendance periods.
8. Use clear confirmation messages.

## 8.5 Leave Management Module

Leave management must make balances, applications and approvals easy to understand.

### Leave Balance

Display:

- Leave Type.
- Opening Balance.
- Accrued Balance.
- Used Leave.
- Available Balance.

### Leave Application

Provide:

- Leave Type.
- Start Date.
- End Date.
- Full Day / Half Day.
- Reason.
- Supporting information where applicable.

### Leave Approval

Display:

- Employee Name.
- Leave Type.
- Requested Dates.
- Number of Days.
- Reason.
- Request Status.

Actions:

- Approve.
- Reject.
- View Details.

Approval and rejection must use actual backend operations.

Display confirmation and appropriate success or error feedback.

### Leave Status

- Pending.
- Approved.
- Rejected.
- Cancelled.

## 8.6 Shift Management Module

Shift configuration must be clear and understandable.

### Shift Information

- Shift Name.
- Shift Code.
- Start Time.
- End Time.
- Break Duration.
- Grace Period.
- Working Days.
- Weekly Offs.
- Applicable Location.
- Status.

### Shift Assignment

Display:

- Employee.
- Assigned Shift.
- Effective Start Date.
- Effective End Date.
- Assignment Status.

### Overnight Shift Presentation

Overnight shifts must explicitly communicate the next-day transition.

Example:

**Night Shift**

10:00 PM – 06:00 AM (Next Day)

Do not display overnight schedules in a way that creates ambiguity.

---

# 9. FORM DESIGN STANDARDS

All forms must follow one consistent design approach.

## 9.1 Form Structure

Group long forms into logical sections.

Example:

**Section 1: Personal Information**

- First Name.
- Middle Name.
- Last Name.
- Date of Birth.
- Contact Information.

**Section 2: Employment Information**

- Employee Code.
- Official Email.
- Joining Date.
- Department.
- Designation.
- Reporting Manager.
- Employment Type.
- Work Location.

## 9.2 Field Rules

1. Labels must appear above inputs.
2. Required fields must display a red asterisk.
3. Validation errors must appear immediately below the relevant field.
4. Helper text must be used when clarification is necessary.
5. Input widths must remain consistent.
6. Related fields must be grouped together.
7. Avoid unnecessary mandatory fields.
8. Use suitable input types and validation.

## 9.3 Validation Messages

Standard styling:

```tsx
text-sm text-red-600
```

Messages must clearly explain how the user can correct an issue.

Avoid generic messages such as:

"Invalid input."

Prefer:

"Please enter a valid official email address."

## 9.4 Form Actions

Use descriptive button labels.

Examples:

- Save Employee.
- Create Department.
- Update Organization.
- Create Shift.
- Apply for Leave.

Avoid vague labels such as Submit or Process.

## 9.5 Form Submission Behavior

Every form must:

- Prevent duplicate submissions.
- Display loading feedback.
- Preserve user input when appropriate after recoverable errors.
- Display backend validation errors.
- Show success feedback.
- Navigate appropriately after successful completion.
- Avoid claiming success before the backend confirms it.

---

# 10. SEARCH, FILTERING AND PAGINATION

Search and filtering behavior must be consistent throughout the application.

## 10.1 Search

Search must:

- Have a clear placeholder.
- Search relevant fields.
- Support appropriate case-insensitive matching.
- Avoid unnecessary API calls.
- Provide a clear/reset action where appropriate.

Example:

"Search employees by name, employee code or email."

## 10.2 Filters

Use relevant filters according to the module.

Examples:

**Employees**

- Department.
- Designation.
- Employment Status.
- Work Location.

**Attendance**

- Date.
- Department.
- Attendance Status.
- Work Location.

**Leave**

- Leave Type.
- Request Status.
- Date Range.

**Shifts**

- Shift.
- Work Location.
- Assignment Status.

Do not introduce irrelevant filters.

## 10.3 Pagination

Collection screens must support backend pagination where applicable.

Display:

- Current page.
- Total records.
- Page size.
- Previous and Next navigation.

Changing filters should reset pagination appropriately.

Do not load an unlimited number of records into the browser unnecessarily.

---

# 11. LOADING, EMPTY, ERROR AND SUCCESS STATES

Every data-driven screen must implement appropriate application states.

## 11.1 Loading State

Use skeleton loaders for:

- Dashboard cards.
- Employee tables.
- Profile information.
- Summary panels.

Use a small loading indicator for individual actions.

Avoid unnecessary full-screen loading overlays.

## 11.2 Empty State

An empty state must explain:

1. What information is missing.
2. Why the section is empty, where known.
3. What action the user can take.

Example:

"No employees found."

"Add your first employee to begin managing your workforce."

Provide a relevant action when the user has permission.

## 11.3 Error State

Error states must:

- Explain the problem clearly.
- Avoid exposing technical stack traces.
- Provide retry options where appropriate.
- Preserve user-entered data when practical.
- Distinguish validation errors from server errors.
- Avoid misleading success messages.

## 11.4 Success State

Use concise confirmation messages.

Examples:

- Employee created successfully.
- Attendance updated successfully.
- Leave request submitted successfully.
- Shift assigned successfully.

Use success notifications consistently.

---

# 12. NOTIFICATIONS AND USER FEEDBACK

The application must provide consistent feedback for important operations.

## 12.1 Notification Types

- Success.
- Error.
- Warning.
- Information.

## 12.2 Notification Rules

1. Use concise messages.
2. Avoid displaying unnecessary technical information.
3. Provide actionable guidance for recoverable errors.
4. Avoid repeated notifications for the same event.
5. Use consistent notification placement.
6. Do not use notifications as a replacement for persistent validation messages.

## 12.3 Destructive Actions

Actions such as:

- Employee Deactivation.
- Employee Termination.
- Attendance Correction.
- Leave Cancellation.
- Shift Assignment Changes.

Must use appropriate confirmation or review mechanisms.

The confirmation must explain the action and its important consequences.

---

# 13. RESPONSIVE DESIGN

POLAR HRMS must provide a usable experience across desktop, tablet and mobile devices.

| Device  | Width            | Expected Behavior                              |
| ------- | ---------------- | ---------------------------------------------- |
| Mobile  | Below 640px      | Single column, sidebar drawer, compact content |
| Tablet  | 640px–1023px    | Flexible grids, reduced spacing                |
| Desktop | 1024px and above | Expanded sidebar, multi-column layouts         |

## 13.1 Mobile

- Sidebar becomes a navigation drawer.
- Forms use a single-column layout.
- Buttons remain accessible.
- Tables support horizontal scrolling or an appropriate mobile presentation.
- Page headers stack vertically.
- Important actions remain visible.
- Avoid horizontal page overflow.

## 13.2 Tablet

- Use flexible grid layouts.
- Reduce page padding where necessary.
- Allow the sidebar to collapse.
- Maintain readable table layouts.
- Avoid overcrowded dashboard cards.

## 13.3 Desktop

- Expanded sidebar by default.
- Multi-column forms where appropriate.
- Consistent content width.
- Efficient table layouts.
- Clear page hierarchy.

Do not simply shrink desktop layouts. Design appropriate responsive behavior for each component.

---

# 14. ACCESSIBILITY STANDARDS

Target: WCAG 2.2 AA.

Accessibility must be considered during component development, not added after implementation.

## 14.1 General Requirements

- Semantic HTML elements.
- Accessible form labels.
- Keyboard navigation.
- Visible focus indicators.
- Appropriate color contrast.
- Meaningful button labels.
- Accessible dropdowns.
- Accessible modal dialogs.
- Alternative text for meaningful images.
- Screen-reader-friendly status messages.

## 14.2 Keyboard Navigation

All important functionality must be accessible using a keyboard.

Support:

- Tab.
- Shift + Tab.
- Enter.
- Space.
- Escape.
- Arrow keys where appropriate.

## 14.3 Focus Management

- Maintain visible focus indicators.
- Move focus appropriately when opening dialogs.
- Restore focus after closing dialogs.
- Do not remove outlines without providing an accessible replacement.

## 14.4 Color Accessibility

Never communicate important information through color alone.

For example, an absent attendance record must display its status text, not only a red indicator.

---

# 15. INDIAN MARKET LOCALIZATION

POLAR HRMS is primarily designed for Indian businesses.

All relevant interfaces must use consistent Indian localization.

## 15.1 Default Settings

| Setting          | Default            |
| ---------------- | ------------------ |
| Country          | India              |
| Currency         | INR                |
| Time Zone        | Asia/Kolkata       |
| Date Format      | DD-MM-YYYY         |
| Time Format      | 12-hour with AM/PM |
| Week Start       | Monday             |
| Initial Language | English            |

## 15.2 Date Presentation

Example:

06-12-2026

Use consistent date formatting across:

- Employee Profiles.
- Attendance.
- Leave Applications.
- Shift Assignments.
- Organization Settings.
- Reports.

Use the backend-provided date values and avoid inconsistent browser-dependent formatting.

## 15.3 Time Presentation

Examples:

09:00 AM
06:00 PM
10:00 PM

Display AM/PM wherever appropriate.

## 15.4 Currency

Use INR formatting where financial information is introduced in future approved modules.

Do not introduce payroll or salary processing into the initial product scope.

## 15.5 Localization Architecture

Date, time and locale formatting must use reusable utilities.

Avoid hardcoding formatting logic independently in each component.

Tenant-configured time zones and date preferences must be respected where applicable.

---

# 16. MULTI-TENANT USER EXPERIENCE

POLAR HRMS is a multi-tenant SaaS application.

Tenant context must be clear, consistent and secure throughout the interface.

## 16.1 Organization Context

Display the authenticated organization name in the application header or an appropriate navigation location.

Users must understand which organization they are currently accessing.

## 16.2 Tenant Isolation

The frontend must:

- Use authenticated API context.
- Display only authorized tenant data.
- Avoid trusting tenant identifiers from user-controlled inputs.
- Avoid reusing stale data between tenant sessions.
- Clear tenant-specific cached data when the authenticated context changes.
- Handle unauthorized responses appropriately.

Frontend filtering is not a security boundary. Backend tenant isolation remains mandatory.

## 16.3 Role-Based Interface

Different roles must see different navigation and actions.

Supported roles:

- PLATFORM_ADMIN.
- TENANT_ADMIN.
- HR_ADMIN.
- MANAGER.
- EMPLOYEE.

The frontend may hide unavailable actions for usability.

However, all authorization must also be enforced by the backend.

## 16.4 Suspended Organizations

If an organization is suspended, show a dedicated access-restricted screen.

The screen must:

- Clearly communicate the access restriction.
- Avoid exposing internal platform details.
- Provide appropriate support guidance.
- Prevent access to restricted application functionality.

Do not present suspended organization access as an ordinary login error.

---

# 17. ICONOGRAPHY

Use **Lucide React** exclusively.

## 17.1 Icon Standards

| Property      | Standard     |
| ------------- | ------------ |
| Icon Library  | Lucide React |
| Standard Size | 18px–20px   |
| Stroke Width  | 2px          |
| Small Icons   | 16px         |
| Large Icons   | 24px         |

## 17.2 Usage Rules

- Use consistent icons for similar actions.
- Avoid mixing icon libraries.
- Do not use emojis as application navigation icons.
- Use tooltips for icon-only buttons.
- Maintain consistent icon alignment.
- Use semantic icons where appropriate.

Examples:

- Dashboard: Layout Dashboard.
- Employees: Users.
- Attendance: Calendar Check.
- Leave: Calendar Days.
- Shifts: Clock.
- Settings: Settings.
- Notifications: Bell.
- Search: Search.
- Edit: Pencil.
- Delete: Trash 2.

---

# 18. ANIMATION AND INTERACTION DESIGN

POLAR HRMS should prioritize speed and predictable behavior.

Animations must be subtle and functional.

## 18.1 Approved Animations

- Button hover transitions.
- Dropdown opening and closing.
- Sidebar collapse and expansion.
- Modal transitions.
- Loading indicators.
- Small feedback transitions.

## 18.2 Restrictions

Avoid:

- Large animated backgrounds.
- Excessive card animations.
- Decorative moving elements.
- Unnecessary page transitions.
- Long loading animations.
- Animations that delay business operations.

Respect the user's reduced-motion preferences.

---

# 19. CSS ARCHITECTURE AND FRONTEND FILE STRUCTURE

All application styling must use Tailwind CSS.

Global design values must be centralized.

Avoid maintaining multiple competing styling systems.

## 19.1 Recommended Frontend Structure

```text
frontend/
├── public/
│   └── brand/
│       ├── logo-icon.png
│       └── logo-lockup.png
│
└── src/
    ├── app/
    ├── assets/
    ├── components/
    │   ├── ui/
    │   └── layout/
    │
    ├── layouts/
    ├── routes/
    ├── services/
    ├── hooks/
    ├── utils/
    ├── types/
    │
    ├── modules/
    │   ├── auth/
    │   ├── dashboard/
    │   ├── organization/
    │   ├── employees/
    │   ├── attendance/
    │   ├── leave/
    │   ├── shifts/
    │   └── settings/
    │
    └── styles/
        ├── globals.css
        ├── tokens.css
        ├── typography.css
        ├── components.css
        │
        └── pages/
            ├── auth.css
            ├── dashboard.css
            ├── employees.css
            ├── organization.css
            ├── attendance.css
            ├── leave.css
            └── shifts.css
```

## 19.2 CSS Responsibilities

**globals.css**

- Tailwind entry directives or imports appropriate to the installed Tailwind version.
- Global resets.
- Base application styling.

**tokens.css**

- Brand color variables.
- Surface colors.
- Border colors.
- Shadow variables.
- Shared design values.

**typography.css**

- Font imports.
- Global font family.
- Typography defaults.
- Heading styles.

**components.css**

- Reusable component classes.
- Button styles.
- Input styles.
- Card styles.
- Badge styles.

**pages/**

- Only genuinely necessary module-specific styling.
- Avoid duplicating shared component definitions.
- Prefer reusable Tailwind classes and components.

## 19.3 Design Token Implementation

Map the official design values into the project's Tailwind theme configuration using the mechanism supported by the installed Tailwind version.

Example conceptual CSS variables:

```css
:root {
  --brand-navy: #013D94;
  --brand-orange: #FD6E09;
  --brand-orange-strong: #C2410C;
  --brand-sidebar: #061A40;

  --surface-bg: #F8FAFC;
  --surface-white: #FFFFFF;
  --surface-muted: #F1F5F9;

  --text-primary: #0F172A;
  --text-secondary: #475569;
  --text-muted: #64748B;

  --border-default: #E2E8F0;
  --border-subtle: #F1F5F9;
}
```

Tailwind utilities must reference the centralized tokens.

Example:

```tsx
<div className="bg-surface-bg text-text-primary">
  ...
</div>
```

Do not introduce arbitrary brand colors throughout page components.

---

# 20. FRONTEND COMPONENT ARCHITECTURE

Build reusable React and TypeScript components.

Recommended shared UI components:

```text
components/
├── ui/
│   ├── Button.tsx
│   ├── Input.tsx
│   ├── Select.tsx
│   ├── Textarea.tsx
│   ├── Badge.tsx
│   ├── Card.tsx
│   ├── Modal.tsx
│   ├── Dropdown.tsx
│   ├── Table.tsx
│   ├── Pagination.tsx
│   ├── Skeleton.tsx
│   ├── EmptyState.tsx
│   ├── ErrorState.tsx
│   ├── Avatar.tsx
│   └── Tooltip.tsx
│
└── layout/
    ├── Sidebar.tsx
    ├── Header.tsx
    ├── Breadcrumb.tsx
    ├── DashboardLayout.tsx
    └── AuthLayout.tsx
```

## 20.1 Component Rules

1. Reuse existing components wherever possible.
2. Avoid creating duplicate buttons, inputs and badges.
3. Use TypeScript interfaces or types for component properties.
4. Keep components focused on their responsibilities.
5. Avoid unnecessarily large components.
6. Separate business logic from presentation.
7. Support loading and disabled states.
8. Maintain accessibility.
9. Use consistent naming conventions.
10. Avoid premature abstraction.

## 20.2 Module Components

Business-specific components should remain within their respective modules unless they are genuinely reusable.

For example:

- EmployeeStatusBadge.
- AttendanceStatusBadge.
- LeaveBalanceCard.
- ShiftAssignmentTable.

Do not place every business component in the global UI directory.

---

# 21. FRONTEND FUNCTIONALITY AND API INTEGRATION

The frontend must represent actual product functionality.

Every business interface must connect to its corresponding backend functionality.

## 21.1 API Integration

Use the existing centralized API client.

Maintain consistent:

- Request handling.
- Response handling.
- Authentication behavior.
- Error handling.
- Loading states.
- Pagination.
- Validation messages.

## 21.2 Data Handling

1. Avoid hardcoded production business records.
2. Do not use static mock data to represent completed functionality.
3. Display backend-provided values.
4. Handle missing and null values correctly.
5. Avoid stale tenant-specific data.
6. Refresh data after successful mutations where necessary.
7. Prevent duplicate API submissions.
8. Respect server-side pagination and filtering.

## 21.3 Permission Handling

The frontend must display only permitted navigation items and actions.

However, backend authorization remains authoritative.

## 21.4 Error Handling

Use consistent handling for:

- Unauthorized requests.
- Forbidden requests.
- Not-found responses.
- Validation errors.
- Conflict responses.
- Server errors.
- Network failures.

Do not expose backend stack traces or sensitive implementation details.

---

# 22. PERFORMANCE STANDARDS

The application must remain responsive as the number of employees and business records grows.

## 22.1 Frontend Performance

- Use route-level lazy loading where appropriate.
- Avoid unnecessary component re-rendering.
- Use pagination for large collections.
- Avoid loading unnecessary data.
- Optimize images.
- Avoid unnecessary dependencies.
- Use efficient API queries.
- Avoid excessive client-side calculations.

## 22.2 User Experience Performance

- Important actions must provide immediate feedback.
- Loading indicators must be contextual.
- Search must not trigger excessive requests.
- Navigation should remain responsive.
- Avoid blocking the entire application for small operations.

## 22.3 Data Accuracy

Performance optimization must never compromise attendance, leave, employee or tenant data correctness.

---

# 23. SECURITY AND PRIVACY IN THE USER INTERFACE

POLAR HRMS handles employee and organizational information.

The interface must follow privacy-conscious design principles.

## 23.1 Personal Information

- Display only information relevant to the current role.
- Restrict sensitive information.
- Avoid unnecessary personal data collection.
- Do not expose private employee information through URLs.
- Do not place tokens or sensitive data in browser-visible logs.

## 23.2 Destructive Operations

Require appropriate authorization and confirmation.

## 23.3 Session Handling

- Handle expired sessions gracefully.
- Prevent unauthorized access to protected screens.
- Clear sensitive cached data on logout.
- Do not expose authentication tokens in the UI.

## 23.4 Audit Awareness

Important operations must provide understandable feedback.

For example, attendance corrections and employee status changes should communicate when an action has been successfully recorded.

The backend remains responsible for maintaining the actual audit history.

---

# 24. DESIGN IMPLEMENTATION RULES FOR AI AGENTS AND DEVELOPERS

These rules are mandatory for anyone developing or modifying POLAR HRMS frontend interfaces.

## 24.1 Mandatory Documentation

Before making product-level changes:

1. Read the root `README.md`.
2. Read `docs/DESIGN_SYSTEM.md`.
3. Review the existing frontend architecture.
4. Inspect existing reusable components.
5. Review the relevant API contracts.
6. Understand the current authentication and authorization flow.

Do not start implementing a frontend screen without understanding the existing project structure.

## 24.2 Mandatory Design Rules

1. Follow the official POLAR branding.
2. Use the supplied logo assets.
3. Follow centralized design tokens.
4. Reuse existing UI components.
5. Maintain consistent layouts.
6. Use Lucide React icons exclusively.
7. Follow responsive design standards.
8. Maintain accessibility.
9. Implement loading, empty, error and success states.
10. Maintain consistent forms and tables.

## 24.3 Technical Restrictions

Do not:

- Introduce another UI framework.
- Add MUI.
- Add Ant Design.
- Add Bootstrap.
- Recreate existing reusable components unnecessarily.
- Introduce arbitrary brand colors.
- Recreate the logo using CSS or text.
- Introduce unrelated dependencies.
- Introduce features outside the agreed product scope.
- Replace existing working functionality without approval.
- Change backend contracts without reviewing the impact.
- Implement fake business functionality.

## 24.4 Functional Requirements

Every new or modified interface must:

- Connect to actual backend functionality.
- Respect authenticated roles.
- Respect tenant boundaries.
- Handle API errors.
- Display appropriate loading states.
- Display meaningful empty states.
- Display success and failure feedback.
- Validate user input.
- Avoid duplicate submissions.

## 24.5 Development Discipline

AI coding agents must:

1. Inspect existing code before editing.
2. Prefer focused changes.
3. Preserve existing functionality.
4. Avoid unnecessary refactoring.
5. Follow existing naming conventions.
6. Avoid duplicate implementations.
7. Write or update relevant tests.
8. Review the final diff.
9. Run frontend validation.
10. Report actual validation results.

Do not claim that an implementation is complete without verifying it.

---

# 25. DESIGN ACCEPTANCE CHECKLIST

Before merging frontend changes, verify the following.

## Branding

- [ ] Official POLAR logo assets are used.
- [ ] Authentication uses `polar-hrms-logo-on-light.png`.
- [ ] Expanded sidebar uses `polar-hrms-logo-transparent.png`.
- [ ] Collapsed sidebar uses `polar-hrms-icon.png`.
- [ ] Browser favicon uses `polar-hrms-icon.png`.
- [ ] Logo proportions are preserved and no colour filter is applied.

## Design System

- [ ] Sidebar uses `brand-sidebar` (#061A40).
- [ ] Primary actions use the brand gradient.
- [ ] Supporting actions use the standard secondary style.
- [ ] Status badges use semantic colors.
- [ ] Typography follows Plus Jakarta Sans standards.
- [ ] Design tokens are followed.
- [ ] No unnecessary arbitrary colors are introduced.
- [ ] Card, border and shadow styles are consistent.

## Layout

- [ ] Standard dashboard layout is maintained.
- [ ] Header is consistent.
- [ ] Sidebar behavior is correct.
- [ ] Page headers follow standards.
- [ ] Breadcrumbs work correctly.
- [ ] Content spacing is consistent.

## Components

- [ ] Existing reusable components are reused.
- [ ] Buttons support loading and disabled states.
- [ ] Inputs support validation.
- [ ] Tables support appropriate pagination.
- [ ] Badges display meaningful labels.
- [ ] Modals support keyboard navigation.
- [ ] Icon-only buttons have tooltips.

## Functional Behavior

- [ ] Interfaces connect to actual backend APIs.
- [ ] API loading states are implemented.
- [ ] Empty states are implemented.
- [ ] Error states are implemented.
- [ ] Success feedback is implemented.
- [ ] Duplicate submissions are prevented.
- [ ] Forms preserve data appropriately after errors.
- [ ] Search and filtering work correctly.

## Security

- [ ] Role-based visibility is respected.
- [ ] Backend authorization is not replaced by frontend checks.
- [ ] Tenant isolation is respected.
- [ ] Sensitive information is not unnecessarily exposed.
- [ ] Tenant-specific cached data is handled correctly.

## Responsive Design

- [ ] Desktop layout is verified.
- [ ] Tablet layout is verified.
- [ ] Mobile layout is verified.
- [ ] Tables remain usable on mobile.
- [ ] Forms remain usable on mobile.
- [ ] No unintended horizontal overflow exists.

## Accessibility

- [ ] Keyboard navigation works.
- [ ] Focus indicators are visible.
- [ ] Form labels are accessible.
- [ ] Status is not communicated through color alone.
- [ ] Dialog focus management works.
- [ ] Color contrast is checked.

## Validation

- [ ] Relevant frontend tests pass.
- [ ] `npm run build` passes.
- [ ] No new critical console errors exist.
- [ ] No unrelated functionality has been changed.
- [ ] Final changes have been reviewed.

---

# 26. FINAL DESIGN DECISION

POLAR HRMS must maintain one consistent, premium and professional SaaS design language across the entire application.

| Category          | Official Standard                 |
| ----------------- | --------------------------------- |
| Brand             | POLAR HRMS                      |
| Visual Identity   | Navy + Orange                     |
| Interface         | Clean Enterprise SaaS             |
| Theme             | Light-First                       |
| Primary Font      | Plus Jakarta Sans                 |
| Frontend          | React + TypeScript                |
| Styling           | Tailwind CSS                      |
| Components        | Reusable React Components         |
| Icons             | Lucide React                      |
| Navigation        | Role-Aware Sidebar and Header     |
| Layout            | Responsive Dashboard Architecture |
| Accessibility     | WCAG 2.2 AA Target                |
| Market            | India                             |
| Design Philosophy | Professional Simplicity           |

## Final Product Design Principle

**Professional simplicity. Consistent experience. Reliable HR operations.**

POLAR HRMS must look and behave like a mature commercial SaaS product.

Every module must follow the same visual language, every interaction must be predictable, and every screen must prioritize the actual HR operations performed by its users.

The objective is not to build the most visually complicated HRMS.

The objective is to build a product that Indian businesses can use confidently every day.

**No unnecessary complexity. No inconsistent interfaces. No decorative functionality. No compromise on usability, security or data accuracy.**

---

## Appendix A — Component implementation status (Phase 10-C)

React primitives are canonical (Section 7). The legacy `.card`, `.btn-*` and
`.badge-*` CSS classes had zero usages and were removed in Phase 10-C.

| Component | File | Status |
|---|---|---|
| Button (incl. `gradient`) | `components/ui/Button.tsx` | Shipped (forwardRef) |
| Card | `components/ui/Card.tsx` | Shipped |
| Badge / StatusBadge | `components/ui/Badge.tsx`, `components/StatusBadge.tsx` | Shipped; one status→tone map (`LATE`, `HALF_DAY`, `ON_LEAVE`, `HOLIDAY`, `WEEKLY_OFF` included) |
| PageHeader | `components/ui/PageHeader.tsx` | Shipped; adoption tracked per module in Phase 10-E |
| DataTable | `components/ui/DataTable.tsx` | Shipped (loading/empty/error/sort/pagination) |
| Combobox | `components/ui/Combobox.tsx` | Shipped; searchable single-select with Arrow Up/Down, Enter, Escape and trigger focus return; `loading`/`error` states |
| EmptyState / ErrorState | `components/ui/{EmptyState,ErrorState}.tsx` | Shipped; `ErrorState.fallbackForUnknownError` keeps page-owned copy for non-API runtime errors |
| Skeleton / SkeletonText / SkeletonTable / SkeletonCards | `components/ui/Skeleton.tsx` | Shipped |
| Toast | `components/ui/Toast.tsx` + `toastContext.ts` | Shipped; module adoption in Phase 10-E |
| ConfirmDialog + `useConfirm` | `components/ui/ConfirmDialog.tsx`, `useConfirm.tsx` | Shipped; all 12 `window.confirm` sites replaced |
| Tabs | `components/ui/Tabs.tsx` | Shipped; employee-detail split in Phase 10-E (DS-005) |
| Drawer | `components/ui/Drawer.tsx` | Shipped (Escape, focus trap, scroll lock, hidden when closed) |
| Tooltip | `components/ui/Tooltip.tsx` | Shipped |
| Menu (dropdown) | `components/ui/Menu.tsx` | Shipped; used by the header account menu |
| Avatar | `components/ui/Avatar.tsx` | Shipped |
| SearchInput | `components/ui/SearchInput.tsx` | Shipped (debounced) |
| StatCard | `components/ui/StatCard.tsx` | Shipped |
| ChartCard | `components/ui/ChartCard.tsx` | Shipped (required text summary) |
| AppErrorBoundary | `components/AppErrorBoundary.tsx` | Shipped around the shell outlet |

Route-state matrix (loading / empty / error / denied) per route was recorded in
the Phase 10-C report and consolidated into
`docs/MASTER_DEVELOPMENT.md` "Historical phase record (consolidated)"; modules
adopt the primitives in Phase 10-E.
