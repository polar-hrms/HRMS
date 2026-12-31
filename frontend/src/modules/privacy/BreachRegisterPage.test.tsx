import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../../components/ui/Toast'
import {
  BreachRegisterPage,
  PlatformBreachRegisterPage,
} from './BreachRegisterPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    patch: vi.fn(),
    delete: vi.fn(),
  },
}))

const incident = {
  incidentId: '11111111-1111-1111-1111-111111111111',
  tenantId: null,
  scope: 'TENANT',
  referenceNumber: 'BR-20261223-ABC123',
  title: 'Exposed export link',
  description: 'A link was shared externally.',
  category: 'CONFIDENTIALITY',
  severity: 'HIGH',
  status: 'ASSESSED',
  detectedAt: '2026-12-23T08:00:00Z',
  assessedAt: '2026-12-23T09:00:00Z',
  containedAt: null,
  notifiedBoardAt: null,
  notifiedAffectedAt: null,
  closedAt: null,
  boardNotificationDeadline: '2026-12-26T08:00:00Z',
  detailedReportDeadline: '2027-01-22T08:00:00Z',
  certInDueAt: '2026-12-23T14:00:00Z',
  certInReportedAt: null,
  dpdpInitialNotifiedAt: null,
  dpdpDetailedDueAt: '2026-12-26T08:00:00Z',
  dpdpDetailedReportedAt: null,
  boardNotificationOverdue: false,
  certInOverdue: false,
  dpdpDetailedOverdue: false,
  rootCause: null,
  remediation: null,
  affectedTenantIds: [],
}

function renderPage(ui: React.ReactElement) {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={queryClient}>
        <MemoryRouter>{ui}</MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('BreachRegisterPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockResolvedValue({ data: [incident] } as AxiosResponse)
  })

  it('records an incident and advances its status', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockResolvedValue({
      data: { ...incident, incidentId: '22222222-2222-2222-2222-222222222222', status: 'DETECTED' },
    } as AxiosResponse)
    vi.mocked(api.patch).mockResolvedValue({
      data: { ...incident, status: 'CONTAINED' },
    } as AxiosResponse)

    renderPage(<BreachRegisterPage />)

    expect(await screen.findByText('Exposed export link')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Mark contained' }))
    await waitFor(() => {
      expect(api.patch).toHaveBeenCalledWith(
        '/privacy/breach-incidents/11111111-1111-1111-1111-111111111111',
        { status: 'CONTAINED' },
      )
    })

    await user.type(screen.getByLabelText('Title'), 'New exposure')
    await user.type(screen.getByLabelText('Description'), 'Details of exposure')
    await user.selectOptions(screen.getByLabelText('Severity'), 'CRITICAL')
    await user.click(screen.getByRole('button', { name: /Record breach/ }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/privacy/breach-incidents', {
        title: 'New exposure',
        description: 'Details of exposure',
        category: 'CONFIDENTIALITY',
        severity: 'CRITICAL',
      })
    })
  })

  it('links and displays multiple affected tenants on a platform incident', async () => {
    const user = userEvent.setup()
    const firstId = '11111111-1111-1111-1111-111111111111'
    const secondId = '22222222-2222-2222-2222-222222222222'
    vi.mocked(api.get).mockResolvedValue({
      data: [{ ...incident, scope: 'PLATFORM', affectedTenantIds: [firstId, secondId] }],
    } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({
      data: { ...incident, scope: 'PLATFORM', affectedTenantIds: [firstId, secondId] },
    } as AxiosResponse)

    renderPage(<PlatformBreachRegisterPage />)

    expect(await screen.findByText(new RegExp(firstId))).toBeInTheDocument()
    expect(screen.getByText(new RegExp(secondId))).toBeInTheDocument()
    await user.type(screen.getByLabelText('Title'), 'Multi tenant incident')
    await user.type(screen.getByLabelText('Description'), 'Two tenants affected')
    await user.type(screen.getByLabelText(/Affected tenant IDs/), `${firstId}, ${secondId}`)
    await user.click(screen.getByRole('button', { name: /Record breach/ }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/platform/privacy/breach-incidents', {
        title: 'Multi tenant incident',
        description: 'Two tenants affected',
        category: 'CONFIDENTIALITY',
        severity: 'MEDIUM',
        affectedTenantIds: [firstId, secondId],
      })
    })
  })

  it('uses the platform endpoint on the platform register', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockResolvedValue({
      data: { ...incident, scope: 'PLATFORM' },
    } as AxiosResponse)

    renderPage(<PlatformBreachRegisterPage />)

    expect(await screen.findByText('Exposed export link')).toBeInTheDocument()
    expect(api.get).toHaveBeenCalledWith('/platform/privacy/breach-incidents')
    await user.type(screen.getByLabelText('Title'), 'Platform incident')
    await user.type(screen.getByLabelText('Description'), 'Platform details')
    await user.click(screen.getByRole('button', { name: /Record breach/ }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/platform/privacy/breach-incidents', {
        title: 'Platform incident',
        description: 'Platform details',
        category: 'CONFIDENTIALITY',
        severity: 'MEDIUM',
      })
    })
  })
})
