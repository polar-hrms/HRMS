import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'
import { KeyRound, ShieldCheck } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { ChangePasswordDialog } from '../auth/ChangePasswordDialog'
import { SessionsSection } from '../auth/SessionsSection'
import { isPlatformOperator, isPlatformPendingMfa } from '../../auth/platformRoles'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { AccessDenied } from '../../components/RequirePermission'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardHeader } from '../../components/ui/Card'
import { ErrorState } from '../../components/ui/ErrorState'
import { PageHeader } from '../../components/ui/PageHeader'
import { SkeletonCards } from '../../components/ui/Skeleton'
import { useToast } from '../../components/ui/toastContext'
import { api } from '../../services/api'

interface MfaStatus {
  enabled: boolean
  pendingEnrollment: boolean
}

interface MfaEnrollResponse {
  secret: string
  otpauthUri: string
  issuer: string
  account: string
}

interface MfaVerifyResponse {
  enabled: boolean
  recoveryCodes: string[]
}

export function SecuritySettingsPage() {
  const { user, logout } = useAuth()
  const navigate = useNavigate()
  const { push } = useToast()
  const queryClient = useQueryClient()
  const [enrollment, setEnrollment] = useState<MfaEnrollResponse | null>(null)
  const [recoveryCodes, setRecoveryCodes] = useState<string[]>([])
  const [verifyCode, setVerifyCode] = useState('')
  const [disableCode, setDisableCode] = useState('')
  const [stepUpCode, setStepUpCode] = useState('')
  const [passwordOpen, setPasswordOpen] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)

  const platformOperator = isPlatformOperator(user)
  const platformPending = isPlatformPendingMfa(user)
  const canManage =
    (user?.permissions.includes('MFA_MANAGE') ?? false) ||
    platformOperator ||
    platformPending

  const statusQuery = useQuery({
    queryKey: ['mfa-status'],
    queryFn: async () => {
      const response = await api.get<MfaStatus>('/auth/mfa/status')
      return response.data
    },
    enabled: canManage,
    retry: false,
  })

  const enrollMutation = useMutation({
    mutationFn: async () => {
      const response = await api.post<MfaEnrollResponse>('/auth/mfa/enroll')
      return response.data
    },
    onSuccess: (data) => {
      setEnrollment(data)
      setRecoveryCodes([])
      setFormError(null)
      setVerifyCode('')
    },
    onError: (error) => {
      setFormError(apiErrorMessage(error, 'Unable to start two-factor setup.'))
    },
  })

  const verifyMutation = useMutation({
    mutationFn: async (code: string) => {
      const response = await api.post<MfaVerifyResponse>('/auth/mfa/verify', { code })
      return response.data
    },
    onSuccess: (data) => {
      setEnrollment(null)
      setRecoveryCodes(data.recoveryCodes)
      setVerifyCode('')
      setFormError(null)
      push({
        tone: 'success',
        title: 'Two-factor authentication enabled',
        description: 'Save your recovery codes in a safe place.',
      })
      void queryClient.invalidateQueries({ queryKey: ['mfa-status'] })
      if (platformPending) {
        // The enrolment token is pending-only; sign in again to get a full
        // platform session with the operator role.
        void logout().then(() => navigate('/login', { replace: true }))
      }
    },
    onError: (error) => {
      setFormError(apiErrorMessage(error, 'Invalid authenticator code.'))
    },
  })

  const disableMutation = useMutation({
    mutationFn: async ({ code, stepUp }: { code: string; stepUp: string }) => {
      if (!platformOperator) {
        await api.post('/auth/mfa/disable', { code })
        return
      }
      const step = await api.post<{ stepUpToken: string }>('/auth/step-up', {
        code: stepUp.trim(),
      })
      await api.post(
        '/auth/mfa/disable',
        { code },
        { headers: { 'X-Step-Up-Token': step.data.stepUpToken } },
      )
    },
    onSuccess: () => {
      setDisableCode('')
      setStepUpCode('')
      setFormError(null)
      push({
        tone: 'success',
        title: 'Two-factor authentication disabled',
        description: platformOperator
          ? 'Sign in again and enroll a new second factor before using the platform console.'
          : 'Your account now uses password-only sign in.',
      })
      void queryClient.invalidateQueries({ queryKey: ['mfa-status'] })
      if (platformOperator) {
        void logout().then(() => navigate('/login', { replace: true }))
      }
    },
    onError: (error) => {
      setFormError(apiErrorMessage(error, 'Invalid authenticator or recovery code.'))
    },
  })

  if (!canManage) {
    return <AccessDenied message="You do not have permission to manage multi-factor authentication." />
  }

  return (
    <div className="space-y-4">
      <PageHeader
        title="Security"
        description="Protect your account with an authenticator app and single-use recovery codes."
      />

      {(platformOperator || platformPending) && (
        <div className="rounded-lg border border-brand-navy/20 bg-brand-navy/5 p-3 text-sm text-brand-navy">
          {platformPending
            ? 'Multi-factor authentication is mandatory for platform operators. Enroll an authenticator app, save your recovery codes, then sign in again.'
            : 'Multi-factor authentication is mandatory for platform operators. Destructive actions also require a fresh step-up code.'}
        </div>
      )}

      {statusQuery.isLoading && <SkeletonCards count={2} />}

      {statusQuery.isError && (
        <ErrorState
          error={statusQuery.error}
          onRetry={() => statusQuery.refetch()}
          fallback="Unable to load security settings."
        />
      )}

      {statusQuery.isSuccess && (
        <Card>
          <CardHeader
            title="Two-factor authentication"
            description="Add a 6-digit code from your authenticator app after your password."
            action={
              statusQuery.data.enabled ? (
                <Badge tone="success">Enabled</Badge>
              ) : (
                <Badge tone="warning">Not enabled</Badge>
              )
            }
          />

          {formError && (
            <div role="alert" className="mt-4 rounded-lg border border-red-200 bg-red-50 p-3">
              <p className="text-sm text-red-800">{formError}</p>
            </div>
          )}

          {platformPending && !statusQuery.data.enabled && !enrollment && (
            <p className="mt-3 text-sm text-text-secondary">
              Set up two-factor authentication to unlock the platform console.
            </p>
          )}

          {!statusQuery.data.enabled && !enrollment && (
            <div className="mt-4">
              <Button
                type="button"
                onClick={() => enrollMutation.mutate()}
                loading={enrollMutation.isPending}
              >
                <ShieldCheck className="h-4 w-4" aria-hidden="true" />
                Set up two-factor authentication
              </Button>
            </div>
          )}

          {!statusQuery.data.enabled && enrollment && (
            <div className="mt-4 space-y-4">
              <div className="rounded-lg border border-border-default bg-surface-subtle p-3">
                <p className="text-sm font-medium text-text-primary">
                  Add this secret to your authenticator app
                </p>
                <p className="mt-2">
                  <code className="break-all rounded bg-surface-white px-2 py-1 text-sm">
                    {enrollment.secret}
                  </code>
                </p>
                <p className="mt-2 text-xs text-text-secondary">
                  Account: {enrollment.account} · Issuer: {enrollment.issuer}
                </p>
                <p className="mt-1 break-all text-xs text-text-muted">
                  {enrollment.otpauthUri}
                </p>
              </div>
              <form
                className="flex flex-col gap-3 sm:flex-row sm:items-end"
                onSubmit={(event) => {
                  event.preventDefault()
                  if (!verifyCode.trim()) {
                    setFormError('Enter the 6-digit authenticator code')
                    return
                  }
                  verifyMutation.mutate(verifyCode.trim())
                }}
              >
                <div className="flex-1">
                  <label
                    htmlFor="mfa-verify-code"
                    className="mb-1.5 block text-sm font-medium text-text-primary"
                  >
                    Authenticator code
                  </label>
                  <input
                    id="mfa-verify-code"
                    type="text"
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    value={verifyCode}
                    onChange={(event) => setVerifyCode(event.target.value)}
                    placeholder="123456"
                    className="h-10 w-full rounded-lg border border-border-default bg-surface-white px-3 text-sm"
                    disabled={verifyMutation.isPending}
                  />
                </div>
                <Button type="submit" loading={verifyMutation.isPending}>
                  Verify and enable
                </Button>
              </form>
            </div>
          )}

          {recoveryCodes.length > 0 && (
            <div className="mt-4 rounded-lg border border-amber-200 bg-amber-50 p-3">
              <p className="text-sm font-medium text-amber-900">Recovery codes</p>
              <p className="mt-1 text-sm text-amber-800">
                Save these codes now. Each code works once and will not be shown again.
              </p>
              <ul className="mt-3 grid grid-cols-2 gap-2">
                {recoveryCodes.map((code) => (
                  <li key={code}>
                    <code className="rounded bg-surface-white px-2 py-1 text-sm">{code}</code>
                  </li>
                ))}
              </ul>
              <Button
                type="button"
                variant="secondary"
                className="mt-3"
                onClick={() => setRecoveryCodes([])}
              >
                I have saved these codes
              </Button>
            </div>
          )}

          {statusQuery.data.enabled && (
            <form
              className="mt-4 space-y-4"
              onSubmit={(event) => {
                event.preventDefault()
                if (!disableCode.trim()) {
                  setFormError('Enter your authenticator or recovery code')
                  return
                }
                if (platformOperator && !stepUpCode.trim()) {
                  setFormError('Enter a second, fresh authenticator or recovery code for step-up')
                  return
                }
                disableMutation.mutate({ code: disableCode.trim(), stepUp: stepUpCode })
              }}
            >
              <div>
                <label
                  htmlFor="mfa-disable-code"
                  className="mb-1.5 block text-sm font-medium text-text-primary"
                >
                  Authenticator or recovery code
                </label>
                <input
                  id="mfa-disable-code"
                  type="text"
                  autoComplete="one-time-code"
                  value={disableCode}
                  onChange={(event) => setDisableCode(event.target.value)}
                  placeholder="123456 or XXXXX-XXXXX"
                  className="h-10 w-full rounded-lg border border-border-default bg-surface-white px-3 text-sm"
                  disabled={disableMutation.isPending}
                />
              </div>
              {platformOperator && (
                <div>
                  <label
                    htmlFor="mfa-step-up-code"
                    className="mb-1.5 block text-sm font-medium text-text-primary"
                  >
                    Fresh step-up code
                  </label>
                  <input
                    id="mfa-step-up-code"
                    type="text"
                    autoComplete="one-time-code"
                    value={stepUpCode}
                    onChange={(event) => setStepUpCode(event.target.value)}
                    placeholder="Another code or recovery code"
                    className="h-10 w-full rounded-lg border border-border-default bg-surface-white px-3 text-sm"
                    disabled={disableMutation.isPending}
                  />
                </div>
              )}
              <Button
                type="submit"
                variant="destructive"
                loading={disableMutation.isPending}
              >
                <KeyRound className="h-4 w-4" aria-hidden="true" />
                Disable two-factor authentication
              </Button>
            </form>
          )}
        </Card>
      )}

      {platformOperator && (
        <Card>
          <CardHeader
            title="Account access"
            description="Change your password and review active platform sessions."
            action={
              <Button type="button" variant="secondary" onClick={() => setPasswordOpen(true)}>
                Change password
              </Button>
            }
          />
          <div className="mt-4">
            <SessionsSection />
          </div>
        </Card>
      )}

      <ChangePasswordDialog open={passwordOpen} onClose={() => setPasswordOpen(false)} />
    </div>
  )
}
