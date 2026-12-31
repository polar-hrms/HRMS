import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { Link, useSearchParams } from 'react-router-dom'
import { useState } from 'react'
import { CheckCircle2 } from 'lucide-react'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Button } from '../../components/ui/Button'
import { PasswordInput } from '../../components/ui/PasswordInput'

const resetSchema = z
  .object({
    newPassword: z
      .string()
      .min(12, 'Password must be at least 12 characters')
      .max(72, 'Password must be at most 72 characters')
      .regex(
        /^(?=.*[A-Za-z])(?=.*\d)(?=.*[^A-Za-z0-9]).{12,}$/,
        'Password must contain at least one letter, one number, and one symbol'
      ),
    confirmPassword: z.string().min(1, 'Please confirm your password'),
  })
  .refine((data) => data.newPassword === data.confirmPassword, {
    path: ['confirmPassword'],
    message: 'Passwords do not match',
  })

type ResetFormData = z.infer<typeof resetSchema>

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams()
  const token = searchParams.get('token')
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [success, setSuccess] = useState(false)

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<ResetFormData>({
    resolver: zodResolver(resetSchema),
    mode: 'onBlur',
  })

  if (!token) {
    return (
      <div className="text-center">
        <h2 className="text-xl font-semibold text-text-primary mb-2">Invalid reset link</h2>
        <p className="text-sm text-text-secondary">
          This password reset link is missing or malformed. Request a new link to continue.
        </p>
        <Link
          to="/forgot-password"
          className="mt-6 inline-block text-sm font-medium text-brand-navy hover:text-brand-navy/80"
        >
          Request a new link
        </Link>
      </div>
    )
  }

  if (success) {
    return (
      <div className="text-center">
        <div className="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-full bg-green-100 text-green-700">
          <CheckCircle2 className="h-6 w-6" aria-hidden="true" />
        </div>
        <h2 className="text-xl font-semibold text-text-primary mb-2">Password reset</h2>
        <p className="text-sm text-text-secondary">
          Your password has been changed and all other sessions were signed out.
        </p>
        <Link
          to="/login"
          className="mt-6 inline-block text-sm font-medium text-brand-navy hover:text-brand-navy/80"
        >
          Sign in with your new password
        </Link>
      </div>
    )
  }

  return (
    <div>
      <h2 className="text-xl font-semibold text-text-primary mb-2">Choose a new password</h2>
      <p className="mb-6 text-sm text-text-secondary">
        Use at least 12 characters with a letter, a number and a symbol.
      </p>

      <form
        onSubmit={handleSubmit(async (data) => {
          setSubmitError(null)
          try {
            await api.post('/auth/reset-password', {
              token,
              newPassword: data.newPassword,
            })
            setSuccess(true)
          } catch (error) {
            setSubmitError(apiErrorMessage(error, 'Unable to reset your password.'))
          }
        })}
        className="space-y-4"
        noValidate
      >
        <div>
          <label
            htmlFor="newPassword"
            className="mb-1.5 block text-sm font-medium text-text-secondary"
          >
            New Password
          </label>
          <PasswordInput
            {...register('newPassword')}
            id="newPassword"
            autoComplete="new-password"
            hasError={Boolean(errors.newPassword)}
            aria-invalid={errors.newPassword ? true : undefined}
            disabled={isSubmitting}
          />
          {errors.newPassword && (
            <p className="mt-1.5 text-sm text-red-600">{errors.newPassword.message}</p>
          )}
        </div>

        <div>
          <label
            htmlFor="confirmPassword"
            className="mb-1.5 block text-sm font-medium text-text-secondary"
          >
            Confirm Password
          </label>
          <PasswordInput
            {...register('confirmPassword')}
            id="confirmPassword"
            autoComplete="new-password"
            hasError={Boolean(errors.confirmPassword)}
            aria-invalid={errors.confirmPassword ? true : undefined}
            disabled={isSubmitting}
          />
          {errors.confirmPassword && (
            <p className="mt-1.5 text-sm text-red-600">{errors.confirmPassword.message}</p>
          )}
        </div>

        {submitError && (
          <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3">
            <p className="text-sm text-red-800">{submitError}</p>
          </div>
        )}

        <Button
          type="submit"
          variant="gradient"
          fullWidth
          loading={isSubmitting}
          className="py-2.5"
        >
          {isSubmitting ? 'Resetting...' : 'Reset Password'}
        </Button>
      </form>

      <p className="mt-6 text-center text-sm text-text-secondary">
        <Link to="/login" className="font-medium text-brand-navy hover:text-brand-navy/80">
          Back to sign in
        </Link>
      </p>
    </div>
  )
}
