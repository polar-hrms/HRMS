import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosResponse } from 'axios'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { NotificationsPage } from './NotificationsPage'
import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type { NotificationItem } from './types'

const authState = vi.hoisted(() => ({
  permissions: ['NOTIFICATION_READ'] as string[],
}))

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({
    user: {
      userId: 'user-1',
      tenantId: 'tenant-1',
      tenantSlug: 'acme',
      email: 'user@example.com',
      fullName: 'Test User',
      roles: ['EMPLOYEE'],
      permissions: authState.permissions,
      emailVerified: true,
    },
    status: 'authenticated',
    login: vi.fn(),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  }),
}))

vi.mock('../../services/api', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const unreadNotification: NotificationItem = {
  notificationId: 'notif-1',
  templateCode: 'LEAVE_APPROVED',
  title: 'Leave approved',
  body: 'Your leave request was approved.',
  entityType: 'LEAVE_REQUEST',
  entityId: 'request-1',
  actionUrl: '/leave/my',
  read: false,
  readAt: null,
  createdAt: '2026-12-06T09:00:00Z',
}

const readNotification: NotificationItem = {
  notificationId: 'notif-2',
  templateCode: 'LEAVE_SUBMITTED',
  title: 'Leave request submitted',
  body: 'Your request is pending approval.',
  entityType: 'LEAVE_REQUEST',
  entityId: 'request-2',
  actionUrl: '/leave/my',
  read: true,
  readAt: '2026-12-05T09:00:00Z',
  createdAt: '2026-12-05T08:00:00Z',
}

function notificationsPage(
  content: NotificationItem[],
  overrides: Partial<PageResponse<NotificationItem>> = {}
): PageResponse<NotificationItem> {
  return {
    content,
    page: 0,
    size: 10,
    totalElements: content.length,
    totalPages: content.length > 0 ? 1 : 0,
    ...overrides,
  }
}

function mockApi({
  list = notificationsPage([unreadNotification, readNotification]),
  unreadCount = 1,
}: {
  list?: PageResponse<NotificationItem>
  unreadCount?: number
} = {}) {
  vi.mocked(api.get).mockImplementation((url: string) => {
    if (url === '/notifications/unread-count') {
      return Promise.resolve({ data: { unreadCount } } as AxiosResponse)
    }
    if (url === '/notifications') {
      return Promise.resolve({ data: list } as AxiosResponse)
    }
    return Promise.reject(new Error(`unexpected GET ${url}`))
  })
  vi.mocked(api.post).mockImplementation((url: string) => {
    if (url.endsWith('/read-all')) {
      return Promise.resolve({ data: { unreadCount: 0 } } as AxiosResponse)
    }
    return Promise.resolve({ data: { ...unreadNotification, read: true } } as AxiosResponse)
  })
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <NotificationsPage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe('NotificationsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authState.permissions = ['NOTIFICATION_READ']
  })

  it('lists notifications with title, body, read state and action link', async () => {
    mockApi()
    renderPage()

    expect(await screen.findByText('Leave approved')).toBeInTheDocument()
    expect(screen.getByText('Your leave request was approved.')).toBeInTheDocument()
    expect(screen.getByText('Leave request submitted')).toBeInTheDocument()
    expect(screen.getByText('Unread')).toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: 'Open' })[0]).toHaveAttribute(
      'href',
      '/dashboard/leave/my'
    )
    expect(screen.getByText('1 unread notification')).toBeInTheDocument()
  })

  it('renders overtime, missing punch, shift rotation and encashment types with deep links', async () => {
    const typedNotifications: NotificationItem[] = [
      {
        notificationId: 'notif-ot',
        templateCode: 'OVERTIME_APPROVED',
        title: 'Overtime approved',
        body: 'Your overtime was approved.',
        entityType: 'OVERTIME_ENTRY',
        entityId: 'entry-1',
        actionUrl: '/attendance/overtime',
        read: false,
        readAt: null,
        createdAt: '2026-12-22T09:00:00Z',
      },
      {
        notificationId: 'notif-mp',
        templateCode: 'MISSING_PUNCH_DETECTED',
        title: 'Missing punch detected',
        body: 'A missing punch was detected.',
        entityType: 'MISSING_PUNCH',
        entityId: 'punch-1',
        actionUrl: '/attendance/missing-punches',
        read: false,
        readAt: null,
        createdAt: '2026-12-22T10:00:00Z',
      },
      {
        notificationId: 'notif-rot',
        templateCode: 'SHIFT_ROTATION_ASSIGNED',
        title: 'Shift rotation started',
        body: 'Your rotation started.',
        entityType: 'SHIFT_ROTATION_ASSIGNMENT',
        entityId: 'rotation-1',
        actionUrl: '/my-shift',
        read: true,
        readAt: '2026-12-22T11:05:00Z',
        createdAt: '2026-12-22T11:00:00Z',
      },
      {
        notificationId: 'notif-enc',
        templateCode: 'LEAVE_ENCASHMENT_REQUESTED',
        title: 'Leave encashment needs review',
        body: 'An employee requested encashment.',
        entityType: 'LEAVE_ENCASHMENT_REQUEST',
        entityId: 'encashment-1',
        actionUrl: '/leave/encashment',
        read: false,
        readAt: null,
        createdAt: '2026-12-22T12:00:00Z',
      },
    ]
    mockApi({ list: notificationsPage(typedNotifications), unreadCount: 3 })
    renderPage()

    expect(await screen.findByText('Overtime approved')).toBeInTheDocument()
    expect(screen.getByText('Missing punch detected')).toBeInTheDocument()
    expect(screen.getByText('Shift rotation started')).toBeInTheDocument()
    expect(screen.getByText('Leave encashment needs review')).toBeInTheDocument()
    expect(screen.getByText('Overtime')).toBeInTheDocument()
    expect(screen.getByText('Missing punch')).toBeInTheDocument()
    expect(screen.getByText('Shift rotation')).toBeInTheDocument()
    expect(screen.getByText('Leave encashment')).toBeInTheDocument()
    const links = screen.getAllByRole('link', { name: 'Open' })
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/dashboard/attendance/overtime',
      '/dashboard/attendance/missing-punches',
      '/dashboard/my-shift',
      '/dashboard/leave/encashment',
    ])
  })

  it('marks one notification read', async () => {
    mockApi()
    const actor = userEvent.setup()
    renderPage()

    await screen.findByText('Leave approved')
    await actor.click(screen.getByRole('button', { name: 'Mark read' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/notifications/notif-1/read')
    })
  })

  it('marks all notifications read', async () => {
    mockApi()
    const actor = userEvent.setup()
    renderPage()

    await screen.findByText('Leave approved')
    await actor.click(screen.getByRole('button', { name: 'Mark all read' }))

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/notifications/read-all')
    })
  })

  it('renders the empty state', async () => {
    mockApi({ list: notificationsPage([]), unreadCount: 0 })
    renderPage()

    expect(await screen.findByText('No notifications yet.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Mark all read' })).toBeDisabled()
  })

  it('renders the error state with retry', async () => {
    vi.mocked(api.get).mockImplementation((url: string) => {
      if (url === '/notifications/unread-count') {
        return Promise.resolve({ data: { unreadCount: 0 } } as AxiosResponse)
      }
      return Promise.reject(new Error('Unable to load notifications.'))
    })
    renderPage()

    expect(await screen.findByText('Unable to load notifications.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Retry/ })).toBeInTheDocument()
  })

  it('sends the unreadOnly filter and resets to the first page', async () => {
    mockApi()
    const actor = userEvent.setup()
    renderPage()

    await screen.findByText('Leave approved')
    await actor.click(screen.getByLabelText('Unread only'))

    await waitFor(() => {
      expect(vi.mocked(api.get)).toHaveBeenLastCalledWith('/notifications', {
        params: { unreadOnly: true, page: 0, size: 10 },
      })
    })
  })

  it('shows access denied without NOTIFICATION_READ and does not call the API', async () => {
    authState.permissions = []
    renderPage()

    expect(await screen.findByText('Access denied')).toBeInTheDocument()
    expect(api.get).not.toHaveBeenCalled()
  })
})
