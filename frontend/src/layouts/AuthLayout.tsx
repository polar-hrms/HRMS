import type { ReactNode } from 'react'
import { Outlet, useLocation } from 'react-router-dom'
import { BarChart3, ShieldCheck, Users } from 'lucide-react'

interface AuthLayoutProps {
  children?: ReactNode
}

interface AuthMarketingCopy {
  title: string
  highlight?: string
  subtitle: string
}

const AUTH_FEATURES = [
  { Icon: ShieldCheck, label: 'Enterprise-grade security' },
  { Icon: Users, label: 'Streamlined HR operations' },
  { Icon: BarChart3, label: 'Greater productivity' },
]

const AUTH_CONTENT: Record<string, AuthMarketingCopy> = {
  '/login': {
    title: 'Welcome back to your',
    highlight: 'workspace.',
    subtitle:
      'Securely access your employee records, attendance, and HR operations.',
  },
  '/register': {
    title: 'Transform your HR operations',
    highlight: 'today.',
    subtitle:
      'Join Indian businesses scaling their workforce with Polar HRMS.',
  },
  '/forgot-password': {
    title: "We've got you covered.",
    subtitle:
      'Securely reset your password and get back to managing your team.',
  },
}

const DEFAULT_AUTH_CONTENT: AuthMarketingCopy = {
  title: 'Simple, secure, scalable',
  highlight: 'HR operations.',
  subtitle:
    'Centralize employee records, attendance, leave and shifts for Indian businesses.',
}

export function AuthLayout({ children }: AuthLayoutProps) {
  const { pathname } = useLocation()
  const normalizedPath = pathname.replace(/\/+$/, '') || '/'
  const content = AUTH_CONTENT[normalizedPath] ?? DEFAULT_AUTH_CONTENT

  return (
    <div className="flex min-h-screen w-full flex-col bg-surface-white lg:flex-row">
      {/* Form column */}
      <div className="relative flex w-full flex-col overflow-hidden px-6 pb-10 pt-10 sm:px-12 lg:w-[48%] lg:justify-center lg:px-14 lg:pb-24 lg:pt-14 xl:px-20">
        {/* Decorative brand curves */}
        <div aria-hidden="true" className="pointer-events-none absolute inset-0">
          <div className="absolute -left-40 -top-44 h-[420px] w-[420px] rounded-full border-[56px] border-brand-orange/10" />
          <div className="absolute -left-24 -top-28 h-80 w-80 rounded-full bg-gradient-to-br from-brand-orange/10 via-brand-navy/5 to-transparent blur-2xl" />
          <div className="absolute -bottom-44 -right-32 h-[360px] w-[360px] rounded-full border-[46px] border-brand-navy/[0.06]" />
        </div>

        <div className="relative z-10 mx-auto flex w-full max-w-[400px] flex-1 flex-col lg:flex-none">
          <img
            src="/brand/polar-hrms-logo-on-light.png"
            alt="POLAR HRMS"
            className="h-11 w-auto self-start object-contain"
          />
          <div className="mt-10 flex-1 lg:flex-none">{children ?? <Outlet />}</div>
        </div>

        <p className="relative z-10 mx-auto mt-8 w-full max-w-[400px] text-xs text-text-muted lg:absolute lg:bottom-8 lg:left-0 lg:right-0 lg:mt-0">
          &copy; 2026 POLAR. All rights reserved. · Privacy · Terms · Support
        </p>
      </div>

      {/* Branding column */}
      <aside className="relative hidden overflow-hidden bg-brand-sidebar lg:sticky lg:top-0 lg:flex lg:h-screen lg:w-[52%] lg:flex-col lg:px-14 lg:py-14 xl:px-16">
        <img
          src="/brand/auth-workspace.jpg"
          alt=""
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 h-full w-full object-cover opacity-50"
        />
        <div
          aria-hidden="true"
          className="absolute inset-0 bg-gradient-to-br from-brand-sidebar via-brand-sidebar/85 to-brand-navy/55"
        />

        {/* Decorative brand arcs */}
        <div aria-hidden="true" className="pointer-events-none absolute inset-0 overflow-hidden">
          <div className="absolute -right-24 -top-32 h-[360px] w-[360px] rounded-full border-[52px] border-brand-orange/25" />
          <div className="absolute -right-40 -top-44 h-[520px] w-[520px] rounded-full border border-white/10" />
          <div className="absolute -bottom-48 -left-32 h-[440px] w-[440px] rounded-full border-[60px] border-brand-navy/30" />
        </div>

        {/* Floating workspace preview */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute right-4 top-[42%] hidden w-[240px] lg:block 2xl:w-[280px]"
        >
          <div className="ml-auto w-48 -rotate-6 rounded-2xl border border-white/25 bg-white/15 p-4 shadow-2xl backdrop-blur-md">
            <div className="flex items-center gap-3">
              <span className="h-10 w-10 rounded-full bg-gradient-to-br from-brand-orange/70 to-brand-navy/70 ring-2 ring-white/30" />
              <div className="flex-1 space-y-2">
                <span className="block h-2 w-20 rounded-full bg-white/60" />
                <span className="block h-2 w-12 rounded-full bg-white/30" />
              </div>
            </div>
            <div className="mt-4 space-y-2">
              <span className="block h-1.5 w-full rounded-full bg-white/25" />
              <span className="block h-1.5 w-4/5 rounded-full bg-white/25" />
              <span className="block h-1.5 w-2/3 rounded-full bg-white/20" />
            </div>
          </div>

          <div className="relative -mr-2 -mt-14 ml-auto w-52 rotate-3 rounded-2xl border border-white/25 bg-white/15 p-3 shadow-2xl backdrop-blur-md">
            <div className="mb-2 flex items-center justify-between">
              <span className="h-2 w-14 rounded-full bg-white/50" />
              <span className="h-2 w-6 rounded-full bg-brand-orange/70" />
            </div>
            <div className="grid grid-cols-7 gap-1">
              {Array.from({ length: 21 }).map((_, index) => (
                <span
                  key={index}
                  className={`aspect-square rounded-[3px] ${
                    index === 9 ? 'bg-brand-orange/80' : 'bg-white/20'
                  }`}
                />
              ))}
            </div>
          </div>

          <div className="absolute -bottom-5 left-10 flex h-14 w-14 items-center justify-center rounded-xl bg-brand-navy text-white shadow-xl ring-1 ring-white/40">
            <Users size={24} aria-hidden="true" />
          </div>
        </div>

        {/* Parent organization brand */}
        <div className="relative z-10 flex items-center gap-3.5">
          <span className="relative block h-16 w-16 overflow-hidden rounded-xl border border-white/15 bg-brand-sidebar shadow-lg ring-1 ring-white/10">
            <img
              src="/brand/polar-org-logo.png"
              alt="Polar"
              className="absolute left-1/2 top-0 h-[160%] w-auto max-w-none -translate-x-1/2"
            />
          </span>
          <span className="flex flex-col">
            <span className="text-xl font-semibold tracking-wide text-white">Polar</span>
            <span className="mt-0.5 text-[10px] font-medium uppercase tracking-[0.26em] text-white/50">
              Innovation &amp; Vision
            </span>
          </span>
        </div>

        {/* Screen-specific marketing copy */}
        <div className="relative z-10 mt-12">
          <h2 className="max-w-[480px] text-4xl font-bold leading-[1.12] tracking-tight text-white">
            {content.title}{' '}
            {content.highlight && (
              <span className="text-brand-orange">{content.highlight}</span>
            )}
          </h2>
          <p className="mt-4 max-w-md text-sm leading-relaxed text-white/75">
            {content.subtitle}
          </p>

          <ul className="mt-10 space-y-5">
            {AUTH_FEATURES.map(({ Icon, label }) => (
              <li key={label} className="flex items-center gap-4">
                <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full border border-brand-orange/25 bg-brand-navy/25 text-brand-orange shadow-sm backdrop-blur">
                  <Icon size={20} strokeWidth={2} aria-hidden="true" />
                </span>
                <span className="max-w-[200px] text-sm font-medium leading-snug text-white/90">
                  {label}
                </span>
              </li>
            ))}
          </ul>
        </div>

        {/* Product footer */}
        <div className="relative z-10 mt-auto flex items-center gap-3 border-t border-white/15 pt-6">
          <span aria-hidden="true" className="h-px w-8 shrink-0 bg-brand-orange/60" />
          <p className="text-xs text-white/60">
            POLAR HRMS — A modern HR solution engineered by Polar for a smarter workplace.
          </p>
        </div>
      </aside>
    </div>
  )
}
