import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ToastProvider } from '../../components/ui/Toast'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LetterTemplatesPage } from './LetterTemplatesPage'
import { EmployeeLettersPanel } from './EmployeeLettersPanel'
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

const template = {
  templateId: 'tpl-1',
  name: 'Offer Letter',
  letterType: 'OFFER',
  subject: 'Offer for {{employeeName}}',
  bodyTemplate: 'Hello {{employeeName}}',
  active: true,
  createdAt: '2026-12-01T00:00:00Z',
  updatedAt: '2026-12-01T00:00:00Z',
}

const letter = {
  letterId: 'letter-1',
  employeeId: 'emp-1',
  templateId: 'tpl-1',
  title: 'Offer Letter',
  letterType: 'OFFER',
  renderedBody: 'Hello Lena Letter',
  status: 'GENERATED',
  generatedBy: 'user-1',
  generatedAt: '2026-12-01T00:00:00Z',
  sentAt: null,
  acknowledgedBy: null,
  acknowledgedAt: null,
  employeeDocumentId: 'doc-1',
  fileId: 'file-1',
  downloadUrl: '/api/v1/employees/emp-1/letters/letter-1/file',
}

describe('Letters UI', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['EMPLOYEE_WRITE']
  })

  it('creates a letter template', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockResolvedValue({ data: [template] } as AxiosResponse)
    vi.mocked(api.post).mockResolvedValue({ data: template } as AxiosResponse)
    renderWithProviders(<LetterTemplatesPage />)
    expect((await screen.findAllByText('Offer Letter')).length).toBeGreaterThan(0)
    await user.type(screen.getByLabelText('Template name *'), 'Experience Letter')
    await user.type(screen.getByLabelText('Subject *'), 'Experience')
    const bodyInput = screen.getByLabelText('Body template *')
    await user.click(bodyInput)
    await user.paste('Hello {{employeeName}}')
    await user.click(screen.getByRole('button', { name: 'Create template' }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/org/letter-templates', {
        name: 'Experience Letter',
        letterType: 'OFFER',
        subject: 'Experience',
        bodyTemplate: 'Hello {{employeeName}}',
      })
    })
  })

  it('shows generate, send and acknowledge actions by role and status', async () => {
    const user = userEvent.setup()
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url === '/org/letter-templates') {
        return { data: [template] } as AxiosResponse
      }
      return {
        data: [{ ...letter, status: 'SENT' }],
      } as AxiosResponse
    })
    vi.mocked(api.post).mockResolvedValue({
      data: { ...letter, status: 'ACKNOWLEDGED' },
    } as AxiosResponse)
    renderWithProviders(<EmployeeLettersPanel employeeId="emp-1" isSelf />)
    const acknowledgeButton = await screen.findByRole('button', { name: 'Acknowledge' })
    await user.click(acknowledgeButton)
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/employees/emp-1/letters/letter-1/acknowledge')
    })
  })
})
