import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { NotificationPreferences } from './NotificationPreferences'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const preferences = {
  preferences: [
    { category: 'LEAVE', inApp: true, email: true },
    { category: 'EMPLOYEE', inApp: true, email: true },
  ],
}

function renderComponent() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <NotificationPreferences />
    </QueryClientProvider>
  )
}

describe('NotificationPreferences', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockResolvedValue({ data: preferences } as AxiosResponse)
    vi.mocked(api.put).mockResolvedValue({
      data: {
        preferences: [
          { category: 'LEAVE', inApp: true, email: false },
          { category: 'EMPLOYEE', inApp: true, email: true },
        ],
      },
    } as AxiosResponse)
  })

  it('loads preferences and saves an email toggle', async () => {
    renderComponent()

    const emailCheckbox = await screen.findByLabelText('Leave email notifications')
    expect(emailCheckbox).toBeChecked()
    fireEvent.click(emailCheckbox)
    fireEvent.click(screen.getByRole('button', { name: 'Save preferences' }))

    await waitFor(() =>
      expect(api.put).toHaveBeenCalledWith('/notifications/preferences', {
        preferences: [
          { category: 'LEAVE', inApp: true, email: false },
          { category: 'EMPLOYEE', inApp: true, email: true },
        ],
      })
    )
    expect(await screen.findByText('Preferences saved.')).toBeInTheDocument()
  })
})
