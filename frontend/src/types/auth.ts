export interface AuthUser {
  userId: string
  tenantId: string | null
  tenantSlug: string | null
  /** Organisation display name from `tenant_tenants.display_name` (NAV-010). */
  tenantDisplayName?: string | null
  email: string
  fullName: string
  roles: string[]
  permissions: string[]
  emailVerified: boolean
  /** Whether a confirmed second factor exists for this account. */
  mfaEnabled?: boolean
}

export interface LoginResponse {
  accessToken: string | null
  tokenType: string
  expiresInSeconds: number
  email: string
  emailVerified: boolean
  tenantId: string | null
  roles: string[]
  mfaRequired?: boolean
  mfaChallengeToken?: string | null
  mfaEnrollmentRequired?: boolean
}

export interface MfaChallenge {
  mfaRequired: true
  challengeToken: string
}

export interface PlatformTenantSummary {
  tenantId: string
  slug: string
  displayName: string
  businessEmail: string
  status: number
  createdAt: string
  planCode?: string | null
  planStatus?: string | null
  trialEndsAt?: string | null
  trialDaysRemaining?: number
  onboardingStatus?: string | null
}

export interface PageResponse<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}
