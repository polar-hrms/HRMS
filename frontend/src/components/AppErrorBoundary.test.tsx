import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { AppErrorBoundary } from './AppErrorBoundary'

function Boom({ shouldThrow }: { shouldThrow: boolean }) {
  if (shouldThrow) {
    throw new Error('render exploded')
  }
  return <p>Recovered content</p>
}

describe('AppErrorBoundary', () => {
  it('renders children when nothing throws', () => {
    render(
      <AppErrorBoundary>
        <Boom shouldThrow={false} />
      </AppErrorBoundary>
    )
    expect(screen.getByText('Recovered content')).toBeInTheDocument()
  })

  it('shows a recoverable panel instead of a white screen', () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {})
    render(
      <AppErrorBoundary>
        <Boom shouldThrow />
      </AppErrorBoundary>
    )
    expect(screen.getByRole('alert')).toHaveTextContent('render exploded')
    expect(screen.getByRole('button', { name: /retry/i })).toBeInTheDocument()
    spy.mockRestore()
  })

  it('retries by clearing the caught error', () => {
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {})
    const { rerender } = render(
      <AppErrorBoundary>
        <Boom shouldThrow />
      </AppErrorBoundary>
    )
    rerender(
      <AppErrorBoundary>
        <Boom shouldThrow={false} />
      </AppErrorBoundary>
    )
    fireEvent.click(screen.getByRole('button', { name: /retry/i }))
    expect(screen.getByText('Recovered content')).toBeInTheDocument()
    spy.mockRestore()
  })
})
