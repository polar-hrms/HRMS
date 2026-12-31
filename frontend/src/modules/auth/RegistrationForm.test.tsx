import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { RegistrationForm } from './RegistrationForm'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: { post: vi.fn() },
  default: { post: vi.fn() },
}))

function renderForm() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/register']}>
        <RegistrationForm />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('RegistrationForm', () => {
  beforeEach(() => {
    vi.mocked(api.post).mockReset()
  })

  afterEach(() => {
    vi.clearAllMocks()
  })

  it('renders all form fields', () => {
    renderForm()

    expect(screen.getByLabelText('Organization Name *')).toBeInTheDocument()
    expect(screen.getByLabelText('Slug *')).toBeInTheDocument()
    expect(screen.getByLabelText('Business Email *')).toBeInTheDocument()
    expect(screen.getByLabelText('Contact Person *')).toBeInTheDocument()
    expect(screen.getByLabelText('Contact Number *')).toBeInTheDocument()
    expect(screen.getByLabelText('Full Name *')).toBeInTheDocument()
    expect(screen.getByLabelText('Email *')).toBeInTheDocument()
    expect(screen.getByLabelText('Password *')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Create Tenant' })).toBeInTheDocument()
  })

  it('shows validation errors when required fields are empty', async () => {
    const user = userEvent.setup()
    renderForm()

    await user.click(screen.getByRole('button', { name: 'Create Tenant' }))

    await waitFor(() => {
      expect(screen.getByText('Organization name is required')).toBeInTheDocument()
      expect(screen.getByText('Slug must be at least 3 characters')).toBeInTheDocument()
      expect(screen.getByText('Business email is required')).toBeInTheDocument()
      expect(screen.getByText('Contact person is required')).toBeInTheDocument()
      expect(screen.getByText('Contact number is required')).toBeInTheDocument()
      expect(screen.getByText('Administrator name is required')).toBeInTheDocument()
      expect(screen.getByText('Administrator email is required')).toBeInTheDocument()
      expect(screen.getByText('Password must be at least 12 characters')).toBeInTheDocument()
    })
  })

  it('shows slug format error for invalid slug', async () => {
    const user = userEvent.setup()
    renderForm()

    await user.type(screen.getByLabelText('Slug *'), 'invalid slug!')
    await user.click(screen.getByLabelText('Organization Name *')) // blur to trigger validation

    await waitFor(() => {
      expect(screen.getByText('Slug may contain letters, numbers, and hyphens, and must start and end with a letter or number')).toBeInTheDocument()
    })
  })

  it('shows email format error for invalid email', async () => {
    const user = userEvent.setup()
    renderForm()

    await user.type(screen.getByLabelText('Business Email *'), 'invalid-email')
    await user.click(screen.getByLabelText('Organization Name *')) // blur to trigger validation

    await waitFor(() => {
      expect(screen.getByText('Business email must be valid')).toBeInTheDocument()
    })
  })

  it('shows password complexity error for weak password', async () => {
    const user = userEvent.setup()
    renderForm()

    await user.type(screen.getByLabelText('Password *'), 'weakpassword')
    await user.click(screen.getByLabelText('Organization Name *')) // blur to trigger validation

    await waitFor(() => {
      expect(screen.getByText('Password must contain at least one letter, one number, and one symbol')).toBeInTheDocument()
    })
  })

  it('shows loading state during submission', async () => {
    const user = userEvent.setup()
    renderForm()

    let resolveFn: (value: AxiosResponse) => void
    const promise = new Promise<AxiosResponse>((resolve) => {
      resolveFn = resolve
    })
    vi.mocked(api.post).mockReturnValue(promise)

    // Fill valid data
    await user.type(screen.getByLabelText('Organization Name *'), 'Acme Technologies')
    await user.type(screen.getByLabelText('Slug *'), 'acme-tech')
    await user.type(screen.getByLabelText('Business Email *'), 'hello@acme.example')
    await user.type(screen.getByLabelText('Contact Person *'), 'Asha Rao')
    await user.type(screen.getByLabelText('Contact Number *'), '+91 98765 43210')
    await user.type(screen.getByLabelText('Full Name *'), 'Asha Rao')
    await user.type(screen.getByLabelText('Email *'), 'asha@acme.example')
    await user.type(screen.getByLabelText('Password *'), 'StrongPass#2026')

    await user.click(screen.getByRole('button', { name: 'Create Tenant' }))

    // Check loading state
    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Creating tenant...' })).toBeInTheDocument()
    })
    expect(screen.getByRole('button', { name: 'Creating tenant...' })).toBeDisabled()

    // Resolve the promise
    resolveFn!({
      data: { tenantId: 'test-id', slug: 'acme-tech', tenantAdminEmail: 'asha@acme.example' },
    } as AxiosResponse)

    // Check success state
    await waitFor(() => {
      expect(screen.getByText('Registration Successful!')).toBeInTheDocument()
    })
  })

  it('shows error message on registration failure', async () => {
    const user = userEvent.setup()
    renderForm()

    vi.mocked(api.post).mockRejectedValue(new Error('Tenant slug is already taken'))

    // Fill valid data
    await user.type(screen.getByLabelText('Organization Name *'), 'Acme Technologies')
    await user.type(screen.getByLabelText('Slug *'), 'acme-tech')
    await user.type(screen.getByLabelText('Business Email *'), 'hello@acme.example')
    await user.type(screen.getByLabelText('Contact Person *'), 'Asha Rao')
    await user.type(screen.getByLabelText('Contact Number *'), '+91 98765 43210')
    await user.type(screen.getByLabelText('Full Name *'), 'Asha Rao')
    await user.type(screen.getByLabelText('Email *'), 'asha@acme.example')
    await user.type(screen.getByLabelText('Password *'), 'StrongPass#2026')

    await user.click(screen.getByRole('button', { name: 'Create Tenant' }))

    await waitFor(() => {
      expect(screen.getByText('Tenant slug is already taken')).toBeInTheDocument()
    })
  })

  it('shows success details after successful registration', async () => {
    const user = userEvent.setup()
    renderForm()

    vi.mocked(api.post).mockResolvedValue({
      data: { tenantId: 'test-tenant-id', slug: 'acme-tech', tenantAdminEmail: 'asha@acme.example' },
    } as AxiosResponse)

    // Fill valid data
    await user.type(screen.getByLabelText('Organization Name *'), 'Acme Technologies')
    await user.type(screen.getByLabelText('Slug *'), 'acme-tech')
    await user.type(screen.getByLabelText('Business Email *'), 'hello@acme.example')
    await user.type(screen.getByLabelText('Contact Person *'), 'Asha Rao')
    await user.type(screen.getByLabelText('Contact Number *'), '+91 98765 43210')
    await user.type(screen.getByLabelText('Full Name *'), 'Asha Rao')
    await user.type(screen.getByLabelText('Email *'), 'asha@acme.example')
    await user.type(screen.getByLabelText('Password *'), 'StrongPass#2026')

    await user.click(screen.getByRole('button', { name: 'Create Tenant' }))

    await waitFor(() => {
      expect(screen.getByText('Registration Successful!')).toBeInTheDocument()
      expect(screen.getByText('test-tenant-id')).toBeInTheDocument()
      expect(screen.getByText('acme-tech')).toBeInTheDocument()
      expect(screen.getByText('asha@acme.example')).toBeInTheDocument()
    })
  })
})