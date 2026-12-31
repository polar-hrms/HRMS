import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { useAuth } from '../../auth/AuthContext'
import type { EmployeeDetail } from '../../types/employee'
import { useConfirm } from '../../components/ui/useConfirm'
import { deprovisionEmployeeUser, provisionEmployeeUser } from './api'

/**
 * Shows whether the employee has a login account and lets an authorized HR
 * administrator provision or deprovision it. The one-time password never
 * leaves the server; the employee receives an onboarding link.
 */
export function EmployeeUserAccountPanel({ employee }: { employee: EmployeeDetail }) {
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const canProvision = user?.permissions.includes('EMPLOYEE_PROVISION_USER') ?? false
  const { confirm, dialog } = useConfirm()
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const provisionMutation = useMutation({
    mutationFn: () => provisionEmployeeUser(employee.employeeId),
    onSuccess: (result) => {
      setError(null)
      setMessage(
        result.onboardingEmailSent
          ? `Account created. An onboarding email was sent to ${result.email}.`
          : `Account created for ${result.email}, but the onboarding email could not be sent.`
      )
      queryClient.invalidateQueries({ queryKey: ['employee', employee.employeeId] })
    },
    onError: (mutationError) => {
      setMessage(null)
      setError(apiErrorMessage(mutationError, 'Unable to provision the user account.'))
    },
  })

  const deprovisionMutation = useMutation({
    mutationFn: () => deprovisionEmployeeUser(employee.employeeId),
    onSuccess: () => {
      setError(null)
      setMessage('User account deprovisioned and all sessions revoked.')
      queryClient.invalidateQueries({ queryKey: ['employee', employee.employeeId] })
    },
    onError: (mutationError) => {
      setMessage(null)
      setError(apiErrorMessage(mutationError, 'Unable to deprovision the user account.'))
    },
  })

  return (
    <section className="rounded-lg border border-border-default bg-white p-4">
      <h2 className="text-sm font-semibold text-text-primary">User account</h2>
      <p className="mt-1 text-sm text-text-secondary">
        {employee.provisioned
          ? `Sign-in: ${employee.officialEmail}. The account is active and uses the employee's official email.`
          : 'No login account. Provision one when the employee should use self-service.'}
      </p>

      {message && (
        <p role="status" className="mt-3 rounded-lg bg-green-50 p-2 text-sm text-green-800">
          {message}
        </p>
      )}
      {error && (
        <p role="alert" className="mt-3 rounded-lg bg-red-50 p-2 text-sm text-red-800">
          {error}
        </p>
      )}

      {canProvision && (
        <div className="mt-3 flex gap-2">
          {!employee.provisioned ? (
            <button
              type="button"
              onClick={() => provisionMutation.mutate()}
              disabled={provisionMutation.isPending}
              className="rounded-lg bg-brand-navy px-3 py-2 text-sm font-medium text-white hover:bg-brand-navy/90 disabled:opacity-50"
            >
              {provisionMutation.isPending ? 'Provisioning...' : 'Provision user'}
            </button>
          ) : (
            <button
              type="button"
              onClick={async () => {
                const confirmed = await confirm({
                  title: 'Deprovision user account?',
                  description:
                    'This revokes the account and all active sessions. The employee record stays.',
                  confirmLabel: 'Deprovision',
                  tone: 'destructive',
                })
                if (confirmed) {
                  deprovisionMutation.mutate()
                }
              }}
              disabled={deprovisionMutation.isPending}
              className="rounded-lg bg-red-50 px-3 py-2 text-sm font-medium text-red-700 hover:bg-red-100 disabled:opacity-50"
            >
              {deprovisionMutation.isPending ? 'Deprovisioning...' : 'Deprovision user'}
            </button>
          )}
        </div>
      )}
      {dialog}
    </section>
  )
}
