export interface EmployeeTotals {
  totalEmployees: number
  activeEmployees: number
  inactiveEmployees: number
  onNoticeEmployees: number
  terminatedEmployees: number
}

export interface AttendanceCounts {
  date: string
  present: number
  workFromHome: number
  halfDays: number
  absent: number
  onLeave: number
  weeklyOff: number
  holiday: number
  notMarked: number
}

export type AttendanceToday = AttendanceCounts

export interface SetupProgress {
  employees: number
  departments: number
  designations: number
  workLocations: number
  leaveTypes: number
  shifts: number
}

export interface AttendanceTrendPoint {
  date: string
  present: number
  absent: number
  onLeave: number
  notMarked: number
}

export interface LeaveByType {
  leaveTypeId: string
  leaveTypeCode: string | null
  leaveTypeName: string | null
  requests: number
  days: number
}

export interface LeaveSummary {
  pendingApprovals: number
  approvedThisMonth: number
  employeesOnLeaveToday: number
}

export interface UpcomingHoliday {
  holidayDate: string
  holidayName: string
  applicableWorkLocationId: string | null
  applicableWorkLocationName: string | null
}

export interface RecentActivity {
  eventType: string
  occurredAt: string
  actorUserId: string | null
  actorName: string | null
  summary: string
  referenceId: string | null
  referenceType: string | null
}

export interface EmployeeTrendPoint {
  /** First day of the month (`YYYY-MM-DD`), tenant-local. */
  month: string
  totalEmployees: number
  activeEmployees: number
}

export interface DepartmentOverviewItem {
  departmentId: string
  departmentName: string
  employeeCount: number
}

export interface UpcomingLeave {
  leaveRequestId: string
  employeeId: string
  employeeName: string
  leaveTypeName: string
  startDate: string
  endDate: string
  status: string
}

export interface AdminDashboard {
  /** Tenant-local business date; present even when no section is permitted. */
  today: string
  /** Tenant IANA timezone identifier. */
  timezone: string
  employees: EmployeeTotals | null
  setupProgress: SetupProgress | null
  newJoinersThisMonth: number | null
  employeeTrend: EmployeeTrendPoint[] | null
  departmentOverview: DepartmentOverviewItem[] | null
  attendanceToday: AttendanceToday | null
  attendanceTrend: AttendanceTrendPoint[] | null
  leave: LeaveSummary | null
  leaveByType: LeaveByType[] | null
  upcomingLeaves: UpcomingLeave[] | null
  upcomingHolidays: UpcomingHoliday[] | null
  pendingRegularizations: number | null
  pendingOvertime: number | null
  openMissingPunches: number | null
  probationDue: number | null
  openExits: number | null
  recentActivity: RecentActivity[] | null
}

export interface TeamSummary {
  teamSize: number
  directReports: number
}

export type TeamAttendanceToday = AttendanceCounts

export interface PendingTeamApprovals {
  leaveRequests: number | null
  regularizations: number | null
}

export interface TeamLeaveCalendarEntry {
  employeeId: string
  employeeCode: string | null
  employeeName: string | null
  leaveTypeCode: string | null
  leaveTypeName: string | null
  startDate: string
  endDate: string
  halfDay: boolean
}

export interface ManagerDashboard {
  /** Tenant-local business date; present even when no section is permitted. */
  today: string
  team: TeamSummary | null
  teamAttendanceToday: TeamAttendanceToday | null
  pendingTeamApprovals: PendingTeamApprovals | null
  teamLeaveCalendar: TeamLeaveCalendarEntry[] | null
}

export interface EmployeeProfile {
  employeeId: string
  employeeCode: string
  fullName: string
  designationName: string | null
  departmentName: string | null
  workLocationName: string | null
  employmentStatus: string
  dateOfJoining: string
  reportingManagerName: string | null
}

export interface TodayShift {
  shiftId: string
  shiftCode: string
  shiftName: string
  startTime: string
  endTime: string
  isOvernight: boolean
  endsAtLocal: string
  endsAtNextDay: boolean
}

export interface TodayAttendance {
  attendanceId: string | null
  attendanceDate: string
  status: string
  checkInAt: string | null
  checkOutAt: string | null
  workedMinutes: number | null
  canCheckIn: boolean
  canCheckOut: boolean
}

export interface MonthAttendanceSummary {
  year: number
  month: number
  presentDays: number
  halfDays: number
  absentDays: number
  onLeaveDays: number
  weeklyOffDays: number
  holidayDays: number
  notMarkedDays: number
  totalWorkedMinutes: number
  lateDays: number
  earlyDepartures: number
}

export interface LeaveBalanceSummary {
  leaveTypeId: string
  leaveTypeCode: string | null
  leaveTypeName: string | null
  balanceDays: number
  usedDays: number
  annualEntitlementDays: number | null
}

export interface RecentLeaveRequest {
  leaveRequestId: string
  leaveTypeCode: string | null
  startDate: string
  endDate: string
  totalDays: number
  status: string
  appliedAt: string
}

export interface EmployeeDashboard {
  profile: EmployeeProfile | null
  todayShift: TodayShift | null
  todayAttendance: TodayAttendance | null
  monthAttendance: MonthAttendanceSummary | null
  leaveBalances: LeaveBalanceSummary[] | null
  pendingLeaveRequests: number | null
  recentLeaveRequests: RecentLeaveRequest[] | null
}

export interface TenantTotals {
  totalTenants: number
  activeTenants: number
  suspendedTenants: number
  inactiveTenants: number
}

export interface RecentTenant {
  tenantId: string
  slug: string
  displayName: string
  status: number
  createdAt: string
}

export interface PlatformDashboard {
  tenants: TenantTotals
  recentTenants: RecentTenant[]
  suspendedTenants: RecentTenant[]
  trialTenants?: number
  pastDueTenants?: number
  trialsExpiringSoon?: RecentTenant[]
  nearLimitTenants?: Array<{
    tenantId: string
    tenantName: string
    featureCode: string
    current: number
    limit: number
  }>
  failedJobs?: Array<{
    jobRunId: string
    tenantId?: string | null
    jobName: string
    status: string
    startedAt: string
    errorMessage?: string | null
  }>
  openIncidents?: Array<{
    incidentId: string
    tenantId?: string | null
    referenceNumber: string
    title: string
    severity: string
    status: string
    detectedAt: string
    boardNotificationDeadline: string
  }>
  onboardingIncomplete?: number
  actionsNeeded?: string[]
}
