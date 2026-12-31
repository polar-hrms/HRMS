import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { OperationsPage } from './OperationsPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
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

const jobs = [
  {
    jobName: 'AUTO_ABSENT_MARKER',
    description: 'Marks overdue unmarked working days absent.',
    schedule: '0 0 1 * * *',
    lastRun: null,
  },
  {
    jobName: 'AUDIT_RETENTION',
    description: 'Deletes audit events older than the retention window.',
    schedule: '0 0 2 * * *',
    lastRun: null,
  },
]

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
          <OperationsPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>
  )
}

describe('OperationsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockResolvedValue({ data: jobs } as AxiosResponse)
  })

  it('disables Run for audit retention when only SCHEDULER_JOB_RUN is held', async () => {
    authState.permissions = ['SCHEDULER_JOB_RUN']
    renderPage()

    expect(
      await screen.findByRole('button', { name: 'Run Auto absent marker' })
    ).toBeEnabled()
    const retentionButton = screen.getByRole('button', { name: 'Run Audit retention' })
    expect(retentionButton).toBeDisabled()
    expect(retentionButton).toHaveAttribute('title', 'Requires AUDIT_RETENTION_RUN permission')
  })

  it('enables Run for audit retention when AUDIT_RETENTION_RUN is held', async () => {
    authState.permissions = ['SCHEDULER_JOB_RUN', 'AUDIT_RETENTION_RUN']
    renderPage()

    expect(
      await screen.findByRole('button', { name: 'Run Audit retention' })
    ).toBeEnabled()
  })
})
