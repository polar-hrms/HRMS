import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { Menu } from './Menu'

function setup() {
  const onSelect = vi.fn()
  render(
    <Menu
      label="Account menu"
      trigger={<span>TU</span>}
      items={[
        { label: 'My profile', onSelect },
        { label: 'Sign out', onSelect: vi.fn() },
      ]}
    />
  )
  return { onSelect }
}

describe('Menu', () => {
  it('starts closed with aria-expanded false', () => {
    setup()
    expect(screen.getByRole('button', { name: /Account menu/ })).toHaveAttribute(
      'aria-expanded',
      'false'
    )
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
  })

  it('opens, focuses the first item and selects it', () => {
    const { onSelect } = setup()
    fireEvent.click(screen.getByRole('button', { name: /Account menu/ }))

    const items = screen.getAllByRole('menuitem')
    expect(items).toHaveLength(2)
    expect(items[0]).toHaveFocus()

    fireEvent.click(items[0]!)
    expect(onSelect).toHaveBeenCalledTimes(1)
    expect(screen.getByRole('button', { name: /Account menu/ })).toHaveFocus()
  })

  it('closes on Escape', () => {
    setup()
    fireEvent.click(screen.getByRole('button', { name: /Account menu/ }))
    fireEvent.keyDown(screen.getByRole('menu'), { key: 'Escape' })
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
  })

  it('uses the darker brand-navy focus ring on menu items on the light panel', () => {
    setup()
    fireEvent.click(screen.getByRole('button', { name: /Account menu/ }))
    for (const item of screen.getAllByRole('menuitem')) {
      expect(item.className).toContain('focus-visible:outline-brand-navy')
      expect(item.className).not.toContain('focus-visible:outline-brand-orange')
    }
  })
})
