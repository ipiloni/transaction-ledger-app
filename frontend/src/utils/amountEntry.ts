/**
 * Typing an amount the way banking apps do: digits fill the whole part (shown with thousands
 * separators), "." or "," moves to the decimals, Backspace walks back. The state is plain text, never
 * a float, and every limit (15 whole digits, the currency's decimals) is reported instead of silently
 * swallowing the key.
 */

/** The backend stores NUMERIC(19,4): at most 15 digits before the decimal point. */
export const MAX_WHOLE_DIGITS = 15

export interface AmountEntry {
  whole: string
  fraction: string
  /** The cursor is in the decimals (after "." or ","). */
  inFraction: boolean
}

/** Why the last key changed nothing; the UI explains it. */
export type Limit = 'whole' | 'fraction' | 'no-fraction' | null

export const EMPTY_ENTRY: AmountEntry = { whole: '', fraction: '', inFraction: false }

/** "1250.5" → its entry; anything that is not a plain decimal gives the empty entry. */
export function entryFromAmount(amount: string): AmountEntry {
  const match = /^(\d*)(?:[.,](\d*))?$/.exec(amount.trim())
  if (!match) return { ...EMPTY_ENTRY }
  const whole = (match[1] ?? '').replace(/^0+(?=\d)/, '')
  return { whole: whole === '0' ? '' : whole, fraction: match[2] ?? '', inFraction: match[2] !== undefined }
}

/** The amount sent to the API: "1250.5", "0.05", "" when nothing was typed. */
export function amountOf(entry: AmountEntry): string {
  if (entry.whole === '' && entry.fraction === '') return ''
  return (entry.whole || '0') + (entry.fraction ? `.${entry.fraction}` : '')
}

/** Applies one typed character; returns the new entry and the limit it ran into, if any. */
export function typeKey(entry: AmountEntry, key: string, decimals: number): { entry: AmountEntry; limit: Limit } {
  if (key === '.' || key === ',') {
    if (decimals === 0) return { entry, limit: 'no-fraction' }
    return { entry: { ...entry, inFraction: true }, limit: null }
  }
  if (!/^\d$/.test(key)) return { entry, limit: null }
  if (entry.inFraction) {
    if (entry.fraction.length >= decimals) return { entry, limit: 'fraction' }
    return { entry: { ...entry, fraction: entry.fraction + key }, limit: null }
  }
  if (entry.whole === '' && key === '0') return { entry, limit: null } // no leading zeros
  if (entry.whole.length >= MAX_WHOLE_DIGITS) return { entry, limit: 'whole' }
  return { entry: { ...entry, whole: entry.whole + key }, limit: null }
}

/** Types a whole string (a paste, or a test filling the field); stops reporting at the first limit. */
export function typeText(entry: AmountEntry, text: string, decimals: number): { entry: AmountEntry; limit: Limit } {
  let current = entry
  let limit: Limit = null
  for (const key of text) {
    const result = typeKey(current, key, decimals)
    current = result.entry
    limit ??= result.limit
  }
  return { entry: current, limit }
}

/** Backspace: the last decimal, then out of the decimals, then the last whole digit. */
export function backspace(entry: AmountEntry): AmountEntry {
  if (entry.inFraction) {
    if (entry.fraction) return { ...entry, fraction: entry.fraction.slice(0, -1) }
    return { ...entry, inFraction: false }
  }
  if (entry.fraction) return { ...entry, inFraction: true, fraction: entry.fraction.slice(0, -1) }
  return { ...entry, whole: entry.whole.slice(0, -1) }
}

/** Keeps the entry valid for another currency (fewer decimals drop the extra ones). */
export function fitDecimals(entry: AmountEntry, decimals: number): AmountEntry {
  return { ...entry, fraction: entry.fraction.slice(0, decimals), inFraction: entry.inFraction && decimals > 0 }
}

const GROUPING = new Intl.NumberFormat('en-GB')

/** "1250000" → "1,250,000", without ever turning the digits into a number. */
export function groupWhole(whole: string): string {
  const digits = whole || '0'
  const separator = GROUPING.formatToParts(1000).find((part) => part.type === 'group')?.value ?? ','
  return digits.replace(/\B(?=(\d{3})+(?!\d))/g, separator)
}
