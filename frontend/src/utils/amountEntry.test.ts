import { describe, expect, it } from 'vitest'
import { EMPTY_ENTRY, MAX_WHOLE_DIGITS, amountOf, backspace, entryFromAmount, fitDecimals, groupWhole, typeKey, typeText } from './amountEntry'

describe('typing an amount', () => {
  it('fills the whole part, groups it by thousands and moves to the decimals on "." or ","', () => {
    let { entry } = typeText(EMPTY_ENTRY, '1250000', 2)
    expect(groupWhole(entry.whole)).toBe('1,250,000')
    expect(entry.inFraction).toBe(false)
    entry = typeKey(entry, ',', 2).entry
    expect(entry.inFraction).toBe(true)
    entry = typeText(entry, '5', 2).entry
    expect(amountOf(entry)).toBe('1250000.5')
  })

  it('reports each limit instead of ignoring the key silently', () => {
    const full = typeText(EMPTY_ENTRY, '9'.repeat(MAX_WHOLE_DIGITS), 2).entry
    expect(typeKey(full, '9', 2)).toEqual({ entry: full, limit: 'whole' })
    expect(typeText(EMPTY_ENTRY, '10.555', 2)).toMatchObject({ entry: { whole: '10', fraction: '55' }, limit: 'fraction' })
    expect(typeKey(EMPTY_ENTRY, '.', 0).limit).toBe('no-fraction')
    expect(typeText(EMPTY_ENTRY, '1.234', 3).limit).toBeNull()
  })

  it('skips leading zeros and anything that is not a digit or a separator', () => {
    expect(amountOf(typeText(EMPTY_ENTRY, '007a-5', 2).entry)).toBe('75')
    expect(amountOf(typeText(EMPTY_ENTRY, '0.05', 2).entry)).toBe('0.05')
    expect(amountOf(EMPTY_ENTRY)).toBe('')
    expect(groupWhole('')).toBe('0')
  })

  it('walks back with Backspace: decimals, then out of them, then the whole part', () => {
    let entry = entryFromAmount('12.3')
    expect(entry).toEqual({ whole: '12', fraction: '3', inFraction: true })
    entry = backspace(entry)
    expect(entry).toEqual({ whole: '12', fraction: '', inFraction: true })
    entry = backspace(entry)
    expect(entry.inFraction).toBe(false)
    expect(backspace(entry).whole).toBe('1')
    expect(backspace({ whole: '4', fraction: '50', inFraction: false })).toEqual({ whole: '4', fraction: '5', inFraction: true })
  })

  it('reads back a stored amount and fits another currency', () => {
    expect(entryFromAmount('1250')).toEqual({ whole: '1250', fraction: '', inFraction: false })
    expect(entryFromAmount('0')).toEqual({ whole: '', fraction: '', inFraction: false })
    expect(entryFromAmount('abc')).toEqual(EMPTY_ENTRY)
    expect(fitDecimals({ whole: '5', fraction: '25', inFraction: true }, 0)).toEqual({ whole: '5', fraction: '', inFraction: false })
  })
})
