import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ChangePasswordDialog } from './ChangePasswordDialog'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

function renderDialog() {
  const queryClient = new QueryClient({
    defaultOptions: { mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <ChangePasswordDialog open onClose={vi.fn()} />
    </QueryClientProvider>,
  )
}

describe('ChangePasswordDialog', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.post).mockResolvedValue({ data: undefined } as AxiosResponse)
  })

  it('submits the current and new password', async () => {
    const user = userEvent.setup()
    renderDialog()
    await user.type(screen.getByLabelText('Current password'), 'StrongPass#2026')
    await user.type(screen.getByLabelText('New password'), 'NewStrongPass#2027')
    await user.type(screen.getByLabelText('Confirm new password'), 'NewStrongPass#2027')
    await user.click(screen.getByRole('button', { name: 'Change password' }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/change-password', {
        currentPassword: 'StrongPass#2026',
        newPassword: 'NewStrongPass#2027',
      })
    })
    expect(
      await screen.findByText(/Your other sessions were signed out/),
    ).toBeInTheDocument()
  })

  it('rejects a confirmation mismatch without calling the API', async () => {
    const user = userEvent.setup()
    renderDialog()
    await user.type(screen.getByLabelText('Current password'), 'StrongPass#2026')
    await user.type(screen.getByLabelText('New password'), 'NewStrongPass#2027')
    await user.type(screen.getByLabelText('Confirm new password'), 'DifferentPass#2027')
    await user.click(screen.getByRole('button', { name: 'Change password' }))
    expect(
      await screen.findByText('New password and confirmation do not match.'),
    ).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()
  })
})
