import { describe, expect, it } from 'vitest'
import { dayEnd, dayLabel, dayStart, formatAmount, formatDate, groupIban } from './format'

describe('format', () => {
  it('groups thousands without touching the digits', () => {
    expect(formatAmount('1250.50')).toBe('1,250.50')
    expect(formatAmount('999999999999999.99')).toBe('999,999,999,999,999.99')
    expect(formatAmount('9800')).toBe('9,800')
    expect(formatAmount('0.0001')).toBe('0.0001')
  })

  it('groups IBANs by four', () => {
    expect(groupIban('DE89370400440532013000')).toBe('DE89 3704 0044 0532 0130 00')
  })

  it('labels days like a statement', () => {
    const now = new Date(2026, 11, 1, 12, 0)
    expect(dayLabel(new Date(2026, 11, 1, 8, 0).toISOString(), now)).toBe('Today')
    expect(dayLabel(new Date(2026, 10, 30, 23, 0).toISOString(), now)).toBe('Yesterday')
    expect(dayLabel(new Date(2026, 10, 28, 9, 0).toISOString(), now)).toBe(formatDate(new Date(2026, 10, 28, 9, 0).toISOString()))
  })

  it('turns a local day into an inclusive instant range', () => {
    expect(new Date(dayStart('2026-01-31')).getTime()).toBe(new Date(2026, 0, 31, 0, 0, 0, 0).getTime())
    expect(new Date(dayEnd('2026-01-31')).getTime()).toBe(new Date(2026, 0, 31, 23, 59, 59, 999).getTime())
  })
})
