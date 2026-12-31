import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { Tabs } from './Tabs'

const tabs = [
  { id: 'profile', label: 'Profile' },
  { id: 'employment', label: 'Employment' },
  { id: 'documents', label: 'Documents' },
]

describe('Tabs', () => {
  it('marks the active tab and keeps a single tab stop', () => {
    render(<Tabs tabs={tabs} value="employment" onChange={vi.fn()} />)
    const active = screen.getByRole('tab', { name: 'Employment' })
    expect(active).toHaveAttribute('aria-selected', 'true')
    expect(active).toHaveAttribute('tabindex', '0')
    expect(screen.getByRole('tab', { name: 'Profile' })).toHaveAttribute('tabindex', '-1')
  })

  it('moves selection with ArrowRight and wraps with End/Home', () => {
    const onChange = vi.fn()
    render(<Tabs tabs={tabs} value="profile" onChange={onChange} />)
    const profile = screen.getByRole('tab', { name: 'Profile' })

    fireEvent.keyDown(profile, { key: 'ArrowRight' })
    expect(onChange).toHaveBeenLastCalledWith('employment')

    fireEvent.keyDown(profile, { key: 'End' })
    expect(onChange).toHaveBeenLastCalledWith('documents')

    fireEvent.keyDown(profile, { key: 'Home' })
    expect(onChange).toHaveBeenLastCalledWith('profile')
  })

  it('selects on click', () => {
    const onChange = vi.fn()
    render(<Tabs tabs={tabs} value="profile" onChange={onChange} />)
    fireEvent.click(screen.getByRole('tab', { name: 'Documents' }))
    expect(onChange).toHaveBeenCalledWith('documents')
  })
})
