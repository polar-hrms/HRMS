import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { render, screen } from '@testing-library/react'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { VerifyEmailPage } from './VerifyEmailPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: { post: vi.fn() },
  default: { post: vi.fn() },
}))

function renderPage(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/verify-email" element={<VerifyEmailPage />} />
        <Route path="/login" element={<div>Login page</div>} />
      </Routes>
    </MemoryRouter>
  )
}

describe('VerifyEmailPage', () => {
  beforeEach(() => {
    vi.mocked(api.post).mockReset()
  })

  it('verifies a token and shows the success state', async () => {
    vi.mocked(api.post).mockResolvedValue({} as AxiosResponse)
    renderPage('/verify-email?token=abc')

    expect(await screen.findByText('Email verified')).toBeInTheDocument()
    expect(api.post).toHaveBeenCalledWith('/auth/verify-email', { token: 'abc' })
  })

  it('shows the failure state for an invalid token', async () => {
    vi.mocked(api.post).mockRejectedValue(new Error('invalid'))
    renderPage('/verify-email?token=bad')

    expect(await screen.findByText('Verification failed')).toBeInTheDocument()
  })

  it('shows the failure state when the token is missing', async () => {
    renderPage('/verify-email')

    expect(await screen.findByText('Verification failed')).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()
  })
})
