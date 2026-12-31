import { Link } from 'react-router-dom'
import { Lock } from 'lucide-react'
import { Card } from '../../components/ui/Card'
import { useAuth } from '../../auth/AuthContext'
import type { SubscriptionStatus } from '../platform/api'
import { PlanRequestPanel } from './PlanRequestPanel'

interface SubscriptionLockedScreenProps {
  status: SubscriptionStatus
}

/**
 * Task 2: clear locked screen after the free trial ends. Tenant administrators
 * see the paid plans and can send a request; other users are asked to contact
 * their administrator. No tenant data has been deleted.
 */
export function SubscriptionLockedScreen({ status }: SubscriptionLockedScreenProps) {
  const { user } = useAuth()
  const canManage = user?.permissions.includes('TENANT_SETTINGS_MANAGE') ?? false
  const expired = status.trialExpired

  return (
    <div className="mx-auto max-w-4xl space-y-4" data-testid="subscription-locked">
      <Card className="space-y-3 border-amber-300 bg-amber-50" role="alert">
        <div className="flex items-start gap-3">
          <span className="mt-0.5 rounded-full bg-amber-100 p-2 text-amber-800" aria-hidden="true">
            <Lock className="h-5 w-5" />
          </span>
          <div className="min-w-0">
            <h1 className="text-lg font-semibold text-amber-950">
              {expired ? 'Your free trial has ended' : 'Your subscription is not active'}
            </h1>
            <p className="mt-1 text-sm text-amber-900">
              {canManage
                ? 'Choose a paid plan to continue using Polar HRMS. Your data is safe and nothing has been deleted.'
                : 'Contact your administrator to choose a paid plan and restore access. Your data is safe and nothing has been deleted.'}
            </p>
            {status.trialEndsAt && expired && (
              <p className="mt-1 text-xs text-amber-800">
                Trial ended on {new Date(status.trialEndsAt).toLocaleDateString('en-IN')}.
              </p>
            )}
          </div>
        </div>
        {!canManage && (
          <div className="rounded-lg border border-amber-200 bg-white/70 p-3 text-sm text-amber-950">
            <p className="font-medium">Still available to you</p>
            <ul className="mt-1 flex flex-wrap gap-x-4 gap-y-1 text-brand-blue">
              <li>
                <Link to="/dashboard/notifications" className="hover:underline">
                  Notifications
                </Link>
              </li>
              <li>
                <Link to="/dashboard/announcements" className="hover:underline">
                  Announcements
                </Link>
              </li>
              <li>
                <Link to="/dashboard/settings/security" className="hover:underline">
                  Account security
                </Link>
              </li>
              <li>
                <Link to="/dashboard/privacy" className="hover:underline">
                  Privacy and data export
                </Link>
              </li>
            </ul>
          </div>
        )}
      </Card>

      {canManage ? (
        <PlanRequestPanel />
      ) : (
        <Card className="space-y-1">
          <h2 className="text-base font-semibold text-text-primary">Need access sooner?</h2>
          <p className="text-sm text-text-secondary">
            Contact your administrator. Only a tenant administrator can choose a plan and send
            the request to the platform billing team.
          </p>
        </Card>
      )}
    </div>
  )
}
