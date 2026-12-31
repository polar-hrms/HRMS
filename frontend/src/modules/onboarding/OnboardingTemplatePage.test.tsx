import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { OnboardingTemplatePage } from './OnboardingTemplatePage'
import { EmployeeOnboardingPanel } from './EmployeeOnboardingPanel'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}))

const authState = vi.hoisted(() => ({ permissions: [] as string[] }))
vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({ user: { permissions: authState.permissions } }),
}))

function renderWithProviders(ui: React.ReactElement) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 }, mutations: { retry: false } },
  })
  return render(
    <ToastProvider>
      <QueryClientProvider client={queryClient}>{ui}</QueryClientProvider>
    </ToastProvider>
  )
}

const item = {
  itemId: 'item-1',
  title: 'Submit ID proof',
  category: 'DOCUMENT',
  description: null,
  ownerName: 'HR',
  defaultOwnerRole: null,
  dueDaysOffset: 2,
  sortOrder: 1,
  active: true,
}

const task = {
  taskId: 'task-1',
  employeeId: 'emp-1',
  templateItemId: 'item-1',
  title: 'Submit ID proof',
  category: 'DOCUMENT',
  description: null,
  ownerName: 'HR',
  ownerUserId: null,
  dueDate: '2026-12-26',
  status: 'PENDING',
  completedBy: null,
  completedAt: null,
  remarks: null,
}

describe('Onboarding UI', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['EMPLOYEE_WRITE']
  })

  it('lists and adds onboarding template tasks', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockResolvedValue({ data: [item] } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({ data: item } as AxiosResponse)
    renderWithProviders(<OnboardingTemplatePage />)
    expect(await screen.findByText('Submit ID proof')).toBeInTheDocument()
    await user.type(screen.getByLabelText('Task title *'), 'Sign policy')
    await user.click(screen.getByRole('button', { name: 'Add task' }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/org/onboarding-template/items', {
        title: 'Sign policy',
        category: 'DOCUMENT',
        ownerName: undefined,
        dueDaysOffset: 0,
        sortOrder: 2,
      })
    })
  })

  it('completes an assigned onboarding task', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockResolvedValue({
      data: { employeeId: 'emp-1', total: 1, pending: 1, completed: 0, waived: 0, tasks: [task] },
    } as AxiosResponse)
    vi.mocked(api.put).mockResolvedValue({ data: { ...task, status: 'COMPLETED' } } as AxiosResponse)
    renderWithProviders(<EmployeeOnboardingPanel employeeId="emp-1" />)
    await user.click(await screen.findByRole('button', { name: 'Mark done' }))
    await waitFor(() => {
      expect(api.put).toHaveBeenCalledWith('/employees/emp-1/onboarding/tasks/task-1', {
        status: 'COMPLETED',
        remarks: undefined,
      })
    })
  })
})
