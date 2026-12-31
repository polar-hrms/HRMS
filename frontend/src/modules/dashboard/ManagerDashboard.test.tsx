import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ManagerDashboard } from './ManagerDashboard'
import { api } from '../../services/api'
import type { ManagerDashboard as ManagerDashboardData } from './types'
import type { EmployeeDetail, EmployeeSummary } from '../../types/employee'

const authState = vi.hoisted(() => ({
  permissions: [] as string[],
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'manager-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      tenantDisplayName: 'Acme Pvt Ltd',
      email: 'manager@example.com',
      fullName: 'Mona Manager',
      roles: ['MANAGER'],
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const dashboard: ManagerDashboardData = {
  today: '2030-01-15',
  team: { teamSize: 5, directReports: 3 },
  teamAttendanceToday: {
    date: '2030-01-15',
    present: 2,
    workFromHome: 1,
    halfDays: 1,
    absent: 1,
    onLeave: 1,
    weeklyOff: 0,
    holiday: 0,
    notMarked: 1,
  },
  pendingTeamApprovals: { leaveRequests: 2, regularizations: 1 },
  teamLeaveCalendar: [
    {
      employeeId: 'employee-1',
      employeeCode: 'EMP-001',
      employeeName: 'Dana One',
      leaveTypeCode: 'CL',
      leaveTypeName: 'Casual Leave',
      startDate: '2030-01-16',
      endDate: '2030-01-17',
      halfDay: false,
    },
  ],
}

const withoutAttendance: ManagerDashboardData = {
  ...dashboard,
  today: '2031-06-30',
  teamAttendanceToday: null,
  teamLeaveCalendar: [
    {
      employeeId: 'employee-1',
      employeeCode: 'EMP-001',
      employeeName: 'Dana One',
      leaveTypeCode: 'CL',
      leaveTypeName: 'Casual Leave',
      startDate: '2031-07-01',
      endDate: '2031-07-02',
      halfDay: false,
    },
  ],
}

const emptyTeam: ManagerDashboardData = {
  today: '2030-02-01',
  team: { teamSize: 0, directReports: 0 },
  teamAttendanceToday: {
    date: '2030-02-01',
    present: 0,
    workFromHome: 0,
    halfDays: 0,
    absent: 0,
    onLeave: 0,
    weeklyOff: 0,
    holiday: 0,
    notMarked: 0,
  },
  pendingTeamApprovals: { leaveRequests: 0, regularizations: 0 },
  teamLeaveCalendar: [],
}

const managerProfile = {
  employeeId: 'manager-emp-1',
  employeeCode: 'EMP-000',
  firstName: 'Mona',
  middleName: null,
  lastName: 'Manager',
  officialEmail: 'manager@example.com',
  dateOfJoining: '2020-01-01',
  departmentId: 'dept-1',
  departmentName: 'Engineering',
  designationId: 'des-1',
  designationName: 'Engineering Manager',
  workLocationId: null,
  workLocationName: null,
  branchId: null,
  branchName: null,
  reportingManagerId: null,
  reportingManagerName: null,
  employmentStatus: 'ACTIVE',
  profilePhotoUrl: null,
  active: true,
  createdAt: '2020-01-01T00:00:00Z',
  updatedAt: '2020-01-01T00:00:00Z',
  tenantUserId: null,
  provisioned: true,
  dateOfBirth: null,
  gender: null,
  genderId: null,
  genderCode: null,
  genderName: null,
  maritalStatusId: null,
  maritalStatusCode: null,
  maritalStatusName: null,
  personalEmail: null,
  contactNumber: null,
  employmentTypeId: null,
  employmentTypeName: null,
  qualification: null,
  workExperienceYears: null,
} as EmployeeDetail

const directReports: EmployeeSummary[] = [
  {
    employeeId: 'employee-1',
    employeeCode: 'EMP-001',
    firstName: 'Dana',
    middleName: null,
    lastName: 'One',
    officialEmail: 'dana@example.com',
    dateOfJoining: '2024-01-01',
    departmentId: 'dept-1',
    departmentName: 'Engineering',
    designationId: 'des-2',
    designationName: 'Software Engineer',
    workLocationId: null,
    workLocationName: null,
    branchId: null,
    branchName: null,
    reportingManagerId: 'manager-emp-1',
    reportingManagerName: 'Mona Manager',
    employmentStatus: 'ACTIVE',
    profilePhotoUrl: null,
    active: true,
    createdAt: '2024-01-01T00:00:00Z',
    updatedAt: '2024-01-01T00:00:00Z',
  },
]

interface MockOptions {
  dashboardData?: ManagerDashboardData
  throwDashboard?: unknown
}

function mockApi({ dashboardData = dashboard, throwDashboard }: MockOptions = {}) {
  vi.mocked(api.get).mockImplementation((url: string) => {
    if (url === '/dashboard/manager') {
      if (throwDashboard) {
        return Promise.reject(throwDashboard)
      }
      return Promise.resolve({ data: dashboardData } as AxiosResponse)
    }
    if (url === '/employees/me') {
      return Promise.resolve({ data: managerProfile } as AxiosResponse)
    }
    if (url === '/employees/me/team') {
      return Promise.resolve({
        data: dashboardData.team && dashboardData.team.teamSize === 0 ? [] : directReports,
      } as AxiosResponse)
    }
    if (url === '/attendance') {
      return Promise.resolve({
        data: {
          content: [
            {
              attendanceId: 'att-1',
              employeeId: 'employee-1',
              employeeCode: 'EMP-001',
              employeeName: 'Dana One',
              attendanceDate: dashboardData.today,
              status: 'PRESENT',
            },
          ],
          page: 0,
          size: 100,
          totalElements: 1,
          totalPages: 1,
        },
      } as AxiosResponse)
    }
    return Promise.reject(new Error(`Unexpected GET ${url}`))
  })
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
    },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ManagerDashboard />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('ManagerDashboard', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = [
      'LEAVE_REQUEST_APPROVE',
      'ATTENDANCE_REGULARIZATION_REVIEW',
      'EMPLOYEE_READ_TEAM',
      'EMPLOYEE_READ_SELF',
      'ATTENDANCE_TEAM_READ',
    ]
  })

  it('renders the welcome line, workforce KPIs and the team attendance distribution', async () => {
    mockApi()
    renderPage()

    expect(await screen.findByText('Team attendance')).toBeInTheDocument()
    expect(await screen.findByText('Engineering')).toBeInTheDocument()
    expect(screen.getByText('Department Manager')).toBeInTheDocument()
    for (const label of [
      'Present',
      'Work from home (included in Present)',
      'Half day',
      'Absent',
      'On leave',
      'Weekly off',
      'Holiday',
      'Not marked',
    ]) {
      expect(screen.getAllByText(label).length).toBeGreaterThan(0)
    }
    expect(screen.getByText('5 of 6 accounted for · 1 not marked yet')).toBeInTheDocument()
    expect(screen.getByText('Team members')).toBeInTheDocument()
    expect(screen.getByText('Present today')).toBeInTheDocument()
    expect(screen.getByText('On leave today')).toBeInTheDocument()
    expect(screen.getByText('Pending actions')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Review team leave' })).toHaveAttribute(
      'href',
      '/dashboard/leave/approvals'
    )
    expect(screen.getByRole('link', { name: 'Review regularizations' })).toHaveAttribute(
      'href',
      '/dashboard/attendance/regularization/review'
    )
  })

  it('shows direct reports with designation and today status in My team', async () => {
    mockApi()
    renderPage()

    expect(await screen.findByText('My team')).toBeInTheDocument()
    expect(await screen.findByText('Dana One')).toBeInTheDocument()
    expect(screen.getByText('Software Engineer')).toBeInTheDocument()
    expect(await screen.findAllByText('Present')).not.toHaveLength(0)
    expect(screen.getByRole('link', { name: 'View all team members' })).toHaveAttribute(
      'href',
      '/dashboard/my-team'
    )
  })

  it('builds the availability calendar from the tenant date when attendance is not permitted', async () => {
    authState.permissions = [
      'LEAVE_REQUEST_APPROVE',
      'ATTENDANCE_REGULARIZATION_REVIEW',
      'EMPLOYEE_READ_TEAM',
    ]
    mockApi({ dashboardData: withoutAttendance })
    renderPage()

    expect(
      await screen.findByText('Team availability · next 14 days')
    ).toBeInTheDocument()
    // The tenant date is 30 June 2031; the grid must start there, not at the
    // browser's date captured at module load.
    expect(screen.getByText('30 Jun')).toBeInTheDocument()
    expect(screen.getByText('01 Jul')).toBeInTheDocument()
    expect(screen.getByText('30 Jun 2031')).toBeInTheDocument()
  })

  it('does not render approval links without approval permissions', async () => {
    authState.permissions = []
    mockApi()
    renderPage()

    await screen.findByText('Leave approvals')
    expect(screen.getByText('Attendance regularizations')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Review team leave' })).toBeNull()
    expect(screen.queryByRole('link', { name: 'Review regularizations' })).toBeNull()
  })

  it('renders empty states for an empty team and no leave', async () => {
    mockApi({ dashboardData: emptyTeam })
    renderPage()

    expect(await screen.findByText('No attendance data for today.')).toBeInTheDocument()
    expect(await screen.findByText('No team members found.')).toBeInTheDocument()
    expect(
      screen.getByText('No approved team leave in the next 14 days.')
    ).toBeInTheDocument()
    expect(screen.getByText('No pending leave requests')).toBeInTheDocument()
  })

  it('offers the linking panel on the documented 404 canLink response', async () => {
    mockApi({
      throwDashboard: {
        isAxiosError: true,
        response: { status: 404, data: { canLink: false, correlationId: 'ref-1' } },
      },
    })
    renderPage()

    expect(
      await screen.findByText('No employee profile linked yet')
    ).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Retry/ })).toBeNull()
  })

  it('renders access denied for 403', async () => {
    mockApi({
      throwDashboard: {
        isAxiosError: true,
        response: { status: 403, data: { code: 'FORBIDDEN' } },
      },
    })
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
  })
})
