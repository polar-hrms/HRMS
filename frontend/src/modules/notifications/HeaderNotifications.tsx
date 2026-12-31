import { useEffect, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { Bell } from 'lucide-react'
import {
  fetchNotifications,
  fetchUnreadCount,
  markAllNotificationsRead,
  markNotificationRead,
} from './api'
import { formatNotificationTime, notificationHref } from './format'

const HEADER_ACTION_CLASS =
  'inline-flex h-8 items-center justify-center rounded-lg px-2 text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-brand-navy'

export interface HeaderNotificationsProps {
  /** Hidden completely unless the user holds NOTIFICATION_READ. */
  canReadNotifications: boolean
  pendingLeave: number | null
  pendingRegularizations: number | null
  leaveTo?: string
  regularizationTo?: string
  /** False when an approver has no cached dashboard payload yet. */
  countsLoaded: boolean
}

/**
 * GAP-01 header bell. Reads the live unread count from
 * `GET /notifications/unread-count` (React Query polling, the same stack as
 * the rest of the dashboard), opens a panel with the latest inbox items and
 * keeps the cached approval queue shortcuts for approvers.
 */
export function HeaderNotifications({
  canReadNotifications,
  pendingLeave,
  pendingRegularizations,
  leaveTo,
  regularizationTo,
  countsLoaded,
}: HeaderNotificationsProps) {
  const [open, setOpen] = useState(false)
  const containerRef = useRef<HTMLDivElement>(null)
  const buttonRef = useRef<HTMLButtonElement>(null)
  const panelRef = useRef<HTMLDivElement>(null)
  const queryClient = useQueryClient()

  const unreadQuery = useQuery({
    queryKey: ['notifications', 'unread-count'],
    queryFn: fetchUnreadCount,
    enabled: canReadNotifications,
    refetchInterval: 30_000,
    retry: false,
  })
  const listQuery = useQuery({
    queryKey: ['notifications', 'recent'],
    queryFn: () => fetchNotifications({ page: 0, size: 8 }),
    enabled: canReadNotifications && open,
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

  const items: { label: string; count: number; to: string }[] = []
  if (pendingLeave !== null && pendingLeave > 0 && leaveTo) {
    items.push({ label: 'Pending leave approvals', count: pendingLeave, to: leaveTo })
  }
  if (pendingRegularizations !== null && pendingRegularizations > 0 && regularizationTo) {
    items.push({
      label: 'Pending regularizations',
      count: pendingRegularizations,
      to: regularizationTo,
    })
  }
  const unreadCount = unreadQuery.data?.unreadCount ?? 0
  const notifications = listQuery.data?.content ?? []

  const close = (restoreFocus = false) => {
    setOpen(false)
    if (restoreFocus) {
      buttonRef.current?.focus()
    }
  }

  useEffect(() => {
    if (!open || !canReadNotifications) {
      return
    }
    const onPointerDown = (event: MouseEvent) => {
      if (!containerRef.current?.contains(event.target as Node)) {
        setOpen(false)
      }
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setOpen(false)
        buttonRef.current?.focus()
      }
    }
    document.addEventListener('mousedown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    // Move focus into the popover so keyboard and screen-reader users reach it.
    const firstLink = panelRef.current?.querySelector<HTMLElement>('a[href]')
    ;(firstLink ?? panelRef.current)?.focus()
    return () => {
      document.removeEventListener('mousedown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [open, canReadNotifications])

  if (!canReadNotifications) {
    return null
  }

  const handleKeyDown = (event: ReactKeyboardEvent<HTMLDivElement>) => {
    if (event.key === 'Escape') {
      event.stopPropagation()
      close(true)
      return
    }
    if (event.key !== 'Tab') {
      return
    }
    const root = containerRef.current
    if (!root) {
      return
    }
    const focusables = Array.from(
      root.querySelectorAll<HTMLElement>('button:not([disabled]), a[href]')
    )
    if (focusables.length === 0) {
      return
    }
    const first = focusables[0]
    const last = focusables[focusables.length - 1]
    if (!first || !last) {
      return
    }
    if (event.shiftKey) {
      if (document.activeElement === first || !root.contains(document.activeElement)) {
        event.preventDefault()
        last.focus()
      }
    } else if (document.activeElement === last) {
      event.preventDefault()
      first.focus()
    }
  }

  const showApprovalSection =
    !countsLoaded || items.length > 0 || Boolean(leaveTo || regularizationTo)

  return (
    <div ref={containerRef} className="relative" onKeyDown={handleKeyDown}>
      <button
        ref={buttonRef}
        type="button"
        aria-label={
          unreadCount > 0 ? `Notifications, ${unreadCount} unread` : 'Notifications'
        }
        aria-haspopup="dialog"
        aria-expanded={open}
        aria-controls={open ? 'header-notifications-panel' : undefined}
        onClick={() => setOpen((value) => !value)}
        className={`${HEADER_ACTION_CLASS} relative w-8 px-0`}
      >
        <Bell className="h-4 w-4" aria-hidden="true" />
        {unreadCount > 0 && (
          <span
            className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-red-700 px-1 text-[10px] font-semibold leading-none text-white"
            aria-hidden="true"
          >
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </button>
      {open && (
        <div
          id="header-notifications-panel"
          ref={panelRef}
          role="dialog"
          aria-label="Notifications"
          tabIndex={-1}
          className="absolute right-0 top-full z-50 mt-2 w-80 rounded-xl border border-border-default bg-white p-2 shadow-lg focus:outline-none"
        >
          <div className="flex items-center justify-between gap-2 px-2 py-1">
            <p className="text-[11px] font-semibold uppercase tracking-wider text-text-muted">
              Notifications
            </p>
            {unreadCount > 0 && (
              <button
                type="button"
                onClick={() => markAll.mutate()}
                disabled={markAll.isPending}
                className="rounded px-1 text-xs font-medium text-brand-navy hover:underline disabled:opacity-60"
              >
                Mark all read
              </button>
            )}
          </div>
          {listQuery.isError ? (
            <div role="alert" className="flex items-center gap-2 px-2 py-2 text-sm text-red-700">
              <span>Unable to load notifications.</span>
              <button
                type="button"
                onClick={() => listQuery.refetch()}
                className="font-medium text-brand-navy hover:underline"
              >
                Retry
              </button>
            </div>
          ) : listQuery.isLoading ? (
            <p className="px-2 py-2 text-sm text-text-muted">Loading notifications…</p>
          ) : notifications.length === 0 ? (
            <p className="px-2 py-2 text-sm text-text-muted">No notifications yet.</p>
          ) : (
            <ul className="max-h-80 space-y-0.5 overflow-y-auto">
              {notifications.map((notification) => {
                const href = notificationHref(notification.actionUrl)
                return (
                  <li
                    key={notification.notificationId}
                    className="rounded-lg px-2 py-2 hover:bg-surface-muted"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <p
                          className={`truncate text-sm ${
                            notification.read
                              ? 'text-text-secondary'
                              : 'font-semibold text-text-primary'
                          }`}
                        >
                          {notification.title}
                        </p>
                        <p className="mt-0.5 text-xs text-text-secondary">
                          {notification.body}
                        </p>
                        <p className="mt-1 text-[11px] text-text-muted">
                          {formatNotificationTime(notification.createdAt)}
                        </p>
                      </div>
                      {!notification.read && (
                        <span
                          className="mt-1.5 h-2 w-2 shrink-0 rounded-full bg-brand-navy"
                          aria-label="Unread"
                        />
                      )}
                    </div>
                    <div className="mt-1 flex flex-wrap items-center gap-3 text-xs">
                      {href && (
                        <Link
                          to={href}
                          onClick={() => {
                            if (!notification.read) {
                              markOne.mutate(notification.notificationId)
                            }
                            setOpen(false)
                          }}
                          className="font-medium text-brand-navy hover:underline"
                        >
                          Open
                        </Link>
                      )}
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
                    </div>
                  </li>
                )
              })}
            </ul>
          )}
          <div className="border-t border-border-subtle px-2 py-1.5">
            <Link
              to="/dashboard/notifications"
              onClick={() => setOpen(false)}
              className="text-xs font-medium text-brand-navy hover:underline"
            >
              View all notifications
            </Link>
          </div>
          {showApprovalSection && (
            <>
              <p className="px-2 py-1 text-[11px] font-semibold uppercase tracking-wider text-text-muted">
                Pending approvals
              </p>
              {!countsLoaded && items.length === 0 ? (
                <p className="px-2 py-2 text-sm text-text-muted">
                  Pending approval counts load with the dashboard.
                </p>
              ) : items.length === 0 ? (
                <p className="px-2 py-2 text-sm text-text-muted">You&apos;re all caught up.</p>
              ) : (
                <ul className="space-y-0.5">
                  {items.map((item) => (
                    <li key={item.label}>
                      <Link
                        to={item.to}
                        onClick={() => setOpen(false)}
                        className="flex items-center justify-between gap-2 rounded-lg px-2 py-2 text-sm text-text-primary hover:bg-surface-muted focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-brand-navy"
                      >
                        <span>{item.label}</span>
                        <span className="rounded-full bg-amber-100 px-2 py-0.5 text-xs font-semibold text-amber-800">
                          {item.count}
                        </span>
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
            </>
          )}
        </div>
      )}
    </div>
  )
}
