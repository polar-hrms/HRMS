import { UserX } from 'lucide-react'
import { Card } from '../../../components/ui/Card'

/**
 * DASH-004: the documented 404 `{"canLink": false}` state. It replaces the
 * generic Retry card that can never succeed for an unlinked account.
 */
export function EmployeeLinkRequired({ correlationId }: { correlationId?: string }) {
  return (
    <Card className="border-amber-200 bg-amber-50/40">
      <div className="flex gap-3">
        <UserX className="mt-0.5 h-5 w-5 shrink-0 text-amber-700" aria-hidden="true" />
        <div>
          <h2 className="text-base font-semibold text-text-primary">
            No employee profile linked yet
          </h2>
          <p className="mt-1 text-sm text-text-secondary">
            Your sign-in account is not connected to an employee record, so there is no
            personal data to show. Ask your HR administrator to create your employee record
            using this sign-in email, or to link the existing record to your account.
          </p>
          {correlationId && (
            <p className="mt-2 font-mono text-xs text-text-muted">ref {correlationId}</p>
          )}
        </div>
      </div>
    </Card>
  )
}
