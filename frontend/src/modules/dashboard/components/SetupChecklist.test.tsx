import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it } from 'vitest'
import { SetupChecklist } from './SetupChecklist'
import { setupStorageKey } from './setupStorage'

const emptySetup = {
  employees: 0,
  departments: 0,
  designations: 0,
  workLocations: 0,
  leaveTypes: 0,
  shifts: 0,
}

function renderChecklist() {
  return render(
    <MemoryRouter>
      <SetupChecklist setup={emptySetup} tenantSlug="acme" />
    </MemoryRouter>
  )
}

describe('SetupChecklist', () => {
  beforeEach(() => {
    window.localStorage.clear()
  })

  it('links each setup step to its module', () => {
    renderChecklist()

    expect(screen.getByText('Set up your workspace')).toBeInTheDocument()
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

  it('dismisses permanently for the tenant', async () => {
    const user = userEvent.setup()
    renderChecklist()

    await user.click(screen.getByRole('button', { name: 'Dismiss setup checklist' }))

    expect(screen.queryByText('Set up your workspace')).toBeNull()
    expect(window.localStorage.getItem(setupStorageKey('acme'))).toBe('1')
  })

  it('hides itself once every step is complete', () => {
    render(
      <MemoryRouter>
        <SetupChecklist
          setup={{
            employees: 1,
            departments: 1,
            designations: 1,
            workLocations: 1,
            leaveTypes: 1,
            shifts: 1,
          }}
          tenantSlug="acme"
        />
      </MemoryRouter>
    )

    expect(screen.queryByText('Set up your workspace')).toBeNull()
  })
})
