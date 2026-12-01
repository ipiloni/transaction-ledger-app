/**
 * Display formatting. Amounts arrive as exact decimal text (see api/client.ts) and are formatted
 * from their digits, never through floating-point math, so nothing is rounded.
 */

const LOCALE = 'en-GB'

/**
 * "1250.50" → "1,250.50". The backend already returns each amount with exactly its currency's
 * decimals (EUR 2, JPY 0), so only the thousands need grouping.
 */
export function formatAmount(amount: string): string {
  const [integer = '0', fraction] = amount.split('.')
  const grouped = integer.replace(/\B(?=(\d{3})+(?!\d))/g, ',')
  return fraction === undefined ? grouped : `${grouped}.${fraction}`
}

/** "50" or "50.5" EUR → "€50.00" / "€50.50": user input shown as money, padded to the currency's decimals. */
export function formatMoney(amount: string, currency: string, minorUnits = 2): string {
  const [integer = '0', fraction = ''] = amount.split('.')
  const digits = minorUnits === 0 ? integer : `${integer}.${fraction.padEnd(minorUnits, '0')}`
  return `${currency === 'EUR' ? '€' : `${currency} `}${formatAmount(digits)}`
}

/** IBANs are read and compared in groups of four. */
export const groupIban = (iban: string) => iban.replace(/(.{4})(?=.)/g, '$1 ')

const dateFormat = new Intl.DateTimeFormat(LOCALE, { day: 'numeric', month: 'short', year: 'numeric' })
const timeFormat = new Intl.DateTimeFormat(LOCALE, { hour: '2-digit', minute: '2-digit' })

export const formatDate = (iso: string) => dateFormat.format(new Date(iso))
export const formatTime = (iso: string) => timeFormat.format(new Date(iso))

/** Statement-style day label: "Today", "Yesterday", or the date. */
export function dayLabel(iso: string, now = new Date()): string {
  const day = startOfDay(new Date(iso))
  const today = startOfDay(now)
  const days = Math.round((today.getTime() - day.getTime()) / 86_400_000)
  if (days === 0) return 'Today'
  if (days === 1) return 'Yesterday'
  return formatDate(iso)
}

const startOfDay = (date: Date) => new Date(date.getFullYear(), date.getMonth(), date.getDate())

/** A local calendar day ("2026-01-31") as the instant its day starts or ends, for inclusive filters. */
export function dayStart(localDate: string): string {
  return new Date(`${localDate}T00:00:00`).toISOString()
}

export function dayEnd(localDate: string): string {
  return new Date(`${localDate}T23:59:59.999`).toISOString()
}
