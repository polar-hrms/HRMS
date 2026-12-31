import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext'
import { ChangePasswordDialog } from '../auth/ChangePasswordDialog'
import { SessionsSection } from '../auth/SessionsSection'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { PageHeader } from '../../components/ui/PageHeader'
import { api } from '../../services/api'

interface MfaStatus {
  enabled: boolean
  pendingEnrollment: boolean
}

/**
 * Task 1: platform operator account page at /dashboard/my-profile. It shows
 * the operator's name, email, password, MFA and active sessions without
 * exposing any tenant employee data.
 */
export function PlatformAccountPage() {
  const { user } = useAuth()
  const [passwordOpen, setPasswordOpen] = useState(false)

  const mfaQuery = useQuery({
    queryKey: ['mfa-status'],
    queryFn: async () => (await api.get<MfaStatus>('/auth/mfa/status')).data,
    retry: false,
  })

  return (
    <div className="mx-auto max-w-5xl space-y-4">
      <PageHeader
        title="My account"
        description="Your platform operator account, sign-in and security settings."
      />

      <Card>
        <CardHeader
          title="Profile"
          description="Platform operator account details."
        />
        <dl className="mt-4 grid gap-4 sm:grid-cols-2">
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">Name</dt>
            <dd className="mt-1 text-sm font-medium text-text-primary">
              {user?.fullName || 'Platform operator'}
            </dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">Email</dt>
            <dd className="mt-1 break-all text-sm font-medium text-text-primary">
              {user?.email}
            </dd>
          </div>
        </dl>
      </Card>

      <Card>
        <CardHeader
          title="Password"
          description="Change your password. Other active sessions are signed out."
          action={
            <Button type="button" variant="secondary" onClick={() => setPasswordOpen(true)}>
              Change password
            </Button>
          }
        />
      </Card>

      <Card>
        <CardHeader
          title="Multi-factor authentication"
          description="Protect the platform console with an authenticator app."
          action={
            mfaQuery.isSuccess ? (
              <Badge tone={mfaQuery.data.enabled ? 'success' : 'warning'}>
                {mfaQuery.data.enabled ? 'Enabled' : 'Not enabled'}
              </Badge>
            ) : undefined
          }
        />
        <div className="mt-4 flex flex-wrap items-center justify-between gap-3">
          <p className="text-sm text-text-secondary">
            {mfaQuery.isError
              ? 'Unable to load your multi-factor authentication status.'
              : mfaQuery.data?.enabled
                ? 'Two-factor authentication is enabled for your account.'
                : 'Manage or enrol an authenticator app from platform security.'}
          </p>
          <Link
            to="/dashboard/platform/security"
            className="text-sm font-medium text-brand-navy hover:underline"
          >
            Manage multi-factor authentication
          </Link>
        </div>
      </Card>

      <SessionsSection />

      <ChangePasswordDialog open={passwordOpen} onClose={() => setPasswordOpen(false)} />
    </div>
  )
}
