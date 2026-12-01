import { expect, test, type Page } from '@playwright/test'

/**
 * The user journeys of the brief, in a real browser against the real stack. Every run uses fresh
 * accounts, waits only on what the user would see (no sleeps) and never retries.
 */

const PASSWORD = 'harbour-lantern-7319'
const uniqueEmail = (label: string) => `e2e-${label}-${Date.now()}-${Math.random().toString(36).slice(2, 7)}@example.com`

async function register(page: Page, email: string, password = PASSWORD) {
  await page.goto('/register')
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(password)
  await page.getByRole('button', { name: 'Create account' }).click()
}

async function recordTransaction(page: Page, values: { incoming?: boolean; amount: string; description: string; iban: string }) {
  await page.getByRole('button', { name: 'New transaction' }).click()
  const dialog = page.getByRole('dialog', { name: 'New transaction' })
  if (values.incoming) await dialog.getByText('Incoming', { exact: true }).click()
  await dialog.getByLabel('Amount').fill(values.amount)
  await dialog.getByLabel('Description').fill(values.description)
  await dialog.getByLabel('Counterparty IBAN').fill(values.iban)
  await dialog.getByRole('button', { name: 'Record transaction' }).click()
  await expect(dialog).toBeHidden()
}

/** The visible table on desktop, the card list on phones: both list the same rows. */
const rowsText = (page: Page) => page.locator('main').getByText(/Monthly rent|Salary|Coffee/).filter({ visible: true })

test('a new user registers: a common password is refused inline, a good one gets in', async ({ page }) => {
  const email = uniqueEmail('register')
  await register(page, email, 'qwerty123456')
  await expect(page.getByText('is too common, choose another one')).toBeVisible()
  await expect(page).toHaveURL(/\/register/)

  await page.getByLabel('Password', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByRole('heading', { name: 'Transactions' })).toBeVisible()
  await expect(page.getByText('No transactions yet.')).toBeVisible()
})

test('records transactions that appear without a reload, then sorts, filters and pages', async ({ page }) => {
  await register(page, uniqueEmail('ledger'))
  await expect(page.getByRole('heading', { name: 'Transactions' })).toBeVisible()
  const navigations: string[] = []
  page.on('framenavigated', (frame) => frame === page.mainFrame() && navigations.push(frame.url()))

  // Client-side validation mirrors the backend before anything is sent.
  await page.getByRole('button', { name: 'New transaction' }).click()
  const dialog = page.getByRole('dialog', { name: 'New transaction' })
  await dialog.getByLabel('Amount').fill('10.555')
  await dialog.getByLabel('Counterparty IBAN').fill('DE88370400440532013000')
  await dialog.getByRole('button', { name: 'Record transaction' }).click()
  await expect(dialog.getByText('must have at most 2 decimal places')).toBeVisible()
  await expect(dialog.getByText('must be a valid IBAN')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(dialog).toBeHidden()

  await recordTransaction(page, { amount: '1250', description: 'Monthly rent', iban: 'DE89 3704 0044 0532 0130 00' })
  await recordTransaction(page, { incoming: true, amount: '3480.00', description: 'Salary', iban: 'GB82WEST12345698765432' })
  await recordTransaction(page, { amount: '3,20', description: 'Coffee', iban: 'NL91ABNA0417164300' })

  await expect(page.getByText('3 transactions in total')).toBeVisible()
  await expect(page.getByText('+3,480.00').filter({ visible: true })).toBeVisible()
  await expect(page.getByText('−1,250.00').filter({ visible: true })).toBeVisible()
  expect(navigations.filter((url) => !url.includes('/register'))).toHaveLength(0) // no full page load

  // Newest first by default; sorting by amount is done by the server and kept in the URL.
  await expect(rowsText(page).first()).toHaveText('Coffee')
  const amountSort = page.viewportSize()!.width >= 768
    ? page.getByRole('columnheader', { name: 'Amount' }).getByRole('button')
    : page.getByRole('group', { name: 'Sort by' }).getByRole('button', { name: /Amount/ })
  await amountSort.click()
  await expect(page).toHaveURL(/sort=amount%2Cdesc|sort=amount,desc/)
  await expect(rowsText(page).first()).toHaveText('Salary')

  // A date range in the past has nothing; clearing it brings the rows back.
  await page.getByLabel('From').fill('2020-01-01')
  await page.getByLabel('To').fill('2020-01-31')
  await page.getByRole('button', { name: 'Apply' }).click()
  await expect(page.getByText('No transactions between these dates.')).toBeVisible()
  await page.getByRole('button', { name: 'Clear dates' }).click()
  await expect(page.getByText('3 transactions in total')).toBeVisible()

  // Paging with one row per page is not offered (10 minimum), so check the controls state instead.
  await expect(page.getByText('1–3 of 3')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Next' })).toBeDisabled()

  // The state survives a reload because it lives in the URL and the session in the cookie.
  await page.reload()
  await expect(rowsText(page).first()).toHaveText('Salary')
})

test('changes the password, signs out, and guards private pages', async ({ page, context }) => {
  const email = uniqueEmail('account')
  await register(page, email)
  await expect(page.getByRole('heading', { name: 'Transactions' })).toBeVisible()

  // The session token is never readable by JavaScript.
  const session = (await context.cookies()).find((cookie) => cookie.name === '__Host-ledger_session')
  expect(session).toMatchObject({ httpOnly: true, secure: true, sameSite: 'Strict', path: '/' })
  expect(await page.evaluate(() => document.cookie)).not.toContain('ledger_session')

  await page.goto('/account')
  await page.getByLabel('Current password').fill('not-my-password-1')
  await page.getByLabel('New password', { exact: true }).fill('quiet-orchard-5512')
  await page.getByLabel('Confirm new password').fill('quiet-orchard-5512')
  await page.getByRole('button', { name: 'Change password' }).click()
  await expect(page.getByText('is incorrect')).toBeVisible()

  await page.getByLabel('Current password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Change password' }).click()
  await expect(page.getByText('Your password has been changed.')).toBeVisible()

  if (page.viewportSize()!.width < 640) await page.getByRole('button', { name: 'Open menu' }).click()
  await page.getByRole('button', { name: 'Sign out' }).click()
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible()

  await page.goto('/account')
  await expect(page).toHaveURL(/\/login\?redirect=(%2F|\/)account/)

  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByText('Invalid email or password')).toBeVisible()

  await page.getByLabel('Password', { exact: true }).fill('quiet-orchard-5512')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: 'Account' })).toBeVisible()
})

test('the layout never scrolls sideways', async ({ page }) => {
  await register(page, uniqueEmail('layout'))
  await expect(page.getByRole('heading', { name: 'Transactions' })).toBeVisible()
  await recordTransaction(page, { amount: '18.40', description: 'Coffee', iban: 'FR1420041010050500013M02606' })
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
  expect(overflow).toBeLessThanOrEqual(0)
})
