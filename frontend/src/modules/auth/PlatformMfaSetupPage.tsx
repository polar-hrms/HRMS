import { useEffect, useState } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { Navigate, useNavigate } from 'react-router-dom'
import QRCode from 'qrcode'
import { KeyRound, ShieldCheck } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { isPlatformOperator, isPlatformPendingMfa } from '../../auth/platformRoles'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { api } from '../../services/api'

interface MfaEnrollResponse {
  secret: string
  otpauthUri: string
  issuer: string
  account: string
}

interface MfaVerifyResponse {
  enabled: boolean
  recoveryCodes: string[]
  accessToken?: string | null
  roles?: string[]
}

/**
 * Task 1: first-time platform operator MFA setup. A pending session can open
 * only this screen. After code confirmation the backend returns a full
 * platform session and recovery codes are shown before continuing.
 */
export function PlatformMfaSetupPage() {
  const { user, status, completeMfaEnrollment } = useAuth()
  const navigate = useNavigate()
  const [code, setCode] = useState('')
  const [formError, setFormError] = useState<string | null>(null)
  const [recoveryCodes, setRecoveryCodes] = useState<string[] | null>(null)
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null)
  const [qrError, setQrError] = useState(false)

  const pending = isPlatformPendingMfa(user)

  const enrollmentQuery = useQuery({
    queryKey: ['platform-mfa-setup-enrollment'],
    queryFn: async () => {
      const response = await api.post<MfaEnrollResponse>('/auth/mfa/enroll')
      return response.data
    },
    enabled: status === 'authenticated' && pending && recoveryCodes === null,
    retry: false,
    staleTime: Infinity,
    gcTime: Infinity,
    refetchOnWindowFocus: false,
  })

  useEffect(() => {
    const uri = enrollmentQuery.data?.otpauthUri
    if (!uri) {
      return
    }
    let active = true
    QRCode.toDataURL(uri, { margin: 1, width: 220 })
      .then((url) => {
        if (active) {
          setQrDataUrl(url)
          setQrError(false)
        }
      })
      .catch(() => {
        if (active) {
          setQrError(true)
        }
      })
    return () => {
      active = false
    }
  }, [enrollmentQuery.data?.otpauthUri])

  const verifyMutation = useMutation({
    mutationFn: async (value: string) => {
      const response = await api.post<MfaVerifyResponse>('/auth/mfa/verify', { code: value })
      return response.data
    },
    onSuccess: async (data) => {
      setFormError(null)
      setCode('')
      if (data.accessToken) {
        await completeMfaEnrollment(data.accessToken)
      }
      setRecoveryCodes(data.recoveryCodes)
    },
    onError: (error) => {
      setFormError(apiErrorMessage(error, 'Invalid authenticator code. Try again.'))
    },
  })

  if (status === 'loading') {
    return (
      <div className="flex items-center gap-3 py-10 text-sm text-text-secondary">
        <span>Preparing secure session...</span>
      </div>
    )
  }

  if (status !== 'authenticated') {
    return <Navigate to="/login" replace />
  }

  if (recoveryCodes) {
    return (
      <div>
        <div className="mb-6">
          <h1 className="text-2xl font-bold leading-tight tracking-tight text-text-primary">
            Save your recovery codes
          </h1>
          <p className="mt-2 text-sm text-text-secondary">
            These single-use codes are the only way to sign in if you lose access to your
            authenticator app. Store them somewhere safe.
          </p>
        </div>
        <Card className="p-4">
          <ul
            aria-label="Recovery codes"
            className="grid grid-cols-2 gap-2 font-mono text-sm text-text-primary"
          >
            {recoveryCodes.map((recoveryCode) => (
              <li
                key={recoveryCode}
                className="rounded-lg border border-border-default bg-surface-subtle px-3 py-2 text-center"
              >
                {recoveryCode}
              </li>
            ))}
          </ul>
          <Button
            type="button"
            className="mt-5 w-full"
            onClick={() => navigate('/dashboard', { replace: true })}
          >
            Continue to platform dashboard
          </Button>
        </Card>
      </div>
    )
  }

  if (!pending) {
    return (
      <Navigate
        to={isPlatformOperator(user) ? '/dashboard' : '/login'}
        replace
      />
    )
  }

  if (enrollmentQuery.isLoading) {
    return (
      <div>
        <h1 className="text-2xl font-bold leading-tight tracking-tight text-text-primary">
          Set up two-factor authentication
        </h1>
        <p className="mt-3 text-sm text-text-secondary">Loading your setup key...</p>
      </div>
    )
  }

  if (enrollmentQuery.isError || !enrollmentQuery.data) {
    return (
      <div>
        <h1 className="text-2xl font-bold leading-tight tracking-tight text-text-primary">
          Set up two-factor authentication
        </h1>
        <div role="alert" className="mt-4 rounded-xl border border-red-200 bg-red-50 p-4">
          <p className="text-sm text-red-800">
            {apiErrorMessage(
              enrollmentQuery.error,
              'Unable to start two-factor setup. Please try again.',
            )}
          </p>
          <Button
            type="button"
            variant="secondary"
            className="mt-3"
            onClick={() => enrollmentQuery.refetch()}
          >
            Try again
          </Button>
        </div>
      </div>
    )
  }

  const enrollment = enrollmentQuery.data

  return (
    <div>
      <div className="mb-6">
        <h1 className="text-2xl font-bold leading-tight tracking-tight text-text-primary">
          Set up two-factor authentication
        </h1>
        <p className="mt-2 text-sm text-text-secondary">
          Platform operators must protect their account with an authenticator app before
          opening the platform console.
        </p>
      </div>

      <Card className="space-y-5 p-4">
        <div className="flex flex-col items-center gap-3 sm:flex-row sm:items-start">
          {qrDataUrl ? (
            <img
              src={qrDataUrl}
              alt="QR code for your authenticator app"
              className="h-[220px] w-[220px] rounded-lg border border-border-default bg-white p-2"
            />
          ) : (
            <div className="flex h-[220px] w-[220px] items-center justify-center rounded-lg border border-border-default bg-surface-subtle text-center text-xs text-text-muted">
              {qrError
                ? 'QR code unavailable. Use the manual setup key below.'
                : 'Generating QR code...'}
            </div>
          )}
          <div className="min-w-0 flex-1">
            <p className="text-sm font-medium text-text-primary">
              Scan the QR code with your authenticator app, or enter the setup key manually.
            </p>
            <p className="mt-3 text-xs font-medium uppercase tracking-wide text-text-muted">
              Manual setup key
            </p>
            <p className="mt-1">
              <code
                aria-label="Manual setup key"
                className="break-all rounded bg-surface-subtle px-2 py-1 text-sm text-text-primary"
              >
                {enrollment.secret}
              </code>
            </p>
            <p className="mt-2 text-xs text-text-secondary">
              Account: {enrollment.account} · Issuer: {enrollment.issuer}
            </p>
          </div>
        </div>

        <form
          className="space-y-4"
          noValidate
          onSubmit={(event) => {
            event.preventDefault()
            if (!code.trim()) {
              setFormError('Enter the 6-digit code from your authenticator app')
              return
            }
            verifyMutation.mutate(code.trim())
          }}
        >
          {formError && (
            <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3">
              <p className="text-sm text-red-800">{formError}</p>
            </div>
          )}
          <div>
            <label
              htmlFor="platform-mfa-setup-code"
              className="mb-1.5 block text-sm font-medium text-text-primary"
            >
              Authenticator code
            </label>
            <input
              id="platform-mfa-setup-code"
              type="text"
              inputMode="numeric"
              autoComplete="one-time-code"
              value={code}
              onChange={(event) => setCode(event.target.value)}
              placeholder="123456"
              className="h-10 w-full rounded-lg border border-border-default bg-surface-white px-3 text-sm text-text-primary"
              disabled={verifyMutation.isPending}
            />
          </div>
          <Button
            type="submit"
            className="w-full"
            loading={verifyMutation.isPending}
            disabled={!code.trim()}
          >
            <ShieldCheck className="h-4 w-4" aria-hidden="true" />
            Verify and enable
          </Button>
          <p className="flex items-center gap-1.5 text-xs text-text-muted">
            <KeyRound className="h-3.5 w-3.5" aria-hidden="true" />
            Recovery codes appear after this step.
          </p>
        </form>
      </Card>
    </div>
  )
}
