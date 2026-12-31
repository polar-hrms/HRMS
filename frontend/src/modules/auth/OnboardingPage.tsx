import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { Link, useSearchParams } from 'react-router-dom'
import { CheckCircle2 } from 'lucide-react'
import { api } from '../../services/api'
import { apiErrorMessage } from '../../auth/apiErrorMessage'
import { Button } from '../../components/ui/Button'
import { PasswordInput } from '../../components/ui/PasswordInput'

const onboardingSchema = z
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

type OnboardingForm = z.infer<typeof onboardingSchema>

export function OnboardingPage() {
  const [searchParams] = useSearchParams()
  const token = searchParams.get('token')
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [success, setSuccess] = useState(false)

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<OnboardingForm>({
    resolver: zodResolver(onboardingSchema),
    mode: 'onBlur',
  })

  if (!token) {
    return (
      <div className="text-center">
        <h2 className="mb-2 text-xl font-semibold text-text-primary">Invalid onboarding link</h2>
        <p className="text-sm text-text-secondary">
          This link is missing or malformed. Ask your HR administrator to reprovision your
          account.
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

  if (success) {
    return (
      <div className="text-center">
        <div className="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-full bg-green-100 text-green-700">
          <CheckCircle2 className="h-6 w-6" aria-hidden="true" />
        </div>
        <h2 className="mb-2 text-xl font-semibold text-text-primary">You are all set</h2>
        <p className="text-sm text-text-secondary">
          Your email is verified and your password is set. Sign in to reach your dashboard.
        </p>
        <Link
          to="/login"
          className="mt-6 inline-block text-sm font-medium text-brand-blue hover:text-brand-blue/80"
        >
          Sign in
        </Link>
      </div>
    )
  }

  return (
    <div>
      <h2 className="mb-2 text-xl font-semibold text-text-primary">Set up your account</h2>
      <p className="mb-6 text-sm text-text-secondary">
        Choose a password to activate your employee account.
      </p>

      <form
        onSubmit={handleSubmit(async (data) => {
          setSubmitError(null)
          try {
            await api.post('/auth/onboarding', {
              token,
              newPassword: data.newPassword,
            })
            setSuccess(true)
          } catch (error) {
            setSubmitError(apiErrorMessage(error, 'Unable to complete onboarding.'))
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
            New password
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
            Confirm password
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
          {isSubmitting ? 'Setting up...' : 'Activate account'}
        </Button>
      </form>
    </div>
  )
}
