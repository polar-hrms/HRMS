import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it } from 'vitest'
import { StatCard } from './StatCard'

describe('StatCard', () => {
  it('renders the value and hint', () => {
    render(<StatCard label="Active employees" value={42} hint="As of today" />)
    expect(screen.getByText('Active employees')).toBeInTheDocument()
    expect(screen.getByText('42')).toBeInTheDocument()
    expect(screen.getByText('As of today')).toBeInTheDocument()
  })

  it('links the whole card when a target is given', () => {
    render(
      <MemoryRouter>
        <StatCard label="Pending leave" value={3} to="/dashboard/leave/approvals?status=PENDING" />
      </MemoryRouter>
    )
    expect(screen.getByRole('link')).toHaveAttribute(
      'href',
      '/dashboard/leave/approvals?status=PENDING'
    )
  })

  it('hides the number while loading', () => {
    render(<StatCard label="Absent" value={7} loading />)
    expect(screen.queryByText('7')).not.toBeInTheDocument()
  })
})
