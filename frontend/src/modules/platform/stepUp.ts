import { usesPasswordStepUp } from '../../auth/platformRoles'

interface StepUpUser {
  roles: string[]
  mfaEnabled?: boolean
}

/**
 * Task 1: step-up asks for the account password when APP_PLATFORM_MFA_REQUIRED
 * is off and the operator has no enrolled MFA. Every other operator uses a
 * fresh authenticator or recovery code.
 */
export function stepUpPayload(user: StepUpUser | null | undefined, credential: string) {
  const value = credential.trim()
  return usesPasswordStepUp(user) ? { password: value } : { code: value }
}

export function stepUpPrompt(user: StepUpUser | null | undefined, action?: string): string {
  const suffix = action ? ` to ${action}` : ''
  return usesPasswordStepUp(user)
    ? `Enter your password${suffix}`
    : `Enter a fresh authenticator or recovery code${suffix}`
}

export function stepUpRequirement(user: StepUpUser | null | undefined): string {
  return usesPasswordStepUp(user)
    ? 'Enter your password (step-up).'
    : 'Enter a fresh authenticator or recovery code (step-up).'
}

export function stepUpFieldLabel(user: StepUpUser | null | undefined): string {
  return usesPasswordStepUp(user) ? 'Password (step-up)' : 'Authenticator or recovery code (step-up)'
}
