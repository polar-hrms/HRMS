import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../services/api'

interface AuthSession {
  sessionId: string
  userAgent: string | null
  ipAddress: string | null
  issuedAt: string
  expiresAt: string
  current: boolean
}

export function SessionsSection() {
  const queryClient = useQueryClient()
  const query = useQuery({
    queryKey: ['auth-sessions'],
    queryFn: async () => {
      const response = await api.get<AuthSession[]>('/auth/sessions')
      return response.data
    },
    retry: false,
  })
  const revokeOne = useMutation({
    mutationFn: (sessionId: string) => api.delete(`/auth/sessions/${sessionId}`),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['auth-sessions'] }),
  })
  const revokeAll = useMutation({
    mutationFn: () => api.post('/auth/sessions/revoke-all'),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['auth-sessions'] }),
  })

  return (
    <section className="rounded-lg border border-border-default bg-white p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-base font-semibold text-text-primary">Active sessions</h2>
          <p className="mt-0.5 text-sm text-text-secondary">
            Devices signed in to your account. Revoke a lost device or sign out everywhere else.
          </p>
        </div>
        <button
          type="button"
          onClick={() => revokeAll.mutate()}
          disabled={revokeAll.isPending}
          className="rounded-lg border border-border-default px-3 py-2 text-sm font-medium text-text-secondary hover:bg-surface-muted disabled:opacity-60"
        >
          Sign out everywhere
        </button>
      </div>
      {query.isLoading && <p className="mt-3 text-sm text-text-muted">Loading sessions...</p>}
      {query.isError && (
        <p role="alert" className="mt-3 text-sm text-red-800">
          Unable to load active sessions.
        </p>
      )}
      {query.data && (
        <ul className="mt-3 divide-y divide-border-default">
          {query.data.map((session) => (
            <li key={session.sessionId} className="flex items-center justify-between gap-3 py-3">
              <div className="min-w-0">
                <p className="truncate text-sm font-medium text-text-primary">
                  {session.userAgent || 'Unknown device'}
                  {session.current && (
                    <span className="ml-2 rounded-full bg-brand-navy/10 px-2 py-0.5 text-[11px] font-medium text-brand-navy">
                      Current
                    </span>
                  )}
                </p>
                <p className="mt-0.5 text-xs text-text-muted">
                  {session.ipAddress || 'Unknown IP'} · signed in{' '}
                  {new Date(session.issuedAt).toLocaleString()}
                </p>
              </div>
              {!session.current && (
                <button
                  type="button"
                  onClick={() => revokeOne.mutate(session.sessionId)}
                  disabled={revokeOne.isPending}
                  className="shrink-0 text-sm font-medium text-red-700 hover:underline disabled:opacity-60"
                >
                  Revoke
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
      {(revokeOne.isError || revokeAll.isError) && (
        <p role="alert" className="mt-2 text-sm text-red-800">
          Unable to revoke the session.
        </p>
      )}
    </section>
  )
}
