import { describe, expect, it } from 'vitest'
import { formatPlatformDate, formatPlatformDateTime } from './format'

describe('platform date formatting (PADM-013)', () => {
  it('formats dates as DD-MM-YYYY', () => {
    expect(formatPlatformDate('2026-11-01T00:00:00Z')).toBe('01-11-2026')
  })

  it('uses IST for the day boundary', () => {
    expect(formatPlatformDate('2026-12-31T20:00:00Z')).toBe('01-01-2027')
  })

  it('formats timestamps with time and IST label', () => {
    expect(formatPlatformDateTime('2026-12-01T04:30:00Z')).toBe('01-12-2026 10:00 IST')
  })

  it('returns a dash for missing or invalid values', () => {
    expect(formatPlatformDate(null)).toBe('—')
    expect(formatPlatformDateTime('not-a-date')).toBe('—')
  })
})
