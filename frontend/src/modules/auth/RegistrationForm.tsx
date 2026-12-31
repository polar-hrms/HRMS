import type { InputHTMLAttributes, ReactNode } from 'react'
import { useForm } from 'react-hook-form'
import type { UseFormRegisterReturn } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { useMutation } from '@tanstack/react-query'
import {
  AtSign,
  Building2,
  CheckCircle2,
  Link2,
  Lock,
  LogIn,
  Mail,
  Phone,
  User,
  UserRound,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import { api } from '../../services/api'
import { Button } from '../../components/ui/Button'
import { fieldClasses } from '../../components/ui/fieldStyles'
import { PasswordInput } from '../../components/ui/PasswordInput'

const registrationSchema = z.object({
  organizationName: z
    .string()
    .min(1, 'Organization name is required')
    .max(255, 'Organization name must be at most 255 characters'),
  slug: z
    .string()
    .min(3, 'Slug must be at least 3 characters')
    .max(60, 'Slug must be at most 60 characters')
    .regex(
      /^[a-zA-Z0-9]([a-zA-Z0-9-]*[a-zA-Z0-9])?$/,
      'Slug may contain letters, numbers, and hyphens, and must start and end with a letter or number'
    ),
  businessEmail: z
    .string()
    .min(1, 'Business email is required')
    .email('Business email must be valid')
    .max(255, 'Business email must be at most 255 characters'),
  contactPerson: z
    .string()
    .min(1, 'Contact person is required')
    .max(150, 'Contact person must be at most 150 characters'),
  contactNumber: z
    .string()
    .min(1, 'Contact number is required')
    .max(30, 'Contact number must be at most 30 characters'),
  adminFullName: z
    .string()
    .min(1, 'Administrator name is required')
    .max(150, 'Administrator name must be at most 150 characters'),
  adminEmail: z
    .string()
    .min(1, 'Administrator email is required')
    .email('Administrator email must be valid')
    .max(255, 'Administrator email must be at most 255 characters'),
  adminPassword: z
    .string()
    .min(12, 'Password must be at least 12 characters')
    .max(72, 'Password must be at most 72 characters')
    .regex(
      /^(?=.*[A-Za-z])(?=.*\d)(?=.*[^A-Za-z0-9]).{12,}$/,
      'Password must contain at least one letter, one number, and one symbol'
    ),
})

export type RegistrationFormData = z.infer<typeof registrationSchema>

interface RegistrationResponse {
  tenantId: string
  slug: string
  tenantAdminEmail: string
  verificationEmailStatus?: 'SENT' | 'FAILED' | 'NOT_REQUIRED'
}

interface IconFieldProps
  extends Omit<InputHTMLAttributes<HTMLInputElement>, 'id' | 'className' | 'aria-invalid'> {
  id: string
  label: string
  icon: ReactNode
  error?: string
  hint?: string
  registration: UseFormRegisterReturn
}

function IconField({
  id,
  label,
  icon,
  error,
  hint,
  registration,
  ...inputProps
}: IconFieldProps) {
  return (
    <div>
      <label htmlFor={id} className="mb-1.5 block text-sm font-medium text-text-primary">
        {label} <span className="text-red-600">*</span>
      </label>
      <div className="relative">
        <span
          aria-hidden="true"
          className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-text-muted"
        >
          {icon}
        </span>
        <input
          {...registration}
          {...inputProps}
          id={id}
          className={`${fieldClasses(Boolean(error))} h-10 pl-10`}
          aria-invalid={error ? true : undefined}
        />
      </div>
      {error ? (
        <p className="mt-1.5 text-sm text-red-600">{error}</p>
      ) : hint ? (
        <p className="mt-1.5 text-xs text-text-muted">{hint}</p>
      ) : null}
    </div>
  )
}

export function RegistrationForm() {
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
    reset,
  } = useForm<RegistrationFormData>({
    resolver: zodResolver(registrationSchema),
    mode: 'onBlur',
  })

  const mutation = useMutation({
    mutationFn: async (data: RegistrationFormData) => {
      const response = await api.post<RegistrationResponse>('/auth/register', data)
      return response.data
    },
    onSuccess: () => {
      reset()
    },
  })

  const onSubmit = handleSubmit(async (data) => {
    try {
      await mutation.mutateAsync(data)
    } catch {
      // Error is handled by mutation state
    }
  })

  if (mutation.isSuccess && mutation.data) {
    return (
      <div>
        <div className="mb-6">
          <h1 className="text-2xl font-bold leading-tight tracking-tight text-text-primary">
            Registration Successful!
          </h1>
          <p className="mt-2 text-sm text-text-secondary">
            Your tenant has been created successfully.
          </p>
        </div>

        <div className="rounded-xl border border-border-default bg-surface-white p-4 shadow-sm">
          <div className="flex flex-col items-center text-center">
            <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-full bg-green-100 text-green-700">
              <CheckCircle2 className="h-6 w-6" aria-hidden="true" />
            </div>
            <dl className="w-full space-y-2 rounded-lg border border-border-default bg-surface-bg p-4 text-left text-sm text-text-secondary">
              <div className="flex justify-between gap-3">
                <dt className="font-medium">Tenant ID:</dt>
                <dd className="font-mono text-xs break-all">{mutation.data.tenantId}</dd>
              </div>
              <div className="flex justify-between gap-3">
                <dt className="font-medium">Slug:</dt>
                <dd>{mutation.data.slug}</dd>
              </div>
              <div className="flex justify-between gap-3">
                <dt className="font-medium">Admin Email:</dt>
                <dd className="break-all">{mutation.data.tenantAdminEmail}</dd>
              </div>
              {mutation.data.verificationEmailStatus ? (
                <div className="flex justify-between gap-3">
                  <dt className="font-medium">Verification Email:</dt>
                  <dd>
                    {mutation.data.verificationEmailStatus === 'SENT'
                      ? 'Sent'
                      : mutation.data.verificationEmailStatus === 'FAILED'
                        ? 'Not sent'
                        : 'Not required'}
                  </dd>
                </div>
              ) : null}
            </dl>
            {mutation.data.verificationEmailStatus === 'FAILED' ? (
              <p className="mt-4 text-sm text-amber-700" role="alert">
                The verification email could not be sent. Contact your administrator, or use
                "Resend verification email" from the sign-in page to get a new link.
              </p>
            ) : null}
            <p className="mt-5 text-sm text-text-muted">
              Please save these details. You will use the slug and admin email to log in.
            </p>
            <Link
              to="/login"
              className="mt-5 inline-flex h-11 w-full items-center justify-center gap-2 rounded-lg border border-brand-navy/50 bg-surface-white px-4 text-sm font-medium text-brand-navy transition-colors hover:bg-brand-navy/5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-navy focus-visible:ring-offset-2"
            >
              <LogIn size={18} aria-hidden="true" />
              Sign in to POLAR HRMS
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
          Create your organization
        </h1>
        <p className="mt-2 text-sm text-text-secondary">
          Register your organization and set up your administrator account.
        </p>
      </div>

      <div className="rounded-xl border border-border-default bg-surface-white p-4 shadow-sm">
        <form onSubmit={onSubmit} className="space-y-4" noValidate>
          <section>
            <h2 className="auth-section-title">Organization Details</h2>
            <div className="space-y-4">
              <IconField
                id="organizationName"
                label="Organization Name"
                icon={<Building2 size={18} />}
                error={errors.organizationName?.message}
                registration={register('organizationName')}
                type="text"
                autoComplete="organization"
                placeholder="Acme Technologies"
                disabled={isSubmitting}
              />

              <IconField
                id="slug"
                label="Slug"
                icon={<Link2 size={18} />}
                error={errors.slug?.message}
                hint="Used in your tenant URL. Letters, numbers, and hyphens only."
                registration={register('slug')}
                type="text"
                placeholder="acme-tech"
                disabled={isSubmitting}
              />

              <IconField
                id="businessEmail"
                label="Business Email"
                icon={<Mail size={18} />}
                error={errors.businessEmail?.message}
                registration={register('businessEmail')}
                type="email"
                autoComplete="email"
                placeholder="hello@acme.example"
                disabled={isSubmitting}
              />

              <IconField
                id="contactPerson"
                label="Contact Person"
                icon={<UserRound size={18} />}
                error={errors.contactPerson?.message}
                registration={register('contactPerson')}
                type="text"
                autoComplete="name"
                placeholder="Asha Rao"
                disabled={isSubmitting}
              />

              <IconField
                id="contactNumber"
                label="Contact Number"
                icon={<Phone size={18} />}
                error={errors.contactNumber?.message}
                registration={register('contactNumber')}
                type="tel"
                autoComplete="tel"
                placeholder="+91 98765 43210"
                disabled={isSubmitting}
              />
            </div>
          </section>

          <section>
            <h2 className="auth-section-title">Administrator Account</h2>
            <div className="space-y-4">
              <IconField
                id="adminFullName"
                label="Full Name"
                icon={<User size={18} />}
                error={errors.adminFullName?.message}
                registration={register('adminFullName')}
                type="text"
                autoComplete="name"
                placeholder="Asha Rao"
                disabled={isSubmitting}
              />

              <IconField
                id="adminEmail"
                label="Email"
                icon={<AtSign size={18} />}
                error={errors.adminEmail?.message}
                registration={register('adminEmail')}
                type="email"
                autoComplete="email"
                placeholder="asha@acme.example"
                disabled={isSubmitting}
              />

              <div>
                <label
                  htmlFor="adminPassword"
                  className="mb-1.5 block text-sm font-medium text-text-primary"
                >
                  Password <span className="text-red-600">*</span>
                </label>
                <PasswordInput
                  {...register('adminPassword')}
                  id="adminPassword"
                  autoComplete="new-password"
                  hasError={Boolean(errors.adminPassword)}
                  leadingIcon={<Lock size={18} />}
                  className="h-10"
                  placeholder="StrongPass#2026"
                  aria-invalid={errors.adminPassword ? true : undefined}
                  disabled={isSubmitting}
                />
                {errors.adminPassword && (
                  <p className="mt-1.5 text-sm text-red-600">{errors.adminPassword.message}</p>
                )}
                <p className="mt-1.5 text-xs text-text-muted">
                  Minimum 12 characters with at least one letter, one number, and one symbol.
                </p>
              </div>
            </div>
          </section>

          {mutation.isError && (
            <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3">
              <p className="text-sm text-red-800">
                {mutation.error instanceof Error
                  ? mutation.error.message
                  : 'Registration failed. Please try again.'}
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
            {!isSubmitting && <Building2 size={18} aria-hidden="true" />}
            {isSubmitting ? 'Creating tenant...' : 'Create Tenant'}
          </Button>

          <div className="flex items-center gap-3">
            <span aria-hidden="true" className="h-px flex-1 bg-border-default" />
            <span className="text-xs text-text-muted">or</span>
            <span aria-hidden="true" className="h-px flex-1 bg-border-default" />
          </div>

          <Link
            to="/login"
            className="inline-flex h-11 w-full items-center justify-center gap-2 rounded-lg border border-brand-navy/50 bg-surface-white px-4 text-sm font-medium text-brand-navy transition-colors hover:bg-brand-navy/5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-navy focus-visible:ring-offset-2"
          >
            <LogIn size={18} aria-hidden="true" />
            Sign in to POLAR HRMS
          </Link>
        </form>
      </div>
    </div>
  )
}
