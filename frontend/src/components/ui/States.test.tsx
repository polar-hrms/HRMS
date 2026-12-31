import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { AxiosError, AxiosHeaders } from 'axios'
import { EmptyState } from './EmptyState'
import { ErrorState } from './ErrorState'
import { PageHeader } from './PageHeader'

describe('PageHeader', () => {
  it('renders a single h1 with description and actions', () => {
    render(
      <PageHeader
        title="Employees"
        description="Everyone in this tenant."
        actions={<button type="button">Add employee</button>}
      />
    )
    expect(screen.getByRole('heading', { level: 1, name: 'Employees' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Add employee' })).toBeInTheDocument()
  })
})

describe('EmptyState', () => {
  it('renders a link action', () => {
    render(
      <MemoryRouter>
        <EmptyState
          title="No shifts"
          description="Create the first shift."
          action={{ label: 'New shift', to: '/dashboard/shifts/new' }}
        />
      </MemoryRouter>
    )
    expect(screen.getByRole('link', { name: 'New shift' })).toHaveAttribute(
      'href',
      '/dashboard/shifts/new'
    )
  })
})

describe('ErrorState', () => {
  function axiosError(data: unknown) {
    return new AxiosError('failed', 'ERR_BAD_REQUEST', undefined, undefined, {
      data,
      status: 403,
      statusText: 'Forbidden',
      headers: {},
      config: { headers: new AxiosHeaders() },
    })
  }

  it('shows the server code and correlation id', () => {
    render(
      <ErrorState
        error={axiosError({ code: 'FORBIDDEN', message: 'Nope', correlationId: 'abc-123' })}
      />
    )
    expect(screen.getByRole('alert')).toHaveTextContent('Nope')
    expect(screen.getByText(/FORBIDDEN/)).toBeInTheDocument()
    expect(screen.getByText(/abc-123/)).toBeInTheDocument()
  })

  it('offers a retry action', () => {
    const onRetry = vi.fn()
    render(<ErrorState error={new Error('boom')} onRetry={onRetry} />)
    fireEvent.click(screen.getByRole('button', { name: /retry/i }))
    expect(onRetry).toHaveBeenCalledTimes(1)
  })
})
