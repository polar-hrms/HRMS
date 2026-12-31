import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '../../components/ui/Toast'
import { LabourCodeSettingsPage } from './LabourCodeSettingsPage'
import { api } from '../../services/api'

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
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
          <LabourCodeSettingsPage />
        </MemoryRouter>
      </QueryClientProvider>
    </ToastProvider>,
  )
}

describe('LabourCodeSettingsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(api.get).mockImplementation((url) => {
      if (url === '/org/employee-categories') {
        return Promise.resolve({
          data: [
            {
              employeeCategoryId: 'cat-1',
              categoryCode: 'PERMANENT',
              categoryName: 'Permanent',
              description: null,
              isDefault: true,
              active: true,
              createdAt: '2026-01-01T00:00:00Z',
              updatedAt: '2026-01-01T00:00:00Z',
            },
          ],
        } as AxiosResponse)
      }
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
    })
  })

  it('lists defaults and creates a category and establishment type', async () => {
    const user = userEvent.setup()
    vi.mocked(api.post).mockImplementation((url, body) => {
      const payload = body as { code: string; name: string }
      if (url === '/org/employee-categories') {
        return Promise.resolve({
          data: {
            employeeCategoryId: 'cat-2',
            categoryCode: payload.code,
            categoryName: payload.name,
            description: null,
            isDefault: false,
            active: true,
            createdAt: '2026-01-01T00:00:00Z',
            updatedAt: '2026-01-01T00:00:00Z',
          },
        } as AxiosResponse)
      }
      return Promise.resolve({
        data: {
          establishmentTypeId: 'type-2',
          typeCode: payload.code,
          typeName: payload.name,
          description: null,
          active: true,
          createdAt: '2026-01-01T00:00:00Z',
          updatedAt: '2026-01-01T00:00:00Z',
        },
      } as AxiosResponse)
    })

    renderPage()

    expect(await screen.findByText('Permanent')).toBeInTheDocument()
    expect(await screen.findByText('Factory')).toBeInTheDocument()

    await user.type(screen.getAllByLabelText('Code')[0]!, 'APPRENTICE')
    await user.type(screen.getAllByLabelText('Name')[0]!, 'Apprentice')
    await user.click(screen.getByRole('button', { name: /Add category/ }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/org/employee-categories', {
        code: 'APPRENTICE',
        name: 'Apprentice',
      })
    })

    const codeInputs = screen.getAllByLabelText('Code')
    await user.type(codeInputs[1]!, 'CONTRACTOR')
    await user.type(screen.getAllByLabelText('Name')[1]!, 'Contractor')
    await user.click(screen.getByRole('button', { name: /Add establishment type/ }))
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/org/establishment-types', {
        code: 'CONTRACTOR',
        name: 'Contractor',
      })
    })
  })
})
