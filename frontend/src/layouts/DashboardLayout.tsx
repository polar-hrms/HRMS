import { PLATFORM_ROLES, isPlatformOperator } from '../auth/platformRoles'
import {
  Suspense,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type KeyboardEvent as ReactKeyboardEvent,
  type ReactNode,
} from 'react'
import { useQuery } from '@tanstack/react-query'
import { Outlet, NavLink, Link, useLocation, useNavigate } from 'react-router-dom'
import {
  Activity,
  Archive,
  ArrowLeftRight,
  BarChart3,
  Bell,
  BookOpen,
  Briefcase,
  Building,
  Building2,
  Calendar,
  CalendarCheck,
  CalendarClock,
  CalendarDays,
  CheckCheck,
  CheckSquare,
  ChevronDown,
  ChevronRight,
  ClipboardCheck,
  ClipboardList,
  Clock,
  Coins,
  FileClock,
  FileText,
  GitBranch,
  Globe,
  HeartPulse,
  KeyRound,
  LayoutDashboard,
  Layers,
  Lock,
  LogOut,
  Map,
  MapPin,
  Megaphone,
  Menu as MenuIcon,
  Network,
  Scale,
  ScrollText,
  Search,
  Settings,
  Settings2,
  ShieldAlert,
  ShieldCheck,
  Siren,
  SlidersHorizontal,
  Terminal,
  Timer,
  Trash2,
  User,
  UserPlus,
  Users,
  UsersRound,
  Wallet,
  X,
  type LucideIcon,
} from 'lucide-react'
import { useAuth } from '../auth/AuthContext'
import { primaryRoleLabel } from '../auth/roleLabels'
import { AppErrorBoundary } from '../components/AppErrorBoundary'
import { Avatar } from '../components/ui/Avatar'
import { Badge } from '../components/ui/Badge'
import { Drawer } from '../components/ui/Drawer'
import { Menu } from '../components/ui/Menu'
import { SkeletonPage } from '../components/ui/Skeleton'
import { Tooltip } from '../components/ui/Tooltip'
import { fetchAdminDashboard, fetchManagerDashboard } from '../modules/dashboard/api'
import {
  formatTenantClockSeconds,
  formatTenantDate,
  formatTenantDateTime,
} from '../modules/dashboard/components/dashboardFormat'
import { HeaderNotifications } from '../modules/notifications/HeaderNotifications'
import { SubscriptionLockedScreen } from '../modules/subscription/SubscriptionLockedScreen'
import { useSubscriptionStatus } from '../modules/subscription/useSubscriptionStatus'
import { dashboardKindForRoles } from '../modules/dashboard/dashboardRoles'
import { fetchGlobalSearch } from '../modules/search/api'
import { canAccessItem, isTenantUser } from './sidebarAccess'

interface DashboardLayoutProps {
  children?: ReactNode
}

interface DashboardUser {
  userId: string
  roles: string[]
  permissions: string[]
  tenantDisplayName?: string | null
  tenantSlug?: string | null
  fullName?: string
  email?: string
}

type SidebarAccent = 'orange' | 'blue' | 'green' | 'amber' | 'violet' | 'rose'

const ACCENT_CLASS: Record<SidebarAccent, string> = {
  orange: 'text-[var(--sidebar-accent-orange)]',
  blue: 'text-[var(--sidebar-accent-blue)]',
  green: 'text-[var(--sidebar-accent-green)]',
  amber: 'text-[var(--sidebar-accent-amber)]',
  violet: 'text-[var(--sidebar-accent-violet)]',
  rose: 'text-[var(--sidebar-accent-rose)]',
}

const FOCUS_RING =
  'focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-orange'
// Brand navy (#013D94, ~8.9:1 on white) is the light-surface focus ring.
// Brand orange (#FD6E09) stays on the #061A40 sidebar (above 3:1).
const LIGHT_FOCUS_RING =
  'focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy'
const ACTIVE_ITEM = 'border-brand-orange bg-white/10 text-white'
const INACTIVE_ITEM =
  'border-transparent text-slate-300 hover:bg-white/5 hover:text-white'

// Task 2: routes a tenant user can still open while the subscription is locked.
const LOCKED_ALLOWED_PREFIXES = [
  '/dashboard/settings/subscription',
  '/dashboard/settings/security',
  '/dashboard/notifications',
  '/dashboard/announcements',
  '/dashboard/my-profile',
  '/dashboard/privacy',
]

function isLockedAllowedPath(pathname: string): boolean {
  return LOCKED_ALLOWED_PREFIXES.some(
    (prefix) => pathname === prefix || pathname.startsWith(`${prefix}/`),
  )
}

interface NavigationItem {
  name: string
  href: string
  end: boolean
  icon: LucideIcon
  permission?: string
  anyPermissions?: string[]
  excludePermissions?: string[]
  roles?: string[]
  tenantOnly?: boolean
  /** Queue count rendered as a per-item badge from the shared dashboard query. */
  countKey?: 'leave' | 'regularization'
}

interface NavigationGroup {
  key: string
  title: string
  icon: LucideIcon
  accent: SidebarAccent
  items: NavigationItem[]
}

const DASHBOARD_ITEM: NavigationItem = {
  name: 'Dashboard',
  href: '/dashboard',
  end: true,
  icon: LayoutDashboard,
}

const DASHBOARD_ICON_CLASS = ACCENT_CLASS.orange

const ERASURE_MANAGE_PERMISSION = 'PRIVACY_ERASURE_MANAGE'

// The tree is declarative: groups own their items, and a group disappears when
// permissions hide every item inside it.
const NAVIGATION_GROUPS: NavigationGroup[] = [
  {
    key: 'workspace',
    title: 'My Workspace',
    icon: User,
    accent: 'orange',
    items: [
      {
        name: 'My Profile',
        href: '/dashboard/my-profile',
        end: false,
        permission: 'EMPLOYEE_READ_SELF',
        icon: User,
      },
      {
        name: 'My Attendance',
        href: '/dashboard/attendance/my',
        end: false,
        permission: 'ATTENDANCE_SELF_READ',
        icon: CalendarCheck,
      },
      {
        name: 'My Leave',
        href: '/dashboard/leave/my',
        end: false,
        anyPermissions: ['LEAVE_REQUEST_SELF_READ', 'LEAVE_REQUEST_SELF_CREATE'],
        icon: CalendarDays,
      },
      {
        name: 'My Shift',
        href: '/dashboard/my-shift',
        end: false,
        permission: 'SHIFT_SELF_READ',
        icon: Clock,
      },
      {
        name: 'Shift Swaps',
        href: '/dashboard/shifts/swap',
        end: false,
        anyPermissions: ['SHIFT_SWAP_CREATE', 'SHIFT_SWAP_REVIEW'],
        icon: ArrowLeftRight,
      },
      {
        name: 'My Regularizations',
        href: '/dashboard/attendance/regularization',
        end: false,
        permission: 'ATTENDANCE_REGULARIZATION_SELF_CREATE',
        icon: FileClock,
      },
      {
        name: 'Notifications',
        href: '/dashboard/notifications',
        end: false,
        permission: 'NOTIFICATION_READ',
        icon: Bell,
      },
      {
        name: 'Announcements',
        href: '/dashboard/announcements',
        end: false,
        tenantOnly: true,
        icon: Megaphone,
      },
      {
        name: 'Privacy Notice',
        href: '/dashboard/privacy',
        end: false,
        tenantOnly: true,
        icon: ShieldCheck,
      },
      {
        name: 'Erasure Requests',
        href: '/dashboard/privacy/erasure',
        end: false,
        tenantOnly: true,
        excludePermissions: [ERASURE_MANAGE_PERMISSION],
        icon: Trash2,
      },
    ],
  },
  {
    key: 'people',
    title: 'People',
    icon: Users,
    accent: 'blue',
    items: [
      {
        name: 'My Team',
        href: '/dashboard/my-team',
        end: false,
        permission: 'EMPLOYEE_READ_TEAM',
        icon: Users,
      },
      {
        name: 'Employees',
        href: '/dashboard/employees',
        end: false,
        permission: 'EMPLOYEE_READ',
        icon: UsersRound,
      },
      {
        name: 'Profile Change Requests',
        href: '/dashboard/employee-change-requests',
        end: false,
        permission: 'EMPLOYEE_CHANGE_REQUEST_REVIEW',
        icon: ClipboardCheck,
      },
    ],
  },
  {
    key: 'shifts',
    title: 'Shifts',
    icon: Clock,
    accent: 'green',
    items: [
      {
        name: 'Shifts',
        href: '/dashboard/shifts',
        end: false,
        permission: 'SHIFT_READ',
        icon: CalendarClock,
      },
      {
        name: 'Shift Rotations',
        href: '/dashboard/shifts/rotation-patterns',
        end: false,
        permission: 'SHIFT_READ',
        icon: Layers,
      },
      {
        name: 'Shift Roster',
        href: '/dashboard/shifts/roster',
        end: false,
        anyPermissions: ['SHIFT_ASSIGNMENT_READ', 'SHIFT_ROSTER_TEAM_READ'],
        icon: CalendarDays,
      },
    ],
  },
  {
    key: 'approvals',
    title: 'Approvals',
    icon: CheckSquare,
    accent: 'amber',
    items: [
      {
        name: 'Pending Approvals',
        href: '/dashboard/approvals',
        end: false,
        anyPermissions: [
          'LEAVE_REQUEST_APPROVE',
          'ATTENDANCE_REGULARIZATION_REVIEW',
          'ATTENDANCE_WRITE',
          'SHIFT_SWAP_REVIEW',
        ],
        icon: CheckSquare,
      },
      {
        name: 'Leave Approvals',
        href: '/dashboard/leave/approvals',
        end: false,
        permission: 'LEAVE_REQUEST_APPROVE',
        icon: CheckCheck,
        countKey: 'leave',
      },
      {
        name: 'Regularization Review',
        href: '/dashboard/attendance/regularization/review',
        end: false,
        permission: 'ATTENDANCE_REGULARIZATION_REVIEW',
        icon: ClipboardCheck,
        countKey: 'regularization',
      },
      {
        name: 'Attendance Review',
        href: '/dashboard/attendance/records',
        end: false,
        anyPermissions: ['ATTENDANCE_READ', 'ATTENDANCE_TEAM_READ'],
        icon: ClipboardList,
      },
    ],
  },
  {
    key: 'time-attendance',
    title: 'Time & Attendance',
    icon: CalendarClock,
    accent: 'violet',
    items: [
      {
        name: 'Attendance Policy',
        href: '/dashboard/attendance/policy',
        end: false,
        permission: 'ATTENDANCE_POLICY_WRITE',
        icon: ShieldCheck,
      },
      {
        name: 'Holidays',
        href: '/dashboard/attendance/holidays',
        end: false,
        permission: 'ATTENDANCE_HOLIDAY_WRITE',
        icon: CalendarDays,
      },
      {
        name: 'Period Locks',
        href: '/dashboard/attendance/period-locks',
        end: false,
        permission: 'ATTENDANCE_PERIOD_LOCK_WRITE',
        icon: Lock,
      },
      {
        name: 'Leave Types',
        href: '/dashboard/leave/types',
        end: false,
        permission: 'LEAVE_TYPE_WRITE',
        icon: FileText,
      },
      {
        name: 'Leave Policies',
        href: '/dashboard/leave/policies',
        end: false,
        permission: 'LEAVE_POLICY_WRITE',
        icon: BookOpen,
      },
      {
        name: 'Statutory Leave',
        href: '/dashboard/leave/policies/maternity',
        end: false,
        permission: 'LEAVE_POLICY_WRITE',
        icon: Scale,
      },
      {
        name: 'Leave Encashment',
        href: '/dashboard/leave/encashment',
        end: false,
        permission: 'LEAVE_BALANCE_ADJUST',
        icon: Wallet,
      },
      {
        name: 'Leave Balances',
        href: '/dashboard/leave/balances',
        end: false,
        anyPermissions: [
          'LEAVE_BALANCE_READ',
          'LEAVE_BALANCE_READ_TEAM',
          'LEAVE_BALANCE_ADJUST',
          'LEAVE_BALANCE_INITIALIZE',
        ],
        icon: Coins,
      },
      {
        name: 'Muster Roll',
        href: '/dashboard/attendance/muster',
        end: false,
        anyPermissions: ['ATTENDANCE_READ', 'ATTENDANCE_TEAM_READ'],
        icon: CalendarCheck,
      },
      {
        name: 'Overtime',
        href: '/dashboard/attendance/overtime',
        end: false,
        permission: 'ATTENDANCE_READ',
        icon: Timer,
      },
      {
        name: 'Missing Punches',
        href: '/dashboard/attendance/missing-punches',
        end: false,
        permission: 'ATTENDANCE_READ',
        icon: FileClock,
      },
    ],
  },
  {
    key: 'organization',
    title: 'Organization',
    icon: Building2,
    accent: 'rose',
    items: [
      {
        name: 'Org Masters',
        href: '/dashboard/organization/structure',
        end: false,
        anyPermissions: [
          'ORG_DEPARTMENT_WRITE',
          'ORG_DIVISION_WRITE',
          'ORG_TEAM_WRITE',
          'ORG_JOB_GRADE_WRITE',
          'ORG_COST_CENTER_WRITE',
          'ORG_POSITION_WRITE',
        ],
        icon: Layers,
      },
      {
        name: 'Org Chart',
        href: '/dashboard/organization/chart',
        end: false,
        permission: 'ORG_CHART_READ',
        icon: GitBranch,
      },
      {
        name: 'Organization Profile',
        href: '/dashboard/organization/profile',
        end: false,
        permission: 'ORG_PROFILE_WRITE',
        icon: Building,
      },
      {
        name: 'Departments',
        href: '/dashboard/organization/departments',
        end: false,
        permission: 'ORG_DEPARTMENT_WRITE',
        icon: Network,
      },
      {
        name: 'Designations',
        href: '/dashboard/organization/designations',
        end: false,
        permission: 'ORG_DESIGNATION_WRITE',
        icon: Briefcase,
      },
      {
        name: 'Branches',
        href: '/dashboard/organization/branches',
        end: false,
        permission: 'ORG_BRANCH_WRITE',
        icon: MapPin,
      },
      {
        name: 'Work Locations',
        href: '/dashboard/organization/work-locations',
        end: false,
        permission: 'ORG_WORK_LOCATION_WRITE',
        icon: Map,
      },
      {
        name: 'Employment Types',
        href: '/dashboard/organization/employment-types',
        end: false,
        permission: 'ORG_EMPLOYMENT_TYPE_WRITE',
        icon: FileText,
      },
    ],
  },
  {
    key: 'compliance',
    title: 'Compliance',
    icon: ShieldAlert,
    accent: 'orange',
    items: [
      {
        name: 'Breach Register',
        href: '/dashboard/privacy/breach-incidents',
        end: false,
        permission: 'BREACH_REGISTER_MANAGE',
        icon: Siren,
      },
      {
        name: 'Erasure Requests',
        href: '/dashboard/privacy/erasure',
        end: false,
        tenantOnly: true,
        permission: ERASURE_MANAGE_PERMISSION,
        icon: Trash2,
      },
    ],
  },
  {
    key: 'settings',
    title: 'Settings',
    icon: Settings,
    accent: 'blue',
    items: [
      {
        name: 'Security',
        href: '/dashboard/settings/security',
        end: false,
        permission: 'MFA_MANAGE',
        icon: ShieldCheck,
      },
      {
        name: 'Roles & Permissions',
        href: '/dashboard/settings/roles',
        end: false,
        permission: 'TENANT_SETTINGS_MANAGE',
        icon: KeyRound,
      },
      {
        name: 'Notification Overrides',
        href: '/dashboard/settings/notifications',
        end: false,
        permission: 'TENANT_NOTIFICATION_READ',
        icon: Bell,
      },
      {
        name: 'Subscription & Usage',
        href: '/dashboard/settings/subscription',
        end: false,
        permission: 'TENANT_SETTINGS_MANAGE',
        icon: Wallet,
      },
      {
        name: 'Billing & Invoices',
        href: '/dashboard/settings/billing',
        end: false,
        permission: 'TENANT_SETTINGS_MANAGE',
        icon: Wallet,
      },
      {
        name: 'Data Retention',
        href: '/dashboard/settings/retention',
        end: false,
        permission: 'TENANT_SETTINGS_MANAGE',
        icon: Archive,
      },
      {
        name: 'Labour Code Config',
        href: '/dashboard/settings/labour-code',
        end: false,
        permission: 'TENANT_SETTINGS_MANAGE',
        icon: Scale,
      },
      {
        name: 'Custom Fields',
        href: '/dashboard/settings/custom-fields',
        end: false,
        anyPermissions: ['TENANT_SETTINGS_MANAGE', 'ORG_PROFILE_WRITE'],
        icon: SlidersHorizontal,
      },
      {
        name: 'Onboarding Template',
        href: '/dashboard/settings/onboarding',
        end: false,
        anyPermissions: ['TENANT_SETTINGS_MANAGE', 'ORG_PROFILE_WRITE'],
        icon: ClipboardList,
      },
      {
        name: 'Letter Templates',
        href: '/dashboard/settings/letter-templates',
        end: false,
        anyPermissions: ['TENANT_SETTINGS_MANAGE', 'ORG_PROFILE_WRITE'],
        icon: FileText,
      },
    ],
  },
  {
    key: 'system',
    title: 'System & Logs',
    icon: Terminal,
    accent: 'green',
    items: [
      {
        name: 'Operations',
        href: '/dashboard/operations',
        end: false,
        permission: 'SCHEDULER_JOB_RUN',
        icon: Activity,
      },
      {
        name: 'Reports',
        href: '/dashboard/reports',
        end: false,
        anyPermissions: [
          'EMPLOYEE_READ',
          'EMPLOYEE_READ_TEAM',
          'ATTENDANCE_READ',
          'ATTENDANCE_TEAM_READ',
          'LEAVE_BALANCE_READ',
          'LEAVE_BALANCE_READ_TEAM',
          'SHIFT_ASSIGNMENT_READ',
          'AUDIT_LOG_READ',
        ],
        icon: BarChart3,
      },
      {
        name: 'Audit Log',
        href: '/dashboard/audit-log',
        end: false,
        permission: 'AUDIT_LOG_READ',
        icon: ScrollText,
      },
    ],
  },
  {
    key: 'platform',
    title: 'Platform',
    icon: Layers,
    accent: 'rose',
    items: [
      {
        name: 'Tenants',
        href: '/dashboard/platform/tenants',
        end: false,
        roles: PLATFORM_ROLES,
        icon: Building2,
      },
      {
        name: 'Billing Overview',
        href: '/dashboard/platform/billing',
        end: false,
        roles: PLATFORM_ROLES,
        icon: BarChart3,
      },
      {
        name: 'Platform Settings',
        href: '/dashboard/platform/settings',
        end: false,
        roles: PLATFORM_ROLES,
        icon: Settings,
      },
      {
        name: 'Feature Catalog',
        href: '/dashboard/platform/features',
        end: false,
        roles: PLATFORM_ROLES,
        icon: FileText,
      },
      {
        name: 'Privacy & Retention',
        href: '/dashboard/platform/compliance',
        end: false,
        roles: PLATFORM_ROLES,
        icon: ShieldCheck,
      },
      {
        name: 'Support & Announcements',
        href: '/dashboard/platform/support',
        end: false,
        roles: PLATFORM_ROLES,
        icon: Bell,
      },
      {
        name: 'Global Masters',
        href: '/dashboard/platform/masters',
        end: false,
        roles: PLATFORM_ROLES,
        icon: Globe,
      },
      {
        name: 'Subscription Plans',
        href: '/dashboard/platform/plans',
        end: false,
        roles: PLATFORM_ROLES,
        icon: Wallet,
      },
      {
        name: 'Notification Templates',
        href: '/dashboard/platform/notifications',
        end: false,
        roles: PLATFORM_ROLES,
        icon: Bell,
      },
      {
        name: 'Workflow Templates',
        href: '/dashboard/platform/workflows',
        end: false,
        roles: PLATFORM_ROLES,
        icon: GitBranch,
      },
      {
        name: 'Breach Register',
        href: '/dashboard/platform/breach-incidents',
        end: false,
        roles: PLATFORM_ROLES,
        icon: Siren,
      },
      {
        name: 'Platform Audit',
        href: '/dashboard/platform/audit',
        end: false,
        roles: PLATFORM_ROLES,
        icon: ScrollText,
      },
      {
        name: 'System Health',
        href: '/dashboard/platform/health',
        end: false,
        roles: PLATFORM_ROLES,
        icon: HeartPulse,
      },
      {
        name: 'Platform Security',
        href: '/dashboard/platform/security',
        end: false,
        roles: PLATFORM_ROLES,
        icon: ShieldCheck,
      },
    ],
  },
]

const COLLAPSE_KEY = 'polar.sidebar.collapsed'
const OPEN_GROUP_KEY_PREFIX = 'polar.sidebar.openGroup.'

function readCollapsed(): boolean {
  try {
    return window.localStorage.getItem(COLLAPSE_KEY) === 'true'
  } catch {
    return false
  }
}

function readOpenGroup(userId: string | undefined): string | null {
  if (!userId) {
    return null
  }
  try {
    return window.localStorage.getItem(`${OPEN_GROUP_KEY_PREFIX}${userId}`)
  } catch {
    return null
  }
}

function writeOpenGroup(userId: string | undefined, key: string | null) {
  if (!userId) {
    return
  }
  try {
    const storageKey = `${OPEN_GROUP_KEY_PREFIX}${userId}`
    if (key) {
      window.localStorage.setItem(storageKey, key)
    } else {
      window.localStorage.removeItem(storageKey)
    }
  } catch {
    // Storage can be unavailable (private mode); the preference is cosmetic.
  }
}

function isHrefActive(pathname: string, href: string, end: boolean): boolean {
  return end ? pathname === href : pathname === href || pathname.startsWith(`${href}/`)
}

function formatSidebarDateTime(
  value: Date,
  timezone?: string | null,
): {
  date: string
  time: string
  compactDate: string
  compactTime: string
  period: string
} {
  // Shared dashboard date utilities: readable weekday date, live 12-hour
  // clock with seconds and the compact DD-MM-YY date for the collapsed rail.
  const [, compactFull] = formatTenantDateTime(value, timezone).split(', ')
  const [day = '', month = '', year = ''] = (compactFull ?? '').split('-')
  const time = formatTenantClockSeconds(value, timezone)
  const [clock = '', period = ''] = time.split(' ')
  return {
    date: formatTenantDate(value, timezone),
    time,
    compactDate: `${day}-${month}-${year.slice(-2)}`,
    compactTime: clock,
    period,
  }
}

function groupKeyForPath(
  pathname: string,
  groups: typeof NAVIGATION_GROUPS = NAVIGATION_GROUPS,
): string | null {
  const group = groups.find((candidate) =>
    candidate.items.some((item) => isHrefActive(pathname, item.href, item.end)),
  )
  return group?.key ?? null
}

/**
 * Isolated live clock. It ticks at each second boundary and is not announced by
 * a live region: per-second changes would spam screen readers; the visible
 * text stays readable on demand.
 */
function SidebarClock({ collapsed, timezone }: { collapsed: boolean; timezone: string }) {
  const [now, setNow] = useState<Date>(() => new Date())

  useEffect(() => {
    let intervalId: number | undefined
    const timeoutId = window.setTimeout(() => {
      setNow(new Date())
      intervalId = window.setInterval(() => setNow(new Date()), 1000)
    }, 1000 - (Date.now() % 1000))
    return () => {
      window.clearTimeout(timeoutId)
      if (intervalId !== undefined) {
        window.clearInterval(intervalId)
      }
    }
  }, [])

  const clock = formatSidebarDateTime(now, timezone)
  if (collapsed) {
    return (
      <div
        className="flex w-full flex-col items-center gap-0.5 overflow-hidden text-center font-medium leading-[1.15] text-slate-100 tabular-nums"
        title={`${clock.date}, ${clock.time}`}
      >
        <span className="block w-full whitespace-nowrap text-center text-[10px] tabular-nums">
          {clock.compactDate}
        </span>
        <span className="block w-full whitespace-nowrap text-center text-[10px] tabular-nums">
          {clock.compactTime}
        </span>
        <span className="block w-full whitespace-nowrap text-center text-[9px] uppercase tabular-nums">
          {clock.period}
        </span>
      </div>
    )
  }
  return (
    <div
      className="flex flex-col items-center justify-center gap-1 text-center text-[12px] font-medium leading-tight text-slate-100 tabular-nums"
      title={`${clock.date}, ${clock.time}`}
    >
      <span className="inline-flex items-center justify-center gap-1.5 whitespace-nowrap">
        <Calendar className="h-3.5 w-3.5 shrink-0 text-slate-300" aria-hidden="true" />
        <span className="tabular-nums">{clock.date}</span>
      </span>
      <span className="inline-flex items-center justify-center gap-1.5 whitespace-nowrap">
        <Clock className="h-3.5 w-3.5 shrink-0 text-slate-300" aria-hidden="true" />
        <span className="tabular-nums">{clock.time}</span>
      </span>
    </div>
  )
}

function SidebarBadge({ count, label }: { count: number; label: string }) {
  if (count <= 0) {
    return null
  }
  return (
    <>
      <span aria-hidden="true" className="shrink-0">
        <Badge
          tone="errorSolid"
          className="!min-w-[1.5rem] !justify-center !px-1.5 !py-0 !text-[10px] !leading-4"
        >
          {count > 99 ? '99+' : count}
        </Badge>
      </span>
      <span className="sr-only">{label}</span>
    </>
  )
}

interface SidebarFlyoutProps {
  group: NavigationGroup
  /** Viewport top of the trigger; the flyout clamps from its measured height. */
  anchorTop: number
  /** Set when the popup was opened from the keyboard so it can take focus. */
  initialFocus: 'first' | 'last' | null
  leaveCount: number
  regularizationCount: number
  onHoverChange: (hovering: boolean) => void
  onNavigate: () => void
  onDismiss: () => void
}

/**
 * Collapsed-rail flyout. It stays a labelled group of links (not an ARIA menu).
 * Tab is contained inside the popup while it is open; Escape closes it and
 * returns focus to its trigger.
 */
function SidebarFlyout({
  group,
  anchorTop,
  initialFocus,
  leaveCount,
  regularizationCount,
  onHoverChange,
  onNavigate,
  onDismiss,
}: SidebarFlyoutProps) {
  const listRef = useRef<HTMLUListElement | null>(null)
  const containerRef = useRef<HTMLDivElement | null>(null)
  const focusTaken = useRef(false)
  const titleId = `sidebar-flyout-title-${group.key}`
  const [top, setTop] = useState(() => Math.max(anchorTop - 8, 8))

  useLayoutEffect(() => {
    const height = containerRef.current?.offsetHeight ?? 0
    const maxTop = Math.max(window.innerHeight - height - 8, 8)
    setTop(Math.min(Math.max(anchorTop - 8, 8), maxTop))
  }, [anchorTop, group.key, group.items.length])

  // A ref callback rather than an effect: a keyboard open needs focus as soon as
  // the list exists, and `focusTaken` stops later renders from dragging focus
  // back to the first item.
  const attachList = (node: HTMLUListElement | null) => {
    listRef.current = node
    if (!node || !initialFocus || focusTaken.current) {
      return
    }
    focusTaken.current = true
    const links = node.querySelectorAll<HTMLAnchorElement>('a[href]')
    const target = initialFocus === 'first' ? links[0] : links[links.length - 1]
    target?.focus()
  }

  const focusLink = (where: 'first' | 'last' | 'next' | 'prev') => {
    const links = listRef.current?.querySelectorAll<HTMLAnchorElement>('a[href]')
    if (!links || links.length === 0) {
      return
    }
    if (where === 'first' || where === 'last') {
      links[where === 'first' ? 0 : links.length - 1]?.focus()
      return
    }
    const index = Array.prototype.findIndex.call(
      links,
      (link: HTMLAnchorElement) => link === document.activeElement,
    )
    const step = where === 'next' ? 1 : -1
    const nextIndex = index === -1 ? 0 : Math.min(Math.max(index + step, 0), links.length - 1)
    links[nextIndex]?.focus()
  }

  const handleKeyDown = (event: ReactKeyboardEvent<HTMLDivElement>) => {
    if (event.key === 'Escape') {
      event.stopPropagation()
      onDismiss()
      return
    }
    if (event.key === 'Tab') {
      const links = listRef.current?.querySelectorAll<HTMLAnchorElement>('a[href]')
      if (!links || links.length === 0) {
        return
      }
      const first = links[0]!
      const last = links[links.length - 1]!
      const active = document.activeElement
      if (event.shiftKey) {
        if (active === first || !Array.prototype.includes.call(links, active)) {
          event.preventDefault()
          last.focus()
        }
      } else if (active === last || !Array.prototype.includes.call(links, active)) {
        event.preventDefault()
        first.focus()
      }
      return
    }
    if (
      event.key !== 'ArrowDown' &&
      event.key !== 'ArrowUp' &&
      event.key !== 'Home' &&
      event.key !== 'End'
    ) {
      return
    }
    event.preventDefault()
    if (event.key === 'ArrowDown') {
      focusLink('next')
    } else if (event.key === 'ArrowUp') {
      focusLink('prev')
    } else if (event.key === 'Home') {
      focusLink('first')
    } else {
      focusLink('last')
    }
  }

  return (
    <div
      ref={containerRef}
      id="sidebar-flyout"
      data-sidebar-flyout=""
      role="group"
      aria-labelledby={titleId}
      style={{ top, left: 'var(--sidebar-width-collapsed)' }}
      className="sidebar-scrollbar fixed z-50 max-h-[calc(100vh-1rem)] w-60 max-w-[calc(100vw-1rem)] overflow-y-auto overscroll-contain rounded-lg border border-white/10 bg-brand-sidebar p-1.5 shadow-xl ring-1 ring-black/30"
      onMouseEnter={() => onHoverChange(true)}
      onMouseLeave={() => onHoverChange(false)}
      onKeyDown={handleKeyDown}
    >
      <p
        id={titleId}
        className="px-3 pb-1.5 pt-1 text-[11px] font-semibold uppercase tracking-wider text-white/50"
      >
        {group.title}
      </p>
      <ul ref={attachList} className="space-y-0.5">
        {group.items.map((item) => {
          const Icon = item.icon
          const count =
            item.countKey === 'leave'
              ? leaveCount
              : item.countKey === 'regularization'
                ? regularizationCount
                : 0
          return (
            <li key={item.href}>
              <NavLink
                to={item.href}
                end={item.end}
                aria-label={count > 0 ? item.name : undefined}
                onClick={onNavigate}
                className={({ isActive }) =>
                  `flex items-center gap-2 rounded-md border-l-4 py-2 pl-2.5 pr-2 text-[12px] font-medium transition-colors motion-reduce:transition-none ${FOCUS_RING} ${
                    isActive ? ACTIVE_ITEM : INACTIVE_ITEM
                  }`
                }
              >
                <Icon
                  className={`h-4 w-4 shrink-0 ${ACCENT_CLASS[group.accent]}`}
                  strokeWidth={2}
                  aria-hidden="true"
                />
                <span className="min-w-0 flex-1 truncate">{item.name}</span>{' '}
                <SidebarBadge
                  count={count}
                  label={`${count} ${item.countKey === 'leave' ? 'leave' : 'regularization'} pending`}
                />
              </NavLink>
            </li>
          )
        })}
      </ul>
    </div>
  )
}

interface SearchEntry {
  name: string
  href: string
  /** Owning navigation group, shown as the result's secondary line. */
  groupTitle: string
  icon: LucideIcon
  iconClassName?: string
}

interface SearchResult {
  id: string
  name: string
  subtitle: string
  href: string
  icon: LucideIcon
  iconClassName?: string
}

/**
 * Header search. It filters the pages and actions this account can open (the
 * same gated tree the sidebar renders), searches employees through the
 * existing employee API when the caller has EMPLOYEE_READ, navigates on click
 * or Enter, and can be focused from anywhere with Ctrl+K (or `/`).
 */
function HeaderSearch({
  entries,
  onNavigate,
  canSearchEmployees = false,
}: {
  entries: SearchEntry[]
  onNavigate: (href: string) => void
  canSearchEmployees?: boolean
}) {
  const [query, setQuery] = useState('')
  const [debounced, setDebounced] = useState('')
  const [open, setOpen] = useState(false)
  const [activeIndex, setActiveIndex] = useState(0)
  const inputRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(query.trim()), 250)
    return () => window.clearTimeout(timer)
  }, [query])

  const trimmed = query.trim().toLowerCase()
  const pageResults: SearchResult[] = trimmed
    ? entries
        .filter((entry) => entry.name.toLowerCase().includes(trimmed))
        .slice(0, 6)
        .map((entry) => ({
          id: `page-${entry.name}-${entry.href}`,
          name: entry.name,
          subtitle: entry.groupTitle,
          href: entry.href,
          icon: entry.icon,
          iconClassName: entry.iconClassName,
        }))
    : []

  const globalSearchQuery = useQuery({
    queryKey: ['header-global-search', debounced],
    queryFn: () => fetchGlobalSearch(debounced),
    enabled: canSearchEmployees && debounced.length >= 2,
    staleTime: 30_000,
    retry: false,
  })

  const remoteResults: SearchResult[] =
    canSearchEmployees && trimmed.length >= 2
      ? (globalSearchQuery.data?.results ?? []).map((item) => ({
          id: `${item.type.toLowerCase()}-${item.id}`,
          name: item.title,
          subtitle: item.subtitle,
          href: item.deepLink,
          icon: item.type === 'EMPLOYEE' ? User : Search,
          iconClassName:
            item.type === 'EMPLOYEE' ? 'text-violet-500' : 'text-brand-navy',
        }))
      : []

  const results = [...pageResults, ...remoteResults].slice(0, 10)
  const showResults = open && trimmed !== ''

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null
      const tag = target?.tagName
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || target?.isContentEditable) {
        return
      }
      const isShortcut =
        (event.key.toLowerCase() === 'k' && (event.ctrlKey || event.metaKey)) ||
        (event.key === '/' && !event.ctrlKey && !event.metaKey && !event.altKey)
      if (!isShortcut) {
        return
      }
      event.preventDefault()
      inputRef.current?.focus()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [])

  const choose = (entry: SearchResult) => {
    setQuery('')
    setDebounced('')
    setOpen(false)
    inputRef.current?.blur()
    onNavigate(entry.href)
  }

  const handleKeyDown = (event: ReactKeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Escape') {
      setOpen(false)
      setQuery('')
      event.currentTarget.blur()
      return
    }
    if (results.length === 0) {
      return
    }
    if (event.key === 'ArrowDown') {
      event.preventDefault()
      setOpen(true)
      setActiveIndex((index) => (index + 1) % results.length)
      return
    }
    if (event.key === 'ArrowUp') {
      event.preventDefault()
      setOpen(true)
      setActiveIndex((index) => (index - 1 + results.length) % results.length)
      return
    }
    if (event.key === 'Enter' && showResults) {
      event.preventDefault()
      const entry = results[Math.min(activeIndex, results.length - 1)]
      if (entry) {
        choose(entry)
      }
    }
  }

  return (
    <div className="relative hidden w-full max-w-[328px] md:block">
      <Search
        className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-text-muted"
        aria-hidden="true"
      />
      <input
        ref={inputRef}
        type="text"
        role="combobox"
        aria-label="Search pages, modules and actions"
        aria-expanded={showResults}
        aria-controls="header-search-results"
        aria-autocomplete="list"
        aria-activedescendant={
          showResults && results.length > 0 ? `header-search-result-${activeIndex}` : undefined
        }
        value={query}
        placeholder={canSearchEmployees ? "Search employees, modules, actions..." : "Search modules and actions..."}
        onChange={(event) => {
          setQuery(event.target.value)
          setActiveIndex(0)
          setOpen(true)
        }}
        onFocus={() => setOpen(true)}
        onBlur={() => setOpen(false)}
        onKeyDown={handleKeyDown}
        className="h-10 w-full rounded-full border border-border-default bg-surface-muted pl-9 pr-16 text-sm text-text-primary placeholder:text-text-muted transition-colors focus:border-brand-navy/40 focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-navy/15"
      />
      <kbd className="pointer-events-none absolute right-2.5 top-1/2 hidden -translate-y-1/2 rounded border border-border-default bg-white px-1.5 py-0.5 text-[10px] font-medium leading-none text-text-muted lg:block">
        Ctrl K
      </kbd>
      {showResults && (
        <div className="absolute left-0 right-0 top-full z-50 mt-2 overflow-hidden rounded-xl border border-border-default bg-white p-1 shadow-lg">
          {results.length === 0 ? (
            <p className="px-3 py-2 text-sm text-text-muted">
              {globalSearchQuery.isFetching && trimmed.length >= 2
                ? 'Searching…'
                : `No results match “${query.trim()}”.`}
            </p>
          ) : (
            <ul id="header-search-results" role="listbox" aria-label="Search results">
              {results.map((entry, index) => {
                const Icon = entry.icon
                return (
                  <li key={entry.id} role="none">
                    <button
                      id={`header-search-result-${index}`}
                      type="button"
                      role="option"
                      aria-selected={index === activeIndex}
                      // Keep focus in the input so the click lands before blur closes the list.
                      onMouseDown={(event) => event.preventDefault()}
                      onMouseEnter={() => setActiveIndex(index)}
                      onClick={() => choose(entry)}
                      className={`flex w-full items-center gap-2.5 rounded-lg px-2.5 py-2 text-left transition-colors ${
                        index === activeIndex ? 'bg-surface-muted' : ''
                      }`}
                    >
                      <Icon
                        className={`h-4 w-4 shrink-0 ${entry.iconClassName ?? 'text-text-muted'}`}
                        aria-hidden="true"
                      />
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-sm font-medium text-text-primary">
                          {entry.name}
                        </span>
                        <span className="block truncate text-xs text-text-muted">
                          {entry.subtitle}
                        </span>
                      </span>
                    </button>
                  </li>
                )
              })}
            </ul>
          )}
        </div>
      )}
    </div>
  )
}

export function DashboardLayout({ children }: DashboardLayoutProps) {
  const navigate = useNavigate()
  const location = useLocation()
  const { user: authUser, logout } = useAuth()
  const user = authUser as DashboardUser | null
  const { data: subscriptionStatus } = useSubscriptionStatus()
  const tenantViewer = isTenantUser(authUser)
  const subscriptionLocked = tenantViewer && !!subscriptionStatus?.locked
  const showLockedScreen =
    subscriptionLocked && !isLockedAllowedPath(location.pathname)
  const showTrialBanner =
    tenantViewer &&
    !!subscriptionStatus &&
    !subscriptionStatus.locked &&
    subscriptionStatus.status === 'TRIAL'
  const canManageSubscription =
    user?.permissions.includes('TENANT_SETTINGS_MANAGE') ?? false
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const [collapsed, setCollapsed] = useState(readCollapsed)
  const [openGroup, setOpenGroup] = useState<{ entryKey: string; key: string | null } | null>(null)
  const [storedOpenGroup, setStoredOpenGroup] = useState<string | null>(() =>
    readOpenGroup(user?.userId),
  )
  const [flyout, setFlyout] = useState<{
    key: string
    anchorTop: number
    entryKey: string
    focus: 'first' | 'last' | null
  } | null>(null)
  const flyoutCloseTimer = useRef<number | null>(null)
  const activeLinkRef = useRef<HTMLAnchorElement | null>(null)

  // Shares the cached dashboard query: admins read tenant-scoped counts from
  // the admin dashboard; managers read team-scoped counts from the manager
  // dashboard. Badge visibility derives from approval permissions only.
  const dashboardKind = user ? dashboardKindForRoles(user.roles) : null
  const isManagerDashboard = dashboardKind === 'manager'
  const canApproveLeave = user?.permissions.includes('LEAVE_REQUEST_APPROVE') ?? false
  const canReviewRegularizations =
    user?.permissions.includes('ATTENDANCE_REGULARIZATION_REVIEW') ?? false
  const canSeeApprovalBadges = canApproveLeave || canReviewRegularizations
  const adminBadgeQuery = useQuery({
    queryKey: ['dashboard', 'admin'],
    queryFn: fetchAdminDashboard,
    enabled: canSeeApprovalBadges && !isManagerDashboard,
    staleTime: 60_000,
    refetchOnWindowFocus: true,
  })
  const managerBadgeQuery = useQuery({
    queryKey: ['dashboard', 'manager'],
    queryFn: fetchManagerDashboard,
    enabled: canSeeApprovalBadges && isManagerDashboard,
    staleTime: 60_000,
    refetchOnWindowFocus: true,
  })
  const badgeQueryData = isManagerDashboard
    ? managerBadgeQuery.data
    : adminBadgeQuery.data
  // Tenant timezone from the cached admin dashboard; Indian default otherwise.
  const tenantTimezone = (!isManagerDashboard && adminBadgeQuery.data?.timezone) || 'Asia/Kolkata'
  const pendingLeaveCount = canApproveLeave
    ? isManagerDashboard
      ? (managerBadgeQuery.data?.pendingTeamApprovals?.leaveRequests ?? 0)
      : (adminBadgeQuery.data?.leave?.pendingApprovals ?? 0)
    : 0
  const pendingRegularizationCount = canReviewRegularizations
    ? isManagerDashboard
      ? (managerBadgeQuery.data?.pendingTeamApprovals?.regularizations ?? 0)
      : (adminBadgeQuery.data?.pendingRegularizations ?? 0)
    : 0
  const pendingApprovalBadge = pendingLeaveCount + pendingRegularizationCount
  const pendingBadgeParts = [
    pendingLeaveCount > 0 ? `${pendingLeaveCount} leave` : null,
    pendingRegularizationCount > 0 ? `${pendingRegularizationCount} regularization` : null,
  ].filter((part): part is string => part !== null)
  const pendingBadgeSummary =
    pendingBadgeParts.length > 0 ? `${pendingBadgeParts.join(', ')} pending` : ''
  const pendingLeaveBadge = canApproveLeave ? pendingLeaveCount : null
  const pendingRegularizationBadge = canReviewRegularizations
    ? pendingRegularizationCount
    : null

  useEffect(() => {
    try {
      window.localStorage.setItem(COLLAPSE_KEY, String(collapsed))
    } catch {
      // Storage can be unavailable (private mode); the preference is cosmetic.
    }
  }, [collapsed])

  // Gate every item first, then drop any group left empty. Memoized so the
  // permission filtering is not recomputed on unrelated renders.
  const rolesKey = user?.roles.join(',') ?? ''
  const permissionsKey = user?.permissions.join(',') ?? ''
  const visibleGroups = useMemo(
    () =>
      NAVIGATION_GROUPS.map((group) => ({
        ...group,
        items: group.items.filter((item) => canAccessItem(item, user)),
      })).filter((group) => group.items.length > 0),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [user?.userId, rolesKey, permissionsKey],
  )

  const visibleItems = useMemo(
    () => [...visibleGroups.flatMap((group) => group.items), DASHBOARD_ITEM],
    [visibleGroups],
  )
  const currentItem = visibleItems
    .filter((item) => isHrefActive(location.pathname, item.href, item.end))
    .sort((a, b) => b.href.length - a.href.length)[0]
  const currentGroup = currentItem
    ? visibleGroups.find((group) => group.items.includes(currentItem))
    : undefined

  // The active route's group takes precedence; otherwise the last open group
  // stored for this user is restored.
  const activeGroupKey = groupKeyForPath(location.pathname, visibleGroups)
  const expandedGroup =
    openGroup && openGroup.entryKey === location.key
      ? openGroup.key
      : (activeGroupKey ?? storedOpenGroup)

  // Scroll the active link into view whenever the route or its open group changes.
  useEffect(() => {
    activeLinkRef.current?.scrollIntoView?.({ block: 'nearest' })
  }, [location.pathname, expandedGroup])

  // A flyout belongs to the entry it was opened on, so any navigation dismisses it.
  const activeFlyout = flyout?.entryKey === location.key ? flyout : null

  const cancelFlyoutClose = () => {
    if (flyoutCloseTimer.current !== null) {
      window.clearTimeout(flyoutCloseTimer.current)
      flyoutCloseTimer.current = null
    }
  }

  const showFlyout = (
    key: string,
    triggerTop: number,
    focus: 'first' | 'last' | null = null,
  ) => {
    cancelFlyoutClose()
    setFlyout({
      key,
      anchorTop: triggerTop,
      entryKey: location.key,
      focus,
    })
  }

  // Escape inside the popup closes it and hands focus back to its rail button.
  const dismissFlyout = () => {
    const key = activeFlyout?.key
    setFlyout(null)
    if (key) {
      document.getElementById(`sidebar-flyout-trigger-${key}`)?.focus()
    }
  }

  // Arrow keys on the rail button move into an already open popup, or open it
  // at the first/last item when it is still closed.
  const focusFlyoutEdge = (where: 'first' | 'last') => {
    const links = document
      .getElementById('sidebar-flyout')
      ?.querySelectorAll<HTMLAnchorElement>('a[href]')
    if (!links || links.length === 0) {
      return false
    }
    links[where === 'first' ? 0 : links.length - 1]?.focus()
    return true
  }

  const scheduleFlyoutClose = () => {
    cancelFlyoutClose()
    flyoutCloseTimer.current = window.setTimeout(() => setFlyout(null), 120)
  }

  useEffect(() => cancelFlyoutClose, [])

  useEffect(() => {
    if (!activeFlyout) {
      return
    }
    const onPointerDown = (event: MouseEvent) => {
      const target = event.target as HTMLElement | null
      if (
        target?.closest('[data-sidebar-flyout]') ||
        target?.closest('[data-flyout-trigger]')
      ) {
        return
      }
      setFlyout(null)
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setFlyout(null)
      }
    }
    document.addEventListener('mousedown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('mousedown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [activeFlyout])

  const handleLogout = async () => {
    await logout()
    navigate('/login', { replace: true })
  }

  const tenantContextName = user?.tenantDisplayName ?? user?.tenantSlug ?? null
  const tenantLabel = tenantContextName ?? 'Platform Administration'
  const displayName = user?.fullName || user?.email || 'User'

  const accountMenuItems = user
    ? [
        ...(user.permissions.includes('EMPLOYEE_READ_SELF') || isPlatformOperator(user)
          ? [{ label: 'My profile', onSelect: () => navigate('/dashboard/my-profile') }]
          : []),
        ...(user.permissions.includes('EMPLOYEE_READ_TEAM')
          ? [{ label: 'My team', onSelect: () => navigate('/dashboard/my-team') }]
          : []),
        {
          label: 'Sign out',
          destructive: true,
          icon: <LogOut className="h-4 w-4" aria-hidden="true" />,
          onSelect: () => void handleLogout(),
        },
      ]
    : []

  // The header dropdown is its own list: it points at the profile page and a
  // settings placeholder, so it stays useful even for self-service accounts.
  const headerMenuItems = user
    ? [
        {
          label: 'Profile',
          icon: <User className="h-3.5 w-3.5" aria-hidden="true" />,
          onSelect: () => navigate('/dashboard/my-profile'),
        },
        {
          label: 'Account Settings',
          icon: <Settings className="h-3.5 w-3.5" aria-hidden="true" />,
          onSelect: () => navigate('/dashboard/my-profile'),
        },
        {
          label: 'Sign out',
          className: 'text-red-500 hover:bg-red-50',
          separatorBefore: true,
          icon: <LogOut className="h-3.5 w-3.5" aria-hidden="true" />,
          onSelect: () => void handleLogout(),
        },
      ]
    : []

  const roleLabel = primaryRoleLabel(user?.roles ?? [])
  const permissions = user?.permissions ?? []
  const can = (permission: string) => permissions.includes(permission)
  const actionEntries: SearchEntry[] = [
    ...(can('EMPLOYEE_WRITE')
      ? [
          {
            name: 'Add Employee',
            href: '/dashboard/employees/new',
            groupTitle: 'Quick action',
            icon: UserPlus,
            iconClassName: ACCENT_CLASS.blue,
          },
        ]
      : []),
    ...(can('LEAVE_REQUEST_APPROVE')
      ? [
          {
            name: 'Manage Leave',
            href: '/dashboard/leave/approvals',
            groupTitle: 'Quick action',
            icon: CalendarDays,
            iconClassName: ACCENT_CLASS.green,
          },
        ]
      : []),
    ...(can('LEAVE_REQUEST_APPROVE') || can('ATTENDANCE_REGULARIZATION_REVIEW')
      ? [
          {
            name: 'View Approvals',
            href: can('LEAVE_REQUEST_APPROVE')
              ? '/dashboard/leave/approvals'
              : '/dashboard/attendance/regularization/review',
            groupTitle: 'Quick action',
            icon: CheckCheck,
            iconClassName: ACCENT_CLASS.amber,
          },
        ]
      : []),
    ...(can('AUDIT_LOG_READ') || can('ATTENDANCE_READ')
      ? [
          {
            // There is no reports module yet, so the label names the real target.
            name: can('AUDIT_LOG_READ') ? 'Audit Log' : 'Attendance Records',
            href: can('AUDIT_LOG_READ')
              ? '/dashboard/audit-log'
              : '/dashboard/attendance/records',
            groupTitle: 'Quick action',
            icon: can('AUDIT_LOG_READ') ? ScrollText : ClipboardList,
            iconClassName: ACCENT_CLASS.violet,
          },
        ]
      : []),
    ...(can('ORG_PROFILE_READ') || can('ORG_DEPARTMENT_READ')
      ? [
          {
            name: 'Organization Setup',
            href: can('ORG_PROFILE_READ')
              ? '/dashboard/organization/profile'
              : '/dashboard/organization/structure',
            groupTitle: 'Quick action',
            icon: Settings2,
            iconClassName: ACCENT_CLASS.orange,
          },
        ]
      : []),
  ]
  const actionSearchEntries = actionEntries.filter(
    (action) =>
      !visibleItems.some(
        (item) => item.name === action.name && item.href === action.href,
      ),
  )
  const searchEntries: SearchEntry[] = [
    {
      name: DASHBOARD_ITEM.name,
      href: DASHBOARD_ITEM.href,
      groupTitle: 'Overview',
      icon: DASHBOARD_ITEM.icon,
      iconClassName: DASHBOARD_ICON_CLASS,
    },
    ...visibleGroups.flatMap((group) =>
      group.items.map((item) => ({
        name: item.name,
        href: item.href,
        groupTitle: group.title,
        icon: item.icon,
        iconClassName: ACCENT_CLASS[group.accent],
      })),
    ),
    ...actionSearchEntries,
  ]

  const itemCount = (item: NavigationItem): number => {
    if (item.countKey === 'leave') {
      return pendingLeaveCount
    }
    if (item.countKey === 'regularization') {
      return pendingRegularizationCount
    }
    return 0
  }
  const itemCountLabel = (item: NavigationItem): string => {
    const count = itemCount(item)
    const name = item.countKey === 'leave' ? 'leave' : 'regularization'
    return `${count} ${name} pending`
  }

  const sidebarContent = (isCollapsed: boolean, closeOnNavigate: boolean) => {
    const closeDrawer = closeOnNavigate ? () => setSidebarOpen(false) : undefined
    const flyoutGroup = activeFlyout
      ? visibleGroups.find((group) => group.key === activeFlyout.key)
      : undefined

    return (
      <>
        {isCollapsed ? (
          <div className="flex shrink-0 flex-col items-center gap-1 overflow-hidden border-b border-white/10 px-0.5 py-1.5">
            <Link
              to="/dashboard"
              aria-label="POLAR HRMS dashboard"
              className={`flex items-center justify-center rounded-lg ${FOCUS_RING}`}
            >
              <img
                src="/brand/polar-hrms-icon.png"
                alt="POLAR HRMS"
                className="h-10 w-auto rounded-lg object-contain"
              />
            </Link>
            <SidebarClock collapsed timezone={tenantTimezone} />
          </div>
        ) : (
          <div className="shrink-0 border-b border-white/10 px-3 py-2.5">
            <div
              className={`relative flex w-full items-center justify-center ${
                closeOnNavigate ? 'pr-7' : ''
              }`}
            >
              <Link
                to="/dashboard"
                className={`flex min-w-0 w-full items-center justify-center rounded-lg ${FOCUS_RING}`}
                aria-label="POLAR HRMS dashboard"
                onClick={closeDrawer}
              >
                <img
                  src="/brand/polar-hrms-logo-transparent.png"
                  alt="POLAR HRMS"
                  className={`h-auto w-full object-contain ${
                    closeOnNavigate ? 'max-w-[140px]' : 'max-w-[164px]'
                  }`}
                />
              </Link>
              <button
                type="button"
                onClick={() => setSidebarOpen(false)}
                className={`absolute right-0 top-1/2 -translate-y-1/2 rounded-lg p-1.5 text-slate-300 hover:bg-white/10 hover:text-white lg:hidden ${FOCUS_RING}`}
                aria-label="Close navigation"
              >
                <X className="h-5 w-5" aria-hidden="true" />
              </button>
            </div>
            <div className="mt-3 flex justify-center">
              <SidebarClock collapsed={false} timezone={tenantTimezone} />
            </div>
          </div>
        )}

        <nav
          className="sidebar-scrollbar min-h-0 flex-1 overflow-y-auto overflow-x-hidden overscroll-contain px-2 py-4"
          aria-label="Main navigation"
          onScroll={() => {
            // A scrolled rail would leave the popup pinned to the wrong row.
            if (activeFlyout) {
              setFlyout(null)
            }
          }}
        >
          <h2 id="sidebar-title" className="sr-only">
            Main navigation
          </h2>
          {canSeeApprovalBadges && (
            <span aria-live="polite" className="sr-only">
              {pendingApprovalBadge > 0 ? pendingBadgeSummary : 'No pending approvals'}
            </span>
          )}

          {isCollapsed ? (
            <ul className="flex flex-col items-center gap-1">
              <li className="w-full">
                <Tooltip label={DASHBOARD_ITEM.name} delay={200}>
                  <NavLink
                    to={DASHBOARD_ITEM.href}
                    end={DASHBOARD_ITEM.end}
                    aria-label={DASHBOARD_ITEM.name}
                    className={({ isActive }) =>
                      `flex h-11 w-full items-center justify-center rounded-lg border-l-4 transition-colors motion-reduce:transition-none ${FOCUS_RING} ${
                        isActive ? ACTIVE_ITEM : INACTIVE_ITEM
                      }`
                    }
                  >
                    <LayoutDashboard
                      className={`h-5 w-5 ${DASHBOARD_ICON_CLASS}`}
                      strokeWidth={2}
                      aria-hidden="true"
                    />
                  </NavLink>
                </Tooltip>
              </li>
              {visibleGroups.map((group) => {
                const Icon = group.icon
                const groupActive = group.items.some((item) =>
                  isHrefActive(location.pathname, item.href, item.end),
                )
                const isOpen = activeFlyout?.key === group.key
                const approvalsCount =
                  group.key === 'approvals' ? pendingApprovalBadge : 0
                const triggerLabel =
                  approvalsCount > 0
                    ? `${group.title}, ${pendingBadgeSummary}`
                    : group.title
                return (
                  <li key={group.key} className="w-full">
                    <h3 className="w-full" aria-label={group.title}>
                      <button
                        type="button"
                        id={`sidebar-flyout-trigger-${group.key}`}
                        data-flyout-trigger=""
                        aria-label={triggerLabel}
                        aria-expanded={isOpen}
                        aria-controls={isOpen ? 'sidebar-flyout' : undefined}
                        onMouseEnter={(event) =>
                          showFlyout(group.key, event.currentTarget.getBoundingClientRect().top)
                        }
                        onMouseLeave={scheduleFlyoutClose}
                        onKeyDown={(event) => {
                          if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') {
                            return
                          }
                          event.preventDefault()
                          const where = event.key === 'ArrowDown' ? 'first' : 'last'
                          // Only an already open popup can take focus here; the
                          // closed case waits for the mount ref callback.
                          if (isOpen) {
                            focusFlyoutEdge(where)
                            return
                          }
                          showFlyout(
                            group.key,
                            event.currentTarget.getBoundingClientRect().top,
                            where,
                          )
                        }}
                        onClick={(event) => {
                          if (isOpen) {
                            setFlyout(null)
                            return
                          }
                          showFlyout(
                            group.key,
                            event.currentTarget.getBoundingClientRect().top,
                          )
                        }}
                        className={`relative flex h-11 w-full items-center justify-center rounded-lg border-l-4 transition-colors motion-reduce:transition-none ${FOCUS_RING} ${
                          isOpen || groupActive ? ACTIVE_ITEM : INACTIVE_ITEM
                        }`}
                      >
                        <Icon
                          className={`h-5 w-5 ${ACCENT_CLASS[group.accent]}`}
                          strokeWidth={2}
                          aria-hidden="true"
                        />
                        <span className="sr-only">{group.title}</span>
                        {approvalsCount > 0 && (
                          <span
                            className="absolute right-1.5 top-1.5 h-2 w-2 rounded-full bg-[#B91C1C]"
                            aria-hidden="true"
                          />
                        )}
                      </button>
                    </h3>
                  </li>
                )
              })}
            </ul>
          ) : (
            <ul className="space-y-1">
              <li>
                <NavLink
                  ref={location.pathname === '/dashboard' ? activeLinkRef : undefined}
                  to={DASHBOARD_ITEM.href}
                  end={DASHBOARD_ITEM.end}
                  onClick={closeDrawer}
                  className={({ isActive }) =>
                    `flex items-center gap-2 rounded-lg border-l-4 py-2.5 pl-2.5 pr-2 text-[12px] font-medium transition-colors motion-reduce:transition-none ${FOCUS_RING} ${
                      isActive ? ACTIVE_ITEM : INACTIVE_ITEM
                    }`
                  }
                >
                  <LayoutDashboard
                    className={`h-[18px] w-[18px] shrink-0 ${DASHBOARD_ICON_CLASS}`}
                    strokeWidth={2}
                    aria-hidden="true"
                  />
                  <span className="truncate">{DASHBOARD_ITEM.name}</span>
                </NavLink>
              </li>

              {visibleGroups.map((group) => {
                const Icon = group.icon
                const isOpen = expandedGroup === group.key
                const groupActive = group.items.some((item) =>
                  isHrefActive(location.pathname, item.href, item.end),
                )
                const approvalsCount =
                  group.key === 'approvals' ? pendingApprovalBadge : 0
                return (
                  <li key={group.key}>
                    <h3 className="sticky top-0 z-10 bg-brand-sidebar py-0.5" aria-label={group.title}>
                      <button
                        type="button"
                        aria-expanded={isOpen}
                        aria-controls={`sidebar-group-${group.key}`}
                        onClick={() => {
                          const next = isOpen ? null : group.key
                          setOpenGroup({ entryKey: location.key, key: next })
                          setStoredOpenGroup(next)
                          writeOpenGroup(user?.userId, next)
                        }}
                        className={`flex w-full items-center gap-2 rounded-lg border-l-4 py-2.5 pl-2.5 pr-2 text-[12px] font-medium transition-colors motion-reduce:transition-none ${FOCUS_RING} ${
                          isOpen || groupActive ? ACTIVE_ITEM : INACTIVE_ITEM
                        }`}
                      >
                        <Icon
                          className={`h-[18px] w-[18px] shrink-0 ${ACCENT_CLASS[group.accent]}`}
                          strokeWidth={2}
                          aria-hidden="true"
                        />
                        <span className="min-w-0 flex-1 truncate text-left">{group.title}</span>{' '}
                        {group.key === 'approvals' && (
                          <SidebarBadge count={approvalsCount} label={pendingBadgeSummary} />
                        )}
                        <ChevronDown
                          className={`h-3.5 w-3.5 shrink-0 text-slate-400 transition-transform duration-200 motion-reduce:transition-none ${
                            isOpen ? 'rotate-180' : ''
                          }`}
                          aria-hidden="true"
                        />
                      </button>
                    </h3>
                    <div
                      id={`sidebar-group-${group.key}`}
                      inert={!isOpen}
                      className={`grid transition-all duration-200 ease-in-out motion-reduce:transition-none ${
                        isOpen ? 'grid-rows-[1fr] opacity-100' : 'grid-rows-[0fr] opacity-0'
                      }`}
                    >
                      <ul className="ml-2 space-y-0.5 overflow-hidden pt-0.5">
                        {group.items.map((item) => {
                          const ItemIcon = item.icon
                          const isCurrent =
                            currentItem?.href === item.href && currentItem.name === item.name
                          const count = itemCount(item)
                          return (
                            <li key={item.href}>
                              <NavLink
                                ref={isCurrent ? activeLinkRef : undefined}
                                to={item.href}
                                end={item.end}
                                aria-label={count > 0 ? item.name : undefined}
                                onClick={closeDrawer}
                                className={({ isActive }) =>
                                  `flex items-center gap-1.5 rounded-lg border-l-4 py-1.5 pl-2.5 pr-2 text-xs transition-colors motion-reduce:transition-none ${FOCUS_RING} ${
                                    isActive ? `${ACTIVE_ITEM} font-medium` : INACTIVE_ITEM
                                  }`
                                }
                              >
                                <ItemIcon
                                  className={`h-3.5 w-3.5 shrink-0 ${ACCENT_CLASS[group.accent]}`}
                                  strokeWidth={2}
                                  aria-hidden="true"
                                />
                                <span className="min-w-0 flex-1 truncate">{item.name}</span>{' '}
                                <SidebarBadge count={count} label={itemCountLabel(item)} />
                              </NavLink>
                            </li>
                          )
                        })}
                      </ul>
                    </div>
                  </li>
                )
              })}
            </ul>
          )}
        </nav>

        {isCollapsed && activeFlyout && flyoutGroup && (
          <SidebarFlyout
            key={flyoutGroup.key}
            group={flyoutGroup}
            anchorTop={activeFlyout.anchorTop}
            initialFocus={activeFlyout.focus}
            leaveCount={pendingLeaveCount}
            regularizationCount={pendingRegularizationCount}
            onDismiss={dismissFlyout}
            onHoverChange={(hovering) => {
              if (hovering) {
                cancelFlyoutClose()
              } else {
                scheduleFlyoutClose()
              }
            }}
            onNavigate={() => setFlyout(null)}
          />
        )}

        <div className="shrink-0 border-t border-white/10 p-3">
          {user && (
            <Menu
              label="Account menu"
              align="left"
              placement="top"
              triggerClassName={`w-full px-2 py-2 hover:bg-white/10 ${FOCUS_RING} ${
                isCollapsed ? 'lg:justify-center lg:px-0' : ''
              }`}
              trigger={
                <>
                  <Avatar name={displayName} />
                  <span className={`min-w-0 text-left ${isCollapsed ? 'lg:hidden' : ''}`}>
                    <span className="block truncate text-sm font-medium text-white">
                      {displayName}
                    </span>
                    <span className="block truncate text-xs text-slate-400">
                      {roleLabel || tenantLabel}
                    </span>
                  </span>
                </>
              }
              items={accountMenuItems}
            />
          )}
          {/* Collapsed rail shows the avatar only; Sign out lives in the menu above. */}
          <button
            type="button"
            onClick={handleLogout}
            aria-label="Sign out"
            className={`mt-1 flex w-full items-center gap-3 rounded-lg px-2 py-2 text-sm font-medium text-slate-300 transition-colors hover:bg-white/10 hover:text-white ${FOCUS_RING} ${
              isCollapsed ? 'lg:hidden' : ''
            }`}
          >
            <LogOut className="h-[18px] w-[18px] shrink-0" strokeWidth={2} aria-hidden="true" />
            <span>Sign out</span>
          </button>
          <p
            className={`mt-2 text-center text-[10px] tracking-wide text-slate-300 ${
              isCollapsed ? 'lg:hidden' : ''
            }`}
          >
            POLAR-HRMS v1.0.0
          </p>
        </div>
      </>
    )
  }

  return (
    <div className="min-h-screen bg-surface-bg">
      <a
        href="#main"
        className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-[200] focus:rounded-lg focus:bg-white focus:px-4 focus:py-2 focus:text-sm focus:font-medium focus:text-brand-navy focus:shadow-lg"
      >
        Skip to content
      </a>

      <aside
        aria-label="Primary sidebar"
        className={`fixed inset-y-0 left-0 z-40 hidden flex-col bg-brand-sidebar text-slate-300 transition-all duration-300 ease-in-out motion-reduce:transition-none lg:flex ${
          collapsed
            ? 'lg:w-[var(--sidebar-width-collapsed)]'
            : 'lg:w-[var(--sidebar-width-expanded)]'
        }`}
      >
        {sidebarContent(collapsed, false)}
      </aside>

      <Drawer open={sidebarOpen} onClose={() => setSidebarOpen(false)} labelledBy="sidebar-title">
        {sidebarContent(false, true)}
      </Drawer>

      <div
        className={`motion-safe:lg:transition-all motion-safe:lg:duration-300 motion-safe:lg:ease-in-out ${
          collapsed
            ? 'lg:pl-[var(--sidebar-width-collapsed)]'
            : 'lg:pl-[var(--sidebar-width-expanded)]'
        }`}
      >
        <header className="sticky top-0 z-30 border-b border-border-default bg-white">
          <div className="flex h-[48px] items-center gap-2 py-0 px-3 sm:gap-2.5 sm:px-4">
            <div className="flex shrink-0 items-center gap-1">
              <button
                type="button"
                className={`rounded-lg p-2 text-text-secondary hover:bg-surface-hover hover:text-text-primary lg:hidden ${LIGHT_FOCUS_RING}`}
                onClick={() => setSidebarOpen(true)}
                aria-label="Open navigation"
                aria-expanded={sidebarOpen}
              >
                <MenuIcon className="h-5 w-5" aria-hidden="true" />
              </button>
              <button
                type="button"
                className={`hidden rounded-lg p-2 text-text-secondary hover:bg-surface-hover hover:text-text-primary lg:inline-flex ${LIGHT_FOCUS_RING}`}
                onClick={() => setCollapsed((value) => !value)}
                aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
                aria-expanded={!collapsed}
                title={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
              >
                <MenuIcon className="h-5 w-5" aria-hidden="true" />
              </button>
            </div>

            <HeaderSearch
              entries={searchEntries}
              canSearchEmployees={can('EMPLOYEE_READ')}
              onNavigate={(href) => {
                setSidebarOpen(false)
                navigate(href)
              }}
            />

            <div className="ml-auto flex shrink-0 items-center gap-2">
              <HeaderNotifications
                canReadNotifications={can('NOTIFICATION_READ')}
                pendingLeave={pendingLeaveBadge}
                pendingRegularizations={pendingRegularizationBadge}
                leaveTo={
                  can('LEAVE_REQUEST_APPROVE') ? '/dashboard/leave/approvals' : undefined
                }
                regularizationTo={
                  can('ATTENDANCE_REGULARIZATION_REVIEW')
                    ? '/dashboard/attendance/regularization/review'
                    : undefined
                }
                countsLoaded={!canSeeApprovalBadges || badgeQueryData !== undefined}
              />

              {can('ORG_PROFILE_READ') ? (
                <Link
                  to="/dashboard/organization/profile"
                  title="Organization profile"
                  className="hidden max-w-[13rem] items-center gap-1.5 rounded-full px-2 py-1 text-xs text-text-secondary transition-colors hover:bg-surface-muted xl:flex"
                >
                  <Building2 className="h-4 w-4 shrink-0 text-text-muted" aria-hidden="true" />
                  <span className="truncate">{tenantLabel}</span>
                  <ChevronDown className="h-3.5 w-3.5 shrink-0 text-text-muted" aria-hidden="true" />
                </Link>
              ) : (
                <span className="hidden max-w-[13rem] items-center gap-1.5 rounded-full px-2 py-1 text-xs text-text-secondary xl:flex">
                  <Building2 className="h-4 w-4 shrink-0 text-text-muted" aria-hidden="true" />
                  <span className="truncate">{tenantLabel}</span>
                </span>
              )}

              {user && (
                <Menu
                  label="Account menu"
                  panelClassName="w-56"
                  triggerClassName={`gap-2 rounded-full px-1 py-0.5 hover:bg-surface-muted ${LIGHT_FOCUS_RING}`}
                  trigger={
                    <>
                      <Avatar name={displayName} />
                      <span className="hidden max-w-[9rem] truncate text-sm font-medium text-text-primary md:block">
                        {displayName}
                      </span>
                      <ChevronDown className="h-4 w-4 shrink-0 text-text-muted" aria-hidden="true" />
                    </>
                  }
                  header={
                    <div className="border-b border-border-subtle px-3 py-2">
                      <p className="truncate text-sm font-semibold text-text-primary">{displayName}</p>
                      <p className="truncate text-[11px] text-text-secondary">{user.email}</p>
                      {tenantContextName && (
                        <p className="mt-0.5 truncate text-[11px] text-text-muted">
                          Tenant: {tenantContextName}
                        </p>
                      )}
                      {roleLabel && (
                        <span className="mt-1.5 inline-flex items-center rounded bg-brand-navy/10 px-1.5 py-0.5 text-[9px] font-medium uppercase tracking-wider text-brand-navy">
                          {roleLabel}
                        </span>
                      )}
                    </div>
                  }
                  items={headerMenuItems}
                />
              )}
            </div>
          </div>

          <div className="flex h-5 items-center gap-2 border-t border-border-subtle px-3 sm:px-4">
            <nav aria-label="Breadcrumb" className="min-w-0">
              <ol className="flex items-center gap-1 text-[11px] leading-none">
                <li className="min-w-0">
                  <Link
                    to="/dashboard"
                    aria-current={location.pathname === '/dashboard' ? 'page' : undefined}
                    className="text-text-muted transition-colors hover:text-text-primary"
                  >
                    Dashboard
                  </Link>
                </li>
                {currentGroup && (
                  <>
                    <li aria-hidden="true" className="flex items-center text-text-muted">
                      <ChevronRight className="h-3 w-3" />
                    </li>
                    <li className="truncate text-text-muted">{currentGroup.title}</li>
                  </>
                )}
                {currentItem && currentItem.href !== '/dashboard' && (
                  <>
                    <li aria-hidden="true" className="flex items-center text-text-muted">
                      <ChevronRight className="h-3 w-3" />
                    </li>
                    <li aria-current="page" className="truncate font-medium text-text-primary">
                      {currentItem.name}
                    </li>
                  </>
                )}
              </ol>
            </nav>
          </div>
        </header>

        {/* 56px action row + 24px breadcrumb row keeps short pages from scrolling. */}
        <main id="main" tabIndex={-1} className="min-h-[calc(100vh-5rem)] bg-surface-bg">
          {showTrialBanner && subscriptionStatus && (
            <div
              role="status"
              aria-label="Trial status"
              className={`border-b px-4 py-2 text-sm sm:px-6 ${
                subscriptionStatus.trialDaysRemaining <= 3
                  ? 'border-amber-300 bg-amber-50 text-amber-950'
                  : 'border-brand-navy/20 bg-brand-navy/5 text-brand-navy'
              }`}
            >
              <div className="mx-auto flex max-w-[1800px] flex-wrap items-center justify-between gap-2">
                <p>
                  {subscriptionStatus.trialDaysRemaining <= 0
                    ? 'Free trial ends today.'
                    : `Free trial: ${subscriptionStatus.trialDaysRemaining} day${
                        subscriptionStatus.trialDaysRemaining === 1 ? '' : 's'
                      } remaining.`}{' '}
                  Choose a paid plan to keep access after the trial.
                </p>
                {canManageSubscription ? (
                  <Link
                    to="/dashboard/settings/subscription"
                    className="font-medium text-brand-navy hover:underline"
                  >
                    View plans
                  </Link>
                ) : (
                  <span className="text-xs">Contact your administrator to choose a plan.</span>
                )}
              </div>
            </div>
          )}
          <div className="mx-auto w-full max-w-[1800px] p-4 sm:p-5">
            {showLockedScreen && subscriptionStatus ? (
              <SubscriptionLockedScreen status={subscriptionStatus} />
            ) : (
              <AppErrorBoundary>
                {/* FE-009: route modules are lazily imported; this boundary keeps
                    the shell and navigation visible while a page chunk loads. */}
                <Suspense fallback={<SkeletonPage />}>{children ?? <Outlet />}</Suspense>
              </AppErrorBoundary>
            )}
          </div>
        </main>
      </div>
    </div>
  )
}
