import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { DashboardLayout } from './DashboardLayout'
import { api } from '../services/api'
import { canAccessItem } from './sidebarAccess'

vi.mock('../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const emptyNotificationPage = {
  content: [],
  page: 0,
  size: 8,
  totalElements: 0,
  totalPages: 0,
}

const activeSubscription = {
  locked: false,
  status: 'ACTIVE',
  subscriptionId: 'sub-1',
  planCode: 'FREE',
  planName: 'Free',
  currentPeriodStart: '2026-12-01',
  currentPeriodEnd: '2026-12-31',
  trialEndsAt: null,
  trialDaysRemaining: 0,
  trialExpired: false,
}

function mockNotifications({
  unreadCount = 0,
  list = emptyNotificationPage,
  status = activeSubscription,
  plans = [],
  requests = [],
}: {
  unreadCount?: number
  list?: unknown
  status?: unknown
  plans?: unknown
  requests?: unknown
} = {}) {
  vi.mocked(api.get).mockImplementation((url: string) => {
    if (url === '/notifications/unread-count') {
      return Promise.resolve({ data: { unreadCount } } as AxiosResponse)
    }
    if (url === '/notifications') {
      return Promise.resolve({ data: list } as AxiosResponse)
    }
    if (url === '/tenant/subscription/status') {
      return Promise.resolve({ data: status } as AxiosResponse)
    }
    if (url === '/tenant/subscription/plans') {
      return Promise.resolve({ data: plans } as AxiosResponse)
    }
    if (url === '/tenant/subscription/requests') {
      return Promise.resolve({ data: requests } as AxiosResponse)
    }
    return Promise.reject(new Error(`unexpected GET ${url}`))
  })
  vi.mocked(api.post).mockResolvedValue({ data: {} } as AxiosResponse)
}

const authState = vi.hoisted(() => ({
  user: null as null | Record<string, unknown>,
  logout: vi.fn(),
}))

vi.mock('../auth/AuthContext', () => ({
  useAuth: () => ({ user: authState.user, logout: authState.logout }),
}))

vi.mock('../components/ui/toastContext', () => ({
  useToast: () => ({ push: vi.fn() }),
}))

vi.mock('./sidebarAccess', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./sidebarAccess')>()
  return { ...actual, canAccessItem: vi.fn(actual.canAccessItem) }
})

function renderLayout(
  seed?: unknown,
  seedQueryKey: string[] = ['dashboard', 'admin'],
  initialPath = '/dashboard',
) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } })
  if (seed) {
    queryClient.setQueryData(seedQueryKey, seed)
  }
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[initialPath]}>
        <DashboardLayout>
          <p>Page content</p>
        </DashboardLayout>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

function user(overrides: Record<string, unknown>) {
  return {
    userId: 'u1',
    tenantId: 't1',
    tenantSlug: 'acme',
    tenantDisplayName: 'Acme Pvt Ltd',
    email: 'user@example.com',
    fullName: 'Test User',
    roles: ['EMPLOYEE'],
    permissions: [],
    emailVerified: true,
    ...overrides,
  }
}

function visibleSidebarItems(): string[] {
  const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
  const nav = within(sidebar).getByRole('navigation', { name: 'Main navigation' })
  return within(nav)
    .getAllByRole('link')
    .map((link) => link.textContent?.trim() ?? '')
}

function visibleSidebarGroups(): string[] {
  const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
  const nav = within(sidebar).getByRole('navigation', { name: 'Main navigation' })
  return within(nav)
    .getAllByRole('heading', { level: 3 })
    .map((heading) => heading.getAttribute('aria-label') ?? heading.textContent?.trim() ?? '')
}

const SELF_SERVICE_PERMISSIONS = [
  'EMPLOYEE_READ_SELF',
  'ATTENDANCE_SELF_READ',
  'LEAVE_REQUEST_SELF_READ',
  'LEAVE_REQUEST_SELF_CREATE',
  'SHIFT_SELF_READ',
  'SHIFT_SWAP_CREATE',
  'ATTENDANCE_REGULARIZATION_SELF_CREATE',
  'NOTIFICATION_READ',
]

const MANAGER_PERMISSIONS = [
  ...SELF_SERVICE_PERMISSIONS,
  'EMPLOYEE_READ_TEAM',
  'ATTENDANCE_TEAM_READ',
  'ATTENDANCE_REGULARIZATION_READ',
  'ATTENDANCE_REGULARIZATION_REVIEW',
  'ATTENDANCE_POLICY_READ',
  'LEAVE_TYPE_READ',
  'LEAVE_POLICY_READ',
  'LEAVE_REQUEST_READ_TEAM',
  'LEAVE_REQUEST_APPROVE',
  'LEAVE_BALANCE_READ_TEAM',
  'SHIFT_READ',
  'SHIFT_SWAP_REVIEW',
  'SHIFT_ROSTER_TEAM_READ',
  'ORG_CHART_READ',
  'ORG_DEPARTMENT_READ',
  'ORG_DIVISION_READ',
  'ORG_TEAM_READ',
  'ORG_JOB_GRADE_READ',
  'ORG_COST_CENTER_READ',
  'ORG_POSITION_READ',
  'EMPLOYEE_CHANGE_REQUEST_REVIEW',
]

const HR_ADMIN_PERMISSIONS = [
  ...SELF_SERVICE_PERMISSIONS,
  'EMPLOYEE_READ',
  'EMPLOYEE_WRITE',
  'EMPLOYEE_READ_TEAM',
  'EMPLOYEE_CHANGE_REQUEST_REVIEW',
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
  'ORG_PROFILE_READ',
  'ORG_PROFILE_WRITE',
  'ORG_DESIGNATION_READ',
  'ORG_DESIGNATION_WRITE',
  'ORG_BRANCH_READ',
  'ORG_BRANCH_WRITE',
  'ORG_WORK_LOCATION_READ',
  'ORG_WORK_LOCATION_WRITE',
  'ORG_EMPLOYMENT_TYPE_READ',
  'ORG_EMPLOYMENT_TYPE_WRITE',
  'ATTENDANCE_READ',
  'ATTENDANCE_WRITE',
  'ATTENDANCE_TEAM_READ',
  'ATTENDANCE_REGULARIZATION_READ',
  'ATTENDANCE_REGULARIZATION_REVIEW',
  'ATTENDANCE_POLICY_READ',
  'ATTENDANCE_POLICY_WRITE',
  'ATTENDANCE_HOLIDAY_WRITE',
  'ATTENDANCE_PERIOD_LOCK_WRITE',
  'LEAVE_TYPE_READ',
  'LEAVE_TYPE_WRITE',
  'LEAVE_POLICY_READ',
  'LEAVE_POLICY_WRITE',
  'LEAVE_REQUEST_READ',
  'LEAVE_REQUEST_READ_TEAM',
  'LEAVE_REQUEST_APPROVE',
  'LEAVE_BALANCE_READ',
  'LEAVE_BALANCE_READ_TEAM',
  'LEAVE_BALANCE_ADJUST',
  'LEAVE_BALANCE_INITIALIZE',
  'SHIFT_READ',
  'SHIFT_WRITE',
  'SHIFT_ASSIGNMENT_READ',
  'SHIFT_ASSIGNMENT_WRITE',
  'SHIFT_SWAP_REVIEW',
  'MFA_MANAGE',
  'PRIVACY_ERASURE_MANAGE',
  'BREACH_REGISTER_MANAGE',
  'AUDIT_LOG_READ',
  'SCHEDULER_JOB_RUN',
]

const TENANT_ADMIN_PERMISSIONS = [
  ...HR_ADMIN_PERMISSIONS,
  'TENANT_SETTINGS_MANAGE',
  'TENANT_NOTIFICATION_READ',
]

describe('DashboardLayout navigation', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.logout.mockReset()
    window.localStorage.clear()
    mockNotifications()
  })

  it('shows the days-remaining trial banner without blocking trial features', async () => {
    authState.user = user({
      roles: ['TENANT_ADMIN'],
      permissions: TENANT_ADMIN_PERMISSIONS,
    })
    mockNotifications({
      status: {
        ...activeSubscription,
        status: 'TRIAL',
        planName: 'Free',
        trialEndsAt: '2027-01-01T00:00:00Z',
        trialDaysRemaining: 5,
      },
    })
    renderLayout()

    const banner = await screen.findByRole('status', { name: 'Trial status' })
    expect(banner).toHaveTextContent(/Free trial: 5 days remaining/)
    expect(screen.getByText('Page content')).toBeInTheDocument()
  })

  it('shows the locked screen with paid plans to a tenant admin', async () => {
    authState.user = user({
      roles: ['TENANT_ADMIN'],
      permissions: TENANT_ADMIN_PERMISSIONS,
    })
    mockNotifications({
      status: {
        ...activeSubscription,
        locked: true,
        status: 'TRIAL',
        trialExpired: true,
        trialDaysRemaining: 0,
      },
      plans: [
        {
          planId: 'p1',
          code: 'STARTER',
          name: 'Starter',
          description: 'Growing teams',
          monthlyPrice: 1499,
          annualPrice: 14990,
          currencyCode: 'INR',
          trialDays: 14,
          publicPlan: true,
          sortOrder: 20,
          active: true,
          features: [],
        },
      ],
    })
    renderLayout()

    expect(await screen.findByTestId('subscription-locked')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Your free trial has ended' })).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: /Starter/ })).toBeInTheDocument()
    expect(screen.queryByText('Page content')).not.toBeInTheDocument()
  })

  it('shows the locked screen with contact-administrator guidance to other users', async () => {
    authState.user = user({
      roles: ['EMPLOYEE'],
      permissions: SELF_SERVICE_PERMISSIONS,
    })
    mockNotifications({
      status: {
        ...activeSubscription,
        locked: true,
        status: 'TRIAL',
        trialExpired: true,
        trialDaysRemaining: 0,
      },
    })
    renderLayout()

    expect(await screen.findByTestId('subscription-locked')).toBeInTheDocument()
    expect(screen.getByText(/Contact your administrator to choose a paid plan/)).toBeInTheDocument()
    expect(screen.queryByText('Choose a paid plan')).not.toBeInTheDocument()
    expect(screen.queryByText('Page content')).not.toBeInTheDocument()
  })

  it('shows an employee only self-service links and no audit or health', () => {
    authState.user = user({
      permissions: [
        'EMPLOYEE_READ_SELF',
        'ATTENDANCE_SELF_READ',
        'LEAVE_REQUEST_SELF_READ',
        'SHIFT_SELF_READ',
      ],
    })
    renderLayout()

    expect(screen.getAllByRole('link', { name: 'My Profile' }).length).toBeGreaterThan(0)
    expect(screen.queryByRole('link', { name: 'Audit Log' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'System Health' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Employees' })).not.toBeInTheDocument()
    expect(screen.queryByText('Organization')).not.toBeInTheDocument()
  })

  it('shows a manager team links and no Organization group', () => {
    authState.user = user({
      roles: ['MANAGER'],
      permissions: [
        'EMPLOYEE_READ_SELF',
        'EMPLOYEE_READ_TEAM',
        'ATTENDANCE_SELF_READ',
        'ATTENDANCE_TEAM_READ',
        'LEAVE_REQUEST_READ_TEAM',
      ],
    })
    renderLayout()

    expect(screen.getAllByRole('link', { name: 'My Team' }).length).toBeGreaterThan(0)
    expect(screen.getAllByRole('link', { name: 'Attendance Review' }).length).toBeGreaterThan(0)
    expect(screen.queryByRole('link', { name: 'Audit Log' })).not.toBeInTheDocument()
    expect(screen.queryByText('Organization')).not.toBeInTheDocument()
  })

  it('shows the regularization review queue to a manager who holds the review permission', () => {
    authState.user = user({
      roles: ['MANAGER'],
      permissions: ['ATTENDANCE_REGULARIZATION_REVIEW'],
    })
    renderLayout()

    const links = screen.getAllByRole('link', { name: 'Regularization Review' })
    expect(links.length).toBeGreaterThan(0)
    expect(links[0]).toHaveAttribute(
      'href',
      '/dashboard/attendance/regularization/review'
    )
  })

  it('shows an HR admin the audit log and organization but not platform or health', () => {
    authState.user = user({
      roles: ['HR_ADMIN'],
      permissions: [
        'EMPLOYEE_READ',
        'EMPLOYEE_READ_SELF',
        'AUDIT_LOG_READ',
        'ORG_DEPARTMENT_READ',
        'ORG_DEPARTMENT_WRITE',
      ],
    })
    renderLayout()

    expect(screen.getAllByRole('link', { name: 'Audit Log' }).length).toBeGreaterThan(0)
    expect(screen.getAllByRole('link', { name: 'Departments' }).length).toBeGreaterThan(0)
    expect(screen.queryByRole('link', { name: 'Tenants' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'System Health' })).not.toBeInTheDocument()
    expect(screen.queryByText('Platform')).not.toBeInTheDocument()
  })

  it('shows a platform administrator platform and health, but no tenant modules', () => {
    authState.user = user({
      roles: ['PLATFORM_ADMIN'],
      tenantId: null,
      tenantSlug: null,
      tenantDisplayName: null,
      permissions: [],
    })
    renderLayout()

    expect(screen.getAllByRole('link', { name: 'Tenants' }).length).toBeGreaterThan(0)
    expect(screen.getAllByRole('link', { name: 'System Health' }).length).toBeGreaterThan(0)
    expect(screen.queryByRole('link', { name: 'Employees' })).not.toBeInTheDocument()
    expect(screen.queryByText('Mine')).not.toBeInTheDocument()
  })

  it('opens the mobile drawer and toggles an accordion group inside it', async () => {
    authState.user = user({ permissions: ['EMPLOYEE_READ_SELF', 'ATTENDANCE_SELF_READ'] })
    const actor = userEvent.setup()
    renderLayout()

    await actor.click(screen.getByRole('button', { name: 'Open navigation' }))
    const drawer = screen.getByRole('dialog', { name: 'Main navigation' })

    const groupToggle = within(drawer).getByRole('button', { name: 'My Workspace' })
    expect(groupToggle).toHaveAttribute('aria-expanded', 'false')

    await actor.click(groupToggle)
    expect(groupToggle).toHaveAttribute('aria-expanded', 'true')
    expect(within(drawer).getByRole('link', { name: 'My Profile' })).toBeInTheDocument()
  })

  it('opens the collapsed rail flyout with the keyboard and restores focus on Escape', async () => {
    authState.user = user({ permissions: ['EMPLOYEE_READ_SELF', 'ATTENDANCE_SELF_READ'] })
    window.localStorage.setItem('polar.sidebar.collapsed', 'true')
    const actor = userEvent.setup()
    renderLayout()

    const trigger = screen.getByRole('button', { name: 'My Workspace' })
    trigger.focus()
    await actor.keyboard('{ArrowDown}')

    const flyout = screen.getByRole('group', { name: 'My Workspace' })
    expect(within(flyout).getByRole('link', { name: 'My Profile' })).toHaveFocus()

    await actor.keyboard('{ArrowDown}')
    expect(within(flyout).getByRole('link', { name: 'My Attendance' })).toHaveFocus()

    await actor.keyboard('{Escape}')
    expect(screen.queryByRole('group', { name: 'My Workspace' })).not.toBeInTheDocument()
    expect(trigger).toHaveFocus()
  })

  it('exposes a skip link and an account menu with sign out', () => {
    authState.user = user({ permissions: ['EMPLOYEE_READ_SELF'] })
    renderLayout()

    expect(screen.getByRole('link', { name: 'Skip to content' })).toHaveAttribute('href', '#main')
    // One trigger in the header, one on the sidebar footer.
    expect(screen.getAllByRole('button', { name: /Account menu/ }).length).toBeGreaterThan(0)
  })

  it('shows approval badges and notification links from cached dashboard data', async () => {
    authState.user = user({
      roles: ['HR_ADMIN'],
      permissions: [
        'LEAVE_REQUEST_APPROVE',
        'ATTENDANCE_REGULARIZATION_REVIEW',
        'ORG_PROFILE_READ',
        'NOTIFICATION_READ',
      ],
    })
    renderLayout({
      leave: { pendingApprovals: 3, approvedThisMonth: 0, employeesOnLeaveToday: 0 },
      pendingRegularizations: 2,
    })

    expect(screen.getByRole('button', { name: /Approvals/ })).toBeInTheDocument()
    expect(screen.getAllByText('5').length).toBeGreaterThan(0)
    const actor = userEvent.setup()
    const bell = screen.getByRole('button', { name: 'Notifications' })
    await actor.click(bell)
    const panel = screen.getByRole('dialog', { name: 'Notifications' })
    const leaveLink = screen.getByRole('link', { name: /Pending leave approvals/ })
    expect(leaveLink).toHaveAttribute('href', '/dashboard/leave/approvals')
    expect(panel).toContainElement(document.activeElement as HTMLElement)
    expect(screen.getByRole('link', { name: /Pending regularizations/ })).toHaveAttribute(
      'href',
      '/dashboard/attendance/regularization/review'
    )
    // Escape restores focus to the bell.
    await actor.keyboard('{Escape}')
    expect(screen.queryByRole('dialog', { name: 'Notifications' })).not.toBeInTheDocument()
    expect(bell).toHaveFocus()
  })

  it('shows the live unread count and lets the user mark notifications read', async () => {
    authState.user = user({
      roles: ['EMPLOYEE'],
      permissions: ['NOTIFICATION_READ', 'EMPLOYEE_READ_SELF'],
    })
    mockNotifications({
      unreadCount: 3,
      list: {
        content: [
          {
            notificationId: 'notif-1',
            templateCode: 'LEAVE_APPROVED',
            title: 'Leave approved',
            body: 'Your leave request was approved.',
            entityType: 'LEAVE_REQUEST',
            entityId: 'request-1',
            actionUrl: '/leave/my',
            read: false,
            readAt: null,
            createdAt: '2026-12-06T09:00:00Z',
          },
        ],
        page: 0,
        size: 8,
        totalElements: 1,
        totalPages: 1,
      },
    })
    const actor = userEvent.setup()
    renderLayout()

    const bell = await screen.findByRole('button', { name: 'Notifications, 3 unread' })
    await actor.click(bell)
    expect(await screen.findByText('Leave approved')).toBeInTheDocument()
    expect(screen.getByText('Your leave request was approved.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open' })).toHaveAttribute(
      'href',
      '/dashboard/leave/my'
    )

    await actor.click(screen.getByRole('button', { name: 'Mark read' }))
    await vi.waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/notifications/notif-1/read')
    })
    await actor.click(screen.getByRole('button', { name: 'Mark all read' }))
    await vi.waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/notifications/read-all')
    })
  })

  it('shows the empty inbox state for a user with no notifications', async () => {
    authState.user = user({
      roles: ['EMPLOYEE'],
      permissions: ['NOTIFICATION_READ'],
    })
    const actor = userEvent.setup()
    renderLayout()

    await actor.click(screen.getByRole('button', { name: 'Notifications' }))
    expect(await screen.findByText('No notifications yet.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'View all notifications' })).toHaveAttribute(
      'href',
      '/dashboard/notifications'
    )
  })

  it('hides the notification bell without NOTIFICATION_READ', () => {
    authState.user = user({ permissions: ['EMPLOYEE_READ_SELF'] })
    renderLayout()

    expect(screen.queryByRole('button', { name: /^Notifications/ })).not.toBeInTheDocument()
    const notificationCalls = vi
      .mocked(api.get)
      .mock.calls.filter(([url]) => String(url).startsWith('/notifications'))
    expect(notificationCalls).toHaveLength(0)
  })

  it('does not claim the approver is caught up before dashboard counts are loaded', async () => {
    authState.user = user({
      roles: ['HR_ADMIN'],
      permissions: ['LEAVE_REQUEST_APPROVE', 'NOTIFICATION_READ'],
    })
    const actor = userEvent.setup()
    renderLayout()

    const bell = screen.getByRole('button', { name: 'Notifications' })
    await actor.click(bell)
    expect(screen.getByRole('dialog', { name: 'Notifications' })).toBeInTheDocument()
    expect(
      screen.getByText('Pending approval counts load with the dashboard.')
    ).toBeInTheDocument()
  })

  it('shows the tenant context in the header account menu on narrow layouts', async () => {
    authState.user = user({ permissions: ['EMPLOYEE_READ_SELF'] })
    const actor = userEvent.setup()
    renderLayout()

    const banner = screen.getByRole('banner')
    await actor.click(within(banner).getByRole('button', { name: /Account menu/ }))
    expect(await screen.findByText('Tenant: Acme Pvt Ltd')).toBeInTheDocument()
  })

  it('focuses the global search with Ctrl+K and finds permitted actions', async () => {
    authState.user = user({ permissions: ['EMPLOYEE_WRITE'] })
    const actor = userEvent.setup()
    renderLayout()

    const search = screen.getByRole('combobox', { name: 'Search pages, modules and actions' })
    act(() => {
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', ctrlKey: true }))
    })
    expect(search).toHaveFocus()

    await actor.type(search, 'Add Employee')
    expect(screen.getByRole('option', { name: /Add Employee/ })).toBeInTheDocument()
    await actor.keyboard('{Enter}')
    expect(screen.queryByRole('listbox', { name: 'Search results' })).not.toBeInTheDocument()
  })
})

describe('DashboardLayout exact role sidebars', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.logout.mockReset()
    window.localStorage.clear()
    mockNotifications()
  })

  it('shows the exact EMPLOYEE sidebar', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    renderLayout()

    expect(visibleSidebarGroups()).toEqual(['My Workspace'])
    expect(visibleSidebarItems()).toEqual([
      'Dashboard',
      'My Profile',
      'My Attendance',
      'My Leave',
      'My Shift',
      'Shift Swaps',
      'My Regularizations',
      'Notifications',
      'Announcements',
      'Privacy Notice',
      'Erasure Requests',
    ])
  })

  it('shows the exact MANAGER sidebar', () => {
    authState.user = user({ roles: ['MANAGER'], permissions: MANAGER_PERMISSIONS })
    renderLayout()

    expect(visibleSidebarGroups()).toEqual([
      'My Workspace',
      'People',
      'Shifts',
      'Approvals',
      'Time & Attendance',
      'Organization',
      'System & Logs',
    ])
    expect(visibleSidebarItems()).toEqual([
      'Dashboard',
      'My Profile',
      'My Attendance',
      'My Leave',
      'My Shift',
      'Shift Swaps',
      'My Regularizations',
      'Notifications',
      'Announcements',
      'Privacy Notice',
      'Erasure Requests',
      'My Team',
      'Profile Change Requests',
      'Shifts',
      'Shift Rotations',
      'Shift Roster',
      'Pending Approvals',
      'Leave Approvals',
      'Regularization Review',
      'Attendance Review',
      'Leave Balances',
      'Muster Roll',
      'Org Chart',
      'Reports',
    ])
  })

  it('shows the exact HR_ADMIN sidebar', () => {
    authState.user = user({ roles: ['HR_ADMIN'], permissions: HR_ADMIN_PERMISSIONS })
    renderLayout()

    expect(visibleSidebarGroups()).toEqual([
      'My Workspace',
      'People',
      'Shifts',
      'Approvals',
      'Time & Attendance',
      'Organization',
      'Compliance',
      'Settings',
      'System & Logs',
    ])
    expect(visibleSidebarItems()).toEqual([
      'Dashboard',
      'My Profile',
      'My Attendance',
      'My Leave',
      'My Shift',
      'Shift Swaps',
      'My Regularizations',
      'Notifications',
      'Announcements',
      'Privacy Notice',
      'My Team',
      'Employees',
      'Profile Change Requests',
      'Shifts',
      'Shift Rotations',
      'Shift Roster',
      'Pending Approvals',
      'Leave Approvals',
      'Regularization Review',
      'Attendance Review',
      'Attendance Policy',
      'Holidays',
      'Period Locks',
      'Leave Types',
      'Leave Policies',
      'Statutory Leave',
      'Leave Encashment',
      'Leave Balances',
      'Muster Roll',
      'Overtime',
      'Missing Punches',
      'Org Masters',
      'Org Chart',
      'Organization Profile',
      'Departments',
      'Designations',
      'Branches',
      'Work Locations',
      'Employment Types',
      'Breach Register',
      'Erasure Requests',
      'Security',
      'Custom Fields',
      'Onboarding Template',
      'Letter Templates',
      'Operations',
      'Reports',
      'Audit Log',
    ])
  })

  it('shows the exact TENANT_ADMIN sidebar', () => {
    authState.user = user({ roles: ['TENANT_ADMIN'], permissions: TENANT_ADMIN_PERMISSIONS })
    renderLayout()

    expect(visibleSidebarGroups()).toEqual([
      'My Workspace',
      'People',
      'Shifts',
      'Approvals',
      'Time & Attendance',
      'Organization',
      'Compliance',
      'Settings',
      'System & Logs',
    ])
    expect(visibleSidebarItems()).toEqual([
      'Dashboard',
      'My Profile',
      'My Attendance',
      'My Leave',
      'My Shift',
      'Shift Swaps',
      'My Regularizations',
      'Notifications',
      'Announcements',
      'Privacy Notice',
      'My Team',
      'Employees',
      'Profile Change Requests',
      'Shifts',
      'Shift Rotations',
      'Shift Roster',
      'Pending Approvals',
      'Leave Approvals',
      'Regularization Review',
      'Attendance Review',
      'Attendance Policy',
      'Holidays',
      'Period Locks',
      'Leave Types',
      'Leave Policies',
      'Statutory Leave',
      'Leave Encashment',
      'Leave Balances',
      'Muster Roll',
      'Overtime',
      'Missing Punches',
      'Org Masters',
      'Org Chart',
      'Organization Profile',
      'Departments',
      'Designations',
      'Branches',
      'Work Locations',
      'Employment Types',
      'Breach Register',
      'Erasure Requests',
      'Security',
      'Roles & Permissions',
      'Notification Overrides',
      'Subscription & Usage',
      'Billing & Invoices',
      'Data Retention',
      'Labour Code Config',
      'Custom Fields',
      'Onboarding Template',
      'Letter Templates',
      'Operations',
      'Reports',
      'Audit Log',
    ])
  })

  it('shows the exact PLATFORM_ADMIN sidebar', () => {
    authState.user = user({
      roles: ['PLATFORM_ADMIN'],
      permissions: [],
      tenantId: null,
      tenantSlug: null,
      tenantDisplayName: null,
    })
    renderLayout()

    expect(visibleSidebarGroups()).toEqual(['Platform'])
    expect(visibleSidebarItems()).toEqual([
      'Dashboard',
      'Tenants',
      'Billing Overview',
      'Platform Settings',
      'Feature Catalog',
      'Privacy & Retention',
      'Support & Announcements',
      'Global Masters',
      'Subscription Plans',
      'Notification Templates',
      'Workflow Templates',
      'Breach Register',
      'Platform Audit',
      'System Health',
      'Platform Security',
    ])
  })

  it('shows a manager badge from team-scoped manager dashboard counts', () => {
    authState.user = user({
      roles: ['MANAGER'],
      permissions: ['LEAVE_REQUEST_APPROVE', 'ATTENDANCE_REGULARIZATION_REVIEW'],
    })
    renderLayout(
      {
        today: '2026-12-26',
        team: null,
        teamAttendanceToday: null,
        pendingTeamApprovals: { leaveRequests: 2, regularizations: 1 },
        teamLeaveCalendar: null,
      },
      ['dashboard', 'manager']
    )

    const groupButton = screen.getByRole('button', { name: /Approvals/ })
    expect(groupButton).toHaveAccessibleName('Approvals 2 leave, 1 regularization pending')
    expect(screen.getAllByText('3').length).toBeGreaterThan(0)
  })

  it('shows per-item counts on Leave Approvals and Regularization Review', () => {
    authState.user = user({
      roles: ['HR_ADMIN'],
      permissions: ['LEAVE_REQUEST_APPROVE', 'ATTENDANCE_REGULARIZATION_REVIEW'],
    })
    renderLayout({
      leave: { pendingApprovals: 3, approvedThisMonth: 0, employeesOnLeaveToday: 0 },
      pendingRegularizations: 2,
    })

    const leaveLink = screen.getAllByRole('link', { name: /Leave Approvals/ })[0]
    expect(leaveLink).toHaveTextContent('3 leave pending')
    const regularizationLink = screen.getAllByRole('link', {
      name: /Regularization Review/,
    })[0]
    expect(regularizationLink).toHaveTextContent('2 regularization pending')
  })

  it('sums only permitted queues and labels each queue in the group count', () => {
    authState.user = user({
      roles: ['MANAGER'],
      permissions: ['ATTENDANCE_REGULARIZATION_REVIEW'],
    })
    renderLayout(
      {
        today: '2026-12-26',
        team: null,
        teamAttendanceToday: null,
        pendingTeamApprovals: { leaveRequests: 5, regularizations: 2 },
        teamLeaveCalendar: null,
      },
      ['dashboard', 'manager']
    )

    const groupButton = screen.getByRole('button', { name: /Approvals/ })
    expect(groupButton).toHaveAccessibleName('Approvals 2 regularization pending')
    expect(screen.queryByText('7')).not.toBeInTheDocument()
  })

  it('caps a large badge at 99+', () => {
    authState.user = user({
      roles: ['HR_ADMIN'],
      permissions: ['LEAVE_REQUEST_APPROVE', 'ATTENDANCE_REGULARIZATION_REVIEW'],
    })
    renderLayout({
      leave: { pendingApprovals: 120, approvedThisMonth: 0, employeesOnLeaveToday: 0 },
      pendingRegularizations: 3,
    })

    expect(screen.getAllByText('99+').length).toBeGreaterThan(0)
  })

  it('loads approval counts on a deep link without visiting the dashboard page', async () => {
    authState.user = user({
      roles: ['HR_ADMIN'],
      permissions: ['LEAVE_REQUEST_APPROVE', 'ATTENDANCE_REGULARIZATION_REVIEW'],
    })
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/notifications/unread-count') {
        return Promise.resolve({ data: { unreadCount: 0 } } as AxiosResponse)
      }
      if (url === '/dashboard/admin') {
        return Promise.resolve({
          data: {
            leave: { pendingApprovals: 3, approvedThisMonth: 0, employeesOnLeaveToday: 0 },
            pendingRegularizations: 1,
          },
        } as AxiosResponse)
      }
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })

    renderLayout(undefined, ['dashboard', 'admin'], '/dashboard/audit-log')

    await waitFor(() => {
      expect(vi.mocked(api.get)).toHaveBeenCalledWith('/dashboard/admin')
    })
    expect(await screen.findByRole('button', { name: /Approvals 3 leave, 1 regularization pending/ })).toBeInTheDocument()
  })

  it('keeps Erasure Requests once: in Compliance for erasure managers, in My Workspace otherwise', () => {
    authState.user = user({ roles: ['HR_ADMIN'], permissions: HR_ADMIN_PERMISSIONS })
    const hr = renderLayout()
    expect(visibleSidebarItems().filter((item) => item === 'Erasure Requests')).toHaveLength(1)
    expect(visibleSidebarItems().indexOf('Erasure Requests')).toBeGreaterThan(
      visibleSidebarItems().indexOf('Breach Register'),
    )
    hr.unmount()

    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    renderLayout()
    expect(visibleSidebarItems().filter((item) => item === 'Erasure Requests')).toHaveLength(1)
    expect(visibleSidebarGroups()).not.toContain('Compliance')
  })

  it('remembers the open group per user and restores it on reload', async () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    const actor = userEvent.setup()
    const first = renderLayout()

    const groupToggle = screen.getByRole('button', { name: 'My Workspace' })
    await actor.click(groupToggle)
    expect(groupToggle).toHaveAttribute('aria-expanded', 'true')
    expect(window.localStorage.getItem('polar.sidebar.openGroup.u1')).toBe('workspace')
    first.unmount()

    renderLayout()
    expect(screen.getByRole('button', { name: 'My Workspace' })).toHaveAttribute(
      'aria-expanded',
      'true',
    )
  })

  it('keeps Tab inside the collapsed flyout and uses group semantics, not menu semantics', async () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    window.localStorage.setItem('polar.sidebar.collapsed', 'true')
    const actor = userEvent.setup()
    renderLayout()

    const trigger = screen.getByRole('button', { name: 'My Workspace' })
    expect(trigger).not.toHaveAttribute('aria-haspopup')
    trigger.focus()
    await actor.keyboard('{ArrowDown}')

    const flyout = screen.getByRole('group', { name: 'My Workspace' })
    expect(screen.queryByRole('menu', { name: 'My Workspace' })).not.toBeInTheDocument()
    const links = within(flyout).getAllByRole('link')
    const firstLink = links[0]!
    const lastLink = links[links.length - 1]!
    lastLink.focus()
    await actor.keyboard('{Tab}')
    expect(firstLink).toHaveFocus()
    await actor.keyboard('{Shift>}{Tab}{/Shift}')
    expect(lastLink).toHaveFocus()
    await actor.keyboard('{Escape}')
    expect(screen.queryByRole('group', { name: 'My Workspace' })).not.toBeInTheDocument()
    expect(trigger).toHaveFocus()
  })

  it('names the sidebar landmark Primary sidebar and the nav Main navigation', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    renderLayout()

    const aside = screen.getByRole('complementary', { name: 'Primary sidebar' })
    expect(within(aside).getByRole('navigation', { name: 'Main navigation' })).toBeInTheDocument()
  })

  it('shows the brand logo, iconized date and live clock in the expanded sidebar top block', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    renderLayout()

    const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    const logo = within(sidebar).getByAltText('POLAR HRMS')
    expect(logo).toHaveAttribute('src', '/brand/polar-hrms-logo-transparent.png')
    expect(logo.className).toContain('w-full')
    expect(logo.className).toContain('max-w-[164px]')
    expect(logo.className).toContain('object-contain')
    expect(within(sidebar).queryByText('Acme Pvt Ltd')).not.toBeInTheDocument()
    expect(within(sidebar).queryByText('Polar Demo')).not.toBeInTheDocument()
    const rows = Array.from(sidebar.querySelectorAll<HTMLElement>('span.inline-flex'))
      .filter((row) => row.querySelector('.tabular-nums') && row.closest('nav') === null)
    expect(rows).toHaveLength(2)
    const dateText = rows[0]!.querySelector('.tabular-nums')!
    const timeText = rows[1]!.querySelector('.tabular-nums')!
    expect(dateText.textContent).toMatch(/^\w{3}, \d{2} \w{3} \d{4}$/)
    expect(timeText.textContent).toMatch(/^\d{2}:\d{2}:\d{2} (AM|PM)$/)
    for (const row of rows) {
      expect(row.className).toContain('items-center')
      expect(row.className).toContain('justify-center')
      expect(row.className).toContain('whitespace-nowrap')
      expect(row.parentElement?.className).toContain('items-center')
      expect(row.parentElement?.className).toContain('justify-center')
      expect(row.parentElement?.className).toContain('text-center')
    }
    expect(dateText.className).toBe(timeText.className)
    expect(dateText.parentElement?.className).toBe(timeText.parentElement?.className)
    expect(dateText.parentElement?.parentElement?.className).toContain('text-[12px]')
    expect(sidebar.querySelector('.lucide-calendar')).not.toBeNull()
    expect(sidebar.querySelector('.lucide-clock')).not.toBeNull()
  })

  it('shows the collapsed sidebar icon and two centered non-wrapping date/time lines', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    window.localStorage.setItem('polar.sidebar.collapsed', 'true')
    renderLayout()

    const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    const icon = within(sidebar).getByAltText('POLAR HRMS')
    expect(icon).toHaveAttribute('src', '/brand/polar-hrms-icon.png')
    expect(icon.className).toContain('object-contain')
    const date = within(sidebar).getByText(/^\d{2}-\d{2}-\d{2}$/)
    const time = within(sidebar).getByText(/^\d{2}:\d{2}:\d{2}$/)
    const period = within(sidebar).getByText(/^(AM|PM)$/)
    for (const line of [date, time, period]) {
      expect(line.className).toContain('whitespace-nowrap')
      expect(line.className).toContain('text-center')
      expect(line.parentElement?.className).toContain('items-center')
      expect(line.parentElement?.className).toContain('text-center')
      expect(line.parentElement?.getAttribute('title')).toMatch(
        /\w{3}, \d{2} \w{3} \d{4}, \d{2}:\d{2}:\d{2} (AM|PM)/,
      )
    }
    expect(date.parentElement).toBe(time.parentElement)
    expect(time.parentElement).toBe(period.parentElement)
  })

  it('updates the expanded sidebar clock every second in the tenant timezone', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-12-24T05:51:05.500Z'))
    try {
      renderLayout()
      const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
      expect(within(sidebar).getByText('Thu, 24 Dec 2026')).toBeInTheDocument()
      expect(within(sidebar).getByText('11:21:05 AM')).toBeInTheDocument()
      act(() => {
        vi.advanceTimersByTime(500)
      })
      expect(within(sidebar).getByText('11:21:06 AM')).toBeInTheDocument()
      act(() => {
        vi.advanceTimersByTime(1000)
      })
      expect(within(sidebar).getByText('11:21:07 AM')).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('ticks seconds in the collapsed sidebar as well', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    window.localStorage.setItem('polar.sidebar.collapsed', 'true')
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-12-24T05:51:05.500Z'))
    try {
      renderLayout()
      const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
      expect(within(sidebar).getByText('24-12-26')).toBeInTheDocument()
      expect(within(sidebar).getByText('11:21:05')).toBeInTheDocument()
      expect(within(sidebar).getByText('AM')).toBeInTheDocument()
      act(() => {
        vi.advanceTimersByTime(500)
      })
      expect(within(sidebar).getByText('11:21:06')).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('clears the sidebar clock timers on unmount', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    vi.useFakeTimers()
    const setIntervalSpy = vi.spyOn(window, 'setInterval')
    const clearIntervalSpy = vi.spyOn(window, 'clearInterval')
    try {
      const { unmount } = renderLayout()
      act(() => {
        vi.advanceTimersByTime(1000)
      })
      const clockIds = setIntervalSpy.mock.calls
        .map((call, index) => ({ delay: call[1], id: setIntervalSpy.mock.results[index]?.value }))
        .filter((entry) => entry.delay === 1000)
        .map((entry) => entry.id)
      expect(clockIds.length).toBeGreaterThan(0)
      unmount()
      for (const id of clockIds) {
        expect(clearIntervalSpy).toHaveBeenCalledWith(id)
      }
    } finally {
      setIntervalSpy.mockRestore()
      clearIntervalSpy.mockRestore()
      vi.useRealTimers()
    }
  })

  it('formats the sidebar date and clock in the tenant timezone from the dashboard', () => {
    authState.user = user({ roles: ['HR_ADMIN'], permissions: ['LEAVE_REQUEST_APPROVE'] })
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-12-24T05:51:00Z'))
    try {
      renderLayout(
        {
          timezone: 'America/New_York',
          leave: { pendingApprovals: 0, approvedThisMonth: 0, employeesOnLeaveToday: 0 },
          pendingRegularizations: 0,
        },
        ['dashboard', 'admin'],
      )
      const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
      expect(within(sidebar).getByText('Thu, 24 Dec 2026')).toBeInTheDocument()
      expect(within(sidebar).getByText('12:51:00 AM')).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })

  it('uses a Menu three-bar toggle icon that switches between collapse and expand', async () => {
    authState.user = user({ roles: ['TENANT_ADMIN'], permissions: TENANT_ADMIN_PERMISSIONS })
    const actor = userEvent.setup()
    renderLayout()

    const collapse = screen.getByRole('button', { name: 'Collapse sidebar' })
    expect(collapse).toHaveAttribute('aria-expanded', 'true')
    expect(collapse).toHaveAttribute('title', 'Collapse sidebar')
    expect(collapse.querySelector('.lucide-menu')).not.toBeNull()

    await actor.click(collapse)
    const expand = screen.getByRole('button', { name: 'Expand sidebar' })
    expect(expand).toHaveAttribute('aria-expanded', 'false')
    expect(expand).toHaveAttribute('title', 'Expand sidebar')
    expect(expand.querySelector('.lucide-menu')).not.toBeNull()
  })

  it('uses brand-blue focus rings on light header controls and keeps teal on the navy sidebar', () => {
    authState.user = user({ roles: ['TENANT_ADMIN'], permissions: TENANT_ADMIN_PERMISSIONS })
    renderLayout()

    const openNavigation = screen.getByRole('button', { name: 'Open navigation' })
    expect(openNavigation.className).toContain('focus-visible:outline-brand-blue')
    const collapse = screen.getByRole('button', { name: 'Collapse sidebar' })
    expect(collapse.className).toContain('focus-visible:outline-brand-blue')

    const header = screen.getByRole('banner')
    const headerAccount = within(header).getByRole('button', { name: /Account menu/ })
    expect(headerAccount.className).toContain('focus-visible:outline-brand-blue')

    const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    const sidebarAccount = within(sidebar).getByRole('button', { name: /Account menu/ })
    expect(sidebarAccount.className).toContain('focus-visible:outline-brand-teal')

    // Measured non-text contrast: brand-blue on white/surface is above 3:1;
    // brand-teal on white is below 3:1 and stays only on navy.
    const luminance = (hex: string) => {
      const channels = [1, 3, 5].map((index) => parseInt(hex.slice(index, index + 2), 16) / 255)
      const linear = channels.map((value) =>
        value <= 0.03928 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4,
      )
      return 0.2126 * linear[0]! + 0.7152 * linear[1]! + 0.0722 * linear[2]!
    }
    const contrast = (a: string, b: string) => {
      const [high, low] = [luminance(a), luminance(b)].sort((x, y) => y - x)
      return (high! + 0.05) / (low! + 0.05)
    }
    expect(contrast('#0052D4', '#FFFFFF')).toBeGreaterThanOrEqual(3)
    expect(contrast('#0052D4', '#F8FAFC')).toBeGreaterThanOrEqual(3)
    expect(contrast('#00D2FF', '#0B132B')).toBeGreaterThanOrEqual(3)
    expect(contrast('#00D2FF', '#FFFFFF')).toBeLessThan(3)
  })

  it('gives every expanded sidebar control the shared teal focus ring', () => {
    authState.user = user({ roles: ['TENANT_ADMIN'], permissions: TENANT_ADMIN_PERMISSIONS })
    renderLayout()

    const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    const controls = Array.from(sidebar.querySelectorAll<HTMLElement>('a[href], button'))
    expect(controls.length).toBeGreaterThan(10)
    for (const control of controls) {
      expect(
        control.className,
        control.getAttribute('aria-label') ?? control.textContent ?? 'control',
      ).toContain('focus-visible:outline-brand-teal')
    }
  })

  it('gives every collapsed rail and flyout control the shared teal focus ring', async () => {
    authState.user = user({ roles: ['TENANT_ADMIN'], permissions: TENANT_ADMIN_PERMISSIONS })
    window.localStorage.setItem('polar.sidebar.collapsed', 'true')
    const actor = userEvent.setup()
    renderLayout()

    const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    const railControls = Array.from(sidebar.querySelectorAll<HTMLElement>('a[href], button'))
    expect(railControls.length).toBeGreaterThan(2)
    for (const control of railControls) {
      expect(
        control.className,
        control.getAttribute('aria-label') ?? control.textContent ?? 'control',
      ).toContain('focus-visible:outline-brand-teal')
    }

    const trigger = sidebar.querySelector<HTMLButtonElement>('[data-flyout-trigger]')
    expect(trigger).not.toBeNull()
    trigger!.focus()
    await actor.keyboard('{ArrowDown}')
    const flyout = document.querySelector<HTMLElement>('[data-sidebar-flyout]')
    expect(flyout).not.toBeNull()
    const flyoutLinks = Array.from(flyout!.querySelectorAll<HTMLElement>('a[href]'))
    expect(flyoutLinks.length).toBeGreaterThan(0)
    for (const link of flyoutLinks) {
      expect(link.className).toContain('focus-visible:outline-brand-teal')
    }
  })

  it('announces pending approval counts in a polite live region', () => {
    authState.user = user({
      roles: ['HR_ADMIN'],
      permissions: ['LEAVE_REQUEST_APPROVE', 'ATTENDANCE_REGULARIZATION_REVIEW'],
    })
    const { container } = renderLayout({
      leave: { pendingApprovals: 3, approvedThisMonth: 0, employeesOnLeaveToday: 0 },
      pendingRegularizations: 1,
    })

    const liveRegion = container.querySelector('aside [aria-live="polite"]')
    expect(liveRegion).not.toBeNull()
    expect(liveRegion).toHaveTextContent('3 leave, 1 regularization pending')
  })

  it('turns off sidebar transitions when reduced motion is preferred', async () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    const actor = userEvent.setup()
    const { container } = renderLayout()

    const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    expect(sidebar.className).toContain('motion-reduce:transition-none')
    const contentWrapper = sidebar.nextElementSibling?.nextElementSibling as HTMLElement | null
    // Transition is gated behind motion-safe so reduced motion leaves it off.
    expect(contentWrapper?.className).toContain('motion-safe:lg:transition-all')

    await actor.click(screen.getByRole('button', { name: 'My Workspace' }))
    const groupPanel = container.querySelector('#sidebar-group-workspace')
    expect(groupPanel?.className).toContain('motion-reduce:transition-none')
  })

  it('scrolls the active sidebar link into view on a deep link', () => {
    authState.user = user({ roles: ['TENANT_ADMIN'], permissions: TENANT_ADMIN_PERMISSIONS })
    const scrollIntoView = vi.fn()
    const original = Element.prototype.scrollIntoView
    Element.prototype.scrollIntoView = scrollIntoView
    try {
      renderLayout(undefined, ['dashboard', 'admin'], '/dashboard/audit-log')
      expect(scrollIntoView).toHaveBeenCalledWith({ block: 'nearest' })
    } finally {
      Element.prototype.scrollIntoView = original
    }
  })

  it('keeps group headers sticky and contains scroll inside the sidebar nav', () => {
    authState.user = user({ roles: ['TENANT_ADMIN'], permissions: TENANT_ADMIN_PERMISSIONS })
    renderLayout()

    const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    const nav = within(sidebar).getByRole('navigation', { name: 'Main navigation' })
    expect(nav.className).toContain('overscroll-contain')
    for (const heading of within(nav).getAllByRole('heading', { level: 3 })) {
      expect(heading.className).toContain('sticky top-0')
    }
  })

  it('ticks the sidebar clock once per second, not per minute', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    vi.useFakeTimers()
    const intervalSpy = vi.spyOn(window, 'setInterval')
    try {
      renderLayout()
      act(() => {
        vi.advanceTimersByTime(2000)
      })
      expect(intervalSpy).toHaveBeenCalledWith(expect.any(Function), 1000)
      expect(intervalSpy).not.toHaveBeenCalledWith(expect.any(Function), 60_000)
    } finally {
      intervalSpy.mockRestore()
      vi.useRealTimers()
    }
  })

  it('does not show the tenant name in the sidebar brand header', () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    const company = renderLayout()
    const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    expect(within(sidebar).queryByText('Acme Pvt Ltd')).not.toBeInTheDocument()
    company.unmount()

    authState.user = user({
      roles: ['EMPLOYEE'],
      permissions: SELF_SERVICE_PERMISSIONS,
      tenantDisplayName: null,
    })
    renderLayout()
    const fallbackSidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    expect(within(fallbackSidebar).queryByText('acme')).not.toBeInTheDocument()
  })

  it('does not recompute permission filtering on unrelated re-renders', async () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    const actor = userEvent.setup()
    renderLayout()
    const filterCalls = vi.mocked(canAccessItem)
    const callsAfterMount = filterCalls.mock.calls.length
    expect(callsAfterMount).toBeGreaterThan(0)

    await actor.click(screen.getByRole('button', { name: 'My Workspace' }))
    await actor.click(screen.getByRole('button', { name: 'Collapse sidebar' }))

    expect(filterCalls.mock.calls.length).toBe(callsAfterMount)
  })

  it('persists the collapsed sidebar preference across unmount and reload', async () => {
    authState.user = user({ roles: ['EMPLOYEE'], permissions: SELF_SERVICE_PERMISSIONS })
    const actor = userEvent.setup()
    const first = renderLayout()

    await actor.click(screen.getByRole('button', { name: 'Collapse sidebar' }))
    expect(window.localStorage.getItem('polar.sidebar.collapsed')).toBe('true')
    first.unmount()

    renderLayout()
    expect(screen.getByRole('button', { name: 'Expand sidebar' })).toBeInTheDocument()
  })

  it('shows the same role label in the sidebar footer and the header account menu', async () => {
    authState.user = user({ roles: ['HR_ADMIN'], permissions: HR_ADMIN_PERMISSIONS })
    const actor = userEvent.setup()
    renderLayout()

    const sidebar = screen.getByRole('complementary', { name: 'Primary sidebar' })
    expect(within(sidebar).getByText('HR Admin')).toBeInTheDocument()
    const banner = screen.getByRole('banner')
    await actor.click(within(banner).getByRole('button', { name: /Account menu/ }))
    await waitFor(() =>
      expect(within(banner).getAllByText('HR Admin').length).toBeGreaterThan(0),
    )
  })
})
