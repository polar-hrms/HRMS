import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useState, type FormEvent } from 'react'
import { isAxiosError } from 'axios'
import { Building2, LogIn, Lock, Mail } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { api } from '../../services/api'
import { Button } from '../../components/ui/Button'
import { fieldClasses } from '../../components/ui/fieldStyles'
import { PasswordInput } from '../../components/ui/PasswordInput'

const loginSchema = z.object({
  email: z.string().min(1, 'Email is required').email('Email must be valid'),
  password: z.string().min(1, 'Password is required').max(72, 'Password must be at most 72 characters'),
})

type LoginFormData = z.infer<typeof loginSchema>

const REMEMBERED_EMAIL_KEY = 'polar.remembered-email'

function readRememberedEmail(): string {
  try {
    return window.localStorage.getItem(REMEMBERED_EMAIL_KEY) ?? ''
  } catch {
    return ''
  }
}

function persistRememberedEmail(email: string | null) {
  try {
    if (email) {
      window.localStorage.setItem(REMEMBERED_EMAIL_KEY, email)
    } else {
      window.localStorage.removeItem(REMEMBERED_EMAIL_KEY)
    }
  } catch {
    // Storage may be unavailable (for example in private browsing); remembering
    // the email address is optional and must never block signing in.
  }
}

export function LoginPage() {
  const { login, verifyMfaLogin, status } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [verificationNeeded, setVerificationNeeded] = useState(false)
  const [resendNotice, setResendNotice] = useState<string | null>(null)
  const [initialEmail] = useState(readRememberedEmail)
  const [rememberMe, setRememberMe] = useState(Boolean(initialEmail))

  const from = (location.state as { from?: string } | null)?.from ?? '/dashboard'

  const [resending, setResending] = useState(false)
  const [mfaChallenge, setMfaChallenge] = useState<string | null>(null)
  const [mfaCode, setMfaCode] = useState('')
  const [mfaError, setMfaError] = useState<string | null>(null)
  const [mfaSubmitting, setMfaSubmitting] = useState(false)

  const handleResend = async () => {
    setResending(true)
    setResendNotice(null)
    try {
      await api.post('/auth/resend-verification', { email: getValues('email').trim() })
      setResendNotice(
        'If this address is waiting for verification, a new verification email is on its way.'
      )
    } catch {
      setResendNotice('Unable to send the verification email right now. Please try again shortly.')
    } finally {
      setResending(false)
    }
  }

  const {
    register,
    handleSubmit,
    getValues,
    formState: { errors, isSubmitting },
  } = useForm<LoginFormData>({
    resolver: zodResolver(loginSchema),
    mode: 'onBlur',
    defaultValues: { email: initialEmail, password: '' },
  })

  if (status === 'authenticated') {
    return <Navigate to={from} replace />
  }

  const onSubmit = handleSubmit(async (data) => {
    setSubmitError(null)
    setVerificationNeeded(false)
    setResendNotice(null)
    try {
      const result = await login(data.email.trim(), data.password)
      if ('mfaRequired' in result && result.mfaRequired) {
        setMfaChallenge(result.challengeToken)
        setMfaCode('')
        setMfaError(null)
        return
      }
      if ('mfaEnrollmentRequired' in result && result.mfaEnrollmentRequired) {
        persistRememberedEmail(rememberMe ? data.email.trim() : null)
        navigate('/mfa-setup', { replace: true })
        return
      }
      persistRememberedEmail(rememberMe ? data.email.trim() : null)
      navigate(from, { replace: true })
    } catch (error) {
      setSubmitError(apiErrorMessage(error, 'Unable to sign in. Please try again.'))
      if (isAxiosError(error)) {
        const body = error.response?.data as { code?: string } | undefined
        setVerificationNeeded(body?.code === 'EMAIL_NOT_VERIFIED')
      }
    }
  })

  const onVerifyMfa = async (event: FormEvent) => {
    event.preventDefault()
    if (!mfaChallenge) {
      return
    }
    setMfaError(null)
    if (!mfaCode.trim()) {
      setMfaError('Enter your authenticator or recovery code')
      return
    }
    setMfaSubmitting(true)
    try {
      await verifyMfaLogin(mfaChallenge, mfaCode.trim())
      persistRememberedEmail(rememberMe ? getValues('email').trim() : null)
      navigate(from, { replace: true })
    } catch (error) {
      setMfaError(apiErrorMessage(error, 'Unable to verify the code. Please try again.'))
    } finally {
      setMfaSubmitting(false)
    }
  }

  if (mfaChallenge) {
    return (
      <div>
        <div className="mb-6">
          <h1 className="text-2xl font-bold leading-tight tracking-tight text-text-primary">
            Two-factor authentication
          </h1>
          <p className="mt-2 text-sm text-text-secondary">
            Enter the 6-digit code from your authenticator app or one of your recovery codes.
          </p>
        </div>
        <div className="rounded-xl border border-border-default bg-surface-white p-4 shadow-sm">
          <form onSubmit={onVerifyMfa} className="space-y-4" noValidate>
            <div>
              <label
                htmlFor="mfaCode"
                className="mb-1.5 block text-sm font-medium text-text-primary"
              >
                Authenticator or recovery code
              </label>
              <input
                id="mfaCode"
                name="mfaCode"
                type="text"
                inputMode="text"
                autoComplete="one-time-code"
                value={mfaCode}
                onChange={(event) => setMfaCode(event.target.value)}
                className={`${fieldClasses(Boolean(mfaError))} h-10`}
                placeholder="123456 or XXXXX-XXXXX"
                aria-invalid={mfaError ? true : undefined}
                disabled={mfaSubmitting}
              />
            </div>
            {mfaError && (
              <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3">
                <p className="text-sm text-red-800">{mfaError}</p>
              </div>
            )}
            <Button type="submit" className="w-full" loading={mfaSubmitting}>
              Verify
            </Button>
            <button
              type="button"
              onClick={() => {
                setMfaChallenge(null)
                setMfaCode('')
                setMfaError(null)
              }}
              disabled={mfaSubmitting}
              className="w-full text-sm font-medium text-brand-blue hover:underline disabled:opacity-60"
            >
              Use a different account
            </button>
          </form>
        </div>
      </div>
    )
  }

  return (
    <div>
      <div className="mb-6">
        <h1 className="text-2xl font-bold leading-tight tracking-tight text-text-primary">
          Sign in to your workspace
        </h1>
        <p className="mt-2 text-sm text-text-secondary">
          Enter your credentials to access your organization.
        </p>
      </div>

      <div className="rounded-xl border border-border-default bg-surface-white p-4 shadow-sm">
        <form onSubmit={onSubmit} className="space-y-4" noValidate>
          <div>
            <label
              htmlFor="email"
              className="mb-1.5 block text-sm font-medium text-text-primary"
            >
              Email Address
            </label>
            <div className="relative">
              <Mail
                size={18}
                aria-hidden="true"
                className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-text-muted"
              />
              <input
                {...register('email')}
                id="email"
                type="email"
                autoComplete="email"
                className={`${fieldClasses(Boolean(errors.email))} h-10 pl-10`}
                placeholder="you@company.example"
                aria-invalid={errors.email ? true : undefined}
                disabled={isSubmitting}
              />
            </div>
            {errors.email && (
              <p className="mt-1.5 text-sm text-red-600">{errors.email.message}</p>
            )}
          </div>

          <div>
            <div className="mb-1.5 flex items-center justify-between gap-3">
              <label
                htmlFor="password"
                className="block text-sm font-medium text-text-primary"
              >
                Password
              </label>
              <Link
                to="/forgot-password"
                className="text-sm font-medium text-brand-blue hover:underline"
              >
                Forgot password?
              </Link>
            </div>
            <PasswordInput
              {...register('password')}
              id="password"
              autoComplete="current-password"
              hasError={Boolean(errors.password)}
              leadingIcon={<Lock size={18} />}
              className="h-10"
              placeholder="Enter your password"
              aria-invalid={errors.password ? true : undefined}
              disabled={isSubmitting}
            />
            {errors.password && (
              <p className="mt-1.5 text-sm text-red-600">{errors.password.message}</p>
            )}
          </div>

          <div className="flex items-center gap-2.5">
            <input
              id="rememberMe"
              name="rememberMe"
              type="checkbox"
              checked={rememberMe}
              onChange={(event) => setRememberMe(event.target.checked)}
              disabled={isSubmitting}
              className="h-4 w-4 shrink-0 cursor-pointer rounded border-border-default accent-brand-blue focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-blue focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-60"
            />
            <label
              htmlFor="rememberMe"
              className="cursor-pointer select-none text-sm text-text-secondary"
            >
              Remember me
            </label>
          </div>

          {submitError && (
            <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3">
              <p className="text-sm text-red-800">{submitError}</p>
            </div>
          )}

          {verificationNeeded && (
            <div className="rounded-lg border border-amber-200 bg-amber-50 p-3">
              <p className="text-sm text-amber-800">
                Your email address is not verified yet.
              </p>
              <button
                type="button"
                onClick={handleResend}
                disabled={resending}
                className="mt-2 text-sm font-medium text-brand-blue hover:underline disabled:opacity-60"
              >
                {resending ? 'Sending...' : 'Resend verification email'}
              </button>
            </div>
          )}

          {resendNotice && (
            <p role="status" className="text-sm text-text-secondary">
              {resendNotice}
            </p>
          )}

          <Button
            type="submit"
            variant="gradient"
            fullWidth
            loading={isSubmitting}
            className="h-11 py-0"
          >
            {!isSubmitting && <LogIn size={18} aria-hidden="true" />}
            {isSubmitting ? 'Signing in...' : 'Sign In'}
          </Button>

          <div className="flex items-center gap-3">
            <span aria-hidden="true" className="h-px flex-1 bg-border-default" />
            <span className="text-xs text-text-muted">or</span>
            <span aria-hidden="true" className="h-px flex-1 bg-border-default" />
          </div>

          <Link
            to="/register"
            className="inline-flex h-11 w-full items-center justify-center gap-2 rounded-lg border border-brand-blue/50 bg-surface-white px-4 text-sm font-medium text-brand-blue transition-colors hover:bg-brand-blue/5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-blue focus-visible:ring-offset-2"
          >
            <Building2 size={18} aria-hidden="true" />
            Register your organization
          </Link>
        </form>
      </div>
    </div>
  )
}
