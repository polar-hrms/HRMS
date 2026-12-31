import { api } from '../../services/api'
import type { PageResponse } from '../../types/auth'
import type {
  NotificationItem,
  NotificationPreference,
  NotificationPreferences,
  UnreadCount,
} from './types'

export interface NotificationListParams {
  unreadOnly?: boolean
  page?: number
  size?: number
}

export async function fetchNotifications(
  params: NotificationListParams = {}
): Promise<PageResponse<NotificationItem>> {
  const response = await api.get<PageResponse<NotificationItem>>('/notifications', {
    params,
  })
  return response.data
}

export async function fetchUnreadCount(): Promise<UnreadCount> {
  const response = await api.get<UnreadCount>('/notifications/unread-count')
  return response.data
}

export async function markNotificationRead(notificationId: string): Promise<NotificationItem> {
  const response = await api.post<NotificationItem>(`/notifications/${notificationId}/read`)
  return response.data
}

export async function markAllNotificationsRead(): Promise<UnreadCount> {
  const response = await api.post<UnreadCount>('/notifications/read-all')
  return response.data
}

export async function fetchNotificationPreferences(): Promise<NotificationPreferences> {
  const response = await api.get<NotificationPreferences>('/notifications/preferences')
  return response.data
}

export async function updateNotificationPreferences(
  preferences: NotificationPreference[]
): Promise<NotificationPreferences> {
  const response = await api.put<NotificationPreferences>('/notifications/preferences', {
    preferences,
  })
  return response.data
}
