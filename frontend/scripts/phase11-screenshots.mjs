/**
 * Captures the Phase 11 re-enhancement screens into docs/assets/phase-11/.
 *
 * The UI is rendered against deterministic mocked API responses so the
 * screenshots show the real components (PageHeader, DataTable, Modal, Combobox)
 * without needing a seeded database. Run with the dev server up:
 *
 *   npm run dev
 *   node scripts/phase11-screenshots.mjs
 */
import { chromium } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import path from 'node:path'

const OUT_DIR = path.resolve(import.meta.dirname, '../../docs/assets/phase-11')
const BASE_URL = process.env.BASE_URL ?? 'http://localhost:15173'

const countryNames = [
  ['IN', 'IND', 'India', true],
  ['AU', 'AUS', 'Australia', false],
  ['BR', 'BRA', 'Brazil', false],
  ['CA', 'CAN', 'Canada', false],
  ['DE', 'DEU', 'Germany', false],
  ['FR', 'FRA', 'France', false],
  ['GB', 'GBR', 'United Kingdom', false],
  ['ID', 'IDN', 'Indonesia', false],
  ['IT', 'ITA', 'Italy', false],
  ['JP', 'JPN', 'Japan', false],
  ['KE', 'KEN', 'Kenya', false],
  ['MX', 'MEX', 'Mexico', false],
  ['MY', 'MYS', 'Malaysia', false],
  ['NL', 'NLD', 'Netherlands', false],
  ['NZ', 'NZL', 'New Zealand', false],
  ['PH', 'PHL', 'Philippines', false],
  ['SG', 'SGP', 'Singapore', false],
  ['ZA', 'ZAF', 'South Africa', false],
  ['ES', 'ESP', 'Spain', false],
  ['LK', 'LKA', 'Sri Lanka', false],
  ['SE', 'SWE', 'Sweden', false],
  ['CH', 'CHE', 'Switzerland', false],
  ['TH', 'THA', 'Thailand', false],
  ['AE', 'ARE', 'United Arab Emirates', false],
  ['US', 'USA', 'United States', false],
].map(([isoCode, iso3Code, name, isDefault], index) => ({
  countryId: `country-${index}`,
  isoCode,
  iso3Code,
  name,
  isDefault,
  active: true,
}))

const states = [
  ['KA', 'Karnataka', false],
  ['MH', 'Maharashtra', false],
  ['DL', 'Delhi', true],
  ['TN', 'Tamil Nadu', false],
  ['TS', 'Telangana', false],
  ['GJ', 'Gujarat', false],
  ['KL', 'Kerala', false],
  ['WB', 'West Bengal', false],
  ['RJ', 'Rajasthan', false],
  ['UP', 'Uttar Pradesh', false],
  ['HR', 'Haryana', false],
  ['PB', 'Punjab', false],
].map(([code, name, unionTerritory], index) => ({
  stateId: `state-${index}`,
  countryId: 'country-0',
  countryCode: 'IN',
  code,
  name,
  stateType: unionTerritory ? 'UNION_TERRITORY' : 'STATE',
  active: true,
}))

const cities = [
  ['Bengaluru', '560001'],
  ['Mysuru', '570001'],
  ['Hubballi', '580020'],
  ['Mangaluru', '575001'],
  ['Belagavi', '590001'],
  ['Davangere', '577001'],
  ['Ballari', '583101'],
  ['Shivamogga', '577201'],
  ['Tumakuru', '572101'],
  ['Udupi', '576101'],
  ['Kalaburagi', '585101'],
  ['Vijayapura', '586101'],
].map(([name, pinCode], index) => ({
  cityId: `city-${index}`,
  stateId: 'state-0',
  stateName: 'Karnataka',
  name,
  pinCode,
  active: true,
}))

const codedMaster = (prefix, labels) =>
  labels.map(([code, name, description], index) => ({
    id: `${prefix}-${index}`,
    code,
    name,
    description,
    active: index !== labels.length - 1,
  }))

const masters = {
  'employment-types': codedMaster('employment-type', [
    ['FULL_TIME', 'Full time', 'Permanent full-time employment'],
    ['PART_TIME', 'Part time', 'Scheduled part-time hours'],
    ['CONTRACT', 'Contract', 'Fixed-term contract engagement'],
    ['INTERN', 'Intern', 'Internship or trainee engagement'],
    ['CONSULTANT', 'Consultant', 'External consultant'],
    ['PROBATION', 'Probation', 'Initial probation period'],
    ['APPRENTICE', 'Apprentice', 'Apprenticeship programme'],
    ['SEASONAL', 'Seasonal', 'Seasonal workforce'],
  ]),
  genders: codedMaster('gender', [
    ['MALE', 'Male', 'Male'],
    ['FEMALE', 'Female', 'Female'],
    ['OTHER', 'Other', 'Self-described'],
    ['PREFER_NOT_TO_SAY', 'Prefer not to say', 'Not disclosed'],
  ]),
  'marital-statuses': codedMaster('marital', [
    ['SINGLE', 'Single', 'Never married'],
    ['MARRIED', 'Married', 'Married'],
    ['DIVORCED', 'Divorced', 'Legally divorced'],
    ['WIDOWED', 'Widowed', 'Widowed'],
  ]),
  'leave-categories': codedMaster('leave-category', [
    ['EARNED', 'Earned leave', 'Paid annual leave accrued monthly'],
    ['CASUAL', 'Casual leave', 'Short-notice personal leave'],
    ['SICK', 'Sick leave', 'Medical leave'],
    ['MATERNITY', 'Maternity leave', 'Statutory maternity leave'],
    ['PATERNITY', 'Paternity leave', 'Statutory paternity leave'],
    ['COMP_OFF', 'Compensatory off', 'Time off in lieu of overtime'],
    ['LOSS_OF_PAY', 'Loss of pay', 'Unpaid leave'],
    ['BEREAVEMENT', 'Bereavement leave', 'Family bereavement'],
  ]),
  'punch-types': codedMaster('punch-type', [
    ['SELF_WEB', 'Self service (web)', 'Employee punched from the web app'],
    ['SELF_MOBILE', 'Self service (mobile)', 'Employee punched from mobile'],
    ['KIOSK', 'Kiosk', 'Shared attendance kiosk'],
    ['BIOMETRIC', 'Biometric', 'Biometric device'],
    ['MANUAL', 'Manual', 'HR correction'],
    ['SYSTEM', 'System', 'Automatically generated punch'],
  ]),
  'attendance-statuses': codedMaster('attendance-status', [
    ['PRESENT', 'Present', 'Full day present'],
    ['ABSENT', 'Absent', 'No attendance recorded'],
    ['HALF_DAY', 'Half day', 'Partial day'],
    ['ON_LEAVE', 'On leave', 'Approved leave'],
    ['WEEKLY_OFF', 'Weekly off', 'Scheduled weekly off'],
    ['HOLIDAY', 'Holiday', 'Organization holiday'],
    ['WFH', 'Work from home', 'Remote working day'],
    ['NOT_MARKED', 'Not marked', 'Attendance not yet marked'],
  ]),
}

const plans = [
  {
    planId: 'plan-free',
    code: 'FREE',
    name: 'Free',
    description: 'For teams evaluating POLAR HRMS.',
    monthlyPrice: 0,
    annualPrice: 0,
    currencyCode: 'INR',
    trialDays: 14,
    publicPlan: true,
    sortOrder: 1,
    active: true,
    features: [
      { featureCode: 'MAX_EMPLOYEES', name: 'Employees', limitValue: 25, unlimited: false },
      { featureCode: 'MAX_BRANCHES', name: 'Branches', limitValue: 1, unlimited: false },
      { featureCode: 'ATTENDANCE_MODULE', name: 'Attendance', limitValue: null, unlimited: true },
      { featureCode: 'API_CALLS_PER_MONTH', name: 'API calls', limitValue: 5000, unlimited: false },
    ],
  },
  {
    planId: 'plan-starter',
    code: 'STARTER',
    name: 'Starter',
    description: 'Growing teams that need attendance and leave.',
    monthlyPrice: 4999,
    annualPrice: 49990,
    currencyCode: 'INR',
    trialDays: 14,
    publicPlan: true,
    sortOrder: 2,
    active: true,
    features: [
      { featureCode: 'MAX_EMPLOYEES', name: 'Employees', limitValue: 100, unlimited: false },
      { featureCode: 'MAX_BRANCHES', name: 'Branches', limitValue: 3, unlimited: false },
      { featureCode: 'ATTENDANCE_MODULE', name: 'Attendance', limitValue: null, unlimited: true },
      { featureCode: 'API_CALLS_PER_MONTH', name: 'API calls', limitValue: 25000, unlimited: false },
    ],
  },
  {
    planId: 'plan-professional',
    code: 'PROFESSIONAL',
    name: 'Professional',
    description: 'Multi-branch organizations with shifts.',
    monthlyPrice: 9999,
    annualPrice: 99990,
    currencyCode: 'INR',
    trialDays: 14,
    publicPlan: true,
    sortOrder: 3,
    active: true,
    features: [
      { featureCode: 'MAX_EMPLOYEES', name: 'Employees', limitValue: 500, unlimited: false },
      { featureCode: 'MAX_BRANCHES', name: 'Branches', limitValue: 10, unlimited: false },
      { featureCode: 'ATTENDANCE_MODULE', name: 'Attendance', limitValue: null, unlimited: true },
      { featureCode: 'API_CALLS_PER_MONTH', name: 'API calls', limitValue: 100000, unlimited: false },
    ],
  },
  {
    planId: 'plan-enterprise',
    code: 'ENTERPRISE',
    name: 'Enterprise',
    description: 'Unlimited scale with priority support.',
    monthlyPrice: 24999,
    annualPrice: 249990,
    currencyCode: 'INR',
    trialDays: 30,
    publicPlan: true,
    sortOrder: 4,
    active: true,
    features: [
      { featureCode: 'MAX_EMPLOYEES', name: 'Employees', limitValue: null, unlimited: true },
      { featureCode: 'MAX_BRANCHES', name: 'Branches', limitValue: null, unlimited: true },
      { featureCode: 'ATTENDANCE_MODULE', name: 'Attendance', limitValue: null, unlimited: true },
      { featureCode: 'API_CALLS_PER_MONTH', name: 'API calls', limitValue: null, unlimited: true },
    ],
  },
]

const features = [
  { featureId: 'f1', featureCode: 'MAX_EMPLOYEES', name: 'Employees', description: 'Active employee limit', defaultLimit: 25, metered: true, sortOrder: 1, active: true },
  { featureId: 'f2', featureCode: 'MAX_BRANCHES', name: 'Branches', description: 'Branch limit', defaultLimit: 1, metered: true, sortOrder: 2, active: true },
  { featureId: 'f3', featureCode: 'ATTENDANCE_MODULE', name: 'Attendance', description: 'Attendance module access', defaultLimit: null, metered: false, sortOrder: 3, active: true },
  { featureId: 'f4', featureCode: 'API_CALLS_PER_MONTH', name: 'API calls', description: 'Monthly API budget', defaultLimit: 5000, metered: true, sortOrder: 4, active: true },
]

const notificationTemplates = [
  ['LEAVE_APPROVED_EMAIL', 'EMAIL', 'en', 'Your leave request was approved', 'Hello {{employeeName}}, your leave from {{startDate}} to {{endDate}} was approved.', 'Approval email to the employee'],
  ['LEAVE_REJECTED_EMAIL', 'EMAIL', 'en', 'Your leave request was declined', 'Hello {{employeeName}}, your leave request was declined. Reason: {{reason}}.', 'Rejection email to the employee'],
  ['LEAVE_APPROVAL_PENDING_EMAIL', 'EMAIL', 'en', 'Leave request awaiting your approval', 'Hello {{approverName}}, {{employeeName}} requested leave from {{startDate}}.', 'Approver notification'],
  ['LEAVE_APPROVED_IN_APP', 'IN_APP', 'en', null, 'Your leave request was approved.', 'In-app approval notice'],
  ['REGULARIZATION_PENDING_EMAIL', 'EMAIL', 'en', 'Attendance regularization pending', 'Hello {{approverName}}, {{employeeName}} requested a correction for {{date}}.', 'Regularization approver email'],
  ['LEAVE_APPROVED_SMS', 'SMS', 'en', null, 'Your leave {{startDate}} to {{endDate}} is approved.', 'SMS approval notice'],
].map(([templateCode, channel, locale, subjectTemplate, bodyTemplate, description], index) => ({
  templateId: `template-${index}`,
  templateCode,
  channel,
  locale,
  subjectTemplate,
  bodyTemplate,
  description,
  active: true,
}))

const workflowTemplates = [
  {
    templateId: 'workflow-1',
    templateCode: 'LEAVE_STANDARD',
    name: 'Standard leave approval',
    entityType: 'LEAVE_REQUEST',
    version: 1,
    description: 'Manager approval with HR escalation after 24 hours.',
    defaultTemplate: true,
    active: true,
    steps: [
      { stepId: 'step-1', stepOrder: 1, stepName: 'Manager approval', approverType: 'MANAGER', approverResolverConfig: null, mandatory: true, escalationHours: 24, active: true },
      { stepId: 'step-2', stepOrder: 2, stepName: 'HR approval', approverType: 'HR', approverResolverConfig: null, mandatory: true, escalationHours: 48, active: true },
    ],
  },
  {
    templateId: 'workflow-2',
    templateCode: 'LEAVE_LONG',
    name: 'Long leave approval',
    entityType: 'LEAVE_REQUEST',
    version: 2,
    description: 'Adds a skip-level approval for leave over 10 days.',
    defaultTemplate: false,
    active: true,
    steps: [
      { stepId: 'step-3', stepOrder: 1, stepName: 'Manager approval', approverType: 'MANAGER', approverResolverConfig: null, mandatory: true, escalationHours: 24, active: true },
      { stepId: 'step-4', stepOrder: 2, stepName: 'Skip-level approval', approverType: 'SKIP_LEVEL', approverResolverConfig: { minDays: 10 }, mandatory: true, escalationHours: 48, active: true },
      { stepId: 'step-5', stepOrder: 3, stepName: 'HR approval', approverType: 'HR', approverResolverConfig: null, mandatory: true, escalationHours: 72, active: true },
    ],
  },
  {
    templateId: 'workflow-3',
    templateCode: 'ATTENDANCE_REGULARIZATION_STANDARD',
    name: 'Attendance regularization',
    entityType: 'ATTENDANCE_REGULARIZATION',
    version: 1,
    description: 'Manager approves attendance corrections.',
    defaultTemplate: true,
    active: true,
    steps: [
      { stepId: 'step-6', stepOrder: 1, stepName: 'Manager approval', approverType: 'MANAGER', approverResolverConfig: null, mandatory: true, escalationHours: 24, active: true },
    ],
  },
]

const platformUser = {
  userId: 'user-platform',
  tenantId: null,
  tenantSlug: null,
  tenantDisplayName: null,
  email: 'platform.admin@polar.local',
  fullName: 'Platform Administrator',
  roles: ['PLATFORM_ADMIN'],
  permissions: [
    'ORG_PROFILE_READ',
    'ORG_EMPLOYMENT_TYPE_READ',
    'EMPLOYEE_READ',
    'LEAVE_POLICY_READ',
    'ATTENDANCE_POLICY_READ',
    'AUDIT_LOG_READ',
  ],
  emailVerified: true,
}

const tenantUser = {
  userId: 'user-tenant',
  tenantId: 'tenant-1',
  tenantSlug: 'acme-corp',
  tenantDisplayName: 'Acme Corp',
  email: 'hr.admin@acme.example',
  fullName: 'Asha Menon',
  roles: ['TENANT_ADMIN'],
  permissions: ['ORG_PROFILE_READ', 'ORG_PROFILE_WRITE', 'TENANT_SETTINGS_MANAGE', 'AUDIT_LOG_READ'],
  emailVerified: true,
}

const profile = {
  organizationProfileId: 'profile-1',
  tenantId: 'tenant-1',
  legalName: 'Acme Corp Private Limited',
  logoUrl: null,
  website: 'https://acme.example',
  businessEmail: 'hello@acme.example',
  contactNumber: '+91 80 4567 1200',
  addressLine1: '12 Residency Road',
  addressLine2: 'Ashok Nagar',
  city: 'Bengaluru',
  state: 'Karnataka',
  pinCode: '560025',
  country: 'IN',
  currency: 'INR',
  timezone: 'Asia/Kolkata',
  dateFormat: 'DD-MM-YYYY',
  weekStart: 1,
  financialYearStartMonth: 4,
  defaultWorkingDays: 5,
  employeeCodePrefix: 'ACM',
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-12-01T00:00:00Z',
}

function json(route, body) {
  return route.fulfill({
    status: 200,
    contentType: 'application/json',
    body: JSON.stringify(body),
  })
}

function respond(url, method, user) {
  const { pathname, searchParams } = url
  if (pathname.endsWith('/auth/me')) return user
  if (pathname.endsWith('/auth/logout')) return {}
  if (pathname.endsWith('/platform/countries')) {
    return {
      content: countryNames,
      page: 0,
      size: 300,
      totalElements: countryNames.length,
      totalPages: 1,
    }
  }
  if (pathname.endsWith('/platform/states')) return states
  if (pathname.endsWith('/platform/cities')) {
    const stateId = searchParams.get('stateId')
    return stateId ? cities : []
  }
  for (const [key, rows] of Object.entries(masters)) {
    if (pathname.endsWith(`/platform/${key}`)) return rows
  }
  if (pathname.endsWith('/platform/subscription-plans')) return plans
  if (pathname.endsWith('/platform/features')) return features
  if (pathname.endsWith('/platform/notification-templates')) return notificationTemplates
  if (pathname.endsWith('/platform/workflow-templates')) return workflowTemplates
  if (pathname.endsWith('/platform/currencies')) {
    return [
      { isoCode: 'INR', name: 'Indian Rupee', symbol: '₹', decimalDigits: 2, isDefault: true },
      { isoCode: 'USD', name: 'US Dollar', symbol: '$', decimalDigits: 2, isDefault: false },
      { isoCode: 'EUR', name: 'Euro', symbol: '€', decimalDigits: 2, isDefault: false },
      { isoCode: 'AED', name: 'UAE Dirham', symbol: 'د.إ', decimalDigits: 2, isDefault: false },
    ]
  }
  if (pathname.endsWith('/platform/timezones')) {
    return [
      { zoneName: 'Asia/Kolkata', displayName: 'India Standard Time', utcOffset: '+05:30', dst: false, isDefault: true },
      { zoneName: 'Asia/Dubai', displayName: 'Gulf Standard Time', utcOffset: '+04:00', dst: false, isDefault: false },
      { zoneName: 'Europe/London', displayName: 'Greenwich Mean Time', utcOffset: '+00:00', dst: true, isDefault: false },
      { zoneName: 'America/New_York', displayName: 'Eastern Time', utcOffset: '-05:00', dst: true, isDefault: false },
    ]
  }
  if (pathname.endsWith('/platform/date-formats')) {
    return [
      { code: 'DD-MM-YYYY', pattern: 'dd-MM-yyyy', example: '31-12-2026', isDefault: true },
      { code: 'DD/MM/YYYY', pattern: 'dd/MM/yyyy', example: '31/12/2026', isDefault: false },
      { code: 'YYYY-MM-DD', pattern: 'yyyy-MM-dd', example: '2026-12-31', isDefault: false },
    ]
  }
  if (pathname.endsWith('/org/profile')) return method === 'PUT' ? profile : profile
  return {}
}

async function newSession(browser, user) {
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  const page = await context.newPage()
  await page.route('**/api/v1/**', async (route) => {
    const request = route.request()
    await json(route, respond(new URL(request.url()), request.method(), user))
  })
  return { context, page }
}

async function shoot(page, name) {
  await page.screenshot({ path: path.join(OUT_DIR, name), fullPage: true })
  console.log('captured', name)
}

async function main() {
  await mkdir(OUT_DIR, { recursive: true })
  const browser = await chromium.launch()

  const platform = await newSession(browser, platformUser)
  await platform.page.goto(`${BASE_URL}/dashboard/platform/masters`, { waitUntil: 'networkidle' })
  await platform.page.getByRole('heading', { name: 'Global Masters' }).waitFor()
  await platform.page.getByRole('heading', { name: 'Countries' }).waitFor()
  await shoot(platform.page, 'global-masters-countries.png')

  await platform.page.getByRole('button', { name: 'Edit India' }).click()
  await platform.page.getByRole('dialog').waitFor()
  await shoot(platform.page, 'global-masters-country-edit.png')
  await platform.page.getByRole('button', { name: 'Cancel' }).click()

  await platform.page.getByRole('tab', { name: 'Leave Categories' }).click()
  await platform.page.getByRole('heading', { name: 'Leave categories' }).waitFor()
  await shoot(platform.page, 'global-masters-leave-categories.png')

  await platform.page.goto(`${BASE_URL}/dashboard/platform/plans`, { waitUntil: 'networkidle' })
  await platform.page.getByRole('heading', { name: 'Subscription Plans' }).waitFor()
  await shoot(platform.page, 'subscription-plans.png')

  await platform.page.getByRole('button', { name: 'Create plan' }).click()
  await platform.page.getByRole('dialog').waitFor()
  await shoot(platform.page, 'subscription-plans-create.png')
  await platform.page.getByRole('button', { name: 'Cancel' }).click()

  await platform.page.goto(`${BASE_URL}/dashboard/platform/notifications`, { waitUntil: 'networkidle' })
  await platform.page.getByRole('heading', { name: 'Notification Templates' }).waitFor()
  await shoot(platform.page, 'notification-templates.png')

  await platform.page.getByRole('button', { name: 'Edit LEAVE_APPROVED_EMAIL' }).click()
  await platform.page.getByRole('dialog').waitFor()
  await shoot(platform.page, 'notification-template-edit.png')
  await platform.page.getByRole('button', { name: 'Cancel' }).click()

  await platform.page.goto(`${BASE_URL}/dashboard/platform/workflows`, { waitUntil: 'networkidle' })
  await platform.page.getByRole('heading', { name: 'Workflow Templates' }).waitFor()
  await shoot(platform.page, 'workflow-templates.png')

  await platform.page.getByRole('button', { name: 'Edit Standard leave approval' }).click()
  await platform.page.getByRole('dialog').waitFor()
  await shoot(platform.page, 'workflow-template-edit.png')
  await platform.context.close()

  const tenant = await newSession(browser, tenantUser)
  await tenant.page.goto(`${BASE_URL}/dashboard/organization/profile`, { waitUntil: 'networkidle' })
  await tenant.page.getByRole('heading', { name: 'Organization Profile' }).waitFor()
  await tenant.page.getByRole('combobox', { name: 'Country' }).waitFor()
  await shoot(tenant.page, 'org-profile.png')

  await tenant.page.getByRole('combobox', { name: 'Country' }).click()
  await tenant.page.getByRole('listbox', { name: 'Country' }).waitFor()
  await shoot(tenant.page, 'org-profile-country-combobox.png')
  await tenant.context.close()

  await browser.close()
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})
