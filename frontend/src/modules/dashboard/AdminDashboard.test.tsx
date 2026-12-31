import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AdminDashboard } from './AdminDashboard'
import { api } from '../../services/api'
import type { AdminDashboard as AdminDashboardData } from './types'

const authState = vi.hoisted(() => ({
  permissions: [
    'EMPLOYEE_READ',
    'EMPLOYEE_WRITE',
    'ATTENDANCE_READ',
    'LEAVE_REQUEST_READ',
    'LEAVE_REQUEST_APPROVE',
    'LEAVE_REQUEST_SELF_READ',
    'ATTENDANCE_REGULARIZATION_REVIEW',
    'AUDIT_LOG_READ',
    'ORG_DEPARTMENT_READ',
    'ORG_PROFILE_READ',
  ] as string[],
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      tenantDisplayName: 'Acme Pvt Ltd',
      email: 'hr@example.com',
      fullName: 'Hana Hr',
      roles: ['HR_ADMIN'],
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

const fullDashboard: AdminDashboardData = {
  today: '2026-12-06',
  timezone: 'Asia/Kolkata',
  employees: {
    totalEmployees: 8,
    activeEmployees: 6,
    inactiveEmployees: 1,
    onNoticeEmployees: 1,
    terminatedEmployees: 0,
  },
  setupProgress: {
    employees: 8,
    departments: 2,
    designations: 3,
    workLocations: 1,
    leaveTypes: 2,
    shifts: 1,
  },
  newJoinersThisMonth: 2,
  employeeTrend: [
    { month: '2026-10-01', totalEmployees: 6, activeEmployees: 5 },
    { month: '2026-11-01', totalEmployees: 7, activeEmployees: 6 },
    { month: '2026-12-01', totalEmployees: 8, activeEmployees: 6 },
  ],
  departmentOverview: [
    { departmentId: 'dept-1', departmentName: 'Engineering', employeeCount: 5 },
    { departmentId: 'dept-2', departmentName: 'Human Resources', employeeCount: 3 },
  ],
  attendanceToday: {
    date: '2026-12-06',
    present: 2,
    workFromHome: 1,
    halfDays: 1,
    absent: 1,
    onLeave: 0,
    weeklyOff: 1,
    holiday: 1,
    notMarked: 2,
  },
  attendanceTrend: [
    { date: '2026-12-05', present: 3, absent: 0, onLeave: 1, notMarked: 4 },
    { date: '2026-12-06', present: 2, absent: 1, onLeave: 0, notMarked: 2 },
  ],
  leave: {
    pendingApprovals: 3,
    approvedThisMonth: 4,
    employeesOnLeaveToday: 1,
  },
  leaveByType: [
    {
      leaveTypeId: 'type-1',
      leaveTypeCode: 'CL',
      leaveTypeName: 'Casual Leave',
      requests: 4,
      days: 6,
    },
  ],
  upcomingLeaves: [
    {
      leaveRequestId: 'request-2',
      employeeId: 'emp-1',
      employeeName: 'Sneha Patel',
      leaveTypeName: 'Casual Leave',
      startDate: '2026-12-08',
      endDate: '2026-12-09',
      status: 'APPROVED',
    },
  ],
  upcomingHolidays: [
    {
      holidayDate: '2026-12-09',
      holidayName: 'Dashboard Day',
      applicableWorkLocationId: null,
      applicableWorkLocationName: null,
    },
  ],
  pendingRegularizations: 2,
  pendingOvertime: 1,
  openMissingPunches: 2,
  probationDue: 0,
  openExits: 1,
  recentActivity: [
    {
      eventType: 'LEAVE_APPROVED',
      occurredAt: '2026-12-06T09:00:00Z',
      actorUserId: 'user-1',
      actorName: 'Hana Hr',
      summary: 'Leave approved',
      referenceId: 'request-1',
      referenceType: 'LEAVE_REQUEST',
    },
  ],
}

const emptyDashboard: AdminDashboardData = {
  ...fullDashboard,
  newJoinersThisMonth: 0,
  employeeTrend: [],
  departmentOverview: [],
  employees: {
    totalEmployees: 0,
    activeEmployees: 0,
    inactiveEmployees: 0,
    onNoticeEmployees: 0,
    terminatedEmployees: 0,
  },
  setupProgress: {
    employees: 0,
    departments: 0,
    designations: 0,
    workLocations: 0,
    leaveTypes: 0,
    shifts: 0,
  },
  attendanceToday: {
    date: '2026-12-06',
    present: 0,
    workFromHome: 0,
    halfDays: 0,
    absent: 0,
    onLeave: 0,
    weeklyOff: 0,
    holiday: 0,
    notMarked: 0,
  },
  attendanceTrend: [],
  leave: {
    pendingApprovals: 0,
    approvedThisMonth: 0,
    employeesOnLeaveToday: 0,
  },
  leaveByType: [],
  upcomingLeaves: [],
  upcomingHolidays: [],
  pendingRegularizations: 0,
  pendingOvertime: null,
  openMissingPunches: null,
  probationDue: null,
  openExits: null,
  recentActivity: [],
}

const restrictedDashboard: AdminDashboardData = {
  ...fullDashboard,
  employees: null,
  setupProgress: null,
  newJoinersThisMonth: null,
  employeeTrend: null,
  departmentOverview: null,
  leave: null,
  leaveByType: null,
  upcomingLeaves: null,
  attendanceToday: null,
  attendanceTrend: null,
  upcomingHolidays: null,
  pendingRegularizations: null,
  pendingOvertime: null,
  openMissingPunches: null,
  probationDue: null,
  openExits: null,
  recentActivity: null,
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
        <AdminDashboard />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('AdminDashboard', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    window.localStorage.clear()
    authState.permissions = [
      'EMPLOYEE_READ',
      'EMPLOYEE_WRITE',
      'ATTENDANCE_READ',
      'LEAVE_REQUEST_READ',
      'LEAVE_REQUEST_APPROVE',
      'LEAVE_REQUEST_SELF_READ',
      'ATTENDANCE_REGULARIZATION_REVIEW',
      'AUDIT_LOG_READ',
      'ORG_DEPARTMENT_READ',
      'ORG_PROFILE_READ',
    ]
  })

  it('renders all nine attendance counts and reconciles them to headcount', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    renderPage()

    const heading = await screen.findByText('Attendance Today')
    const card = heading.closest('.rounded-xl') as HTMLElement
    expect(card).not.toBeNull()
    for (const label of [
      'Present',
      'Work from Home',
      'Half Day',
      'Absent',
      'On Leave',
      'Weekly Off',
      'Holiday',
      'Not Marked',
    ]) {
      expect(within(card).getByText(label)).toBeInTheDocument()
    }
    expect(within(card).getByText('includes 1 WFH')).toBeInTheDocument()
    expect(within(card).getByText('subset of present')).toBeInTheDocument()
    expect(within(card).getByText('6 of 8 Accounted')).toBeInTheDocument()
    expect(within(card).getByText('2 not marked')).toBeInTheDocument()
  })

  it('renders the seven-day trend and leave-by-type charts', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    renderPage()

    expect(
      await screen.findByText('Attendance Trend – Last 7 Days')
    ).toBeInTheDocument()
    expect(screen.getByText('Leave by Type – This Month')).toBeInTheDocument()
    expect(screen.getByText('6 (100.0%)')).toBeInTheDocument()
    expect(screen.getAllByText('Casual Leave').length).toBeGreaterThan(0)
    expect(screen.getByText('4 requests')).toBeInTheDocument()
  })

  it('shows meaningful chart empty states', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: emptyDashboard } as AxiosResponse)
    renderPage()

    expect(
      await screen.findByText('No attendance recorded in the last seven days.')
    ).toBeInTheDocument()
    expect(screen.getByText('No approved leave this month.')).toBeInTheDocument()
  })

  it('shows the four-step setup checklist for a new tenant', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: emptyDashboard } as AxiosResponse)
    renderPage()

    expect(await screen.findByText('Set up your workspace')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Add your first employees/ })).toHaveAttribute(
      'href',
      '/dashboard/employees/new'
    )
    expect(screen.getByRole('link', { name: /Create departments/ })).toHaveAttribute(
      'href',
      '/dashboard/organization/departments'
    )
    expect(screen.getByRole('link', { name: /Configure leave types/ })).toHaveAttribute(
      'href',
      '/dashboard/leave/types'
    )
    expect(screen.getByRole('link', { name: /Create a shift/ })).toHaveAttribute(
      'href',
      '/dashboard/shifts/new'
    )
  })

  it('shows freshness and a working refresh control', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    renderPage()

    expect(await screen.findByText(/As of /)).toBeInTheDocument()
    const refresh = screen.getByRole('button', { name: 'Refresh' })
    refresh.click()
    expect(api.get).toHaveBeenCalledTimes(2)
  })

  it('turns recent activity into a linked, human sentence', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    renderPage()

        expect(await screen.findByText('Hana Hr approved a leave request')).toBeInTheDocument()
    // Tenant timezone (Asia/Kolkata) and DD-MM-YYYY, 12-hour AM/PM format.
    expect(screen.getByText(/06-12-2026, 02:30 PM/)).toBeInTheDocument()
    const activity = screen.getByText('Hana Hr approved a leave request').closest('li')
    expect(activity).not.toBeNull()
    expect(within(activity as HTMLElement).getByRole('link', { name: 'View record' }))
      .toHaveAttribute('href', '/dashboard/leave/approvals')
    expect(screen.getByRole('link', { name: 'View all activity' })).toHaveAttribute(
      'href',
      '/dashboard/audit-log'
    )
  })

  it('uses the full shell width instead of a capped column', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    const { container } = renderPage()

    await screen.findByText('Total employees')
    expect(container.querySelector('[class*="max-w-6xl"]')).toBeNull()
    expect(container.querySelector('[class*="max-w-5xl"]')).toBeNull()
  })

  it('shows a retry card on a generic error', async () => {
    vi.mocked(api.get).mockRejectedValue(new Error('network'))
    renderPage()

    expect(await screen.findByText('network')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Retry/ })).toBeInTheDocument()
  })

  it('shows loading skeletons while the dashboard request is pending', () => {
    vi.mocked(api.get).mockReturnValue(new Promise<AxiosResponse>(() => {}))
    renderPage()

    expect(screen.getByRole('status')).toHaveAttribute('aria-busy', 'true')
    expect(screen.getByText(/Loading the dashboard/)).toBeInTheDocument()
  })

  it('renders the five workforce KPI cards from real payload values', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    renderPage()

    const totalCard = (await screen.findByText('Total employees')).closest('a') as HTMLElement
    expect(within(totalCard).getByText('8')).toBeInTheDocument()
    expect(totalCard).toHaveAttribute('href', '/dashboard/employees')

    const activeCard = screen.getByText('Active employees').closest('a') as HTMLElement
    expect(within(activeCard).getByText('6')).toBeInTheDocument()

    const leaveCard = screen.getByText('On leave today').closest('a') as HTMLElement
    expect(within(leaveCard).getByText('1')).toBeInTheDocument()

    const approvalsCard = screen.getByText('Pending requests').closest('a') as HTMLElement
    expect(within(approvalsCard).getByText('5')).toBeInTheDocument()
    expect(within(approvalsCard).getByText('3 leave · 2 regularization')).toBeInTheDocument()

    const joinersCard = screen.getByText('New joiners this month').closest('a') as HTMLElement
    expect(within(joinersCard).getByText('2')).toBeInTheDocument()
  })

  it('renders welcome context, trend, status distribution, departments and upcoming leaves', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    renderPage()

    expect(
      await screen.findByRole('heading', { name: /Good (morning|afternoon|evening), Hana Hr!/ })
    ).toBeInTheDocument()
    expect(screen.getByText(/Tenant: Acme Pvt Ltd/)).toBeInTheDocument()
    expect(screen.getByText(/8 employees/)).toBeInTheDocument()

    expect(screen.getByRole('heading', { name: 'Employee Trend' })).toBeInTheDocument()
    expect(
      screen.getByText(
        'Cumulative joined employees; Active shows current active status by joining month.'
      )
    ).toBeInTheDocument()
    expect(screen.getByText('Total joined')).toBeInTheDocument()
    expect(screen.getByText('Active now')).toBeInTheDocument()
    expect(screen.getByRole('group', { name: 'Employee trend date range' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '3M' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '1Y' })).toBeInTheDocument()

    expect(screen.getByRole('heading', { name: 'Employee Status' })).toBeInTheDocument()
    expect(screen.getByText('On leave today')).toBeInTheDocument()
    expect(screen.getByText('(62.5%)')).toBeInTheDocument()

    expect(screen.getByRole('heading', { name: 'Department Overview' })).toBeInTheDocument()
    expect(screen.getByText('Engineering')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'View Details →' })).toHaveAttribute(
      'href',
      '/dashboard/organization/departments'
    )

    expect(screen.getByRole('heading', { name: 'Upcoming Leaves' })).toBeInTheDocument()
    expect(screen.getByText('Pending and approved, including ongoing leave.')).toBeInTheDocument()
    expect(screen.getByText('Sneha Patel')).toBeInTheDocument()
    expect(screen.getByText('08-12-2026 – 09-12-2026')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'View All →' })).toHaveAttribute(
      'href',
      '/dashboard/leave/approvals'
    )
  })

  it('switches the employee trend range', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    const actor = userEvent.setup()
    renderPage()

    await actor.click(await screen.findByRole('button', { name: '3M' }))
    expect(screen.getByRole('button', { name: '3M' })).toHaveAttribute('aria-pressed', 'true')
    // Three monthly points in the fixture produce a three-month text summary.
    expect(
      screen.getByText(/Workforce trend by joining month for the last 3 months:/)
    ).toBeInTheDocument()
  })

  it('shows empty states for empty trend, departments, leaves and status sections', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: emptyDashboard } as AxiosResponse)
    renderPage()

    expect(await screen.findByText('No workforce trend data yet.')).toBeInTheDocument()
    expect(screen.getByText('No employees yet.')).toBeInTheDocument()
    expect(screen.getByText('No departments yet.')).toBeInTheDocument()
    expect(screen.getByText('No upcoming or ongoing leave requests.')).toBeInTheDocument()
  })

  it('hides quick actions and links the role cannot use', async () => {
    authState.permissions = ['AUDIT_LOG_READ']
    vi.mocked(api.get).mockResolvedValue({ data: restrictedDashboard } as AxiosResponse)
    renderPage()

    expect(await screen.findByRole('heading', { name: 'Quick Actions' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Add Employee/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Manage Leave/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /View Approvals/ })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Audit Log/ })).toHaveAttribute(
      'href',
      '/dashboard/audit-log'
    )
    // Restricted sections render safe unavailable states instead of fake zeros.
    const totalCard = screen.getByText('Total employees').closest('.rounded-xl') as HTMLElement
    expect(within(totalCard).getByText('—')).toBeInTheDocument()
    expect(screen.getAllByText('Not available for your role').length).toBeGreaterThan(0)
    expect(
      screen.getByText('Employee trend is not available for your role.')
    ).toBeInTheDocument()
    expect(
      screen.getByText('Employee status is not available for your role.')
    ).toBeInTheDocument()
    expect(screen.getByText('Department overview is not available for your role.')).toBeInTheDocument()
    expect(screen.getByText('Upcoming leave is not available for your role.')).toBeInTheDocument()
    expect(screen.getByText('Recent activity is not available for your role.')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'View record' })).not.toBeInTheDocument()
    expect(screen.getByText('HR alerts are not available for your role.')).toBeInTheDocument()
  })

  it('renders the main column, right rail and full-width lower widget grid', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    const { container } = renderPage()

    await screen.findByText('Total employees')
    expect(
      container.querySelector('[class*="xl:grid-cols-[minmax(0,1fr)_288px]"]')
    ).not.toBeNull()
    expect(container.querySelector('.md\\:grid-cols-3')).not.toBeNull()
    expect(container.querySelector('.md\\:grid-cols-12')).not.toBeNull()

    const welcome = screen.getByRole('region', { name: /Good (morning|afternoon|evening), Hana Hr!/ })
    expect(welcome.className).toContain('h-auto')
    expect(welcome.className).not.toContain('h-full')

    const rail = screen.getByRole('complementary', {
      name: 'Dashboard shortcuts and activity',
    })
    expect(within(rail).getByRole('heading', { name: 'Quick Actions' })).toBeInTheDocument()
    expect(within(rail).getByRole('heading', { name: 'Recent Activity' })).toBeInTheDocument()
    // The rail is bounded to the top section (Welcome/KPIs/operational strip plus
    // the Employee Trend + Employee Status row) and scrolls its activity list.
    expect(rail.className).toContain('xl:absolute')
    expect(rail.className).toContain('xl:inset-y-0')
    expect(rail.className).toContain('xl:w-[288px]')
    const activityCard = within(rail)
      .getByRole('heading', { name: 'Recent Activity' })
      .closest('.rounded-xl') as HTMLElement
    expect(activityCard.className).toContain('min-h-0')
    expect(activityCard.className).toContain('flex-1')

    // Department Overview, Upcoming Leaves and HR Alerts share one full-width 3-col row.
    const departments = screen
      .getByRole('heading', { name: 'Department Overview' })
      .closest('.rounded-xl') as HTMLElement
    const leaves = screen
      .getByRole('heading', { name: 'Upcoming Leaves' })
      .closest('.rounded-xl') as HTMLElement
    const alertsCard = screen
      .getByRole('heading', { name: 'HR Alerts' })
      .closest('.rounded-xl') as HTMLElement
    expect(departments.parentElement?.parentElement?.className).toContain('md:grid-cols-3')
    expect(leaves.parentElement?.parentElement).toBe(departments.parentElement?.parentElement)
    expect(alertsCard.parentElement?.parentElement).toBe(departments.parentElement?.parentElement)

    expect(screen.getByRole('region', { name: 'HR operational metrics' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Pending overtime/ })).toHaveAttribute(
      'href',
      '/dashboard/attendance/overtime'
    )
    expect(screen.getByRole('link', { name: /Missing punches/ })).toHaveAttribute(
      'href',
      '/dashboard/attendance/missing-punches'
    )
    expect(screen.getByRole('link', { name: /Probation due/ })).toHaveAttribute(
      'href',
      '/dashboard/employees'
    )
    expect(screen.getByRole('link', { name: /Open exits/ })).toHaveAttribute(
      'href',
      '/dashboard/employees'
    )

    expect(screen.getByRole('heading', { name: 'HR Alerts' })).toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: /3 leave requests pending approval/ })
    ).toHaveAttribute('href', '/dashboard/leave/approvals')
    expect(
      screen.getByRole('link', { name: /2 attendance regularizations pending review/ })
    ).toHaveAttribute('href', '/dashboard/attendance/regularization/review')
    expect(
      screen.getByRole('link', { name: /1 overtime entry pending review/ })
    ).toHaveAttribute('href', '/dashboard/attendance/overtime')
    expect(screen.getByRole('link', { name: /2 missing punches to review/ })).toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: /1 open exit case awaiting clearance/ })
    ).toHaveAttribute('href', '/dashboard/employees')
  })

  it('shows the all-clear HR alerts state when permitted counts are zero', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: emptyDashboard } as AxiosResponse)
    renderPage()

    expect(await screen.findByText('No pending HR alerts right now.')).toBeInTheDocument()
  })

  it('shows every permitted quick action for a full administrator', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: fullDashboard } as AxiosResponse)
    renderPage()

    await screen.findByRole('heading', { name: 'Quick Actions' })
    expect(screen.getByRole('link', { name: /Add Employee/ })).toHaveAttribute(
      'href',
      '/dashboard/employees/new'
    )
    expect(screen.getByRole('link', { name: /Manage Leave/ })).toHaveAttribute(
      'href',
      '/dashboard/leave/approvals'
    )
    expect(screen.getByRole('link', { name: /View Approvals/ })).toHaveAttribute(
      'href',
      '/dashboard/leave/approvals'
    )
    expect(screen.getByRole('link', { name: /Audit Log/ })).toHaveAttribute(
      'href',
      '/dashboard/audit-log'
    )
    expect(screen.getByRole('link', { name: /Organization Setup/ })).toHaveAttribute(
      'href',
      '/dashboard/organization/profile'
    )
  })

  it('names the audit shortcut after its real destination and uses attendance records without audit permission', async () => {
    authState.permissions = ['ATTENDANCE_READ']
    vi.mocked(api.get).mockResolvedValue({ data: restrictedDashboard } as AxiosResponse)
    renderPage()

    const link = await screen.findByRole('link', { name: /Attendance Records/ })
    expect(link).toHaveAttribute('href', '/dashboard/attendance/records')
    expect(screen.queryByRole('link', { name: /Generate Report/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /View Approvals/ })).not.toBeInTheDocument()
  })

  it('uses singular employee wording and does not claim an exact department total at the six-row cap', async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: {
        ...fullDashboard,
        employees: {
          totalEmployees: 1,
          activeEmployees: 1,
          inactiveEmployees: 0,
          onNoticeEmployees: 0,
          terminatedEmployees: 0,
        },
        departmentOverview: Array.from({ length: 6 }, (_, index) => ({
          departmentId: `dept-${index}`,
          departmentName: `Department ${index + 1}`,
          employeeCount: index === 0 ? 1 : 0,
        })),
      },
    } as AxiosResponse)
    renderPage()

    expect(await screen.findByText(/1 employee · across multiple departments/)).toBeInTheDocument()
    expect(screen.getByText('Top 6 departments by headcount')).toBeInTheDocument()
  })
})
