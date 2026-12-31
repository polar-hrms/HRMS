import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ResetPasswordPage } from './ResetPasswordPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: { post: vi.fn() },
  default: { post: vi.fn() },
}))

function renderPage(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/reset-password" element={<ResetPasswordPage />} />
        <Route path="/login" element={<div>Login page</div>} />
      </Routes>
    </MemoryRouter>
  )
}

describe('ResetPasswordPage', () => {
  beforeEach(() => {
    vi.mocked(api.post).mockReset()
  })

  it('shows an invalid-link state when the token is missing', () => {
    renderPage('/reset-password')

    expect(screen.getByText('Invalid reset link')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Request a new link' })).toBeInTheDocument()
  })

  it('validates password complexity and confirmation', async () => {
    const user = userEvent.setup()
    renderPage('/reset-password?token=abc')

    await user.type(screen.getByLabelText('New Password'), 'weak')
    await user.type(screen.getByLabelText('Confirm Password'), 'different')
    await user.click(screen.getByRole('button', { name: 'Reset Password' }))

    await waitFor(() => {
      expect(screen.getByText('Password must be at least 12 characters')).toBeInTheDocument()
      expect(screen.getByText('Passwords do not match')).toBeInTheDocument()
    })
    expect(api.post).not.toHaveBeenCalled()
  })

  it('submits the token and new password and shows success', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockResolvedValue({} as AxiosResponse)
    renderPage('/reset-password?token=abc')

    await user.type(screen.getByLabelText('New Password'), 'NewStrongPass#2027')
    await user.type(screen.getByLabelText('Confirm Password'), 'NewStrongPass#2027')
    await user.click(screen.getByRole('button', { name: 'Reset Password' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/auth/reset-password', {
        token: 'abc',
        newPassword: 'NewStrongPass#2027',
      })
      expect(screen.getByText('Password reset')).toBeInTheDocument()
    })
  })
})
