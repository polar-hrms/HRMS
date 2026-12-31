import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from './Toast'
import { useToast } from './toastContext'

function Trigger() {
  const { push } = useToast()
  return (
    <>
      <button type="button" onClick={() => push({ tone: 'success', title: 'Saved' })}>
        ok
      </button>
      <button type="button" onClick={() => push({ tone: 'error', title: 'Failed' })}>
        fail
      </button>
    </>
  )
}

function renderToasts() {
  return render(
    <ToastProvider>
      <Trigger />
    </ToastProvider>
  )
}

describe('ToastProvider', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  it('announces success politely and errors assertively', () => {
    renderToasts()
    fireEvent.click(screen.getByRole('button', { name: 'ok' }))
    expect(screen.getByRole('status')).toHaveTextContent('Saved')

    fireEvent.click(screen.getByRole('button', { name: 'fail' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Failed')
  })

  it('auto-dismisses after five seconds and can be closed manually', () => {
    vi.useFakeTimers()
    renderToasts()
    fireEvent.click(screen.getByRole('button', { name: 'ok' }))
    expect(screen.getByRole('status')).toBeInTheDocument()

    act(() => {
      vi.advanceTimersByTime(5000)
    })
    expect(screen.queryByRole('status')).not.toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'ok' }))
    fireEvent.click(screen.getByRole('button', { name: 'Dismiss notification' }))
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('throws when the hook is used outside the provider', () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {})
    expect(() => render(<Trigger />)).toThrow('useToast must be used inside a ToastProvider')
    spy.mockRestore()
  })
})
