import { describe, expect, it } from 'vitest'
import {
  amount,
  dateRange,
  description,
  email,
  filterAmountInput,
  filterIbanInput,
  fullName,
  hasValidChecksum,
  iban,
  newPassword,
  normalizeAmount,
  normalizeIban,
  normalizeText,
  passwordChecks,
  recipientName,
  required,
} from './rules'

describe('email', () => {
  it.each(['jane@example.com', '  Jane.Doe@Example.COM ', 'first.last+tag@sub.example.co.uk'])('accepts %s', (value) => {
    expect(email(value)).toBeNull()
  })
  it.each(['plain', 'a@b', '@example.com', 'jane@', 'jane doe@example.com', 'jane@example..com'])('rejects %s', (value) => {
    expect(email(value)).toBe('must be a valid email address')
  })
  it('requires a value', () => expect(email('  ')).toBe('is required'))
})

describe('new password', () => {
  it('enforces 12 to 72 characters', () => {
    expect(newPassword()('short')).toMatch(/between 12 and 72/)
    expect(newPassword()('a'.repeat(12))).toBeNull()
    expect(newPassword()('a'.repeat(73))).toMatch(/between 12 and 72/)
  })
  it('counts UTF-8 bytes like BCrypt does', () => {
    expect(newPassword()('€'.repeat(30))).toBe('must be at most 72 bytes in UTF-8')
  })
  it('rejects control characters and the email name', () => {
    expect(newPassword()('has\ncontrol-chars')).toBe('contains unsupported characters')
    expect(newPassword('maria.lopez@example.com')('my-MARIA.LOPEZ-key')).toBe('must not contain your email address')
    expect(newPassword('jo@example.com')('jo-is-too-short-to-matter')).toBeNull()
  })
  it('normalizes with NFKC before counting', () => {
    expect(passwordChecks('ｐａｓｓｗｏｒｄ-12345').length).toBe(true)
  })
  it('requires a value', () => expect(newPassword()('')).toBe('is required'))
})

describe('amount', () => {
  const eur = amount(2)
  it.each(['1', '1250.50', '10.500', '0.01', '999999999999999.99', '1250,50'])('accepts %s EUR', (value) => {
    expect(eur(value)).toBeNull()
  })
  it.each([
    ['0', 'must be greater than 0'],
    ['0.00', 'must be greater than 0'],
    ['-5', 'must be a number such as 1250.50'],
    ['1e3', 'must be a number such as 1250.50'],
    ['abc', 'must be a number such as 1250.50'],
    ['1.234', 'must have at most 2 decimal places'],
    ['1234567890123456', 'is too large'],
    ['', 'is required'],
  ])('rejects %s', (value, message) => {
    expect(eur(value)).toBe(message)
  })
  it('follows the currency minor units', () => {
    expect(amount(0)('100.5')).toBe('must be a whole number for this currency')
    expect(amount(3)('1.234')).toBeNull()
    expect(amount(undefined)('1.23456')).toBe('must have at most 4 decimal places')
  })
  it('normalizes a decimal comma', () => {
    expect(normalizeAmount(' 1250,50 ')).toBe('1250.50')
    expect(normalizeAmount('1.250,50')).toBe('1.250,50')
  })
})

describe('description', () => {
  it('accepts unicode, punctuation and symbols', () => {
    expect(description('Café ☕ – 東京, 50% off!')).toBeNull()
  })
  it('rejects blank, too long and control characters', () => {
    expect(description('   ')).toBe('is required')
    expect(description('a'.repeat(256))).toBe('must be at most 255 characters')
    expect(description('a'.repeat(255))).toBeNull()
    expect(description('tab\there')).toBe('contains unsupported characters')
  })
  it('counts the NFC form, like the server', () => {
    expect(description('é'.repeat(255))).toBeNull()
    expect(normalizeText('  Café ')).toBe('Café')
  })
})

describe('iban', () => {
  it.each(['DE89370400440532013000', 'de89 3704 0044 0532 0130 00', 'GB82WEST12345698765432'])('accepts %s', (value) => {
    expect(iban(value)).toBeNull()
  })
  it.each(['DE88370400440532013000', '89370400440532013000', 'DE8937040044', 'DE8937040044053201300!'])('rejects %s', (value) => {
    expect(iban(value)).toBe('must be a valid IBAN')
  })
  it('normalizes spaces and case', () => {
    expect(normalizeIban(' gb82 west 1234\t5698 ')).toBe('GB82WEST12345698')
    expect(hasValidChecksum('GB82WEST12345698765432')).toBe(true)
  })
  it('requires a value', () => expect(iban('')).toBe('is required'))
})

describe('other rules', () => {
  it('required', () => {
    expect(required()(' ')).toBe('is required')
    expect(required('pick one')('')).toBe('pick one')
    expect(required()('x')).toBeNull()
  })
  it('date range is inclusive and optional', () => {
    expect(dateRange('2026-02-01', '2026-01-01')).toMatch(/must not be after/)
    expect(dateRange('2026-01-01', '2026-01-01')).toBeNull()
    expect(dateRange('', '2026-01-01')).toBeNull()
  })
})

describe('input filters', () => {
  it('lets only letters, digits and spaces into an IBAN, up to 42 characters', () => {
    expect(filterIbanInput('de89 3704-0044.0532/0130 00')).toBe('de89 3704004405320130 00')
    expect(filterIbanInput('<script>')).toBe('script')
    expect(filterIbanInput('A'.repeat(60))).toHaveLength(42)
  })

  it('lets only digits and one decimal separator into an amount', () => {
    expect(filterAmountInput('1,250.50')).toBe('1,25050')
    expect(filterAmountInput('12.5.6')).toBe('12.56')
    expect(filterAmountInput('-1e3 EUR')).toBe('13')
    expect(filterAmountInput('9'.repeat(30))).toHaveLength(20)
    expect(filterAmountInput('')).toBe('')
  })
})

describe('names', () => {
  it('checks the holder name like the backend', () => {
    expect(fullName('Jane Doe')).toBeNull()
    expect(fullName("María José O'Neil-Peña")).toBeNull()
    expect(fullName('')).toBe('is required')
    expect(fullName('J')).toMatch(/between 2 and 100/)
    expect(fullName('Jane1')).toMatch(/only letters/)
  })

  it('checks a recipient name as free text up to 100 characters', () => {
    expect(recipientName('Acme Studio & Co.')).toBeNull()
    expect(recipientName('  ')).toBe('is required')
    expect(recipientName('a'.repeat(101))).toMatch(/at most 100/)
    expect(recipientName('Line' + String.fromCharCode(10) + 'break')).toMatch(/unsupported/)
  })
})
