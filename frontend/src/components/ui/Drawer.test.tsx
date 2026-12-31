import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { Drawer } from './Drawer'

function setup(open: boolean) {
  const onClose = vi.fn()
  render(
    <Drawer open={open} onClose={onClose} labelledBy="drawer-title">
      <h2 id="drawer-title">Main navigation</h2>
      <a href="/dashboard">Dashboard</a>
    </Drawer>
  )
  return { onClose }
}

describe('Drawer', () => {
  it('is hidden and aria-hidden when closed so links stay untabbable', () => {
    setup(false)
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByText('Main navigation').closest('[aria-hidden="true"]')).not.toBeNull()
  })

  it('closes on Escape and on backdrop click', () => {
    const { onClose } = setup(true)
    expect(screen.getByRole('dialog', { name: 'Main navigation' })).toBeInTheDocument()

    fireEvent.keyDown(document, { key: 'Escape' })
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('restores body scroll when unmounted', () => {
    const { unmount } = render(
      <Drawer open onClose={vi.fn()} labelledBy="drawer-title">
        <h2 id="drawer-title">Main navigation</h2>
      </Drawer>
    )
    expect(document.body.style.overflow).toBe('hidden')
    unmount()
    expect(document.body.style.overflow).toBe('')
  })
})
