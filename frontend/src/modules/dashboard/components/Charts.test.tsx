import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { AttendanceTrendChart } from './AttendanceTrendChart'
import { LeaveByTypeChart } from './LeaveByTypeChart'

describe('AttendanceTrendChart', () => {
  it('renders the trend with axis ticks, day labels and a right-side legend', () => {
    render(
      <AttendanceTrendChart
        points={[
          { date: '2026-12-05', present: 3, absent: 0, onLeave: 1, notMarked: 4 },
          { date: '2026-12-06', present: 2, absent: 1, onLeave: 0, notMarked: 2 },
        ]}
      />
    )

    expect(screen.getByText('Attendance Trend – Last 7 Days')).toBeInTheDocument()
    expect(screen.getByText(/05 Dec/)).toBeInTheDocument()
    expect(screen.getByText(/06 Dec/)).toBeInTheDocument()
    expect(screen.getByLabelText('Attendance trend legend')).toBeInTheDocument()
    for (const label of ['Present', 'Absent', 'On Leave', 'Not Marked']) {
      expect(screen.getByText(label)).toBeInTheDocument()
    }
    expect(
      screen.getByRole('img', {
        name: /05 Dec: 3 present, 0 absent, 1 on leave, 4 not marked/,
      })
    ).toBeInTheDocument()
    expect(screen.getByText(/Seven-day attendance trend:/)).toBeInTheDocument()
  })

  it('renders an empty state when nothing was recorded', () => {
    render(<AttendanceTrendChart points={[]} />)

    expect(
      screen.getByText('No attendance recorded in the last seven days.')
    ).toBeInTheDocument()
  })
})

describe('LeaveByTypeChart', () => {
  it('renders a donut total and a legend row per leave type', () => {
    render(
      <LeaveByTypeChart
        items={[
          {
            leaveTypeId: 'type-1',
            leaveTypeCode: 'CL',
            leaveTypeName: 'Casual Leave',
            requests: 4,
            days: 6,
          },
        ]}
      />
    )

    expect(screen.getByText('Leave by Type – This Month')).toBeInTheDocument()
    expect(
      screen.getByText(
        'Leave requests approved this month, by leave type; percentage is the share of approved leave days.'
      )
    ).toBeInTheDocument()
    expect(screen.getByText('Casual Leave')).toBeInTheDocument()
    expect(screen.getByText('6 (100.0%)')).toBeInTheDocument()
    expect(screen.getByText('4 requests')).toBeInTheDocument()
    expect(screen.getByText('Total')).toBeInTheDocument()
    expect(
      screen.getByRole('img', { name: /Casual Leave 6 days/ })
    ).toBeInTheDocument()
  })

  it('renders grouped shares across multiple leave types', () => {
    render(
      <LeaveByTypeChart
        items={[
          {
            leaveTypeId: 'type-1',
            leaveTypeCode: 'CL',
            leaveTypeName: 'Casual Leave',
            requests: 1,
            days: 2,
          },
          {
            leaveTypeId: 'type-2',
            leaveTypeCode: 'SL',
            leaveTypeName: 'Sick Leave',
            requests: 2,
            days: 6,
          },
        ]}
      />
    )

    expect(screen.getByText('Casual Leave')).toBeInTheDocument()
    expect(screen.getByText('Sick Leave')).toBeInTheDocument()
    expect(screen.getByText('2 (25.0%)')).toBeInTheDocument()
    expect(screen.getByText('6 (75.0%)')).toBeInTheDocument()
    expect(screen.getByText('1 request')).toBeInTheDocument()
    expect(screen.getByText('2 requests')).toBeInTheDocument()
  })

  it('formats half-day decimals and zero-day requests safely', () => {
    render(
      <LeaveByTypeChart
        items={[
          {
            leaveTypeId: 'type-1',
            leaveTypeCode: 'CL',
            leaveTypeName: 'Casual Leave',
            requests: 1,
            days: 1.5,
          },
          {
            leaveTypeId: 'type-2',
            leaveTypeCode: 'SL',
            leaveTypeName: 'Sick Leave',
            requests: 1,
            days: 1.5,
          },
        ]}
      />
    )

    expect(screen.getAllByText('1.50 (50.0%)')).toHaveLength(2)
    expect(screen.queryByText(/NaN/)).not.toBeInTheDocument()
  })

  it('renders zero-day items without division errors', () => {
    render(
      <LeaveByTypeChart
        items={[
          {
            leaveTypeId: 'type-1',
            leaveTypeCode: 'CL',
            leaveTypeName: 'Casual Leave',
            requests: 2,
            days: 0,
          },
        ]}
      />
    )

    expect(screen.getByText('0 (0.0%)')).toBeInTheDocument()
    expect(screen.getByText('2 requests')).toBeInTheDocument()
    expect(screen.queryByText(/NaN/)).not.toBeInTheDocument()
  })

  it('renders an empty state when there is no approved leave', () => {
    render(<LeaveByTypeChart items={[]} />)

    expect(screen.getByText('No approved leave this month.')).toBeInTheDocument()
  })
})
