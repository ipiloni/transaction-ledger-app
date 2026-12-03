/**
 * Screen-level tests: the real router, stores and components, with only the network mocked.
 * Each test follows one thing a user does. Dialogs are teleported to <body>, so they are read from
 * `document` rather than from the mounted wrapper.
 */
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '@/App.vue'
import { ApiError } from '@/api/client'
import { authApi, currenciesApi, recipientsApi, transactionsApi, usersApi } from '@/api/endpoints'
import type { Page, Recipient, Transaction, User } from '@/api/types'
import { resetCurrencies } from '@/composables/useCurrencies'
import { resetRecipients } from '@/composables/useRecipients'
import { createAppRouter } from '@/router'
import * as download from '@/utils/download'

const jane: User = {
  id: 'u1',
  fullName: 'Jane Doe',
  email: 'jane@example.com',
  createdAt: '2026-11-03T10:00:00Z',
}
const salary: Transaction = {
  id: 't0',
  direction: 'CREDIT',
  amount: '2850.00',
  currency: 'EUR',
  description: 'Salary, November',
  counterpartyIban: 'DE89370400440532013000',
  counterpartyName: 'Acme Studio',
  createdAt: new Date().toISOString(),
}
const rent: Transaction = {
  ...salary,
  id: 't1',
  direction: 'DEBIT',
  amount: '450.00',
  description: 'Flat rent',
  counterpartyIban: 'GB82WEST12345698765432',
  counterpartyName: 'Northside Lettings',
}
const landlord: Recipient = { id: 'r1', name: 'Northside Lettings', iban: 'GB82WEST12345698765432', createdAt: '2026-11-04T10:00:00Z' }
const NEW_IBAN = 'ES9121000418450200051332'

function page(content: Transaction[], totalElements = content.length): Page<Transaction> {
  return { content, page: 0, size: 20, totalElements, totalPages: Math.ceil(totalElements / 20), first: true, last: true }
}

let wrapper: VueWrapper | undefined

async function openApp(path: string, { realTransitions = false } = {}) {
  const pinia = createPinia()
  setActivePinia(pinia)
  const router = createAppRouter()
  await router.push(path)
  const stubs: Record<string, boolean> = realTransitions ? { transition: false } : {}
  wrapper = mount(App, { global: { plugins: [pinia, router], stubs }, attachTo: document.body })
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function buttons(root: ParentNode = document): HTMLButtonElement[] {
  return Array.from(root.querySelectorAll('button'))
}

function button(name: string, root: ParentNode = document): HTMLButtonElement {
  const text = (candidate: HTMLButtonElement) => candidate.textContent?.replace(/\s+/g, ' ').trim()
  const found =
    buttons(root).find((candidate) => text(candidate) === name || candidate.getAttribute('aria-label') === name) ??
    buttons(root).find((candidate) => text(candidate)?.includes(name))
  if (!found) throw new Error(`No button "${name}"`)
  return found
}

async function click(name: string, root: ParentNode = document) {
  button(name, root).click()
  await flushPromises()
}

/** The input labelled `label`, wherever it is (page or dialog). */
function field(label: string): HTMLInputElement {
  const found = Array.from(document.querySelectorAll('label')).find((candidate) => candidate.textContent?.trim().startsWith(label))
  const input = found && document.getElementById(found.htmlFor)
  if (!(input instanceof HTMLInputElement)) throw new Error(`No field "${label}"`)
  return input
}

async function type(label: string, value: string) {
  const input = field(label)
  input.value = value
  input.dispatchEvent(new Event('input'))
  await flushPromises()
}

async function submit(selector = '[role="dialog"] form') {
  document.querySelector(selector)!.dispatchEvent(new Event('submit'))
  await flushPromises()
}

const dialogText = () => document.querySelector('[role="dialog"]')?.textContent ?? ''
const bodyText = () => document.body.textContent ?? ''

beforeEach(() => {
  resetCurrencies()
  resetRecipients()
  vi.spyOn(currenciesApi, 'list').mockResolvedValue([{ code: 'EUR', minorUnits: 2 }])
  vi.spyOn(recipientsApi, 'list').mockResolvedValue([landlord])
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
  document.body.innerHTML = ''
  vi.restoreAllMocks()
})

describe('signing in', () => {
  it('sends a signed-out visitor to login, then back to where they were going', async () => {
    const me = vi.spyOn(usersApi, 'me').mockRejectedValueOnce(new ApiError('UNAUTHORIZED', 401, 'x')).mockResolvedValue(jane)
    const login = vi.spyOn(authApi, 'login').mockResolvedValue()
    const list = vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([rent]))

    const { router } = await openApp('/activity?sort=amount,desc')
    expect(router.currentRoute.value.name).toBe('login')

    await type('Email', 'jane@example.com')
    await type('Password', 'harbour-lantern-7319')
    await submit('form')

    expect(login).toHaveBeenCalledWith('jane@example.com', 'harbour-lantern-7319')
    expect(me).toHaveBeenCalledTimes(2)
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/activity?sort=amount,desc'))
    await flushPromises()
    expect(list).toHaveBeenCalledWith(expect.objectContaining({ sort: 'amount,desc' }))
  })

  it('shows wrong credentials as one message', async () => {
    vi.spyOn(usersApi, 'me').mockRejectedValue(new ApiError('UNAUTHORIZED', 401, 'x'))
    vi.spyOn(authApi, 'login').mockRejectedValue(new ApiError('INVALID_CREDENTIALS', 401, 'Invalid email or password'))
    await openApp('/login')
    await type('Email', 'jane@example.com')
    await type('Password', 'wrong-password-123')
    await submit('form')
    expect(wrapper!.text()).toContain('Invalid email or password')
  })

  it('validates the name and shows "too common" from the server under the password', async () => {
    vi.spyOn(usersApi, 'me').mockRejectedValue(new ApiError('UNAUTHORIZED', 401, 'x'))
    const register = vi.spyOn(authApi, 'register').mockRejectedValue(
      new ApiError('VALIDATION_FAILED', 400, 'password: is too common, choose another one', { password: 'is too common, choose another one' }),
    )
    await openApp('/register')
    await type('Full name', 'J')
    await type('Email', 'jane@example.com')
    await type('Password', 'qwerty123456')
    await submit('form')
    expect(register).not.toHaveBeenCalled()
    expect(wrapper!.text()).toContain('must be between 2 and 100 characters')

    await type('Full name', 'Jane Doe')
    await submit('form')
    expect(register).toHaveBeenCalledWith('Jane Doe', 'jane@example.com', 'qwerty123456')
    expect(wrapper!.find('[role="alert"]').text()).toBe('is too common, choose another one')
  })

  it('opens the account and lands on Home', async () => {
    vi.spyOn(usersApi, 'me').mockRejectedValueOnce(new ApiError('UNAUTHORIZED', 401, 'x')).mockResolvedValue(jane)
    const register = vi.spyOn(authApi, 'register').mockResolvedValue(jane)
    vi.spyOn(authApi, 'login').mockResolvedValue()
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([]))
    const { router } = await openApp('/register')
    await type('Full name', ' Jane Doe ')
    await type('Email', 'jane@example.com')
    await type('Password', 'harbour-lantern-7319')
    await submit('form')
    expect(register).toHaveBeenCalledWith('Jane Doe', 'jane@example.com', 'harbour-lantern-7319')
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('home'))
    expect(bodyText()).toContain('Your account is ready.')
    await vi.waitFor(() => expect(wrapper!.text()).toContain('No transactions yet.'))
  })
})

describe('home', () => {
  beforeEach(() => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([rent, salary]))
    vi.spyOn(transactionsApi, 'summary').mockResolvedValue({
      from: null,
      to: null,
      currencies: [
        { currency: 'EUR', received: '2850.00', sent: '1342.25', receivedCount: 1, sentCount: 12 },
        { currency: 'USD', received: '0.00', sent: '120.00', receivedCount: 0, sentCount: 1 },
      ],
    })
  })

  it('shows money in and out per currency with an exact net, and changes the period', async () => {
    await openApp('/')
    const card = () => wrapper!.find('section[aria-labelledby="flow-title"]')
    expect(card().text()).toContain('2,850.00')
    expect(card().text()).toContain('1,342.25')
    expect(card().text()).toContain('+1,507.75') // EUR net
    expect(card().text()).toContain('−120.00') // USD net
    expect(card().text()).toContain('12 transactions')
    // The split bar: EUR in and out in proportion; USD only out, so a single segment.
    const segments = card().findAll('[style*="flex-grow"]')
    expect(segments).toHaveLength(3)
    expect(Number(segments[0]!.attributes('style')!.match(/flex-grow: ([\d.]+)/)![1])).toBeCloseTo(67.98, 1)

    const summary = vi.mocked(transactionsApi.summary)
    const days = (call: number) => (Date.now() - new Date(summary.mock.calls[call]![0]!.from!).getTime()) / 86_400_000
    expect(Math.round(days(0))).toBe(30)
    ;(card().findAll('input[type="radio"]')[2]!.element as HTMLInputElement).click()
    await flushPromises()
    expect(Math.round(days(1))).toBe(365)
    expect(card().text()).toContain('Last 12 months')
  })

  it('shows the latest movements and the saved and recent counterparties', async () => {
    await openApp('/')
    const text = wrapper!.text()
    expect(text).toContain('Hi, Jane')
    expect(text).toContain('Sent to Northside Lettings')
    expect(text).toContain('Received from Acme Studio')
    expect(text).toContain('−450.00')
    expect(text).toContain('+2,850.00')
    const shortcuts = wrapper!.find('section[aria-labelledby="recipients-title"]').text()
    expect(shortcuts).toContain('Northside Lettings')
    expect(shortcuts).toContain('Acme Studio')
    expect(shortcuts).toContain('Recent')
  })

  it('starts a transaction with a recipient straight at the amount', async () => {
    await openApp('/')
    wrapper!.find('section[aria-labelledby="recipients-title"] li button').element.dispatchEvent(new Event('click'))
    await flushPromises()
    expect(dialogText()).toContain('Step 2 of 3')
    expect(document.activeElement).toBe(field('Amount'))
  })
})

describe('activity', () => {
  beforeEach(() => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
  })

  it('shows the statement: day groups, signed amounts, who and grouped IBANs', async () => {
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([rent, salary], 2))
    await openApp('/activity')
    const text = wrapper!.text()
    expect(text).toContain('2 transactions in total')
    expect(text).toContain('Today')
    expect(text).toContain('+2,850.00')
    expect(text).toContain('−450.00')
    expect(text).toContain('Sent to Northside Lettings')
    expect(text).toContain('GB82 WEST 1234 5698 7654 32')
    expect(text).toContain('1–2 of 2')
  })

  it('groups rows by currency in amount order and shows each row its date', async () => {
    const course: Transaction = { ...rent, id: 't2', amount: '120.00', currency: 'USD', description: 'Online course' }
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([salary, rent, course]))
    await openApp('/activity?sort=amount,desc')
    await flushPromises()

    const groups = wrapper!.findAll('tbody th[scope="rowgroup"]').map((header) => header.text())
    expect(groups).toEqual(['EUR', 'USD'])
    expect(wrapper!.find('tbody td').text()).toBe('Today')
  })

  it('sorts, filters and pages through the URL, and the server does the work', async () => {
    const list = vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([rent], 45))
    const { router } = await openApp('/activity')

    // Each click on Amount: ascending, descending, then back to the normal order (no sort in the URL).
    const amountHeader = () => wrapper!.find('thead').findAll('button')[1]!
    for (const expected of ['amount,asc', 'amount,desc', undefined, 'amount,asc', 'amount,desc']) {
      await amountHeader().trigger('click')
      await flushPromises()
      expect(router.currentRoute.value.query.sort).toBe(expected)
    }
    expect(wrapper!.find('th[aria-sort="descending"]').text()).toContain('Amount')

    await click('Next')
    expect(router.currentRoute.value.query.page).toBe('1')

    // Pick the 1st and the 2nd of the month shown, the way a user does in the calendar.
    const month = new Date().toISOString().slice(0, 7)
    const triggers = document.querySelectorAll<HTMLButtonElement>('form[aria-label="Filter by date"] button[aria-haspopup="dialog"]')
    for (const [index, day] of [[0, '01'], [1, '02']] as const) {
      triggers[index]!.click()
      await flushPromises()
      await click(new Intl.DateTimeFormat('en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }).format(new Date(`${month}-${day}T12:00:00`)))
    }
    await wrapper!.find('form[aria-label="Filter by date"]').trigger('submit')
    await flushPromises()

    expect(router.currentRoute.value.query).toEqual({ sort: 'amount,desc', from: `${month}-01`, to: `${month}-02` })
    expect(list.mock.lastCall![0]).toMatchObject({ page: 0, sort: 'amount,desc' })
    expect(list.mock.lastCall![0].from).toBeDefined()
    expect(wrapper!.text()).toContain('45 transactions from')
  })

  it('shows only received or only sent transactions', async () => {
    const list = vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([salary], 1))
    const { router } = await openApp('/activity')
    const options = () => wrapper!.findAll('fieldset input[type="radio"]')
    ;(options()[1]!.element as HTMLInputElement).click()
    await flushPromises()
    expect(router.currentRoute.value.query.type).toBe('received')
    expect(list.mock.lastCall![0]).toMatchObject({ direction: 'CREDIT', page: 0 })
    expect(wrapper!.text()).toContain('1 received transaction in total')
    ;(options()[0]!.element as HTMLInputElement).click()
    await flushPromises()
    expect(router.currentRoute.value.query.type).toBeUndefined()
    expect(list.mock.lastCall![0].direction).toBeUndefined()
  })

  it('exports exactly what the filters select, names the file after them and says how it went', async () => {
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([salary], 7))
    const exportCall = vi
      .spyOn(transactionsApi, 'export')
      .mockResolvedValueOnce(new Blob(['date'], { type: 'text/csv' }))
      .mockRejectedValueOnce(new ApiError('EXPORT_TOO_LARGE', 422, 'Too many transactions to export at once'))
    const save = vi.spyOn(download, 'saveFile').mockImplementation(() => {})
    await openApp('/activity?from=2026-06-01&to=2026-11-30&type=received&sort=amount,asc')

    await click('Export CSV')
    const query = exportCall.mock.calls[0]![0]
    expect(query).toMatchObject({ direction: 'CREDIT', sort: 'amount,asc' })
    expect(new Date(query.from!).getTime()).toBe(new Date(2026, 5, 1).getTime())
    expect(new Date(query.to!).getTime()).toBe(new Date(2026, 10, 30, 23, 59, 59, 999).getTime())
    expect(query).not.toHaveProperty('page')
    expect(save).toHaveBeenCalledWith(expect.any(Blob), 'ledger-transactions-2026-06-01-to-2026-11-30-received.csv')
    expect(bodyText()).toContain('Exported 7 transactions to ledger-transactions-2026-06-01-to-2026-11-30-received.csv')

    await click('Export CSV')
    expect(bodyText()).toContain('Too many transactions to export at once')
    expect(save).toHaveBeenCalledTimes(1)
  })

  it('offers no export when nothing matches', async () => {
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([]))
    await openApp('/activity?type=sent')
    expect(button('Export CSV').disabled).toBe(true)
    expect(button('Export CSV').title).toBe('Nothing to export')
  })

  it('keeps the frame and offers a retry when loading fails', async () => {
    const list = vi
      .spyOn(transactionsApi, 'list')
      .mockRejectedValueOnce(new ApiError('SERVICE_UNAVAILABLE', 503, 'Service temporarily unavailable, retry later'))
      .mockResolvedValue(page([rent]))
    await openApp('/activity')
    expect(wrapper!.text()).toContain('Service temporarily unavailable, retry later')
    await click('Try again')
    expect(list).toHaveBeenCalledTimes(2)
    expect(wrapper!.text()).toContain('Flat rent')
  })

  it('says when a date range has no transactions', async () => {
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([]))
    await openApp('/activity?from=2030-01-01')
    expect(wrapper!.text()).toContain('No transactions match these filters.')
    await click('Clear dates')
  })
})

describe('recording a transaction', () => {
  let create: ReturnType<typeof vi.spyOn>

  beforeEach(() => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([rent, salary]))
    vi.spyOn(currenciesApi, 'list').mockResolvedValue([
      { code: 'EUR', minorUnits: 2 },
      { code: 'JPY', minorUnits: 0 },
    ])
    create = vi.spyOn(transactionsApi, 'create').mockResolvedValue({ ...rent, id: 't9' })
  })

  async function startFromTheBar() {
    const app = await openApp('/activity')
    await click('New transaction')
    expect(dialogText()).toContain('Step 1 of 3')
    return app
  }

  async function fillAll(amount = '20', description = 'Rent') {
    await type('Name or IBAN', NEW_IBAN)
    await submit()
    await type('Amount', amount)
    await submit()
    await type('Description', description)
    await submit()
  }

  it('validates each step and records the entry with an idempotency key, refreshing the list', async () => {
    const list = vi.mocked(transactionsApi.list)
    await startFromTheBar()
    const callsBefore = list.mock.calls.length

    await type('Name or IBAN', 'es91 2100 0418 4502 0005 1332')
    expect(dialogText()).toContain('Valid IBAN')
    await submit()

    expect(dialogText()).toContain('Type "." or "," for the decimals')
    await submit()
    expect(dialogText()).toContain('Amount is required')
    // A third decimal is not typed, and the user is told why.
    await type('Amount', '10.555')
    expect(field('Amount').value).toBe('10.55')
    expect(dialogText()).toContain('EUR allows 2 decimal places')
    ;(document.querySelector('[role="dialog"] select') as HTMLSelectElement).value = 'JPY'
    document.querySelector('[role="dialog"] select')!.dispatchEvent(new Event('change'))
    await type('Amount', '1500')
    ;(document.querySelectorAll<HTMLInputElement>('[role="dialog"] input[type="radio"]')[1]!).click()
    await flushPromises()
    await submit()

    expect(dialogText()).toContain('Step 3 of 3')
    expect(dialogText()).toContain('+JPY 1,500')
    await submit()
    expect(dialogText()).toContain('Description is required')
    await type('Description', '  Refund from the hotel ')
    await submit()

    expect(create).toHaveBeenCalledWith(
      { direction: 'CREDIT', amount: '1500', currency: 'JPY', description: 'Refund from the hotel', counterpartyIban: NEW_IBAN },
      expect.stringMatching(/^[0-9a-f-]{36}$/),
    )
    expect(dialogText()).toContain('Transaction recorded')
    expect(dialogText()).toContain('+JPY 1,500')
    await vi.waitFor(() => expect(list.mock.calls.length).toBeGreaterThan(callsBefore))
    await click('Done')
    expect(document.querySelector('[role="dialog"]')).toBeNull()
  })

  it('rejects an invalid IBAN before going on', async () => {
    await startFromTheBar()
    await type('Name or IBAN', 'DE88370400440532013000')
    expect(dialogText()).toContain('the format or the check digits are not valid')
    await submit()
    expect(dialogText()).toContain('Step 1 of 3')
  })

  it('picks a saved recipient, can go back, and keeps what was typed', async () => {
    await startFromTheBar()
    await type('Name or IBAN', 'north')
    expect(dialogText()).toContain('Northside Lettings')
    await click('Northside Lettings')
    expect(dialogText()).toContain('Step 2 of 3')
    await type('Amount', '450')
    await submit()
    expect(dialogText()).toContain('To')
    expect(dialogText()).toContain('Northside Lettings')

    await click('Back')
    expect(field('Amount').value).toBe('450')
    await click('Back')
    expect(dialogText()).toContain('Step 1 of 3')
  })

  it('reuses the key when the same entry is retried, and takes a new one when it changes', async () => {
    const offline = new ApiError('NETWORK_ERROR', 0, 'Could not reach the server.')
    create.mockRejectedValueOnce(offline).mockRejectedValueOnce(offline)
    await startFromTheBar()
    await fillAll()
    expect(dialogText()).toContain('Could not reach the server.')

    await submit()
    const [first, retry] = create.mock.calls
    expect(retry![1]).toBe(first![1])

    await click('Change', document.querySelectorAll('[role="dialog"] dl > div')[1]!)
    await type('Amount', '25')
    await submit()
    expect(field('Description').value).toBe('Rent')
    await submit()

    expect(create).toHaveBeenCalledTimes(3)
    expect(create.mock.calls[2]![0]).toMatchObject({ amount: '25' })
    expect(create.mock.calls[2]![1]).not.toBe(first![1])
    expect(dialogText()).toContain('Transaction recorded')
  })

  it('takes the user back to the step a server error is about', async () => {
    create.mockRejectedValueOnce(
      new ApiError('VALIDATION_FAILED', 400, 'counterpartyIban: must be a valid IBAN', { counterpartyIban: 'must be a valid IBAN' }),
    )
    await startFromTheBar()
    await fillAll()
    expect(dialogText()).toContain('Step 1 of 3')
    expect(dialogText()).toContain('IBAN must be a valid IBAN')
  })

  it('saves a new counterparty first when asked, then records, and can start another', async () => {
    const save = vi.spyOn(recipientsApi, 'create').mockResolvedValue({ ...landlord, id: 'r2', name: 'Hotel Sol', iban: NEW_IBAN })
    await startFromTheBar()
    await type('Name or IBAN', NEW_IBAN)
    ;(document.querySelector('[role="dialog"] input[type="checkbox"]') as HTMLInputElement).click()
    await flushPromises()
    await type('Recipient name', 'Hotel Sol')
    await submit()
    await type('Amount', '80')
    await submit()
    expect(dialogText()).toContain('Hotel Sol')
    await type('Description', 'Two nights')
    await submit()

    expect(save).toHaveBeenCalledWith('Hotel Sol', NEW_IBAN)
    expect(save.mock.invocationCallOrder[0]).toBeLessThan(create.mock.invocationCallOrder[0]!)
    expect(dialogText()).toContain('to Hotel Sol')

    await click('Record another')
    expect(dialogText()).toContain('Step 1 of 3')
  })
})

describe('recipients', () => {
  beforeEach(() => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([]))
  })

  it('lists, adds, and removes after an inline confirmation', async () => {
    const create = vi.spyOn(recipientsApi, 'create').mockResolvedValue({ ...landlord, id: 'r2', name: 'Hotel Sol', iban: NEW_IBAN })
    const remove = vi.spyOn(recipientsApi, 'remove').mockResolvedValue()
    await openApp('/recipients')
    expect(wrapper!.text()).toContain('1 saved recipient')
    expect(wrapper!.text()).toContain('GB82 WEST 1234 5698 7654 32')

    await click('Add recipient')
    await type('IBAN', 'DE88370400440532013000')
    field('IBAN').dispatchEvent(new Event('blur'))
    await flushPromises()
    expect(dialogText()).toContain('must be a valid IBAN')
    await type('IBAN', NEW_IBAN.toLowerCase())
    await type('Name', ' Hotel Sol ')
    await submit()
    expect(create).toHaveBeenCalledWith('Hotel Sol', NEW_IBAN)
    expect(wrapper!.text()).toContain('2 saved recipients')

    await click('Remove Northside Lettings')
    expect(wrapper!.text()).toContain('Remove?')
    await click('Keep')
    expect(remove).not.toHaveBeenCalled()
    await click('Remove Northside Lettings')
    await click('Remove')
    expect(remove).toHaveBeenCalledWith('r1')
    expect(wrapper!.text()).toContain('1 saved recipient')
  })

  it('shows a duplicate IBAN under the IBAN field', async () => {
    vi.spyOn(recipientsApi, 'create').mockRejectedValue(new ApiError('RECIPIENT_ALREADY_SAVED', 409, 'This IBAN is already in your recipients'))
    await openApp('/recipients')
    await click('Add recipient')
    await type('IBAN', landlord.iban)
    await type('Name', 'Landlord')
    await submit()
    expect(dialogText()).toContain('This IBAN is already in your recipients')
  })

  it('starts a transaction from a row', async () => {
    await openApp('/recipients')
    await click('Record')
    expect(dialogText()).toContain('Step 2 of 3')
  })
})

describe('the account', () => {
  beforeEach(() => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
  })

  it('shows the account and changes the password', async () => {
    const change = vi.spyOn(usersApi, 'changePassword').mockResolvedValue()
    await openApp('/account')
    expect(wrapper!.text()).toContain('Jane Doe')
    expect(wrapper!.text()).toContain('jane@example.com')
    const [current, next, confirmation] = wrapper!.findAll('input[type="password"]')
    await current!.setValue('harbour-lantern-7319')
    await next!.setValue('quiet-orchard-5512')
    await confirmation!.setValue('quiet-orchard-5512')
    await wrapper!.find('form').trigger('submit')
    await flushPromises()
    expect(change).toHaveBeenCalledWith('harbour-lantern-7319', 'quiet-orchard-5512')
    expect(bodyText()).toContain('Your password has been changed.')
  })

  it('shows a wrong current password and a mismatched confirmation inline', async () => {
    vi.spyOn(usersApi, 'changePassword').mockRejectedValue(
      new ApiError('CURRENT_PASSWORD_INCORRECT', 400, 'currentPassword: is incorrect', { currentPassword: 'is incorrect' }),
    )
    await openApp('/account')
    const [current, next, confirmation] = wrapper!.findAll('input[type="password"]')
    await current!.setValue('wrong-password-1')
    await next!.setValue('quiet-orchard-5512')
    await confirmation!.setValue('quiet-orchard-5513')
    await wrapper!.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper!.text()).toContain('does not match the new password')

    await confirmation!.setValue('quiet-orchard-5512')
    await wrapper!.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper!.text()).toContain('is incorrect')
  })

  it('signs out from the account screen', async () => {
    const logout = vi.spyOn(authApi, 'logout').mockResolvedValue()
    const { router } = await openApp('/account')
    await click('Sign out')
    expect(logout).toHaveBeenCalled()
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('login'))
  })

  it('opens the account menu and signs out from it', async () => {
    vi.spyOn(authApi, 'logout').mockResolvedValue()
    const { router } = await openApp('/account')
    await click('Account menu')
    const menu = document.querySelector('#account-menu')!
    expect(menu.textContent).toContain('jane@example.com')
    await click('Sign out', menu)
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('login'))
  })
})

describe('the app shell', () => {
  beforeEach(() => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([rent]))
  })

  it('keeps the bars mounted between screens and slides the tab indicator', async () => {
    const { router } = await openApp('/')
    const header = document.querySelector('header')
    const indicator = () => document.querySelector<HTMLElement>('nav[aria-label="Main"] [aria-hidden="true"][style]')!.style.transform
    expect(indicator()).toBe('translateX(0%)')

    await router.push('/recipients')
    await flushPromises()
    expect(document.querySelector('header')).toBe(header) // the same element: the shell never re-mounts
    expect(indicator()).toBe('translateX(300%)') // the third tab sits right of the centre button
    await router.push('/account')
    await flushPromises()
    expect(indicator()).toBe('translateX(400%)')
  })

  it('slides screens left or right on phones, following the tab order', async () => {
    const matchMedia = vi.fn().mockReturnValue({ matches: true })
    vi.stubGlobal('matchMedia', matchMedia)
    const { router } = await openApp('/activity', { realTransitions: true })
    const classes: string[] = []
    const observer = new MutationObserver(() => {
      document.querySelectorAll('main [class*="slide-"]').forEach((element) => classes.push(element.className))
    })
    observer.observe(document.body, { subtree: true, attributes: true, attributeFilter: ['class'], childList: true })

    await router.push('/recipients')
    await flushPromises()
    await router.push('/')
    await flushPromises()
    observer.disconnect()
    vi.unstubAllGlobals()

    expect(classes.some((name) => name.includes('slide-left'))).toBe(true)
    expect(classes.some((name) => name.includes('slide-right'))).toBe(true)
  })
})

describe('other screens', () => {
  it('shows a not-found page', async () => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    await openApp('/no/such/page')
    expect(wrapper!.text()).toContain('Page not found')
    expect(document.title).toBe('Page not found · Ledger')
  })

  it('says the service is unavailable when the session cannot be checked, and recovers on retry', async () => {
    const me = vi
      .spyOn(usersApi, 'me')
      .mockRejectedValueOnce(new ApiError('SERVICE_UNAVAILABLE', 503, 'Service temporarily unavailable, retry later'))
      .mockRejectedValueOnce(new ApiError('SERVICE_UNAVAILABLE', 503, 'Service temporarily unavailable, retry later'))
      .mockResolvedValue(jane)
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([rent], 1))
    const { router } = await openApp('/activity')

    expect(wrapper!.text()).toContain('Ledger is unavailable right now')
    expect(wrapper!.text()).toContain('Service temporarily unavailable, retry later')
    expect(router.currentRoute.value.fullPath).toBe('/activity') // not bounced to login: the session is unknown

    await click('Try again')
    expect(wrapper!.text()).toContain('Still unavailable')
    await click('Try again')
    expect(me).toHaveBeenCalledTimes(3)
    expect(wrapper!.text()).toContain('Flat rent') // the screen asked for opens, without a reload
    expect(wrapper!.text()).not.toContain('Ledger is unavailable right now')
  })

  it('sends a visitor without a session to sign in after the service comes back', async () => {
    vi.spyOn(usersApi, 'me')
      .mockRejectedValueOnce(new ApiError('SERVICE_UNAVAILABLE', 503, 'down'))
      .mockRejectedValue(new ApiError('UNAUTHORIZED', 401, 'Authentication is required'))
    const { router } = await openApp('/activity')
    await click('Try again')
    expect(router.currentRoute.value.fullPath).toBe('/login?redirect=/activity')
  })
})
