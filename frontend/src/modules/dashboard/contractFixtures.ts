/**
 * Checked-in dashboard payload fixtures (API-001).
 *
 * Each fixture is a real response shape from `docs/API_DESIGN.md` Phase 8,
 * asserted with `satisfies` against the interface the UI consumes. Because
 * `npx tsc --noEmit` compiles this file, any drift between the documented
 * payload and `types.ts` fails the build instead of being discovered by eye.
 */
import type {
  AdminDashboard,
  EmployeeDashboard,
  ManagerDashboard,
  PlatformDashboard,
} from './types'

export const adminDashboardFixture = {
  today: '2026-12-07',
  timezone: 'Asia/Kolkata',
  employees: {
    totalEmployees: 40,
    activeEmployees: 36,
    inactiveEmployees: 2,
    onNoticeEmployees: 1,
    terminatedEmployees: 1,
  },
  setupProgress: {
    employees: 40,
    departments: 4,
    designations: 8,
    workLocations: 2,
    leaveTypes: 3,
    shifts: 2,
  },
  newJoinersThisMonth: 4,
  employeeTrend: [
    { month: '2026-11-01', totalEmployees: 36, activeEmployees: 32 },
    { month: '2026-12-01', totalEmployees: 40, activeEmployees: 36 },
  ],
  departmentOverview: [
    { departmentId: '00000000-0000-0000-0000-000000000010', departmentName: 'Engineering', employeeCount: 18 },
    { departmentId: '00000000-0000-0000-0000-000000000011', departmentName: 'Human Resources', employeeCount: 9 },
  ],
  attendanceToday: {
    date: '2026-12-07',
    present: 30,
    workFromHome: 6,
    halfDays: 2,
    absent: 1,
    onLeave: 2,
    weeklyOff: 0,
    holiday: 0,
    notMarked: 5,
  },
  attendanceTrend: [
    { date: '2026-12-06', present: 28, absent: 2, onLeave: 3, notMarked: 7 },
    { date: '2026-12-07', present: 30, absent: 1, onLeave: 2, notMarked: 5 },
  ],
  leaveByType: [
    {
      leaveTypeId: '00000000-0000-0000-0000-000000000004',
      leaveTypeCode: 'CL',
      leaveTypeName: 'Casual Leave',
      requests: 7,
      days: 9.5,
    },
  ],
  upcomingLeaves: [
    {
      leaveRequestId: '00000000-0000-0000-0000-000000000020',
      employeeId: '00000000-0000-0000-0000-000000000002',
      employeeName: 'Ravi Kumar',
      leaveTypeName: 'Casual Leave',
      startDate: '2026-12-08',
      endDate: '2026-12-09',
      status: 'APPROVED',
    },
  ],
  leave: {
    pendingApprovals: 3,
    approvedThisMonth: 7,
    employeesOnLeaveToday: 2,
  },
  upcomingHolidays: [
    {
      holidayDate: '2026-12-25',
      holidayName: 'Christmas',
      applicableWorkLocationId: null,
      applicableWorkLocationName: null,
    },
  ],
  pendingRegularizations: 1,
  pendingOvertime: 1,
  openMissingPunches: 1,
  probationDue: 0,
  openExits: 0,
  recentActivity: [
    {
      eventType: 'EMPLOYEE_CREATED',
      occurredAt: '2026-12-07T09:00:00Z',
      actorUserId: '00000000-0000-0000-0000-000000000001',
      actorName: 'Asha Admin',
      summary: 'Employee created',
      referenceId: null,
      referenceType: 'EMPLOYEE',
    },
  ],
} satisfies AdminDashboard

export const managerDashboardFixture = {
  today: '2026-12-07',
  team: { teamSize: 8, directReports: 5 },
  teamAttendanceToday: {
    date: '2026-12-07',
    present: 5,
    workFromHome: 1,
    halfDays: 1,
    absent: 0,
    onLeave: 1,
    weeklyOff: 0,
    holiday: 0,
    notMarked: 1,
  },
  // Independently nullable sub-fields (API-003).
  pendingTeamApprovals: { leaveRequests: 2, regularizations: null },
  teamLeaveCalendar: [
    {
      employeeId: '00000000-0000-0000-0000-000000000002',
      employeeCode: 'EMP-002',
      employeeName: 'Ravi Kumar',
      leaveTypeCode: 'CL',
      leaveTypeName: 'Casual Leave',
      startDate: '2026-12-08',
      endDate: '2026-12-09',
      halfDay: false,
    },
  ],
} satisfies ManagerDashboard

export const employeeDashboardFixture = {
  profile: {
    employeeId: '00000000-0000-0000-0000-000000000002',
    employeeCode: 'EMP-002',
    fullName: 'Ravi Kumar',
    designationName: 'Engineer',
    departmentName: 'Engineering',
    workLocationName: 'Bengaluru',
    employmentStatus: 'ACTIVE',
    dateOfJoining: '2024-04-01',
    reportingManagerName: 'Asha Admin',
  },
  todayShift: {
    shiftId: '00000000-0000-0000-0000-000000000003',
    shiftCode: 'GEN',
    shiftName: 'General',
    startTime: '09:00',
    endTime: '18:00',
    isOvernight: false,
    endsAtLocal: '2026-12-07T18:00:00',
    endsAtNextDay: false,
  },
  todayAttendance: {
    attendanceId: null,
    attendanceDate: '2026-12-07',
    status: 'NOT_MARKED',
    checkInAt: null,
    checkOutAt: null,
    workedMinutes: null,
    canCheckIn: true,
    canCheckOut: false,
  },
  monthAttendance: {
    year: 2026,
    month: 12,
    presentDays: 12,
    halfDays: 1,
    absentDays: 0,
    onLeaveDays: 1,
    weeklyOffDays: 8,
    holidayDays: 1,
    notMarkedDays: 0,
    totalWorkedMinutes: 5760,
    lateDays: 2,
    earlyDepartures: 1,
  },
  leaveBalances: [
    {
      leaveTypeId: '00000000-0000-0000-0000-000000000004',
      leaveTypeCode: 'CL',
      leaveTypeName: 'Casual Leave',
      balanceDays: 8,
      usedDays: 4,
      annualEntitlementDays: 12,
    },
  ],
  pendingLeaveRequests: 0,
  recentLeaveRequests: [],
} satisfies EmployeeDashboard

export const platformDashboardFixture = {
  tenants: {
    totalTenants: 10,
    activeTenants: 7,
    suspendedTenants: 1,
    inactiveTenants: 2,
  },
  recentTenants: [
    {
      tenantId: '00000000-0000-0000-0000-000000000005',
      slug: 'acme',
      displayName: 'Acme Pvt Ltd',
      status: 1,
      createdAt: '2026-12-01T10:00:00Z',
    },
  ],
  suspendedTenants: [
    {
      tenantId: '00000000-0000-0000-0000-000000000006',
      slug: 'dormant',
      displayName: 'Dormant Pvt Ltd',
      status: 2,
      createdAt: '2026-11-01T10:00:00Z',
    },
  ],
} satisfies PlatformDashboard
