export const PLATFORM_ROLES = [
  'PLATFORM_ADMIN',
  'PLATFORM_OWNER',
  'PLATFORM_BILLING',
  'PLATFORM_COMPLIANCE',
  'PLATFORM_SUPPORT',
  'PLATFORM_AUDITOR',
]

export const PLATFORM_MFA_PENDING = 'PLATFORM_MFA_PENDING'

export interface PlatformAccessUser {
  roles: string[]
}

export function isPlatformOperator(user: PlatformAccessUser | null | undefined): boolean {
  return !!user && user.roles.some((role) => PLATFORM_ROLES.includes(role))
}

export function isPlatformPendingMfa(user: PlatformAccessUser | null | undefined): boolean {
  return (
    !!user &&
    user.roles.includes(PLATFORM_MFA_PENDING) &&
    !isPlatformOperator(user)
  )
}

export function usesPasswordStepUp(
  user: (PlatformAccessUser & { mfaEnabled?: boolean }) | null | undefined,
): boolean {
  return isPlatformOperator(user) && user?.mfaEnabled === false
}

export function isPlatformOwner(user: PlatformAccessUser | null | undefined): boolean {
  return (
    !!user &&
    (user.roles.includes('PLATFORM_ADMIN') || user.roles.includes('PLATFORM_OWNER'))
  )
}
