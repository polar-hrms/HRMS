import { describe, expect, it } from 'vitest'
import {
  adminDashboardFixture,
  managerDashboardFixture,
  platformDashboardFixture,
} from './contractFixtures'

describe('dashboard contract fixtures', () => {
  it('admin employee totals reconcile', () => {
    const employees = adminDashboardFixture.employees
    expect(employees.totalEmployees).toBe(
      employees.activeEmployees +
        employees.inactiveEmployees +
        employees.onNoticeEmployees +
        employees.terminatedEmployees
    )
  })

  it('admin attendance counts add up to the active roster', () => {
    const attendance = adminDashboardFixture.attendanceToday
    const marked =
      attendance.present +
      attendance.halfDays +
      attendance.absent +
      attendance.onLeave +
      attendance.weeklyOff +
      attendance.holiday
    expect(marked + attendance.notMarked).toBe(40)
    // present already includes work-from-home
    expect(attendance.workFromHome).toBeLessThanOrEqual(attendance.present)
  })

  it('manager approval sub-fields are independently nullable', () => {
    expect(managerDashboardFixture.pendingTeamApprovals.leaveRequests).toBe(2)
    expect(managerDashboardFixture.pendingTeamApprovals.regularizations).toBeNull()
  })

  it('platform tenant totals reconcile', () => {
    const tenants = platformDashboardFixture.tenants
    expect(tenants.totalTenants).toBe(
      tenants.activeTenants + tenants.suspendedTenants + tenants.inactiveTenants
    )
  })

  it('the last trend point matches the headline attendance counts', () => {
    const attendance = adminDashboardFixture.attendanceToday
    const last = adminDashboardFixture.attendanceTrend.at(-1)
    expect(last).toBeDefined()
    expect(last?.date).toBe(attendance.date)
    expect(last?.present).toBe(attendance.present)
    expect(last?.absent).toBe(attendance.absent)
    expect(last?.onLeave).toBe(attendance.onLeave)
    expect(last?.notMarked).toBe(attendance.notMarked)
  })

  it('leave-by-type totals match approved leave this month', () => {
    const requests = adminDashboardFixture.leaveByType.reduce(
      (sum, item) => sum + item.requests,
      0
    )
    expect(requests).toBe(adminDashboardFixture.leave.approvedThisMonth)
  })

  it('manager payload always carries the tenant-local date', () => {
    expect(managerDashboardFixture.today).toBe('2026-12-07')
  })
})
