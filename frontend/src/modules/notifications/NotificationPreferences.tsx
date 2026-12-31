import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchNotificationPreferences, updateNotificationPreferences } from './api'
import type { NotificationPreference } from './types'

const CATEGORY_LABELS: Record<string, string> = {
  LEAVE: 'Leave',
  OVERTIME: 'Overtime',
  ATTENDANCE: 'Attendance',
  SHIFT: 'Shift',
  EMPLOYEE: 'Employee',
  ONBOARDING: 'Onboarding',
  WORKFLOW: 'Workflow',
}

export function NotificationPreferences() {
  const queryClient = useQueryClient()
  const [editedItems, setEditedItems] = useState<NotificationPreference[] | null>(null)

  const query = useQuery({
    queryKey: ['notification-preferences'],
    queryFn: fetchNotificationPreferences,
    retry: false,
  })

  const savedItems = query.data?.preferences ?? []
  const items = editedItems ?? savedItems

  const save = useMutation({
    mutationFn: () => updateNotificationPreferences(items),
    onSuccess: (data) => {
      setEditedItems(null)
      queryClient.setQueryData(['notification-preferences'], data)
    },
  })

  const update = (category: string, channel: 'inApp' | 'email', value: boolean) => {
    setEditedItems((current) =>
      (current ?? savedItems).map((item) =>
        item.category === category ? { ...item, [channel]: value } : item
      )
    )
  }

  return (
    <section className="rounded-lg border border-border-default bg-white p-4">
      <h2 className="text-base font-semibold text-text-primary">Notification preferences</h2>
      <p className="mt-0.5 text-sm text-text-secondary">
        Choose how you receive each category of notification. In-app and email are both on by
        default.
      </p>
      {query.isLoading && <p className="mt-3 text-sm text-text-muted">Loading preferences...</p>}
      {query.isError && (
        <p role="alert" className="mt-3 text-sm text-red-800">
          Unable to load notification preferences.
        </p>
      )}
      {query.data && (
        <>
          <table className="mt-3 w-full max-w-xl text-left text-sm">
            <thead>
              <tr className="border-b border-border-default text-text-secondary">
                <th scope="col" className="py-2 font-medium">Category</th>
                <th scope="col" className="py-2 font-medium">In-app</th>
                <th scope="col" className="py-2 font-medium">Email</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => {
                const label = CATEGORY_LABELS[item.category] ?? item.category
                return (
                  <tr key={item.category} className="border-b border-border-default last:border-0">
                    <td className="py-2 text-text-primary">{label}</td>
                    <td className="py-2">
                      <input
                        type="checkbox"
                        aria-label={`${label} in-app notifications`}
                        checked={item.inApp}
                        onChange={(event) => update(item.category, 'inApp', event.target.checked)}
                        className="h-4 w-4 rounded border-border-default"
                      />
                    </td>
                    <td className="py-2">
                      <input
                        type="checkbox"
                        aria-label={`${label} email notifications`}
                        checked={item.email}
                        onChange={(event) => update(item.category, 'email', event.target.checked)}
                        className="h-4 w-4 rounded border-border-default"
                      />
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
          <div className="mt-3 flex items-center gap-3">
            <button
              type="button"
              onClick={() => save.mutate()}
              disabled={save.isPending}
              className="rounded-lg bg-brand-blue px-3 py-2 text-sm font-medium text-white hover:bg-brand-blue/90 disabled:opacity-60"
            >
              {save.isPending ? 'Saving...' : 'Save preferences'}
            </button>
            {save.isSuccess && <span role="status" className="text-sm text-green-700">Preferences saved.</span>}
            {save.isError && <span role="alert" className="text-sm text-red-800">Unable to save preferences.</span>}
          </div>
        </>
      )}
    </section>
  )
}
