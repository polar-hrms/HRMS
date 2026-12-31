/**
 * Captures the Phase 13 screens into docs/assets/phase-13/.
 *
 * The UI renders against deterministic mocked API responses so the screenshots
 * show the real shared components (PageHeader, Card, DataTable, Modal,
 * Combobox, TextField/SelectField/TextAreaField, StatusBadge) without a seeded
 * database. Run with the dev server up:
 *
 *   npm run dev
 *   node scripts/phase13-screenshots.mjs
 */
import { chromium } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import path from 'node:path'

const OUT_DIR = path.resolve(import.meta.dirname, '../../docs/assets/phase-13')
const BASE_URL = process.env.BASE_URL ?? 'http://localhost:15173'
// Optional state pass: SCREENSHOT_STATE=empty|error captures the Overtime list
// in its shared EmptyState/ErrorState presentation after the normal captures.
const SCREENSHOT_STATE = process.env.SCREENSHOT_STATE ?? ''

const user = {
  userId: 'user-tenant',
  tenantId: 'tenant-1',
  tenantSlug: 'acme-corp',
  tenantDisplayName: 'Acme Corp',
  email: 'hr.admin@acme.example',
  fullName: 'Asha Menon',
  roles: ['TENANT_ADMIN'],
  permissions: [
    'ATTENDANCE_READ',
    'ATTENDANCE_WRITE',
    'ATTENDANCE_POLICY_WRITE',
    'EMPLOYEE_READ',
    'EMPLOYEE_READ_SELF',
    'LEAVE_REQUEST_SELF_CREATE',
    'LEAVE_BALANCE_ADJUST',
    'LEAVE_POLICY_READ',
    'LEAVE_POLICY_WRITE',
    'SHIFT_READ',
    'SHIFT_WRITE',
    'SHIFT_ASSIGNMENT_WRITE',
    'SHIFT_SWAP_CREATE',
    'SHIFT_SWAP_REVIEW',
    'SCHEDULER_READ',
  ],
  emailVerified: true,
}

const at = '2026-12-09T09:15:00Z'
const page = (content) => ({
  content,
  page: 0,
  size: 10,
  totalElements: content.length,
  totalPages: 1,
})

const employees = [
  ['emp-1', 'ACM-0001', 'Maya', 'Rao'],
  ['emp-2', 'ACM-0002', 'Ravi', 'Sharma'],
  ['emp-3', 'ACM-0003', 'Lina', 'Fernandes'],
  ['emp-4', 'ACM-0004', 'Arjun', 'Nair'],
  ['emp-5', 'ACM-0005', 'Priya', 'Iyer'],
].map(([employeeId, employeeCode, firstName, lastName]) => ({
  employeeId,
  employeeCode,
  firstName,
  lastName,
  officialEmail: `${firstName.toLowerCase()}.${lastName.toLowerCase()}@acme.example`,
  employmentStatus: 'ACTIVE',
  active: true,
}))

const overtimePolicy = {
  overtimePolicyId: 'otp-1',
  policyName: 'Standard Overtime',
  eligibilityEmploymentTypeIds: null,
  dailyCapMinutes: 180,
  weeklyCapMinutes: 720,
  monthlyCapMinutes: 2880,
  minimumOtMinutes: 30,
  weekdayMultiplier: 1.5,
  weekendMultiplier: 2,
  holidayMultiplier: 3,
  approvalRequired: true,
  effectiveFrom: '2026-04-01',
  active: true,
  createdAt: at,
  updatedAt: at,
}

const overtimeEntries = [
  {
    overtimeEntryId: 'ot-1',
    employeeId: 'emp-3',
    employeeCode: 'ACM-0003',
    employeeName: 'Lina Fernandes',
    attendanceDate: '2026-12-08',
    otMinutes: 95,
    otType: 'WEEKDAY',
    multiplier: 1.5,
    approvalStatus: 'PENDING',
    approvedBy: null,
    approvedAt: null,
    rejectionReason: null,
    calculatedAt: at,
  },
  {
    overtimeEntryId: 'ot-2',
    employeeId: 'emp-4',
    employeeCode: 'ACM-0004',
    employeeName: 'Arjun Nair',
    attendanceDate: '2026-12-06',
    otMinutes: 240,
    otType: 'WEEKEND',
    multiplier: 2,
    approvalStatus: 'APPROVED',
    approvedBy: 'Asha Menon',
    approvedAt: at,
    rejectionReason: null,
    calculatedAt: at,
  },
  {
    overtimeEntryId: 'ot-3',
    employeeId: 'emp-5',
    employeeCode: 'ACM-0005',
    employeeName: 'Priya Iyer',
    attendanceDate: '2026-12-05',
    otMinutes: 45,
    otType: 'WEEKDAY',
    multiplier: 1.5,
    approvalStatus: 'REJECTED',
    approvedBy: 'Asha Menon',
    approvedAt: at,
    rejectionReason: 'Not pre-approved by the reporting manager.',
    calculatedAt: at,
  },
]

const missingPunches = [
  {
    missingPunchId: 'mp-1',
    employeeId: 'emp-2',
    employeeCode: 'ACM-0002',
    employeeName: 'Ravi Sharma',
    attendanceDate: '2026-12-08',
    expectedCheckInAt: '2026-12-08T09:00:00Z',
    expectedCheckOutAt: '2026-12-08T18:00:00Z',
    actualCheckInAt: '2026-12-08T09:04:00Z',
    actualCheckOutAt: null,
    gapInMinutes: null,
    gapOutMinutes: 536,
    punchStatus: 'AUTO_DETECTED',
    detectedAt: at,
    regularizationRequestId: null,
    resolvedBy: null,
    resolvedAt: null,
  },
  {
    missingPunchId: 'mp-2',
    employeeId: 'emp-4',
    employeeCode: 'ACM-0004',
    employeeName: 'Arjun Nair',
    attendanceDate: '2026-12-07',
    expectedCheckInAt: '2026-12-07T09:00:00Z',
    expectedCheckOutAt: '2026-12-07T18:00:00Z',
    actualCheckInAt: null,
    actualCheckOutAt: '2026-12-07T18:12:00Z',
    gapInMinutes: 540,
    gapOutMinutes: null,
    punchStatus: 'AUTO_DETECTED',
    detectedAt: at,
    regularizationRequestId: null,
    resolvedBy: null,
    resolvedAt: null,
  },
  {
    missingPunchId: 'mp-3',
    employeeId: 'emp-5',
    employeeCode: 'ACM-0005',
    employeeName: 'Priya Iyer',
    attendanceDate: '2026-12-04',
    expectedCheckInAt: '2026-12-04T09:00:00Z',
    expectedCheckOutAt: '2026-12-04T18:00:00Z',
    actualCheckInAt: '2026-12-04T09:01:00Z',
    actualCheckOutAt: '2026-12-04T18:02:00Z',
    gapInMinutes: null,
    gapOutMinutes: null,
    punchStatus: 'REGULARIZED',
    detectedAt: at,
    regularizationRequestId: 'reg-1',
    resolvedBy: 'Asha Menon',
    resolvedAt: at,
  },
]

const leaveTypes = [
  {
    leaveTypeId: 'lt-annual',
    leaveTypeCode: 'EL',
    leaveTypeName: 'Earned Leave',
    active: true,
  },
  {
    leaveTypeId: 'lt-maternity',
    leaveTypeCode: 'ML',
    leaveTypeName: 'Maternity Leave',
    active: true,
  },
  {
    leaveTypeId: 'lt-paternity',
    leaveTypeCode: 'PL',
    leaveTypeName: 'Paternity Leave',
    active: true,
  },
]

const workflow = {
  workflowId: 'wf-1',
  leavePolicyId: 'policy-1',
  workflowTemplateId: 'tpl-1',
  workflowTemplateCode: 'LEAVE_MULTI_STAGE',
  version: 3,
  stages: [
    {
      stageId: 'stage-1',
      stageOrder: 1,
      stageName: 'Reporting manager',
      approverType: 'MANAGER',
      approverConfig: {},
      isMandatory: true,
      escalationHours: 48,
      autoApproveOnEscalation: false,
    },
    {
      stageId: 'stage-2',
      stageOrder: 2,
      stageName: 'Department head',
      approverType: 'DESIGNATION',
      approverConfig: {},
      isMandatory: true,
      escalationHours: 72,
      autoApproveOnEscalation: false,
    },
    {
      stageId: 'stage-3',
      stageOrder: 2,
      stageName: 'HR business partner',
      approverType: 'HR',
      approverConfig: {},
      isMandatory: false,
      escalationHours: 72,
      autoApproveOnEscalation: true,
    },
    {
      stageId: 'stage-4',
      stageOrder: 3,
      stageName: 'People operations',
      approverType: 'USER_GROUP',
      approverConfig: {},
      isMandatory: true,
      escalationHours: null,
      autoApproveOnEscalation: false,
    },
  ],
}

const encashmentPolicies = [
  {
    encashmentPolicyId: 'ep-1',
    leaveTypeId: 'lt-annual',
    leaveTypeCode: 'EL',
    leaveTypeName: 'Earned Leave',
    maxEncashmentPercent: 50,
    eligibilityMonths: 12,
    encashmentRate: 'BASIC',
    customRateAmount: null,
    financialYearApplicability: '2026-27',
    active: true,
  },
  {
    encashmentPolicyId: 'ep-2',
    leaveTypeId: 'lt-maternity',
    leaveTypeCode: 'ML',
    leaveTypeName: 'Maternity Leave',
    maxEncashmentPercent: 25,
    eligibilityMonths: 24,
    encashmentRate: 'GROSS',
    customRateAmount: null,
    financialYearApplicability: '2026-27',
    active: false,
  },
]

const encashmentRequests = [
  {
    encashmentRequestId: 'er-1',
    employeeId: 'emp-3',
    employeeCode: 'ACM-0003',
    employeeName: 'Lina Fernandes',
    leaveTypeId: 'lt-annual',
    leaveTypeCode: 'EL',
    leaveTypeName: 'Earned Leave',
    balanceYear: 2026,
    daysRequested: 5,
    encashmentValue: 42500,
    status: 'PENDING',
    requestedAt: at,
    approvedBy: null,
    approvedAt: null,
    reviewRemarks: null,
  },
  {
    encashmentRequestId: 'er-2',
    employeeId: 'emp-4',
    employeeCode: 'ACM-0004',
    employeeName: 'Arjun Nair',
    leaveTypeId: 'lt-annual',
    leaveTypeCode: 'EL',
    leaveTypeName: 'Earned Leave',
    balanceYear: 2026,
    daysRequested: 3,
    encashmentValue: 25500,
    status: 'APPROVED',
    requestedAt: at,
    approvedBy: 'Asha Menon',
    approvedAt: at,
    reviewRemarks: 'Approved in the December cycle.',
  },
]

const statutoryPolicy = {
  statutoryPolicyId: 'sp-1',
  leaveTypeId: 'lt-maternity',
  leaveTypeCode: 'ML',
  leaveTypeName: 'Maternity Leave',
  maxWeeks: 26,
  eligibilityMonths: 12,
  salaryPercent: 100,
  requiresMedicalCertificate: true,
  preDeliveryWeeks: 8,
  postDeliveryWeeks: 18,
  active: true,
}

const shifts = [
  {
    shiftId: 'shift-early',
    shiftCode: 'EARLY',
    shiftName: 'Early shift',
    startTime: '06:00:00',
    endTime: '14:00:00',
    isOvernight: false,
    breakDurationMinutes: 30,
    gracePeriodMinutes: 10,
    workingDays: [1, 2, 3, 4, 5],
    workingDaysSummary: 'Mon–Fri',
    weeklyOffSummary: 'Sat–Sun',
    applicableWorkLocationId: null,
    applicableWorkLocationName: null,
    description: null,
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    shiftId: 'shift-late',
    shiftCode: 'LATE',
    shiftName: 'Late shift',
    startTime: '14:00:00',
    endTime: '22:00:00',
    isOvernight: false,
    breakDurationMinutes: 30,
    gracePeriodMinutes: 10,
    workingDays: [1, 2, 3, 4, 5],
    workingDaysSummary: 'Mon–Fri',
    weeklyOffSummary: 'Sat–Sun',
    applicableWorkLocationId: null,
    applicableWorkLocationName: null,
    description: null,
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    shiftId: 'shift-night',
    shiftCode: 'NIGHT',
    shiftName: 'Night shift',
    startTime: '22:00:00',
    endTime: '06:00:00',
    isOvernight: true,
    breakDurationMinutes: 30,
    gracePeriodMinutes: 10,
    workingDays: [1, 2, 3, 4, 5],
    workingDaysSummary: 'Mon–Fri',
    weeklyOffSummary: 'Sat–Sun',
    applicableWorkLocationId: null,
    applicableWorkLocationName: null,
    description: null,
    active: true,
    createdAt: at,
    updatedAt: at,
  },
]

const rotations = [
  {
    rotationPatternId: 'rot-1',
    patternCode: '2E2L',
    patternName: 'Two early, two late',
    cycleDays: 4,
    shiftSequence: [
      { shiftId: 'shift-early', shiftCode: 'EARLY', shiftName: 'Early shift', daysCount: 2 },
      { shiftId: 'shift-late', shiftCode: 'LATE', shiftName: 'Late shift', daysCount: 2 },
    ],
    description: 'Balanced coverage across the support window.',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
  {
    rotationPatternId: 'rot-2',
    patternCode: 'E2L2N2',
    patternName: 'Follow-the-sun coverage',
    cycleDays: 6,
    shiftSequence: [
      { shiftId: 'shift-early', shiftCode: 'EARLY', shiftName: 'Early shift', daysCount: 2 },
      { shiftId: 'shift-late', shiftCode: 'LATE', shiftName: 'Late shift', daysCount: 2 },
      { shiftId: 'shift-night', shiftCode: 'NIGHT', shiftName: 'Night shift', daysCount: 2 },
    ],
    description: 'Covers the global support window.',
    active: true,
    createdAt: at,
    updatedAt: at,
  },
]

const swaps = [
  {
    swapRequestId: 'swap-1',
    requesterId: 'emp-2',
    requesterCode: 'ACM-0002',
    requesterName: 'Ravi Sharma',
    targetEmployeeId: 'emp-3',
    targetCode: 'ACM-0003',
    targetName: 'Lina Fernandes',
    requesterAssignmentId: 'sa-1',
    targetAssignmentId: 'sa-2',
    swapDate: '2026-12-12',
    reason: 'Family commitment on Saturday; Lina agreed to cover the early shift.',
    status: 'PENDING',
    requestedAt: at,
    reviewedBy: null,
    reviewedAt: null,
    reviewRemarks: null,
  },
  {
    swapRequestId: 'swap-2',
    requesterId: 'emp-4',
    requesterCode: 'ACM-0004',
    requesterName: 'Arjun Nair',
    targetEmployeeId: 'emp-5',
    targetCode: 'ACM-0005',
    targetName: 'Priya Iyer',
    requesterAssignmentId: 'sa-3',
    targetAssignmentId: 'sa-4',
    swapDate: '2026-12-05',
    reason: 'Medical appointment in the morning.',
    status: 'APPROVED',
    requestedAt: at,
    reviewedBy: 'Asha Menon',
    reviewedAt: at,
    reviewRemarks: 'Approved; both shifts covered.',
  },
]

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

  if (pathname.endsWith('/attendance/policies/overtime')) return overtimePolicy
  if (pathname.endsWith('/attendance/overtime')) {
    return SCREENSHOT_STATE === 'empty' ? [] : overtimeEntries
  }
  if (pathname.endsWith('/attendance/missing-punches')) return missingPunches

  if (pathname.endsWith('/leave/policies/policy-1/workflow')) return workflow
  if (pathname.endsWith('/leave/encashment/policies')) return encashmentPolicies
  if (pathname.endsWith('/leave/encashment')) return encashmentRequests
  if (pathname.endsWith('/leave/policies/maternity-paternity')) {
    return statutoryPolicy
  }
  if (pathname.endsWith('/leave/types')) return leaveTypes

  if (pathname.endsWith('/shifts/rotation-patterns')) return rotations
  if (pathname.endsWith('/shifts/swap')) return swaps
  if (pathname.endsWith('/shifts')) return page(shifts)

  if (pathname.endsWith('/employees')) return page(employees)

  return {}
}

async function shoot(page, name) {
  await page.waitForTimeout(300)
  await page.screenshot({ path: path.join(OUT_DIR, name), fullPage: true })
  console.log('captured', name)
}

async function goto(page, pathname, heading) {
  await page.goto(`${BASE_URL}${pathname}`, { waitUntil: 'networkidle' })
  await page.getByRole('heading', { name: heading, exact: true }).waitFor()
}

async function main() {
  await mkdir(OUT_DIR, { recursive: true })
  const browser = await chromium.launch()
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  const page = await context.newPage()
  await page.route('**/api/v1/**', async (route) => {
    const url = new URL(route.request().url())
    if (
      SCREENSHOT_STATE === 'error' &&
      url.pathname.endsWith('/attendance/overtime')
    ) {
      await route.fulfill({
        status: 500,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 'INTERNAL_ERROR',
          message: 'Unable to load overtime entries.',
          correlationId: 'req-phase13-demo',
        }),
      })
      return
    }
    await json(route, respond(url))
  })

  await goto(page, '/dashboard/attendance/overtime', 'Overtime')

  if (SCREENSHOT_STATE) {
    await page.waitForTimeout(500)
    await shoot(page, `overtime-${SCREENSHOT_STATE}.png`)
    await context.close()
    await browser.close()
    return
  }

  await shoot(page, 'overtime.png')

  await page.getByRole('row', { name: /Lina Fernandes/ }).getByRole('button', { name: 'Reject' }).click()
  await page.getByRole('dialog').waitFor()
  await page.getByLabel('Reason').fill('Not pre-approved by the reporting manager.')
  await shoot(page, 'overtime-reject-modal.png')
  await page.getByRole('dialog').getByRole('button', { name: 'Cancel' }).click()

  await goto(page, '/dashboard/attendance/missing-punches', 'Missing punches')
  await shoot(page, 'missing-punches.png')

  await page.getByRole('row', { name: /Ravi Sharma/ }).getByRole('button', { name: 'Regularize' }).click()
  await page.getByRole('dialog').waitFor()
  await page.getByLabel('Reason').fill('Forgot to punch out after the support handover.')
  await shoot(page, 'missing-punches-regularize-modal.png')
  await page.getByRole('dialog').getByRole('button', { name: 'Cancel' }).click()

  await goto(page, '/dashboard/leave/policies/policy-1/workflow', 'Leave approval workflow')
  await shoot(page, 'leave-workflow.png')

  await goto(page, '/dashboard/leave/encashment', 'Leave encashment')
  await shoot(page, 'leave-encashment.png')

  await page.getByRole('button', { name: 'Add policy' }).click()
  await page.getByRole('dialog').waitFor()
  await shoot(page, 'leave-encashment-policy-modal.png')
  await page.getByRole('dialog').getByRole('button', { name: 'Cancel' }).click()

  await page.getByRole('button', { name: 'Request encashment' }).click()
  await page.getByRole('dialog').waitFor()
  await shoot(page, 'leave-encashment-request-modal.png')
  await page.getByRole('dialog').getByRole('button', { name: 'Cancel' }).click()

  await goto(page, '/dashboard/leave/policies/maternity', 'Maternity & paternity policy')
  await shoot(page, 'statutory-leave.png')

  await goto(page, '/dashboard/shifts/rotation-patterns', 'Shift rotations')
  await shoot(page, 'rotation-patterns.png')

  await page.getByRole('button', { name: 'Edit' }).first().click()
  await page.getByRole('dialog').waitFor()
  await shoot(page, 'rotation-pattern-modal.png')
  await page.getByRole('dialog').getByRole('button', { name: 'Cancel' }).click()

  await goto(page, '/dashboard/shifts/swap', 'Shift swaps')
  await shoot(page, 'shift-swaps.png')

  await page.getByRole('button', { name: 'Request swap' }).click()
  await page.getByRole('dialog').waitFor()
  await shoot(page, 'shift-swap-request-modal.png')
  await page.getByRole('dialog').getByRole('button', { name: 'Cancel' }).click()

  await context.close()
  await browser.close()
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})
