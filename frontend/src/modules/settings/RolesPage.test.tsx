import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { RolesPage } from './RolesPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const roles = [
  {
    roleCode: 'TENANT_ADMIN',
    roleName: 'Tenant Administrator',
    type: 'BUILT_IN',
    status: 'ACTIVE',
    scope: 'ENTIRE_COMPANY',
    permissionCount: 10,
    memberCount: 1,
    createdAt: '2026-12-24',
  },
]
const catalog = [
  { code: 'AUDIT_LOG_READ', description: 'Read audit log' },
  { code: 'EMPLOYEE_READ', description: 'Read employees' },
]
const users = [
  { userId: 'u-1', email: 'admin@example.com', displayName: 'Admin', roles: ['TENANT_ADMIN'] },
]

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <RolesPage />
    </QueryClientProvider>
  )
}

describe('RolesPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/tenant/roles') return Promise.resolve({ data: roles } as AxiosResponse)
      if (url === '/tenant/roles/permission-catalog') {
        return Promise.resolve({ data: catalog } as AxiosResponse)
      }
      if (url === '/tenant/users') return Promise.resolve({ data: users } as AxiosResponse)
      return Promise.reject(new Error(`unexpected GET ${url}`))
    })
    vi.mocked(api.post).mockResolvedValue({
      data: { roleCode: 'AUDITOR', roleName: 'Auditor', permissionCount: 1, permissions: catalog.slice(0, 1) },
    } as AxiosResponse)
    vi.mocked(api.put).mockResolvedValue({ data: users[0] } as AxiosResponse)
  })

  it('lists roles and creates a custom role with selected permissions', async () => {
    const actor = userEvent.setup()
    renderPage()

    expect((await screen.findAllByText('Tenant Administrator')).length).toBeGreaterThan(0)
    await actor.type(await screen.findByLabelText('Role name'), 'Auditor')
    await actor.type(screen.getByLabelText('Role code (optional)'), 'AUDITOR')
    await actor.click(await screen.findByLabelText(/AUDIT_LOG_READ/))
    await actor.click(screen.getByRole('button', { name: 'Create role' }))

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/tenant/roles', {
        code: 'AUDITOR',
        name: 'Auditor',
        permissionCodes: ['AUDIT_LOG_READ'],
      })
    )
  })

  it('assigns a role to a tenant user', async () => {
    const actor = userEvent.setup()
    renderPage()

    await screen.findByLabelText('Role for admin@example.com')
    await actor.click(screen.getByRole('button', { name: 'Save role' }))
    await waitFor(() =>
      expect(api.put).toHaveBeenCalledWith('/tenant/users/u-1/role', { roleCode: 'TENANT_ADMIN' })
    )
  })
})
