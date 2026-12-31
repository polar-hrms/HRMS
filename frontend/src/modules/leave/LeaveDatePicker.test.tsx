import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LeaveDatePicker } from './LeaveDatePicker'
import { api } from '../../services/api'
import { formatLeaveDate } from './format'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
  },
}))

function renderPicker(
  onPickStart = vi.fn(),
  onPickEnd = vi.fn(),
  startDate?: string,
  endDate?: string
) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  render(
    <QueryClientProvider client={queryClient}>
      <LeaveDatePicker
        startDate={startDate}
        endDate={endDate}
        onPickStart={onPickStart}
        onPickEnd={onPickEnd}
      />
    </QueryClientProvider>
  )
  return { onPickStart, onPickEnd }
}

describe('LeaveDatePicker', () => {
  const now = new Date()
  const year = now.getFullYear()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const holidayDate = `${year}-${month}-15`

  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/attendance/holidays') {
        return Promise.resolve({
          data: [
            {
              holidayId: 'hol-1',
              holidayDate,
              holidayName: 'Founders Day',
              applicableWorkLocationId: null,
              applicableWorkLocationName: null,
              description: null,
              createdAt: '2026-01-01T00:00:00Z',
              updatedAt: '2026-01-01T00:00:00Z',
            },
          ],
        } as AxiosResponse)
      }
      if (url === '/attendance/policies/current') {
        return Promise.resolve({
          data: { weeklyOffDays: [6, 7] },
        } as AxiosResponse)
      }
      return Promise.resolve({ data: [] } as AxiosResponse)
    })
  })

  it('marks holidays and weekly offs in the calendar', async () => {
    renderPicker()

    const holidayButton = await screen.findByRole('button', {
      name: new RegExp(`${formatLeaveDate(holidayDate)}.*Founders Day \\(Holiday\\)`),
    })
    expect(holidayButton).toBeInTheDocument()
    const weeklyOffButtons = await screen.findAllByRole('button', {
      name: /Weekly off/,
    })
    expect(weeklyOffButtons.length).toBeGreaterThan(0)
    expect(screen.queryByRole('button', { name: new RegExp(`${formatLeaveDate(holidayDate)}.*Weekly off`) })).toBeNull()
  })

  it('fills start and end dates from the calendar', async () => {
    const user = userEvent.setup()
    const { onPickStart, onPickEnd } = renderPicker()

    const holidayButton = await screen.findByRole('button', {
      name: new RegExp(`${formatLeaveDate(holidayDate)}.*Holiday`),
    })
    await user.click(holidayButton)
    expect(onPickStart).toHaveBeenCalledWith(holidayDate)

    await user.click(screen.getByRole('button', { name: 'End' }))
    await user.click(holidayButton)
    expect(onPickEnd).toHaveBeenCalledWith(holidayDate)
  })
})
