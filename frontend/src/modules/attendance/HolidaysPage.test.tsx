import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../../components/ui/Toast'
import { api } from '../../services/api'
import { HolidaysPage } from './HolidaysPage'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'hr@example.com',
      fullName: 'Hana HR',
      roles: ['HR_ADMIN'],
      permissions: [
        'ATTENDANCE_POLICY_READ',
        'ATTENDANCE_HOLIDAY_WRITE',
        'ORG_WORK_LOCATION_READ',
        'ORG_BRANCH_READ',
      ],
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={queryClient}>
        <MemoryRouter>
          <HolidaysPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('HolidaysPage scope', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/attendance/holidays') {
        return Promise.resolve({
          data: [
            {
              holidayId: 'h-1',
              holidayDate: '2026-01-26',
              holidayName: 'Republic Day',
              applicableWorkLocationId: null,
              applicableWorkLocationName: null,
              applicableBranchId: null,
              applicableBranchName: null,
              applicableStateId: null,
              applicableState: 'Telangana',
              applicableEstablishmentTypeId: null,
              applicableEstablishmentTypeName: null,
              description: null,
              createdAt: '2026-01-01T00:00:00Z',
              updatedAt: '2026-01-01T00:00:00Z',
            },
          ],
        } as AxiosResponse)
      }
      if (url === '/org/branches' || url === '/org/work-locations') {
        return Promise.resolve({
          data: {
            content: url === '/org/branches'
              ? [
                  {
                    branchId: 'branch-1',
                    branchCode: 'HYD',
                    branchName: 'Hyderabad',
                  },
                ]
              : [
                  {
                    workLocationId: 'loc-1',
                    workLocationCode: 'HYD-HQ',
                    workLocationName: 'Hyderabad HQ',
                  },
                ],
            totalElements: 1,
            totalPages: 1,
            page: 0,
            size: 100,
          },
        } as AxiosResponse)
      }
      if (url === '/org/establishment-types') {
        return Promise.resolve({
          data: [
            {
              establishmentTypeId: 'type-1',
              typeCode: 'FACTORY',
              typeName: 'Factory',
              description: null,
              active: true,
              createdAt: '2026-01-01T00:00:00Z',
              updatedAt: '2026-01-01T00:00:00Z',
            },
          ],
        } as AxiosResponse)
      }
      return Promise.resolve({ data: [] } as AxiosResponse)
    })
    vi.mocked(api.post).mockResolvedValue({
      data: { holidayId: 'h-2' },
    } as AxiosResponse)
  })

  it('shows resolved scope labels and sends branch/state/establishment scope', async () => {
    const user = userEvent.setup()
    renderPage()

    expect(await screen.findByText('State: Telangana')).toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('Date'), {
      target: { value: '2026-03-04' },
    })
    await user.type(screen.getByLabelText('Holiday name'), 'Hyderabad Plant Day')
    await waitFor(() => {
      expect(screen.getByRole('option', { name: 'HYD · Hyderabad' })).toBeInTheDocument()
    })
    await user.selectOptions(screen.getByLabelText('Applies to branch'), 'branch-1')
    await user.type(screen.getByLabelText('Applies to state'), 'Telangana')
    await waitFor(() => {
      expect(screen.getByRole('option', { name: 'FACTORY · Factory' })).toBeInTheDocument()
    })
    await user.selectOptions(
      screen.getByLabelText('Applies to establishment type'),
      'type-1',
    )
    await user.click(screen.getByRole('button', { name: 'Add holiday' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/attendance/holidays',
        expect.objectContaining({
          holidayDate: '2026-03-04',
          holidayName: 'Hyderabad Plant Day',
          applicableWorkLocationId: null,
          applicableBranchId: 'branch-1',
          applicableState: 'Telangana',
          applicableEstablishmentTypeId: 'type-1',
          description: null,
        }),
      )
    })
  })
})
