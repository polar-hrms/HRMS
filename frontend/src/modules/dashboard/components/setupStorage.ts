import type { SetupProgress } from '../types'

export function setupStorageKey(tenantSlug?: string | null): string {
  return `polar.dashboard.setup.dismissed.${tenantSlug || 'default'}`
}

export function isSetupComplete(setup: SetupProgress): boolean {
  return (
    setup.employees > 0 &&
    setup.departments > 0 &&
    setup.designations > 0 &&
    setup.workLocations > 0 &&
    setup.leaveTypes > 0 &&
    setup.shifts > 0
  )
}
