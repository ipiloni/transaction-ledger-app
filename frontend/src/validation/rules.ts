/**
 * Client-side validation that mirrors the backend rules (same limits, same wording), so most mistakes
 * are caught before a round trip. The backend stays the authority: whatever it still rejects (an
 * already registered email, a common password, an IBAN country length) comes back as a field error.
 * Each rule returns an error message, or null when the value is valid.
 */

export type Rule = (value: string) => string | null

const EMAIL = /^[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,63}$/
const FREE_TEXT = /^[\p{L}\p{M}\p{N}\p{P}\p{S}\p{Zs}]*$/u
const CONTROL_CHARS = /\p{Cc}/u
const IBAN_FORMAT = /^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$/
const DECIMAL = /^\d+(\.\d+)?$/
const PERSON_NAME = /^\p{L}[\p{L}\p{M}\p{Zs}'.-]*$/u

export const NAME_MAX = 100
export const PASSWORD_MIN = 12
export const PASSWORD_MAX = 72
export const DESCRIPTION_MAX = 255
const MAX_INTEGER_DIGITS = 15

// ---- Normalization (the same the backend applies before validating) --------------------------

export const normalizeEmail = (value: string) => value.trim().toLowerCase()
export const normalizePassword = (value: string) => value.normalize('NFKC')
export const normalizeText = (value: string) => value.normalize('NFC').trim()
export const normalizeIban = (value: string) => value.replace(/\s+/g, '').toUpperCase()
/** Accepts "1250,50" as well as "1250.50", as people type both. */
export const normalizeAmount = (value: string) => {
  const trimmed = value.trim()
  return trimmed.includes(',') && !trimmed.includes('.') ? trimmed.replace(',', '.') : trimmed
}

// ---- Input limits and filters ------------------------------------------------------------------
// A first, simple layer: keystrokes that can never be valid are dropped as they are typed, and
// text fields cannot grow past their limit, so junk never reaches a request. The rules below and
// the backend still check everything.

export const EMAIL_MAX = 254
/** 34 characters plus the spaces people type between groups of four. */
export const IBAN_INPUT_MAX = 42
const AMOUNT_INPUT_MAX = 20

/** Letters, digits and spaces only. */
export const filterIbanInput = (value: string) => value.replace(/[^A-Za-z0-9 ]/g, '').slice(0, IBAN_INPUT_MAX)

/** Digits and a single decimal separator (dot or comma). */
export function filterAmountInput(value: string): string {
  const kept = value.replace(/[^\d.,]/g, '')
  const separator = kept.search(/[.,]/)
  const single = separator === -1 ? kept : kept.slice(0, separator + 1) + kept.slice(separator + 1).replace(/[.,]/g, '')
  return single.slice(0, AMOUNT_INPUT_MAX)
}

// ---- Rules -------------------------------------------------------------------------------------

export const required =
  (message = 'is required'): Rule =>
  (value) =>
    value.trim() === '' ? message : null

export const email: Rule = (value) => {
  const normalized = normalizeEmail(value)
  if (normalized === '') return 'is required'
  return normalized.length <= 254 && EMAIL.test(normalized) ? null : 'must be a valid email address'
}

/** The checks shown live as a checklist while a new password is typed. */
export function passwordChecks(value: string, emailAddress = '') {
  const password = normalizePassword(value)
  const emailName = normalizeEmail(emailAddress).split('@')[0] ?? ''
  return {
    length: password.length >= PASSWORD_MIN && password.length <= PASSWORD_MAX,
    bytes: new TextEncoder().encode(password).length <= PASSWORD_MAX,
    noControlChars: !CONTROL_CHARS.test(password),
    notEmail: emailName.length < 4 || !password.toLowerCase().includes(emailName),
  }
}

export const newPassword =
  (emailAddress = ''): Rule =>
  (value) => {
    if (value === '') return 'is required'
    const checks = passwordChecks(value, emailAddress)
    if (!checks.length) return `must be between ${PASSWORD_MIN} and ${PASSWORD_MAX} characters`
    if (!checks.bytes) return `must be at most ${PASSWORD_MAX} bytes in UTF-8`
    if (!checks.noControlChars) return 'contains unsupported characters'
    if (!checks.notEmail) return 'must not contain your email address'
    return null
  }

export const amount =
  (minorUnits: number | undefined): Rule =>
  (value) => {
    const normalized = normalizeAmount(value)
    if (normalized === '') return 'is required'
    if (!DECIMAL.test(normalized)) return 'must be a number such as 1250.50'
    const [integer = '', fraction = ''] = normalized.split('.')
    const decimals = fraction.replace(/0+$/, '').length
    if (/^0*$/.test(integer) && /^0*$/.test(fraction)) return 'must be greater than 0'
    if (integer.replace(/^0+/, '').length > MAX_INTEGER_DIGITS) return 'is too large'
    if (minorUnits !== undefined && decimals > minorUnits) {
      return minorUnits === 0 ? 'must be a whole number for this currency' : `must have at most ${minorUnits} decimal places`
    }
    return decimals > 4 ? 'must have at most 4 decimal places' : null
  }

export const description: Rule = (value) => {
  const text = normalizeText(value)
  if (text === '') return 'is required'
  if (text.length > DESCRIPTION_MAX) return `must be at most ${DESCRIPTION_MAX} characters`
  return FREE_TEXT.test(text) ? null : 'contains unsupported characters'
}

/** Format plus ISO 7064 mod-97 checksum. A valid IBAN does not prove the account exists. */
export const iban: Rule = (value) => {
  const normalized = normalizeIban(value)
  if (normalized === '') return 'is required'
  return IBAN_FORMAT.test(normalized) && hasValidChecksum(normalized) ? null : 'must be a valid IBAN'
}

export function hasValidChecksum(normalizedIban: string): boolean {
  const rearranged = normalizedIban.slice(4) + normalizedIban.slice(0, 4)
  let remainder = 0
  for (const char of rearranged) {
    const digit = parseInt(char, 36)
    remainder = digit > 9 ? (remainder * 100 + digit) % 97 : (remainder * 10 + digit) % 97
  }
  return remainder === 1
}

/** Both dates are optional; when both are set, `from` must not be after `to` (both inclusive). */
export const dateRange = (from: string, to: string): string | null =>
  from && to && from > to ? "'From' must not be after 'To'" : null

/** Account holder's name, as the backend checks it at registration. */
export const fullName: Rule = (value) => {
  const text = normalizeText(value)
  if (text === '') return 'is required'
  if (text.length < 2 || text.length > NAME_MAX) return `must be between 2 and ${NAME_MAX} characters`
  return PERSON_NAME.test(text) ? null : 'must contain only letters, spaces, apostrophes, dots and hyphens'
}

/** A saved recipient's display name (free text, like a description, but shorter). */
export const recipientName: Rule = (value) => {
  const text = normalizeText(value)
  if (text === '') return 'is required'
  if (text.length > NAME_MAX) return `must be at most ${NAME_MAX} characters`
  return FREE_TEXT.test(text) ? null : 'contains unsupported characters'
}
