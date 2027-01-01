import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { OrgChartPage } from './OrgChartPage'
import { api } from '../../services/api'
import type { OrgChartNode } from '../../types/org'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    patch: vi.fn(),
    delete: vi.fn(),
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
      fullName: 'Asha Rao',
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

const engineer: OrgChartNode = {
  employeeId: 'emp-3',
  employeeCode: 'POL-0003',
  fullName: 'Arjun Nair',
  designationName: 'Software Engineer',
  departmentName: 'Engineering',
  reportingManagerId: 'emp-2',
  employmentStatus: 'ON_NOTICE',
  level: 2,
  childCount: 0,
  children: [],
}

const manager: OrgChartNode = {
  employeeId: 'emp-2',
  employeeCode: 'POL-0002',
  fullName: 'Maya Rao',
  designationName: 'Engineering Manager',
  departmentName: 'Engineering',
  reportingManagerId: 'emp-1',
  employmentStatus: 'ACTIVE',
  level: 1,
  childCount: 1,
  children: [engineer],
}

const qaAnalyst: OrgChartNode = {
  employeeId: 'emp-4',
  employeeCode: 'POL-0004',
  fullName: 'Priya Iyer',
  designationName: 'QA Analyst',
  departmentName: 'Quality',
  reportingManagerId: 'emp-1',
  employmentStatus: 'INACTIVE',
  level: 1,
  childCount: 0,
  children: [],
}

const root: OrgChartNode = {
  employeeId: 'emp-1',
  employeeCode: 'POL-0001',
  fullName: 'Asha Rao',
  designationName: 'Chief Executive Officer',
  departmentName: 'Leadership',
  reportingManagerId: null,
  employmentStatus: 'ACTIVE',
  level: 0,
  childCount: 2,
  children: [manager, qaAnalyst],
}

const chart = [root]

interface DetailFixture {
  employeeId: string
  employeeCode: string
  firstName: string
  lastName: string
  officialEmail: string | null
  contactNumber: string | null
  dateOfJoining: string | null
  departmentName: string | null
  designationName: string | null
  reportingManagerName: string | null
  workLocationName: string | null
  employmentStatus: string
  profilePhotoUrl: string | null
}

function detail(overrides: Partial<DetailFixture> = {}): DetailFixture {
  return {
    employeeId: 'emp-2',
    employeeCode: 'POL-0002',
    firstName: 'Maya',
    lastName: 'Rao',
    officialEmail: 'maya.rao@example.com',
    contactNumber: '+91 98450 11111',
    dateOfJoining: '2022-04-11',
    departmentName: 'Engineering',
    designationName: 'Engineering Manager',
    reportingManagerName: 'Asha Rao',
    workLocationName: 'Hyderabad HQ',
    employmentStatus: 'ACTIVE',
    profilePhotoUrl: null,
    ...overrides,
  }
}

function apiError(status: number, code: string, message: string) {
  return Object.assign(new Error(message), {
    isAxiosError: true,
    response: {
      status,
      data: { code, message, correlationId: `ref-${status}` },
    },
  })
}

type DetailOutcome = DetailFixture | Error | 'pending'

function mockApi(details: Record<string, DetailOutcome> = {}) {
  vi.mocked(api.get).mockImplementation(async (url: string) => {
    if (url === '/org/chart') {
      return { data: chart } as AxiosResponse
    }
    const match = /^\/employees\/(.+)$/.exec(url)
    if (match) {
      const outcome = details[match[1] ?? '']
      if (outcome === 'pending') {
        return new Promise<AxiosResponse>(() => {})
      }
      if (outcome instanceof Error) {
        throw outcome
      }
      return { data: outcome ?? detail({ employeeId: match[1] }) } as AxiosResponse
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
    <MemoryRouter>
      <QueryClientProvider client={queryClient}>
        <OrgChartPage />
      </QueryClientProvider>
    </MemoryRouter>,
  )
}

describe('OrgChartPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['ORG_CHART_READ', 'EMPLOYEE_READ']
    mockApi({ 'emp-2': detail() })
  })

  it('renders the centered tree with root, children and nested children', async () => {
    renderPage()

    expect(
      await screen.findByRole('button', { name: 'View details for Asha Rao' }),
    ).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'View details for Maya Rao' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'View details for Arjun Nair' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'View details for Priya Iyer' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Organization chart' })).toBeInTheDocument()
    expect(screen.getByText('4 employees in the chart')).toBeInTheDocument()
    expect(screen.getAllByText('Active').length).toBeGreaterThan(0)
    expect(screen.getAllByText('On notice').length).toBeGreaterThan(0)
    expect(screen.getAllByText('Inactive').length).toBeGreaterThan(0)
  })

  it('toggles a reporting line and expands or collapses all nodes', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByRole('button', { name: 'View details for Arjun Nair' })

    const collapseMaya = screen.getByRole('button', {
      name: 'Collapse reports of Maya Rao',
    })
    expect(collapseMaya).toHaveAttribute('aria-expanded', 'true')
    await user.click(collapseMaya)

    expect(
      screen.queryByRole('button', { name: 'View details for Arjun Nair' }),
    ).not.toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'Expand reports of Maya Rao' }),
    ).toHaveAttribute('aria-expanded', 'false')

    await user.click(
      screen.getByRole('button', { name: 'Expand reports of Maya Rao' }),
    )
    expect(
      screen.getByRole('button', { name: 'View details for Arjun Nair' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Collapse all' }))
    expect(
      screen.queryByRole('button', { name: 'View details for Maya Rao' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'View details for Priya Iyer' }),
    ).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Expand all' }))
    expect(
      screen.getByRole('button', { name: 'View details for Maya Rao' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'View details for Arjun Nair' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'View details for Priya Iyer' }),
    ).toBeInTheDocument()
  })

  it('filters, highlights matches, auto-expands ancestors and resets search', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByRole('button', { name: 'View details for Maya Rao' })
    await user.click(
      screen.getByRole('button', { name: 'Collapse reports of Asha Rao' }),
    )
    expect(
      screen.queryByRole('button', { name: 'View details for Arjun Nair' }),
    ).not.toBeInTheDocument()

    const searchBox = screen.getByLabelText('Search the organization chart')
    await user.type(searchBox, 'Arjun')

    expect(
      screen.getByRole('button', { name: 'View details for Arjun Nair' }),
    ).toHaveAttribute('data-match', 'true')
    expect(
      screen.getByRole('button', { name: 'View details for Asha Rao' }),
    ).not.toHaveAttribute('data-match')
    expect(
      screen.queryByRole('button', { name: 'View details for Priya Iyer' }),
    ).not.toBeInTheDocument()
    expect(screen.getByText(/Showing results for “Arjun”/)).toBeInTheDocument()
    expect(screen.getByText(/including the reporting line to each match/)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Reset search' }))
    expect(searchBox).toHaveValue('')
    expect(
      screen.queryByRole('button', { name: 'View details for Priya Iyer' }),
    ).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Expand all' }))
    expect(
      screen.getByRole('button', { name: 'View details for Priya Iyer' }),
    ).toBeInTheDocument()
  })

  it('opens the detail drawer with chart data, fetched contact details and profile link', async () => {
    const user = userEvent.setup()
    renderPage()

    const mayaCard = await screen.findByRole('button', {
      name: 'View details for Maya Rao',
    })
    await user.click(mayaCard)

    const dialog = await screen.findByRole('dialog', { name: 'Maya Rao' })
    expect(within(dialog).getByText('POL-0002')).toBeInTheDocument()
    expect(within(dialog).getByText('Engineering Manager')).toBeInTheDocument()
    expect(within(dialog).getByText('Engineering')).toBeInTheDocument()
    expect(within(dialog).getByText('Asha Rao')).toBeInTheDocument()
    expect(within(dialog).getByText('1 direct report')).toBeInTheDocument()
    expect(within(dialog).getByText('Arjun Nair')).toBeInTheDocument()

    expect(await within(dialog).findByText('maya.rao@example.com')).toBeInTheDocument()
    expect(within(dialog).getByText('+91 98450 11111')).toBeInTheDocument()
    expect(within(dialog).getByText('Hyderabad HQ')).toBeInTheDocument()
    expect(within(dialog).getByText('2022-04-11')).toBeInTheDocument()

    const profileLink = within(dialog).getByRole('link', { name: 'View full profile' })
    expect(profileLink).toHaveAttribute('href', '/dashboard/employees/emp-2')

    fireEvent.keyDown(document, { key: 'Escape' })
    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Maya Rao' })).not.toBeInTheDocument()
    })
    await waitFor(() => {
      expect(mayaCard).toHaveFocus()
    })
  })

  it('shows a permission note on 403 and hides the full profile link without EMPLOYEE_READ', async () => {
    authState.permissions = ['ORG_CHART_READ']
    mockApi({ 'emp-2': apiError(403, 'FORBIDDEN', 'You do not have permission to view this employee') })
    const user = userEvent.setup()
    renderPage()

    await user.click(
      await screen.findByRole('button', { name: 'View details for Maya Rao' }),
    )
    const dialog = await screen.findByRole('dialog', { name: 'Maya Rao' })

    expect(await within(dialog).findByRole('note')).toHaveTextContent(
      'You do not have permission to view contact details.',
    )
    expect(within(dialog).getByText('Engineering Manager')).toBeInTheDocument()
    expect(within(dialog).getByText('Engineering')).toBeInTheDocument()
    expect(
      within(dialog).queryByRole('link', { name: 'View full profile' }),
    ).not.toBeInTheDocument()
    expect(within(dialog).queryByRole('alert')).not.toBeInTheDocument()
  })

  it('shows a not-found note on 404 while keeping chart details', async () => {
    mockApi({ 'emp-2': apiError(404, 'NOT_FOUND', 'Employee not found') })
    const user = userEvent.setup()
    renderPage()

    await user.click(
      await screen.findByRole('button', { name: 'View details for Maya Rao' }),
    )
    const dialog = await screen.findByRole('dialog', { name: 'Maya Rao' })

    expect(
      await within(dialog).findByText(/Employee record was not found/),
    ).toBeInTheDocument()
    expect(within(dialog).getByText('Engineering Manager')).toBeInTheDocument()
    expect(
      within(dialog).getByRole('link', { name: 'View full profile' }),
    ).toBeInTheDocument()
  })

  it('shows inline loading feedback while employee details load', async () => {
    mockApi({ 'emp-2': 'pending' })
    const user = userEvent.setup()
    renderPage()

    await user.click(
      await screen.findByRole('button', { name: 'View details for Maya Rao' }),
    )
    const dialog = await screen.findByRole('dialog', { name: 'Maya Rao' })

    expect(within(dialog).getByRole('status')).toHaveAttribute('aria-busy', 'true')
    expect(within(dialog).getByText('Loading contact details…')).toBeInTheDocument()
    expect(within(dialog).getByText('Engineering Manager')).toBeInTheDocument()
  })

  it('shows access denied and skips the chart request without ORG_CHART_READ', () => {
    authState.permissions = []
    renderPage()

    expect(screen.getByText('Access denied')).toBeInTheDocument()
    expect(api.get).not.toHaveBeenCalled()
  })
})
