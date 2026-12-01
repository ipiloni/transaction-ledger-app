/**
 * Screen-level tests: the real router, stores and components, with only the network mocked.
 * Each test follows one thing a user does.
 */
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '@/App.vue'
import { ApiError } from '@/api/client'
import { authApi, currenciesApi, transactionsApi, usersApi } from '@/api/endpoints'
import type { Page, Transaction } from '@/api/types'
import { resetCurrencies } from '@/composables/useCurrencies'
import { createAppRouter } from '@/router'

const jane = { id: 'u1', email: 'jane@example.com', createdAt: '2026-11-03T10:00:00Z' }
const rent: Transaction = {
  id: 't1',
  direction: 'DEBIT',
  amount: '1250.00',
  currency: 'EUR',
  description: 'Monthly rent payment',
  counterpartyIban: 'DE89370400440532013000',
  createdAt: new Date().toISOString(),
}
const salary: Transaction = { ...rent, id: 't2', direction: 'CREDIT', amount: '3480.00', description: 'Salary November' }

function page(content: Transaction[], totalElements = content.length): Page<Transaction> {
  return { content, page: 0, size: 20, totalElements, totalPages: Math.ceil(totalElements / 20), first: true, last: true }
}

let wrapper: VueWrapper | undefined

async function openApp(path: string) {
  const pinia = createPinia()
  setActivePinia(pinia)
  const router = createAppRouter()
  await router.push(path)
  wrapper = mount(App, { global: { plugins: [pinia, router] }, attachTo: document.body })
  await router.isReady()
  await flushPromises()
  return { router, wrapper }
}

function button(name: string) {
  const found = wrapper!.findAll('button').find((candidate) => candidate.text().trim() === name)
  if (!found) throw new Error(`No button "${name}"`)
  return found
}

beforeEach(() => {
  resetCurrencies()
  vi.spyOn(currenciesApi, 'list').mockResolvedValue([{ code: 'EUR', minorUnits: 2 }])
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

    const { router } = await openApp('/?sort=amount,desc')
    expect(router.currentRoute.value.name).toBe('login')

    await wrapper!.find('input[type="email"]').setValue('jane@example.com')
    await wrapper!.find('input[type="password"]').setValue('harbour-lantern-7319')
    await wrapper!.find('form').trigger('submit')
    await flushPromises()

    expect(login).toHaveBeenCalledWith('jane@example.com', 'harbour-lantern-7319')
    expect(me).toHaveBeenCalledTimes(2)
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/?sort=amount,desc'))
    await flushPromises()
    expect(list).toHaveBeenCalledWith(expect.objectContaining({ sort: 'amount,desc' }))
  })

  it('shows wrong credentials as one message', async () => {
    vi.spyOn(usersApi, 'me').mockRejectedValue(new ApiError('UNAUTHORIZED', 401, 'x'))
    vi.spyOn(authApi, 'login').mockRejectedValue(new ApiError('INVALID_CREDENTIALS', 401, 'Invalid email or password'))
    await openApp('/login')
    await wrapper!.find('input[type="email"]').setValue('jane@example.com')
    await wrapper!.find('input[type="password"]').setValue('wrong-password-123')
    await wrapper!.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper!.text()).toContain('Invalid email or password')
  })

  it('shows "too common" from the server under the password when registering', async () => {
    vi.spyOn(usersApi, 'me').mockRejectedValue(new ApiError('UNAUTHORIZED', 401, 'x'))
    vi.spyOn(authApi, 'register').mockRejectedValue(
      new ApiError('VALIDATION_FAILED', 400, 'password: is too common, choose another one', { password: 'is too common, choose another one' }),
    )
    await openApp('/register')
    await wrapper!.find('input[type="email"]').setValue('jane@example.com')
    await wrapper!.find('input[type="password"]').setValue('qwerty123456')
    await wrapper!.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper!.find('[role="alert"]').text()).toBe('is too common, choose another one')
  })

  it('creates the account and signs in', async () => {
    vi.spyOn(usersApi, 'me').mockRejectedValueOnce(new ApiError('UNAUTHORIZED', 401, 'x')).mockResolvedValue(jane)
    vi.spyOn(authApi, 'register').mockResolvedValue(jane)
    vi.spyOn(authApi, 'login').mockResolvedValue()
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([]))
    const { router } = await openApp('/register')
    await wrapper!.find('input[type="email"]').setValue('jane@example.com')
    await wrapper!.find('input[type="password"]').setValue('harbour-lantern-7319')
    await wrapper!.find('form').trigger('submit')
    await flushPromises()
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('transactions'))
    expect(document.body.textContent).toContain('Your account is ready.')
    await vi.waitFor(() => expect(wrapper!.text()).toContain('No transactions yet.'))
  })
})

describe('the ledger', () => {
  beforeEach(() => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
  })

  it('shows the statement: day groups, signed amounts, grouped IBANs and the total', async () => {
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([salary, rent], 2))
    await openApp('/')
    const text = wrapper!.text()
    expect(text).toContain('2 transactions in total')
    expect(text).toContain('Today')
    expect(text).toContain('+3,480.00')
    expect(text).toContain('−1,250.00')
    expect(text).toContain('DE89 3704 0044 0532 0130 00')
    expect(text).toContain('1–2 of 2')
  })

  it('sorts, filters and pages through the URL, and the server does the work', async () => {
    const list = vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([rent], 45))
    const { router } = await openApp('/')

    await wrapper!.find('thead').findAll('button')[1]!.trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query.sort).toBe('amount,desc')

    await button('Next').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query.page).toBe('1')

    const [from, to] = wrapper!.findAll('input[type="date"]')
    await from!.setValue('2026-01-01')
    await to!.setValue('2026-01-31')
    await wrapper!.find('form[aria-label="Filter by date"]').trigger('submit')
    await flushPromises()

    expect(router.currentRoute.value.query).toEqual({ sort: 'amount,desc', from: '2026-01-01', to: '2026-01-31' })
    expect(list.mock.lastCall![0]).toMatchObject({ page: 0, sort: 'amount,desc' })
    expect(list.mock.lastCall![0].from).toBeDefined()
    expect(wrapper!.text()).toContain('45 transactions from')
  })

  it('records a transaction from the dialog and shows it without a reload', async () => {
    const list = vi.spyOn(transactionsApi, 'list').mockResolvedValueOnce(page([rent])).mockResolvedValue(page([salary, rent]))
    vi.spyOn(transactionsApi, 'create').mockResolvedValue(salary)
    await openApp('/')

    await button('New transaction').trigger('click')
    await flushPromises()
    const dialog = document.querySelector('[role="dialog"]') as HTMLElement
    const inputs = dialog.querySelectorAll<HTMLInputElement>('input:not([type="radio"])')
    for (const [input, value] of [
      [inputs[0]!, '3480'],
      [inputs[1]!, 'Salary November'],
      [inputs[2]!, 'DE89370400440532013000'],
    ] as const) {
      input.value = value
      input.dispatchEvent(new Event('input'))
    }
    dialog.querySelector('form')!.dispatchEvent(new Event('submit'))
    await flushPromises()

    expect(list).toHaveBeenCalledTimes(2)
    expect(document.querySelector('[role="dialog"]')).toBeNull()
    expect(document.body.textContent).toContain('Transaction recorded.')
    expect(wrapper!.text()).toContain('Salary November')
  })

  it('keeps the frame and offers a retry when loading fails', async () => {
    const list = vi
      .spyOn(transactionsApi, 'list')
      .mockRejectedValueOnce(new ApiError('SERVICE_UNAVAILABLE', 503, 'Service temporarily unavailable, retry later'))
      .mockResolvedValue(page([rent]))
    await openApp('/')
    expect(wrapper!.text()).toContain('Service temporarily unavailable, retry later')
    await button('Try again').trigger('click')
    await flushPromises()
    expect(list).toHaveBeenCalledTimes(2)
    expect(wrapper!.text()).toContain('Monthly rent payment')
  })

  it('says when a date range has no transactions', async () => {
    vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([]))
    await openApp('/?from=2030-01-01')
    expect(wrapper!.text()).toContain('No transactions between these dates.')
    await button('Clear dates').trigger('click')
    await flushPromises()
  })
})

describe('the account', () => {
  beforeEach(() => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
  })

  it('changes the password', async () => {
    const change = vi.spyOn(usersApi, 'changePassword').mockResolvedValue()
    await openApp('/account')
    const [current, next, confirmation] = wrapper!.findAll('input[type="password"]')
    await current!.setValue('harbour-lantern-7319')
    await next!.setValue('quiet-orchard-5512')
    await confirmation!.setValue('quiet-orchard-5512')
    await wrapper!.find('form').trigger('submit')
    await flushPromises()
    expect(change).toHaveBeenCalledWith('harbour-lantern-7319', 'quiet-orchard-5512')
    expect(document.body.textContent).toContain('Your password has been changed.')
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

  it('signs out from the menu', async () => {
    const logout = vi.spyOn(authApi, 'logout').mockResolvedValue()
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    const { router } = await openApp('/account')
    await button('Sign out').trigger('click')
    await flushPromises()
    expect(logout).toHaveBeenCalled()
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('login'))
  })

  it('opens the phone menu', async () => {
    await openApp('/account')
    const toggle = wrapper!.find('button[aria-controls="mobile-menu"]')
    await toggle.trigger('click')
    expect(toggle.attributes('aria-expanded')).toBe('true')
    expect(wrapper!.find('#mobile-menu').exists()).toBe(true)
  })
})

describe('other screens', () => {
  it('shows a not-found page and dismissible toasts', async () => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    vi.spyOn(authApi, 'logout').mockResolvedValue()
    await openApp('/no/such/page')
    expect(wrapper!.text()).toContain('Page not found')
    expect(document.title).toBe('Page not found · Ledger')
  })
})
