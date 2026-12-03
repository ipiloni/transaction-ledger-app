import { readFileSync } from 'node:fs'
import { expect, test, type Page } from '@playwright/test'

/**
 * The user journeys of the brief, in a real browser against the real stack. Every run uses fresh
 * accounts, waits only on what the user would see (no sleeps) and never retries.
 */

const PASSWORD = 'harbour-lantern-7319'
const DEMO = { email: 'alex.doe@example.com', password: 'Ledger-Demo-2026' }
const uniqueEmail = (label: string) => `e2e-${label}-${Date.now()}-${Math.random().toString(36).slice(2, 7)}@example.com`

async function register(page: Page, email: string, password = PASSWORD, fullName = 'Ana Torres') {
  await page.goto('/register')
  await page.getByLabel('Full name').fill(fullName)
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(password)
  await page.getByRole('button', { name: 'Create account' }).click()
}

async function signIn(page: Page, email: string, password: string) {
  await page.goto('/login')
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()
}

const isPhone = (page: Page) => page.viewportSize()!.width < 1024

/** The top bar's button on desktop, the round button of the bottom bar on phones and tablets. */
async function openNewTransaction(page: Page) {
  await page.getByRole('button', { name: 'New transaction' }).filter({ visible: true }).first().click()
  return page.getByRole('dialog', { name: 'New transaction' })
}

interface Entry {
  iban: string
  amount: string
  description: string
  received?: boolean
  currency?: string
  saveAs?: string
}

async function record(page: Page, entry: Entry) {
  const dialog = await openNewTransaction(page)
  await dialog.getByLabel('Name or IBAN').fill(entry.iban)
  if (entry.saveAs) {
    await dialog.getByLabel('Save to my recipients').check()
    await dialog.getByLabel('Recipient name').fill(entry.saveAs)
  }
  await dialog.getByRole('button', { name: 'Continue' }).click()
  if (entry.received) await dialog.getByText('I received', { exact: true }).click()
  if (entry.currency) await dialog.getByLabel('Currency').selectOption(entry.currency)
  await dialog.getByLabel('Amount', { exact: true }).fill(entry.amount)
  await dialog.getByRole('button', { name: 'Continue' }).click()
  await dialog.getByLabel('Description').fill(entry.description)
  await dialog.getByRole('button', { name: 'Record transaction' }).click()
  await expect(dialog.getByText('Transaction recorded')).toBeVisible()
  await dialog.getByRole('button', { name: 'Done' }).click()
  await expect(dialog).toBeHidden()
}

/** Desktop shows the table, phones the card list: both list the same rows. */
const rowsText = (page: Page) => page.locator('main').getByText(/^(Flat rent|Salary|Train ticket)/).filter({ visible: true })

test('a new user registers: a common password is refused inline, a good one gets in', async ({ page }) => {
  await register(page, uniqueEmail('register'), 'qwerty123456')
  await expect(page.getByText('is too common, choose another one')).toBeVisible()
  await expect(page).toHaveURL(/\/register/)

  await page.getByLabel('Password', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByRole('heading', { name: 'Hi, Ana' })).toBeVisible()
  await expect(page.getByText('No transactions yet.').filter({ visible: true })).toBeVisible()
})

test('records transactions that appear without a reload, then sorts, filters and pages', async ({ page }) => {
  await register(page, uniqueEmail('ledger'))
  await expect(page.getByRole('heading', { name: 'Hi, Ana' })).toBeVisible()
  await page.goto('/activity')
  // A marker on window survives client-side updates but not a page load.
  await page.evaluate(() => Object.assign(window, { e2eMarker: true }))

  // Client-side validation mirrors the backend before anything is sent.
  const dialog = await openNewTransaction(page)
  await dialog.getByLabel('Name or IBAN').fill('DE88370400440532013000')
  await expect(dialog.getByText('the format or the check digits are not valid')).toBeVisible()
  await dialog.getByLabel('Name or IBAN').fill('DE89 3704 0044 0532 0130 00')
  await dialog.getByRole('button', { name: 'Continue' }).click()
  // The amount step replaces the counterparty step only after its exit animation; clicking "Continue"
  // before that would hit the leaving step's button.
  await expect(dialog.getByLabel('Amount', { exact: true })).toBeVisible()
  await dialog.getByRole('button', { name: 'Continue' }).click()
  await expect(dialog.getByText('Amount is required')).toBeVisible()
  // A third decimal is not typed, and the field says why.
  await dialog.getByLabel('Amount', { exact: true }).pressSequentially('1234.555')
  await expect(dialog.getByLabel('Amount', { exact: true })).toHaveValue('1,234.55')
  await expect(dialog.getByText('EUR allows 2 decimal places')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(dialog).toBeHidden()

  await record(page, { iban: 'GB82 WEST 1234 5698 7654 32', amount: '1250', description: 'Flat rent', saveAs: 'Northside Lettings' })
  await record(page, { iban: 'DE89370400440532013000', amount: '3480.00', description: 'Salary', received: true })
  await record(page, { iban: 'NL91ABNA0417164300', amount: '9800', currency: 'JPY', description: 'Train ticket' })

  await expect(page.getByText('3 transactions in total')).toBeVisible()
  await expect(page.getByText('+3,480.00').filter({ visible: true })).toBeVisible()
  await expect(page.getByText('−1,250.00').filter({ visible: true })).toBeVisible()
  await expect(page.getByText('Sent to Northside Lettings').filter({ visible: true })).toBeVisible()
  expect(await page.evaluate(() => 'e2eMarker' in window)).toBe(true) // no full page load

  // Newest first by default. Amount sorts ascending, then descending, then back to normal; the server
  // sorts and the URL keeps it.
  await expect(rowsText(page).first()).toHaveText('Train ticket')
  const amountSort = page.viewportSize()!.width >= 768
    ? page.getByRole('columnheader', { name: 'Amount' }).getByRole('button')
    : page.getByRole('group', { name: 'Sort by' }).getByRole('button', { name: /Amount/ })
  await amountSort.click()
  await expect(page).toHaveURL(/sort=amount%2Casc|sort=amount,asc/)
  // Per currency (EUR, then JPY), by what each did to the balance: −1,250 < +3,480; JPY is not compared to EUR.
  await expect(rowsText(page)).toHaveText(['Flat rent', 'Salary', 'Train ticket'])
  await amountSort.click()
  await expect(page).toHaveURL(/sort=amount%2Cdesc|sort=amount,desc/)
  await expect(rowsText(page)).toHaveText(['Salary', 'Flat rent', 'Train ticket'])

  // Only what was received, then everything again.
  await page.locator('fieldset label', { hasText: /^Received$/ }).click()
  await expect(page).toHaveURL(/type=received/)
  await expect(page.getByText('1 received transaction in total')).toBeVisible()
  await expect(rowsText(page)).toHaveText(['Salary'])
  await page.locator('fieldset label', { hasText: /^All$/ }).click()
  await expect(page.getByText('3 transactions in total')).toBeVisible()

  // A range next month has nothing yet; clearing it brings the rows back. Picked in the calendar.
  const now = new Date()
  const next = `${now.getMonth() === 11 ? now.getFullYear() + 1 : now.getFullYear()}-${String(((now.getMonth() + 1) % 12) + 1).padStart(2, '0')}`
  for (const [label, day] of [['From', '01'], ['To', '02']] as const) {
    await page.getByRole('button', { name: new RegExp(`^${label}`) }).click()
    const calendar = page.getByRole('dialog', { name: `Choose the ${label.toLowerCase()} date` })
    if (label === 'From') await calendar.getByRole('button', { name: 'Next month' }).click()
    await calendar.locator(`[data-date="${next}-${day}"]`).click()
    await expect(calendar).toBeHidden()
  }
  await page.getByRole('button', { name: 'Apply' }).click()
  await expect(page.getByText('No transactions match these filters.')).toBeVisible()
  await page.getByRole('button', { name: 'Clear dates' }).click()
  await expect(page.getByText('3 transactions in total')).toBeVisible()

  await expect(page.getByText('1–3 of 3')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Next' })).toBeDisabled()

  // The state survives a reload because it lives in the URL and the session in the cookie.
  await page.reload()
  await expect(rowsText(page)).toHaveText(['Salary', 'Flat rent', 'Train ticket'])

  // The saved recipient is ready for the next transaction, from Recipients or from Home.
  await page.goto('/recipients')
  await expect(page.getByText('Northside Lettings').filter({ visible: true })).toBeVisible()
  await page.getByRole('button', { name: 'Record' }).filter({ visible: true }).first().click()
  await expect(page.getByRole('dialog', { name: 'New transaction' }).getByText('Step 2 of 3')).toBeVisible()
})

test('changes the password, signs out, and guards private pages', async ({ page, context }) => {
  const email = uniqueEmail('account')
  await register(page, email)
  await expect(page.getByRole('heading', { name: 'Hi, Ana' })).toBeVisible()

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

  if (isPhone(page)) {
    await page.getByRole('button', { name: 'Sign out' }).filter({ visible: true }).click()
  } else {
    await page.getByRole('button', { name: 'Account menu' }).click()
    await page.locator('#account-menu').getByRole('button', { name: 'Sign out' }).click()
  }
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

test('the demo account is ready with recipients and a history', async ({ page }) => {
  await signIn(page, DEMO.email, DEMO.password)
  await expect(page.getByRole('heading', { name: 'Hi, Alex' })).toBeVisible()
  await expect(page.getByText('Received from Acme Studio').filter({ visible: true }).first()).toBeVisible()
  // About six months of history: the totals card has money in and out to show.
  const flow = page.getByRole('region', { name: 'Money in and out' })
  await expect(flow.getByText('EUR', { exact: true })).toBeVisible()
  await expect(flow.getByText(/^\+[\d,]+\.\d{2}$/)).toBeVisible()
  await page.goto('/activity')
  await expect(page.getByText(/^5\d transactions in total$/)).toBeVisible()
  await page.goto('/recipients')
  await expect(page.getByText('Pulse Gym').filter({ visible: true })).toBeVisible()
})

test('no screen scrolls sideways, and phones get the bottom bar', async ({ page }) => {
  await register(page, uniqueEmail('layout'))
  await expect(page.getByRole('heading', { name: 'Hi, Ana' })).toBeVisible()
  await record(page, { iban: 'FR1420041010050500013M02606', amount: '18.40', description: 'Coffee beans', saveAs: 'Café Lumière' })
  for (const path of ['/', '/activity', '/recipients', '/account']) {
    await page.goto(path)
    await expect(page.locator('main h1')).toBeVisible()
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
    expect(overflow, path).toBeLessThanOrEqual(0)
  }
  const bottomBar = page.getByRole('navigation', { name: 'Main' }).filter({ has: page.getByRole('button', { name: 'New transaction' }) })
  if (isPhone(page)) await expect(bottomBar).toBeVisible()
  else await expect(bottomBar).toBeHidden()
})

test('no table cuts off a column, from tablet to desktop widths', async ({ page }) => {
  test.skip(isPhone(page), 'the widths are set by the test; one project is enough')
  await signIn(page, DEMO.email, DEMO.password)
  await expect(page.getByRole('heading', { name: 'Hi, Alex' })).toBeVisible()
  for (const width of [768, 820, 900, 1024, 1100, 1280]) {
    await page.setViewportSize({ width, height: 900 })
    for (const path of ['/', '/activity', '/activity?sort=amount,desc', '/recipients']) {
      await page.goto(path)
      await expect(page.locator('main tbody tr').first()).toBeVisible()
      // Playwright hides scrollbars; 17px of padding takes the room a desktop browser's scrollbar takes.
      const cut = await page.evaluate(() => {
        document.documentElement.style.paddingRight = '17px'
        const table = document.querySelector('main table')!.parentElement!.getBoundingClientRect()
        return [...document.querySelectorAll('main table :is(th, td) *')]
          .filter((cell) => cell.getBoundingClientRect().right > table.right + 0.5)
          .map((cell) => cell.textContent!.trim())
      })
      expect(cut, `${path} at ${width}px`).toEqual([])
    }
  }
})

test('exports what the filters select as a CSV that spreadsheets read safely', async ({ page }) => {
  await register(page, uniqueEmail('export'))
  await expect(page.getByRole('heading', { name: 'Hi, Ana' })).toBeVisible()
  await record(page, { iban: 'DE89370400440532013000', amount: '3480.00', description: 'Salary, March', received: true })
  await record(page, { iban: 'GB82 WEST 1234 5698 7654 32', amount: '1250', description: '=SUM(1,2)' })
  await page.goto('/activity')
  await expect(page.getByText('2 transactions in total')).toBeVisible()

  async function exportCsv() {
    const [download] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: /Export CSV/ }).click()])
    const text = readFileSync(await download.path(), 'utf8')
    return { name: download.suggestedFilename(), lines: text.split('\r\n') }
  }

  const all = await exportCsv()
  expect(all.name).toMatch(/^ledger-transactions-all-as-of-\d{4}-\d{2}-\d{2}\.csv$/)
  expect(all.lines[0]).toBe('\uFEFFdate,direction,amount,signed_amount,currency,description,counterparty_iban,counterparty_name,id')
  expect(all.lines).toHaveLength(4) // header, two rows, and the final CRLF
  expect(all.lines[1]).toContain(",DEBIT,1250.00,-1250.00,EUR,\"'=SUM(1,2)\",GB82WEST12345698765432,,") // a formula stays text
  expect(all.lines[2]).toContain(',CREDIT,3480.00,3480.00,EUR,"Salary, March",DE89370400440532013000,,')
  await expect(page.getByText(/^Exported 2 transactions to ledger-transactions-all-as-of-/)).toBeVisible()

  await page.locator('fieldset label', { hasText: /^Received$/ }).click()
  await expect(page.getByText('1 received transaction in total')).toBeVisible()
  const received = await exportCsv()
  expect(received.name).toMatch(/-received\.csv$/)
  expect(received.lines.slice(1, -1)).toHaveLength(1)
  expect(received.lines[1]).toContain(',CREDIT,')
})
