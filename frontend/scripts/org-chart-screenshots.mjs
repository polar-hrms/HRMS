/**
 * Captures the organization chart screens into docs/assets/org-chart/.
 *
 * The UI renders against deterministic mocked API responses so the screenshots
 * show the real components without needing a seeded database. Run with the dev
 * server up:
 *
 *   npm run dev
 *   node scripts/org-chart-screenshots.mjs
 */
import { chromium } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import path from 'node:path'

const OUT_DIR = path.resolve(import.meta.dirname, '../../docs/assets/org-chart')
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
    'ORG_CHART_READ',
    'EMPLOYEE_READ',
    'EMPLOYEE_READ_SELF',
    'EMPLOYEE_READ_TEAM',
  ],
  emailVerified: true,
}

const chart = [
  {
    employeeId: 'emp-1',
    employeeCode: 'ACM-0001',
    fullName: 'Asha Rao',
    designationName: 'Chief Executive Officer',
    departmentName: 'Leadership',
    reportingManagerId: null,
    employmentStatus: 'ACTIVE',
    level: 0,
    childCount: 2,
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
            fullName: 'Arjun Nair',
            designationName: 'Software Engineer',
            departmentName: 'Engineering',
            reportingManagerId: 'emp-2',
            employmentStatus: 'ON_NOTICE',
            level: 2,
            childCount: 0,
            children: [],
          },
          {
            employeeId: 'emp-4',
            employeeCode: 'ACM-0004',
            fullName: 'Lina Fernandes',
            designationName: 'Senior Engineer',
            departmentName: 'Engineering',
            reportingManagerId: 'emp-2',
            employmentStatus: 'ACTIVE',
            level: 2,
            childCount: 0,
            children: [],
          },
        ],
      },
      {
        employeeId: 'emp-5',
        employeeCode: 'ACM-0005',
        fullName: 'Neha Kapoor',
        designationName: 'People & Culture Manager',
        departmentName: 'People & Culture',
        reportingManagerId: 'emp-1',
        employmentStatus: 'ACTIVE',
        level: 1,
        childCount: 2,
        children: [
          {
            employeeId: 'emp-6',
            employeeCode: 'ACM-0006',
            fullName: 'Priya Iyer',
            designationName: 'HR Executive',
            departmentName: 'People & Culture',
            reportingManagerId: 'emp-5',
            employmentStatus: 'ACTIVE',
            level: 2,
            childCount: 0,
            children: [],
          },
          {
            employeeId: 'emp-7',
            employeeCode: 'ACM-0007',
            fullName: 'Karan Mehta',
            designationName: 'Talent Partner',
            departmentName: 'People & Culture',
            reportingManagerId: 'emp-5',
            employmentStatus: 'INACTIVE',
            level: 2,
            childCount: 0,
            children: [],
          },
        ],
      },
    ],
  },
]

const details = {
  'emp-1': {
    employeeId: 'emp-1',
    employeeCode: 'ACM-0001',
    firstName: 'Asha',
    lastName: 'Rao',
    officialEmail: 'asha.rao@acme.example',
    contactNumber: '+91 98450 11111',
    dateOfJoining: '2015-01-12',
    departmentName: 'Leadership',
    designationName: 'Chief Executive Officer',
    reportingManagerName: null,
    workLocationName: 'Hyderabad HQ',
    employmentStatus: 'ACTIVE',
    profilePhotoUrl: null,
  },
  'emp-2': {
    employeeId: 'emp-2',
    employeeCode: 'ACM-0002',
    firstName: 'Ravi',
    lastName: 'Sharma',
    officialEmail: 'ravi.sharma@acme.example',
    contactNumber: '+91 98450 22222',
    dateOfJoining: '2018-03-05',
    departmentName: 'Engineering',
    designationName: 'Engineering Manager',
    reportingManagerName: 'Asha Rao',
    workLocationName: 'Hyderabad HQ',
    employmentStatus: 'ACTIVE',
    profilePhotoUrl: null,
  },
  'emp-3': {
    employeeId: 'emp-3',
    employeeCode: 'ACM-0003',
    firstName: 'Arjun',
    lastName: 'Nair',
    officialEmail: 'arjun.nair@acme.example',
    contactNumber: '+91 98450 33333',
    dateOfJoining: '2022-07-18',
    departmentName: 'Engineering',
    designationName: 'Software Engineer',
    reportingManagerName: 'Ravi Sharma',
    workLocationName: 'Hyderabad HQ',
    employmentStatus: 'ON_NOTICE',
    profilePhotoUrl: null,
  },
  'emp-4': {
    employeeId: 'emp-4',
    employeeCode: 'ACM-0004',
    firstName: 'Lina',
    lastName: 'Fernandes',
    officialEmail: 'lina.fernandes@acme.example',
    contactNumber: '+91 98450 44444',
    dateOfJoining: '2020-09-01',
    departmentName: 'Engineering',
    designationName: 'Senior Engineer',
    reportingManagerName: 'Ravi Sharma',
    workLocationName: 'Hyderabad HQ',
    employmentStatus: 'ACTIVE',
    profilePhotoUrl: null,
  },
  'emp-5': {
    employeeId: 'emp-5',
    employeeCode: 'ACM-0005',
    firstName: 'Neha',
    lastName: 'Kapoor',
    officialEmail: 'neha.kapoor@acme.example',
    contactNumber: '+91 98450 55555',
    dateOfJoining: '2019-02-11',
    departmentName: 'People & Culture',
    designationName: 'People & Culture Manager',
    reportingManagerName: 'Asha Rao',
    workLocationName: 'Hyderabad HQ',
    employmentStatus: 'ACTIVE',
    profilePhotoUrl: null,
  },
  'emp-6': {
    employeeId: 'emp-6',
    employeeCode: 'ACM-0006',
    firstName: 'Priya',
    lastName: 'Iyer',
    officialEmail: 'priya.iyer@acme.example',
    contactNumber: '+91 98450 66666',
    dateOfJoining: '2023-01-09',
    departmentName: 'People & Culture',
    designationName: 'HR Executive',
    reportingManagerName: 'Neha Kapoor',
    workLocationName: 'Hyderabad HQ',
    employmentStatus: 'ACTIVE',
    profilePhotoUrl: null,
  },
  'emp-7': {
    employeeId: 'emp-7',
    employeeCode: 'ACM-0007',
    firstName: 'Karan',
    lastName: 'Mehta',
    officialEmail: 'karan.mehta@acme.example',
    contactNumber: '+91 98450 77777',
    dateOfJoining: '2021-11-22',
    departmentName: 'People & Culture',
    designationName: 'Talent Partner',
    reportingManagerName: 'Neha Kapoor',
    workLocationName: 'Hyderabad HQ',
    employmentStatus: 'INACTIVE',
    profilePhotoUrl: null,
  },
}

function respond(url) {
  const { pathname } = url
  if (pathname.endsWith('/auth/refresh')) return { accessToken: 'mock-token' }
  if (pathname.endsWith('/auth/me')) return user
  if (pathname.endsWith('/auth/logout')) return {}
  if (pathname.endsWith('/org/chart')) return chart
  const employeeMatch = /\/employees\/([^/]+)$/.exec(pathname)
  if (employeeMatch) {
    return details[employeeMatch[1]] ?? {}
  }
  return {}
}

async function shoot(page, name, fullPage = true) {
  await page.waitForTimeout(300)
  await page.screenshot({ path: path.join(OUT_DIR, name), fullPage })
  console.log('captured', name)
}

async function main() {
  await mkdir(OUT_DIR, { recursive: true })
  const browser = await chromium.launch()

  const desktop = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  const page = await desktop.newPage()
  await page.route('**/api/v1/**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(respond(new URL(route.request().url()))),
    })
  })
  await page.goto(`${BASE_URL}/dashboard/organization/chart`, { waitUntil: 'networkidle' })
  await page.getByRole('heading', { name: 'Organization Chart' }).waitFor()
  await page.getByRole('button', { name: 'View details for Ravi Sharma' }).waitFor()
  await shoot(page, 'org-chart-desktop-1440.png')

  await page.getByRole('button', { name: 'View details for Ravi Sharma' }).click()
  const dialog = page.getByRole('dialog', { name: 'Ravi Sharma' })
  await dialog.waitFor()
  await dialog.getByText('ravi.sharma@acme.example').waitFor()
  await shoot(page, 'org-chart-drawer.png')

  const mobile = await browser.newContext({ viewport: { width: 390, height: 844 } })
  const mobilePage = await mobile.newPage()
  await mobilePage.route('**/api/v1/**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(respond(new URL(route.request().url()))),
    })
  })
  await mobilePage.goto(`${BASE_URL}/dashboard/organization/chart`, {
    waitUntil: 'networkidle',
  })
  await mobilePage.getByRole('heading', { name: 'Organization Chart' }).waitFor()
  await mobilePage.getByRole('button', { name: 'View details for Asha Rao' }).waitFor()
  const overflow = await mobilePage.evaluate(
    () => document.documentElement.scrollWidth - window.innerWidth
  )
  console.log('mobile page overflow', overflow)
  await shoot(mobilePage, 'org-chart-mobile-390.png')

  await browser.close()
}

main().catch((error) => {
  console.error(error)
  process.exitCode = 1
})
