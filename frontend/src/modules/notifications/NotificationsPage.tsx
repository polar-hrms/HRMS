import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { PageHeader } from '../../components/ui/PageHeader'
import { Button } from '../../components/ui/Button'
import { DataTable, type Column } from '../../components/ui/DataTable'
import { RequirePermission } from '../../components/RequirePermission'
import {
  fetchNotifications,
  fetchUnreadCount,
  markAllNotificationsRead,
  markNotificationRead,
} from './api'
import { formatNotificationTime, notificationCategory, notificationHref } from './format'
import { NotificationPreferences } from './NotificationPreferences'
import type { NotificationItem } from './types'

const PAGE_SIZE = 10

function NotificationsInbox() {
  const [unreadOnly, setUnreadOnly] = useState(false)
  const [showPreferences, setShowPreferences] = useState(false)
  const [page, setPage] = useState(0)
  const queryClient = useQueryClient()

  const listQuery = useQuery({
    queryKey: ['notifications', 'list', { unreadOnly, page }],
    queryFn: () =>
      fetchNotifications({
        unreadOnly: unreadOnly || undefined,
        page,
        size: PAGE_SIZE,
      }),
    retry: false,
  })
  const unreadQuery = useQuery({
    queryKey: ['notifications', 'unread-count'],
    queryFn: fetchUnreadCount,
    refetchInterval: 30_000,
    retry: false,
  })

  const markOne = useMutation({
    mutationFn: markNotificationRead,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['notifications'] }),
  })
  const markAll = useMutation({
    mutationFn: markAllNotificationsRead,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['notifications'] }),
  })

  const unreadCount = unreadQuery.data?.unreadCount ?? 0

  const columns: Column<NotificationItem>[] = [
    {
      key: 'notification',
      header: 'Notification',
      render: (notification) => (
        <div className="max-w-xl">
          <p
            className={`text-sm ${
              notification.read
                ? 'text-text-secondary'
                : 'font-semibold text-text-primary'
            }`}
          >
            {notification.title}
            {!notification.read && (
              <span className="ml-2 rounded-full bg-brand-navy/10 px-2 py-0.5 text-[11px] font-medium text-brand-navy">
                Unread
              </span>
            )}
          </p>
          <p className="mt-0.5 text-[11px] font-medium uppercase tracking-wide text-text-muted">
            {notificationCategory(notification.templateCode)}
          </p>
          <p className="mt-0.5 text-sm text-text-secondary">{notification.body}</p>
        </div>
      ),
    },
    {
      key: 'received',
      header: 'Received',
      render: (notification) => formatNotificationTime(notification.createdAt),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      render: (notification) => {
        const href = notificationHref(notification.actionUrl)
        return (
          <div className="flex items-center justify-end gap-3 text-sm">
            {!notification.read && (
              <button
                type="button"
                onClick={() => markOne.mutate(notification.notificationId)}
                disabled={markOne.isPending}
                className="font-medium text-brand-navy hover:underline disabled:opacity-60"
              >
                Mark read
              </button>
            )}
            {href && (
              <Link
                to={href}
                onClick={() => {
                  if (!notification.read) {
                    markOne.mutate(notification.notificationId)
                  }
                }}
                className="font-medium text-brand-navy hover:underline"
              >
                Open
              </Link>
            )}
          </div>
        )
      },
    },
  ]

  return (
    <div className="max-w-6xl mx-auto space-y-4">
      <PageHeader
        title="Notifications"
        description="Updates about your leave, attendance, shifts and account."
        actions={
          <div className="flex items-center gap-2">
            <Button
              variant="secondary"
              size="sm"
              onClick={() => setShowPreferences((value) => !value)}
            >
              {showPreferences ? 'Hide preferences' : 'Notification preferences'}
            </Button>
            <Button
              variant="secondary"
              size="sm"
              onClick={() => markAll.mutate()}
              disabled={unreadCount === 0 || markAll.isPending}
            >
              Mark all read
            </Button>
          </div>
        }
      />
      <div className="flex flex-wrap items-center gap-4">
        <label className="inline-flex items-center gap-2 text-sm text-text-secondary">
          <input
            type="checkbox"
            checked={unreadOnly}
            onChange={(event) => {
              setUnreadOnly(event.target.checked)
              setPage(0)
            }}
            className="h-4 w-4 rounded border-border-default"
          />
          Unread only
        </label>
        <span className="text-sm text-text-muted">
          {unreadCount} unread notification{unreadCount === 1 ? '' : 's'}
        </span>
      </div>
      {showPreferences && <NotificationPreferences />}
      <DataTable
        data={listQuery.data?.content}
        columns={columns}
        rowKey={(notification) => notification.notificationId}
        loading={listQuery.isLoading}
        error={listQuery.isError ? listQuery.error : undefined}
        onRetry={() => listQuery.refetch()}
        caption="Notifications"
        empty={{
          title: unreadOnly ? 'No unread notifications.' : 'No notifications yet.',
          description: unreadOnly
            ? 'You have read every notification.'
            : 'Workflow updates about your requests and reviews appear here.',
        }}
        pagination={{
          page,
          totalPages: listQuery.data?.totalPages ?? 0,
          totalElements: listQuery.data?.totalElements ?? 0,
          onPageChange: setPage,
        }}
      />
    </div>
  )
}

export function NotificationsPage() {
  return (
    <RequirePermission permission="NOTIFICATION_READ">
      <NotificationsInbox />
    </RequirePermission>
  )
}
