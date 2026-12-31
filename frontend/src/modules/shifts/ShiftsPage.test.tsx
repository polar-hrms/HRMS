import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ShiftsPage } from './ShiftsPage'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { Shift } from './types'
import type { WorkLocation } from '../../types/org'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
  },
}))

const authState = vi.hoisted(() => ({
  permissions: [] as string[],
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'admin@example.com',
      fullName: 'Admin User',
      roles: ['TENANT_ADMIN'],
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

const generalShift: Shift = {
  shiftId: 'shift-1',
  shiftCode: 'GEN',
  shiftName: 'General Shift',
  startTime: '09:00:00',
  endTime: '18:00:00',
  isOvernight: false,
  breakDurationMinutes: 60,
  gracePeriodMinutes: 10,
  workingDays: [1, 2, 3, 4, 5],
  workingDaysSummary: 'Mon, Tue, Wed, Thu, Fri',
  weeklyOffSummary: 'Sat, Sun',
  applicableWorkLocationId: null,
  applicableWorkLocationName: null,
  description: 'Standard day shift',
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

const hyderabadHq: WorkLocation = {
  workLocationId: 'location-1',
  branchId: 'branch-1',
  branchName: 'Hyderabad Branch',
  workLocationCode: 'HYD-HQ',
  workLocationName: 'Hyderabad HQ',
  addressLine1: null,
  addressLine2: null,
  city: null,
  state: null,
  pinCode: null,
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

function page(content: Shift[]): PageResponse<Shift> {
  return {
    content,
    page: 0,
    size: content.length,
    totalElements: content.length,
    totalPages: content.length === 0 ? 0 : 1,
  }
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ShiftsPage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('ShiftsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['SHIFT_READ', 'SHIFT_WRITE']
    vi.mocked(api.get).mockResolvedValue({ data: page([generalShift]) } as AxiosResponse)
  })

  it('lists shifts with timing and working-day summaries', async () => {
    renderPage()

    expect(await screen.findByText('General Shift')).toBeInTheDocument()
    expect(screen.getByText('GEN')).toBeInTheDocument()
    expect(screen.getByText('09:00 AM - 06:00 PM')).toBeInTheDocument()
    expect(screen.getByText('Mon, Tue, Wed, Thu, Fri')).toBeInTheDocument()
    expect(screen.getByText('Sat, Sun')).toBeInTheDocument()
    expect(screen.getAllByText('All locations')).toHaveLength(2)
    expect(screen.getByRole('link', { name: 'New shift' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'View' })).toHaveAttribute(
      'href',
      '/dashboard/shifts/shift-1'
    )
  })

  it('hides the create action for read-only users', async () => {
    authState.permissions = ['SHIFT_READ']
    renderPage()

    expect(await screen.findByText('General Shift')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'New shift' })).not.toBeInTheDocument()
  })

  it('shows an empty state when no shifts exist', async () => {
    vi.mocked(api.get).mockResolvedValue({ data: page([]) } as AxiosResponse)
    renderPage()

    expect(await screen.findByText('No shifts found.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Create the first shift' })).toBeInTheDocument()
  })

  it('searches shifts by query text', async () => {
    const user = userEvent.setup()
    renderPage()
    await screen.findByText('General Shift')

    await user.type(screen.getByLabelText('Search'), 'gen')
    await user.click(screen.getByRole('button', { name: 'Apply' }))

    await waitFor(() => {
      expect(api.get).toHaveBeenLastCalledWith('/shifts', {
        params: {
          page: 0,
          size: 20,
          q: 'gen',
          active: undefined,
          applicableWorkLocationId: undefined,
          sort: 'name',
          direction: 'asc',
        },
      })
    })
  })

  it('filters shifts by applicable work location', async () => {
    const user = userEvent.setup()
    authState.permissions = ['SHIFT_READ', 'ORG_WORK_LOCATION_READ']
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/org/work-locations') {
        return Promise.resolve({
          data: {
            content: [hyderabadHq],
            page: 0,
            size: 1,
            totalElements: 1,
            totalPages: 1,
          },
        } as AxiosResponse)
      }
      return Promise.resolve({ data: page([generalShift]) } as AxiosResponse)
    })
    renderPage()

    await screen.findByText('General Shift')
    await user.selectOptions(screen.getByLabelText('Work location'), 'location-1')

    await waitFor(() => {
      expect(api.get).toHaveBeenLastCalledWith('/shifts', {
        params: {
          page: 0,
          size: 20,
          q: undefined,
          active: undefined,
          applicableWorkLocationId: 'location-1',
          sort: 'name',
          direction: 'asc',
        },
      })
    })
  })
})
