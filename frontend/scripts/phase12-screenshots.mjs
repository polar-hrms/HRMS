/**
 * Captures the Phase 12 screens into docs/assets/phase-12/.
 *
 * The UI renders against deterministic mocked API responses so the screenshots
 * show the real components (PageHeader, Tabs, DataTable, Modal, Combobox,
 * Badge, Card) without needing a seeded database. Run with the dev server up:
 *
 *   npm run dev
 *   node scripts/phase12-screenshots.mjs
 */
import { chromium } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import path from 'node:path'

const OUT_DIR = path.resolve(import.meta.dirname, '../../docs/assets/phase-12')
const BASE_URL = process.env.BASE_URL ?? 'http://localhost:15173'

const user = {
  userId: 'user-tenant',
  tenantId: 'tenant-1',
  tenantSlug: 'acme-corp',
  tenantDisplayName: 'Acme Corp',
  email: 'hr.admin@acme.example',
  fullName: 'Asha Menon',
  roles: ['TENANT_ADMIN'],
  permissions: [
    'ORG_PROFILE_READ',
    'ORG_DEPARTMENT_READ',
    'ORG_DEPARTMENT_WRITE',
    'ORG_DIVISION_READ',
    'ORG_DIVISION_WRITE',
    'ORG_TEAM_READ',
    'ORG_TEAM_WRITE',
    'ORG_JOB_GRADE_READ',
    'ORG_JOB_GRADE_WRITE',
    'ORG_COST_CENTER_READ',
    'ORG_COST_CENTER_WRITE',
    'ORG_POSITION_READ',
    'ORG_POSITION_WRITE',
    'ORG_CHART_READ',
    'EMPLOYEE_READ',
    'EMPLOYEE_READ_SELF',
    'EMPLOYEE_READ_TEAM',
    'EMPLOYEE_WRITE',
    'EMPLOYEE_BANK_READ',
    'EMPLOYEE_STATUTORY_READ',
    'EMPLOYEE_FAMILY_READ',
    'EMPLOYEE_LIFECYCLE_READ',
    'AUDIT_LOG_READ',
  ],
  emailVerified: true,
}

const at = '2026-01-01T00:00:00Z'

const employees = [
  ['emp-1', 'ACM-0001', 'Maya', 'Rao', 'maya.rao@acme.example', 'Head of Engineering'],
  ['emp-2', 'ACM-0002', 'Ravi', 'Sharma', 'ravi.sharma@acme.example', 'Engineering Manager'],
  ['emp-3', 'ACM-0003', 'Lina', 'Fernandes', 'lina.f@acme.example', 'Senior Engineer'],
  ['emp-4', 'ACM-0004', 'Arjun', 'Nair', 'arjun.nair@acme.example', 'Software Engineer'],
  ['emp-5', 'ACM-0005', 'Priya', 'Iyer', 'priya.iyer@acme.example', 'QA Engineer'],
].map(([employeeId, employeeCode, firstName, lastName, officialEmail, designationName]) => ({
  employeeId,
  employeeCode,
  firstName,
  lastName,
  officialEmail,
  designationName,
  employmentStatus: 'ACTIVE',
  active: true,
}))

const department = {
  departmentId: 'dept-1',
  departmentCode: 'ENG',
  departmentName: 'Engineering',
  parentDepartmentId: null,
  parentDepartmentName: null,
  description: 'Product engineering',
  active: true,
  createdAt: at,
  updatedAt: at,
}
const department2 = {
  ...department,
  departmentId: 'dept-2',
  departmentCode: 'PEOPLE',
  departmentName: 'People & Culture',
  description: 'HR and talent',
}

const divisions = [
  {
    divisionId: 'div-1',
    divisionCode: 'TECH',
    divisionName: 'Technology',
    headEmployeeId: 'emp-1',
    headEmployeeName: 'Maya Rao',
    description: 'Engineering, platform and data',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    divisionId: 'div-2',
    divisionCode: 'CORP',
    divisionName: 'Corporate Functions',
    headEmployeeId: null,
    headEmployeeName: null,
    description: 'Finance, legal and people',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
]

const teams = [
  {
    teamId: 'team-1',
    teamCode: 'CORE',
    teamName: 'Core Platform',
    parentTeamId: null,
    parentTeamName: null,
    divisionId: 'div-1',
    divisionName: 'Technology',
    departmentId: 'dept-1',
    departmentName: 'Engineering',
    leadEmployeeId: 'emp-2',
    leadEmployeeName: 'Ravi Sharma',
    memberCount: 3,
    description: 'Payments and identity platform',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    teamId: 'team-2',
    teamCode: 'QA',
    teamName: 'Quality Engineering',
    parentTeamId: null,
    parentTeamName: null,
    divisionId: 'div-1',
    divisionName: 'Technology',
    departmentId: 'dept-1',
    departmentName: 'Engineering',
    leadEmployeeId: 'emp-5',
    leadEmployeeName: 'Priya Iyer',
    memberCount: 2,
    description: 'Automation and release quality',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
]

const teamMembers = [
  {
    teamMemberId: 'tm-1',
    teamId: 'team-1',
    employeeId: 'emp-2',
    employeeCode: 'ACM-0002',
    employeeName: 'Ravi Sharma',
    role: 'LEAD',
    effectiveFrom: '2025-04-01',
    effectiveTo: null,
  },
  {
    teamMemberId: 'tm-2',
    teamId: 'team-1',
    employeeId: 'emp-3',
    employeeCode: 'ACM-0003',
    employeeName: 'Lina Fernandes',
    role: 'MEMBER',
    effectiveFrom: '2025-06-15',
    effectiveTo: null,
  },
  {
    teamMemberId: 'tm-3',
    teamId: 'team-1',
    employeeId: 'emp-4',
    employeeCode: 'ACM-0004',
    employeeName: 'Arjun Nair',
    role: 'MEMBER',
    effectiveFrom: '2026-01-05',
    effectiveTo: null,
  },
]

const jobGrades = [
  {
    jobGradeId: 'grade-1',
    gradeCode: 'L1',
    gradeName: 'Associate',
    level: 1,
    salaryBandMin: 300000,
    salaryBandMax: 600000,
    currencyId: null,
    currencyCode: 'INR',
    description: 'Entry level',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    jobGradeId: 'grade-2',
    gradeCode: 'L3',
    gradeName: 'Senior',
    level: 3,
    salaryBandMin: 1200000,
    salaryBandMax: 2000000,
    currencyId: null,
    currencyCode: 'INR',
    description: 'Independent contributor',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    jobGradeId: 'grade-3',
    gradeCode: 'L5',
    gradeName: 'Principal',
    level: 5,
    salaryBandMin: 2800000,
    salaryBandMax: 4200000,
    currencyId: null,
    currencyCode: 'INR',
    description: 'Org-wide technical leadership',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
]

const costCenters = [
  {
    costCenterId: 'cc-1',
    costCenterCode: 'CC-ENG',
    costCenterName: 'Engineering',
    parentCostCenterId: null,
    parentCostCenterName: null,
    managerEmployeeId: 'emp-1',
    managerEmployeeName: 'Maya Rao',
    description: null,
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    costCenterId: 'cc-2',
    costCenterCode: 'CC-CLOUD',
    costCenterName: 'Cloud Infrastructure',
    parentCostCenterId: 'cc-1',
    parentCostCenterName: 'Engineering',
    managerEmployeeId: null,
    managerEmployeeName: null,
    description: 'Cloud spend',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
]

const positions = [
  {
    positionId: 'pos-1',
    positionCode: 'SE-001',
    positionTitle: 'Software Engineer',
    jobGradeId: 'grade-1',
    gradeCode: 'L1',
    departmentId: 'dept-1',
    departmentName: 'Engineering',
    workLocationId: null,
    workLocationName: null,
    designationId: null,
    designationName: 'Software Engineer',
    fteBudget: 1,
    status: 'FILLED',
    incumbentEmployeeId: 'emp-4',
    incumbentEmployeeName: 'Arjun Nair',
    description: null,
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    positionId: 'pos-2',
    positionCode: 'SSE-002',
    positionTitle: 'Senior Software Engineer',
    jobGradeId: 'grade-2',
    gradeCode: 'L3',
    departmentId: 'dept-1',
    departmentName: 'Engineering',
    workLocationId: null,
    workLocationName: null,
    designationId: null,
    designationName: 'Senior Software Engineer',
    fteBudget: 2,
    status: 'OPEN',
    incumbentEmployeeId: null,
    incumbentEmployeeName: null,
    description: 'Approved headcount for FY27',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    positionId: 'pos-3',
    positionCode: 'EM-003',
    positionTitle: 'Engineering Manager',
    jobGradeId: 'grade-3',
    gradeCode: 'L5',
    departmentId: 'dept-1',
    departmentName: 'Engineering',
    workLocationId: null,
    workLocationName: null,
    designationId: null,
    designationName: 'Engineering Manager',
    fteBudget: 1,
    status: 'ON_HOLD',
    incumbentEmployeeId: null,
    incumbentEmployeeName: null,
    description: null,
    active: true,
    createdAt: at,
    updatedAt: at,
  },
]

const chart = [
  {
    employeeId: 'emp-1',
    employeeCode: 'ACM-0001',
    fullName: 'Maya Rao',
    designationName: 'Head of Engineering',
    departmentName: 'Engineering',
    reportingManagerId: null,
    employmentStatus: 'ACTIVE',
    level: 0,
    childCount: 1,
    children: [
      {
        employeeId: 'emp-2',
        employeeCode: 'ACM-0002',
        fullName: 'Ravi Sharma',
        designationName: 'Engineering Manager',
        departmentName: 'Engineering',
        reportingManagerId: 'emp-1',
        employmentStatus: 'ACTIVE',
        level: 1,
        childCount: 2,
        children: [
          {
            employeeId: 'emp-3',
            employeeCode: 'ACM-0003',
            fullName: 'Lina Fernandes',
            designationName: 'Senior Engineer',
            departmentName: 'Engineering',
            reportingManagerId: 'emp-2',
            employmentStatus: 'ACTIVE',
            level: 2,
            childCount: 0,
            children: [],
          },
          {
            employeeId: 'emp-4',
            employeeCode: 'ACM-0004',
            fullName: 'Arjun Nair',
            designationName: 'Software Engineer',
            departmentName: 'Engineering',
            reportingManagerId: 'emp-2',
            employmentStatus: 'ON_NOTICE',
            level: 2,
            childCount: 0,
            children: [],
          },
        ],
      },
    ],
  },
]

const employeeDetail = {
  employeeId: 'emp-3',
  employeeCode: 'ACM-0003',
  firstName: 'Lina',
  middleName: null,
  lastName: 'Fernandes',
  officialEmail: 'lina.f@acme.example',
  personalEmail: 'lina.personal@example.com',
  contactNumber: '+91 98450 11223',
  dateOfBirth: '1994-08-19',
  gender: 'FEMALE',
  dateOfJoining: '2021-06-14',
  departmentId: 'dept-1',
  departmentName: 'Engineering',
  designationId: null,
  designationName: 'Senior Engineer',
  workLocationId: null,
  workLocationName: 'Bengaluru HQ',
  branchId: null,
  branchName: 'Bengaluru',
  reportingManagerId: 'emp-2',
  reportingManagerName: 'Ravi Sharma',
  employmentStatus: 'ACTIVE',
  employmentTypeId: null,
  employmentTypeName: 'Full time',
  profilePhotoUrl: null,
  qualification: 'B.E. Computer Science',
  workExperienceYears: 8,
  tenantUserId: null,
  provisioned: false,
  active: true,
  createdAt: at,
  updatedAt: at,
}

const statutoryIds = [
  {
    statutoryIdId: 'sid-1',
    employeeId: 'emp-3',
    idType: 'PAN',
    idValue: null,
    maskedValue: 'ABCD****234F',
    revealed: false,
    verificationStatus: 'VERIFIED',
    verifiedAt: at,
    source: 'EMPLOYEE',
    createdAt: at,
    updatedAt: at,
  },
  {
    statutoryIdId: 'sid-2',
    employeeId: 'emp-3',
    idType: 'AADHAAR',
    idValue: null,
    maskedValue: '1234****9012',
    revealed: false,
    verificationStatus: 'PENDING',
    verifiedAt: null,
    source: 'HR',
    createdAt: at,
    updatedAt: at,
  },
  {
    statutoryIdId: 'sid-3',
    employeeId: 'emp-3',
    idType: 'UAN',
    idValue: null,
    maskedValue: '1012****7890',
    revealed: false,
    verificationStatus: 'VERIFIED',
    verifiedAt: at,
    source: 'EMPLOYEE',
    createdAt: at,
    updatedAt: at,
  },
]

const bankAccounts = [
  {
    bankAccountId: 'bank-1',
    employeeId: 'emp-3',
    accountHolderName: 'Lina Fernandes',
    maskedAccountNumber: '****9012',
    accountNumber: null,
    ifsc: 'HDFC0001234',
    bankName: 'HDFC Bank',
    branch: 'Indiranagar',
    accountType: 'SAVINGS',
    primary: true,
    verified: true,
    verifiedAt: at,
    createdAt: at,
    updatedAt: at,
  },
  {
    bankAccountId: 'bank-2',
    employeeId: 'emp-3',
    accountHolderName: 'Lina Fernandes',
    maskedAccountNumber: '****4455',
    accountNumber: null,
    ifsc: 'ICIC0004567',
    bankName: 'ICICI Bank',
    branch: 'Koramangala',
    accountType: 'CURRENT',
    primary: false,
    verified: false,
    verifiedAt: null,
    createdAt: at,
    updatedAt: at,
  },
]

const clearanceItems = [
  ['IT Assets', 'Laptop and accessories', 'CLEARED'],
  ['IT Assets', 'Email and SSO access', 'PENDING'],
  ['Finance', 'Corporate card and advances', 'CLEARED'],
  ['HR Records', 'Signed handover and exit form', 'PENDING'],
  ['Knowledge Transfer', 'Runbooks and documentation', 'WAIVED'],
  ['Facilities', 'Access card and locker', 'PENDING'],
].map(([category, itemName, status], index) => ({
  clearanceItemId: `ci-${index}`,
  category,
  itemName,
  status,
  clearedBy: status === 'PENDING' ? null : 'user-tenant',
  clearedAt: status === 'PENDING' ? null : at,
  remarks: null,
}))

const exitProcess = {
  exitProcessId: 'exit-1',
  employeeId: 'emp-3',
  resignationDate: '2026-11-01',
  lastWorkingDay: '2026-12-31',
  exitType: 'RESIGNATION',
  noticePeriodDays: 60,
  clearanceStatus: 'IN_PROGRESS',
  finalSettlementStatus: 'PENDING',
  exitInterviewNotes: 'Leaving for a product leadership role.',
  pendingClearanceCount: 3,
  clearanceItems,
  createdAt: at,
  updatedAt: at,
}

const education = [
  {
    educationId: 'edu-1',
    employeeId: 'emp-3',
    degree: 'B.E. Computer Science',
    institution: 'Hyderabad University',
    fieldOfStudy: 'Computer Science',
    startDate: '2012-06-01',
    endDate: '2016-05-30',
    gradeOrCgpa: '8.4 CGPA',
    highest: true,
    createdAt: at,
    updatedAt: at,
  },
]

const family = [
  {
    familyMemberId: 'fam-1',
    employeeId: 'emp-3',
    relation: 'SPOUSE',
    fullName: 'Nina Fernandes',
    dateOfBirth: '1995-02-11',
    nominee: true,
    dependent: true,
    contactNumber: '+91 98450 44556',
    idType: 'PAN',
    maskedIdValue: 'PQRS****876L',
    nominationDetails: { pf: 100, gratuity: 100 },
    verificationStatus: 'VERIFIED',
    createdAt: at,
    updatedAt: at,
  },
]

const lifecycle = [
  {
    lifecycleEventId: 'lc-1',
    employeeId: 'emp-3',
    eventType: 'PROMOTION',
    effectiveDate: '2025-04-01',
    oldValues: { designation: 'Software Engineer' },
    newValues: { designation: 'Senior Engineer' },
    initiatedBy: 'user-tenant',
    approvedBy: 'user-tenant',
    approvedAt: at,
    workflowInstanceId: null,
    remarks: 'Promoted after the FY25 review cycle.',
    createdAt: at,
  },
  {
    lifecycleEventId: 'lc-2',
    employeeId: 'emp-3',
    eventType: 'CONFIRMATION',
    effectiveDate: '2021-12-14',
    oldValues: null,
    newValues: null,
    initiatedBy: 'user-tenant',
    approvedBy: 'user-tenant',
    approvedAt: at,
    workflowInstanceId: null,
    remarks: 'Probation confirmed.',
    createdAt: at,
  },
]

const page = (content) => ({
  content,
  page: 0,
  size: 10,
  totalElements: content.length,
  totalPages: 1,
})

function json(route, body) {
  return route.fulfill({
    status: 200,
    contentType: 'application/json',
    body: JSON.stringify(body),
  })
}

function respond(url) {
  const { pathname } = url
  if (pathname.endsWith('/auth/me')) return user
  if (pathname.endsWith('/auth/logout')) return {}

  if (pathname.endsWith('/org/chart')) return chart
  if (pathname.endsWith('/org/departments')) return page([department, department2])
  if (pathname.endsWith('/org/divisions')) return page(divisions)
  if (pathname.endsWith('/org/teams/team-1/members')) return teamMembers
  if (pathname.endsWith('/org/teams')) return page(teams)
  if (pathname.endsWith('/org/job-grades')) return page(jobGrades)
  if (pathname.endsWith('/org/cost-centers')) return page(costCenters)
  if (pathname.endsWith('/org/positions')) return page(positions)
  if (pathname.endsWith('/org/work-locations')) return page([])
  if (pathname.endsWith('/org/designations')) return page([])

  if (pathname.endsWith('/employees/emp-3/statutory-ids')) return statutoryIds
  if (pathname.endsWith('/employees/emp-3/bank-accounts')) return bankAccounts
  if (pathname.endsWith('/employees/emp-3/education')) return education
  if (pathname.endsWith('/employees/emp-3/family')) return family
  if (pathname.endsWith('/employees/emp-3/lifecycle-events')) return lifecycle
  if (pathname.endsWith('/employees/emp-3/exit')) return exitProcess
  if (pathname.endsWith('/employees/emp-3/history')) return []
  if (pathname.endsWith('/employees/emp-3')) return employeeDetail
  if (pathname.endsWith('/employees')) return page(employees)

  return {}
}

async function shoot(page, name) {
  // Let tab colour transitions and DataTable fades settle before capturing.
  await page.waitForTimeout(250)
  await page.screenshot({ path: path.join(OUT_DIR, name), fullPage: true })
  console.log('captured', name)
}

async function main() {
  await mkdir(OUT_DIR, { recursive: true })
  const browser = await chromium.launch()
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  const page = await context.newPage()
  await page.route('**/api/v1/**', async (route) => {
    await json(route, respond(new URL(route.request().url())))
  })

  await page.goto(`${BASE_URL}/dashboard/organization/structure?tab=divisions`, {
    waitUntil: 'networkidle',
  })
  await page.getByRole('heading', { name: 'Organization Structure' }).waitFor()
  await page.getByRole('tab', { name: 'Divisions' }).waitFor()
  await shoot(page, 'org-structure-divisions.png')

  await page.getByRole('tab', { name: 'Positions' }).click()
  await page.getByRole('heading', { name: 'Positions' }).waitFor()
  await shoot(page, 'org-structure-positions.png')

  await page.getByRole('button', { name: 'New position' }).click()
  await page.getByRole('dialog').waitFor()
  await shoot(page, 'org-structure-position-modal.png')
  await page.getByRole('button', { name: 'Cancel' }).click()

  await page.getByRole('tab', { name: 'Teams' }).click()
  await page.getByRole('button', { name: 'Members' }).first().click()
  await page.getByRole('dialog').waitFor()
  await shoot(page, 'org-structure-team-members.png')
  await page.getByRole('button', { name: 'Done' }).click()

  await page.goto(`${BASE_URL}/dashboard/organization/chart`, { waitUntil: 'networkidle' })
  await page.getByRole('heading', { name: 'Organization Chart' }).waitFor()
  await shoot(page, 'org-chart.png')

  await page.getByLabel('Search the organization chart').fill('Arjun')
  await page.getByText(/including the reporting line/i).waitFor()
  await shoot(page, 'org-chart-search.png')

  await page.goto(`${BASE_URL}/dashboard/employees/emp-3?tab=statutory`, {
    waitUntil: 'networkidle',
  })
  await page.getByRole('heading', { name: 'Statutory IDs' }).waitFor()
  await shoot(page, 'employee-statutory-ids.png')

  await page.getByRole('tab', { name: 'Bank' }).click()
  await page.getByRole('heading', { name: 'Bank Accounts' }).waitFor()
  await shoot(page, 'employee-bank-accounts.png')

  await page.getByRole('cell', { name: 'HDFC Bank' }).waitFor()
  await page
    .getByRole('row', { name: /HDFC Bank/ })
    .getByRole('button', { name: 'Edit' })
    .click()
  await page.getByRole('dialog').waitFor()
  await page.getByText('Enter new account number to change. Leave blank to keep existing.').waitFor()
  await shoot(page, 'employee-bank-edit.png')
  await page.getByRole('button', { name: 'Cancel' }).click()

  await page.getByRole('tab', { name: 'Education' }).click()
  await page.getByRole('heading', { name: 'Education' }).waitFor()
  await shoot(page, 'employee-education.png')

  await page.getByRole('tab', { name: 'Family' }).click()
  await page.getByRole('heading', { name: 'Family' }).waitFor()
  await shoot(page, 'employee-family.png')

  await page.getByRole('tab', { name: 'Lifecycle' }).click()
  await page.getByRole('heading', { name: 'Lifecycle' }).waitFor()
  await shoot(page, 'employee-lifecycle.png')

  await page.getByRole('tab', { name: 'Exit' }).click()
  await page.getByRole('heading', { name: 'Exit Process' }).waitFor()
  await shoot(page, 'employee-exit.png')

  await context.close()
  await browser.close()
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})
