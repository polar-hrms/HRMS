import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { Tooltip } from './Tooltip'

describe('Tooltip', () => {
  it('renders a supplementary tooltip next to its trigger', () => {
    render(
      <Tooltip label="Attendance Records">
        <a href="/dashboard/attendance/records" aria-label="Attendance Records">
          AR
        </a>
      </Tooltip>
    )
    expect(screen.getByRole('tooltip')).toHaveTextContent('Attendance Records')
    expect(screen.getByRole('link', { name: 'Attendance Records' })).toBeInTheDocument()
  })

  it('supports top placement', () => {
    render(
      <Tooltip label="Hint" side="top">
        <button type="button">Trigger</button>
      </Tooltip>
    )
    expect(screen.getByRole('tooltip')).toHaveClass('bottom-full')
  })
})
