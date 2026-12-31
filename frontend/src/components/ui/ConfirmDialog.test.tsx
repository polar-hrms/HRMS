import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { ConfirmDialog } from './ConfirmDialog'

function setup(open = true) {
  const onConfirm = vi.fn()
  const onCancel = vi.fn()
  render(
    <ConfirmDialog
      open={open}
      title="Deactivate employee?"
      description="This revokes all access immediately."
      confirmLabel="Deactivate"
      tone="destructive"
      onConfirm={onConfirm}
      onCancel={onCancel}
    />
  )
  return { onConfirm, onCancel }
}

describe('ConfirmDialog', () => {
  it('is hidden when closed and renders nothing focusable', () => {
    setup(false)
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
  })

  it('focuses Cancel first and traps the label as accessible name', () => {
    setup()
    expect(screen.getByRole('alertdialog', { name: 'Deactivate employee?' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Cancel' })).toHaveFocus()
  })

  it('confirms through the primary action and cancels through Escape', () => {
    const { onConfirm, onCancel } = setup()
    fireEvent.click(screen.getByRole('button', { name: 'Deactivate' }))
    expect(onConfirm).toHaveBeenCalledTimes(1)

    fireEvent.keyDown(document, { key: 'Escape' })
    expect(onCancel).toHaveBeenCalledTimes(1)
  })

  it('renders the destructive tone on the confirm button', () => {
    setup()
    expect(screen.getByRole('button', { name: 'Deactivate' })).toHaveClass('text-red-700')
  })
})
