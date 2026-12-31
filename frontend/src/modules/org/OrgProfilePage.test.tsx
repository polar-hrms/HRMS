import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { OrgProfilePage } from './OrgProfilePage'
import { api } from '../../services/api'
import type { OrganizationProfile } from '../../types/org'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    put: vi.fn(),
    post: vi.fn(),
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

const profile: OrganizationProfile = {
  organizationProfileId: 'profile-1',
  tenantId: 'tenant-1',
  legalName: 'Acme Corp',
  logoUrl: null,
  website: 'https://acme.example',
  businessEmail: 'hello@acme.example',
  contactNumber: '+91 90000 00000',
  addressLine1: '1 MG Road',
  addressLine2: null,
  city: 'Hyderabad',
  state: 'Telangana',
  pinCode: '500001',
  country: 'IN',
  currency: 'INR',
  timezone: 'Asia/Kolkata',
  dateFormat: 'DD-MM-YYYY',
  weekStart: 1,
  financialYearStartMonth: 4,
  defaultWorkingDays: 5,
  employeeCodePrefix: 'VRE',
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
}

function mockReferenceData() {
  vi.mocked(api.get).mockImplementation(async (url: string) => {
    if (url === '/org/profile') {
      return { data: profile } as AxiosResponse
    }
    if (url === '/platform/countries') {
      return {
        data: {
          content: [
            { countryId: 'c1', isoCode: 'IN', iso3Code: 'IND', name: 'India', isDefault: true, active: true },
          ],
          page: 0,
          size: 300,
          totalElements: 1,
          totalPages: 1,
        },
      } as AxiosResponse
    }
    if (url === '/platform/states') {
      return {
        data: [
          {
            stateId: 's1',
            countryId: 'c1',
            countryCode: 'IN',
            code: 'TS',
            name: 'Telangana',
            stateType: 'STATE',
            active: true,
          },
        ],
      } as AxiosResponse
    }
    if (url === '/platform/cities') {
      return {
        data: [
          { cityId: 'city1', stateId: 's1', stateName: 'Telangana', name: 'Hyderabad', pinCode: '500001', active: true },
        ],
      } as AxiosResponse
    }
    if (url === '/platform/currencies') {
      return {
        data: [
          { isoCode: 'INR', name: 'Indian Rupee', symbol: 'Rs', decimalDigits: 2, isDefault: true },
        ],
      } as AxiosResponse
    }
    if (url === '/platform/timezones') {
      return {
        data: [
          {
            zoneName: 'Asia/Kolkata',
            displayName: 'India Standard Time (India)',
            utcOffset: '+05:30',
            dst: false,
            isDefault: true,
          },
        ],
      } as AxiosResponse
    }
    if (url === '/platform/date-formats') {
      return {
        data: [{ code: 'DD-MM-YYYY', pattern: 'dd-MM-yyyy', example: '31-12-2026', isDefault: true }],
      } as AxiosResponse
    }
    throw new Error(`Unexpected GET ${url}`)
  })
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
      <OrgProfilePage />
    </QueryClientProvider>
  )
}

describe('OrgProfilePage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ORG_PROFILE_READ', 'ORG_PROFILE_WRITE']
    mockReferenceData()
  })

  it('loads the profile into the form', async () => {
    renderPage()

    expect(await screen.findByDisplayValue('Acme Corp')).toBeInTheDocument()
    expect(screen.getByDisplayValue('VRE')).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Country' })).toHaveTextContent('India')
    await waitFor(() =>
      expect(screen.getByRole('combobox', { name: 'State' })).toHaveTextContent('Telangana')
    )
    expect(screen.getByRole('combobox', { name: 'Timezone' })).toHaveTextContent(
      'India Standard Time'
    )
    expect(screen.getByRole('combobox', { name: 'Currency' })).toHaveTextContent('Indian Rupee')
  })

  it('saves edited profile values', async () => {
    const user = userEvent.setup()
    vi.mocked(api.put).mockResolvedValue({
      data: { ...profile, legalName: 'Acme Updated' },
    } as AxiosResponse)
    renderPage()

    const legalName = await screen.findByDisplayValue('Acme Corp')
    await user.clear(legalName)
    await user.type(legalName, 'Acme Updated')
    await user.click(screen.getByRole('button', { name: 'Save profile' }))

    await waitFor(() => {
      expect(api.put).toHaveBeenCalledWith(
        '/org/profile',
        expect.objectContaining({
          legalName: 'Acme Updated',
          employeeCodePrefix: 'VRE',
          timezone: 'Asia/Kolkata',
          currency: 'INR',
        })
      )
    })
    expect(await screen.findByText('Organization profile saved.')).toBeInTheDocument()
  })

  it('uploads a logo file and updates the profile preview', async () => {
    const user = userEvent.setup()
    URL.createObjectURL = vi.fn(() => 'blob:logo-preview')
    vi.mocked(api.post).mockResolvedValue({
      data: { ...profile, logoUrl: '/api/v1/org/profile/logo/logo-1' },
    } as AxiosResponse)
    renderPage()

    await screen.findByDisplayValue('Acme Corp')
    const input = screen.getByLabelText('Upload logo')
    const file = new File([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], 'logo.png', {
      type: 'image/png',
    })
    await user.upload(input, file)

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/org/profile/logo', expect.any(FormData))
    )
    expect(await screen.findByAltText('Organization logo preview')).toHaveAttribute(
      'src',
      'blob:logo-preview'
    )
    expect(screen.getByText('Organization profile saved.')).toBeInTheDocument()
  })

  it('rejects a logo larger than 2 MB before upload', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByDisplayValue('Acme Corp')
    const file = new File([new Uint8Array(2 * 1024 * 1024 + 1)], 'big.png', {
      type: 'image/png',
    })
    await user.upload(screen.getByLabelText('Upload logo'), file)

    expect(await screen.findByText('Logo must be 2 MB or smaller.')).toBeInTheDocument()
    expect(api.post).not.toHaveBeenCalled()
  })

  it('renders read-only when the write permission is missing', async () => {
    authState.permissions = ['ORG_PROFILE_READ']
    renderPage()

    expect(await screen.findByDisplayValue('Acme Corp')).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Save profile' })).not.toBeInTheDocument()
    expect(
      screen.getByText('You have read-only access to the organization profile.')
    ).toBeInTheDocument()
  })

  it('shows a retry state when the profile cannot be loaded', async () => {
    vi.mocked(api.get).mockRejectedValue(new Error('network down'))
    renderPage()

    expect(await screen.findByText('Unable to load the organization profile.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument()
  })
})
