import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { CheckCircle2, Loader2, ShieldAlert } from 'lucide-react'
import { api } from '../../services/api'

type VerifyState = 'verifying' | 'verified' | 'failed'

export function VerifyEmailPage() {
  const [searchParams] = useSearchParams()
  const token = searchParams.get('token')
  const [state, setState] = useState<VerifyState>(token ? 'verifying' : 'failed')
  const started = useRef(false)

  useEffect(() => {
    if (!token || started.current) {
      return
    }
    started.current = true

    api
      .post('/auth/verify-email', { token })
      .then(() => setState('verified'))
      .catch(() => setState('failed'))
  }, [token])

  if (state === 'verifying') {
    return (
      <div className="text-center">
        <div className="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-full bg-brand-blue/10 text-brand-blue">
          <Loader2 className="h-6 w-6 animate-spin" aria-hidden="true" />
        </div>
        <h2 className="text-xl font-semibold text-text-primary mb-2">Verifying your email</h2>
        <p className="text-sm text-text-secondary">This will only take a moment.</p>
      </div>
    )
  }

  if (state === 'verified') {
    return (
      <div className="text-center">
        <div className="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-full bg-green-100 text-green-700">
          <CheckCircle2 className="h-6 w-6" aria-hidden="true" />
        </div>
        <h2 className="text-xl font-semibold text-text-primary mb-2">Email verified</h2>
        <p className="text-sm text-text-secondary">
          Your email address has been verified. You can now sign in to your workspace.
        </p>
        <Link
          to="/login"
          className="mt-6 inline-block text-sm font-medium text-brand-blue hover:text-brand-blue/80"
        >
          Continue to sign in
        </Link>
      </div>
    )
  }

  return (
    <div className="text-center">
      <div className="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-full bg-red-100 text-red-700">
        <ShieldAlert className="h-6 w-6" aria-hidden="true" />
      </div>
      <h2 className="text-xl font-semibold text-text-primary mb-2">Verification failed</h2>
      <p className="text-sm text-text-secondary">
        This verification link is invalid or has expired. Sign in and request a new verification
        email.
      </p>
      <Link
        to="/login"
        className="mt-6 inline-block text-sm font-medium text-brand-blue hover:text-brand-blue/80"
      >
        Back to sign in
      </Link>
    </div>
  )
}
