import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { Link } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { ArrowLeft, CheckCircle2, Mail, Send } from 'lucide-react'
import { api } from '../../services/api'
import { Button } from '../../components/ui/Button'
import { fieldClasses } from '../../components/ui/fieldStyles'

const forgotSchema = z.object({
  email: z.string().min(1, 'Email is required').email('Email must be valid'),
})

type ForgotFormData = z.infer<typeof forgotSchema>

export function ForgotPasswordPage() {
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<ForgotFormData>({
    resolver: zodResolver(forgotSchema),
    mode: 'onBlur',
  })

  const mutation = useMutation({
    mutationFn: async (data: ForgotFormData) => {
      await api.post('/auth/forgot-password', { email: data.email.trim() })
    },
  })

  if (mutation.isSuccess) {
    return (
      <div>
        <div className="mb-6">
          <h1 className="text-2xl font-bold leading-tight tracking-tight text-text-primary">
            Check your email
          </h1>
          <p className="mt-2 text-sm text-text-secondary">
            If an account exists for that address, we sent a password reset link. The link expires
            in 60 minutes.
          </p>
        </div>

        <div className="rounded-xl border border-border-default bg-surface-white p-4 shadow-sm">
          <div className="flex flex-col items-center text-center">
            <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-full bg-green-100 text-green-700">
              <CheckCircle2 className="h-6 w-6" aria-hidden="true" />
            </div>
            <p className="text-sm text-text-secondary">
              Didn&apos;t receive the email? Check your spam folder or try again.
            </p>
            <Link
              to="/login"
              className="mt-5 inline-flex h-11 w-full items-center justify-center gap-2 rounded-lg border border-brand-blue/50 bg-surface-white px-4 text-sm font-medium text-brand-blue transition-colors hover:bg-brand-blue/5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-blue focus-visible:ring-offset-2"
            >
              <ArrowLeft size={18} aria-hidden="true" />
              Back to sign in
            </Link>
          </div>
        </div>
      </div>
    )
  }

  return (
    <div>
      <div className="mb-6">
        <h1 className="text-2xl font-bold leading-tight tracking-tight text-text-primary">
          Reset your password
        </h1>
        <p className="mt-2 text-sm text-text-secondary">
          Enter the email address associated with your account and we will send a reset link.
        </p>
      </div>

      <div className="rounded-xl border border-border-default bg-surface-white p-4 shadow-sm">
        <form
          onSubmit={handleSubmit(async (data) => {
            await mutation.mutateAsync(data)
          })}
          className="space-y-4"
          noValidate
        >
          <div>
            <label htmlFor="email" className="mb-1.5 block text-sm font-medium text-text-primary">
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
            {errors.email && <p className="mt-1.5 text-sm text-red-600">{errors.email.message}</p>}
          </div>

          {mutation.isError && (
            <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3">
              <p className="text-sm text-red-800">
                Unable to send the reset link. Please try again.
              </p>
            </div>
          )}

          <Button
            type="submit"
            variant="gradient"
            fullWidth
            loading={isSubmitting}
            className="h-11 py-0"
          >
            {!isSubmitting && <Send size={18} aria-hidden="true" />}
            {isSubmitting ? 'Sending...' : 'Send reset link'}
          </Button>

          <div className="flex items-center gap-3">
            <span aria-hidden="true" className="h-px flex-1 bg-border-default" />
            <span className="text-xs text-text-muted">or</span>
            <span aria-hidden="true" className="h-px flex-1 bg-border-default" />
          </div>

          <Link
            to="/login"
            className="inline-flex h-11 w-full items-center justify-center gap-2 rounded-lg border border-brand-blue/50 bg-surface-white px-4 text-sm font-medium text-brand-blue transition-colors hover:bg-brand-blue/5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-blue focus-visible:ring-offset-2"
          >
            <ArrowLeft size={18} aria-hidden="true" />
            Back to sign in
          </Link>
        </form>
      </div>
    </div>
  )
}
