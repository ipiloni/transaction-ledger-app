import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/api/client'
import { currenciesApi, transactionsApi } from '@/api/endpoints'
import { resetCurrencies } from '@/composables/useCurrencies'
import TransactionForm from './TransactionForm.vue'

const created = {
  id: 'tx-1',
  direction: 'DEBIT' as const,
  amount: '1250.50',
  currency: 'EUR',
  description: 'Monthly rent',
  counterpartyIban: 'DE89370400440532013000',
  createdAt: '2026-12-01T09:00:00Z',
}

async function mountForm() {
  const wrapper = mount(TransactionForm)
  await flushPromises()
  return wrapper
}

async function fill(wrapper: Awaited<ReturnType<typeof mountForm>>, values: Record<string, string>) {
  const inputs = wrapper.findAll('input:not([type="radio"])')
  const [amount, description, iban] = inputs
  if (values.amount !== undefined) await amount!.setValue(values.amount)
  if (values.description !== undefined) await description!.setValue(values.description)
  if (values.iban !== undefined) await iban!.setValue(values.iban)
}

beforeEach(() => {
  resetCurrencies()
  vi.spyOn(currenciesApi, 'list').mockResolvedValue([
    { code: 'EUR', minorUnits: 2 },
    { code: 'JPY', minorUnits: 0 },
  ])
})

afterEach(() => vi.restoreAllMocks())

describe('TransactionForm', () => {
  it('shows every problem inline and sends nothing', async () => {
    const create = vi.spyOn(transactionsApi, 'create')
    const wrapper = await mountForm()
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.findAll('[role="alert"]').map((alert) => alert.text())).toEqual(['is required', 'is required', 'is required'])
    expect(create).not.toHaveBeenCalled()
  })

  it('applies the currency decimals: JPY has none', async () => {
    const wrapper = await mountForm()
    await wrapper.find('select').setValue('JPY')
    await fill(wrapper, { amount: '100.5', description: 'Ticket', iban: 'DE89370400440532013000' })
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('must be a whole number for this currency')
  })

  it('sends normalized values with one idempotency key for every retry of the same form', async () => {
    const create = vi
      .spyOn(transactionsApi, 'create')
      .mockRejectedValueOnce(new ApiError('SERVICE_UNAVAILABLE', 503, 'Service temporarily unavailable, retry later'))
      .mockResolvedValueOnce(created)
    const wrapper = await mountForm()
    await fill(wrapper, { amount: '1250,50', description: '  Monthly rent  ', iban: 'de89 3704 0044 0532 0130 00' })

    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('Service temporarily unavailable, retry later')

    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(create).toHaveBeenCalledTimes(2)
    const [payload, firstKey] = create.mock.calls[0]!
    expect(payload).toEqual({
      direction: 'DEBIT',
      amount: '1250.50',
      currency: 'EUR',
      description: 'Monthly rent',
      counterpartyIban: 'DE89370400440532013000',
    })
    expect(firstKey).toMatch(/^[0-9a-f-]{36}$/)
    expect(create.mock.calls[1]![1]).toBe(firstKey)
    expect(wrapper.emitted('created')).toEqual([[created]])
  })

  it('places server field errors on their fields', async () => {
    vi.spyOn(transactionsApi, 'create').mockRejectedValue(
      new ApiError('VALIDATION_FAILED', 400, 'counterpartyIban: must be a valid IBAN', { counterpartyIban: 'must be a valid IBAN' }),
    )
    const wrapper = await mountForm()
    await fill(wrapper, { amount: '10', description: 'Rent', iban: 'DE89370400440532013000' })
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper.find('[role="alert"]').text()).toBe('must be a valid IBAN')
  })

  it('records incoming money and can be cancelled', async () => {
    const create = vi.spyOn(transactionsApi, 'create').mockResolvedValue({ ...created, direction: 'CREDIT' })
    const wrapper = await mountForm()
    await wrapper.findAll('input[type="radio"]')[1]!.setValue(true)
    await fill(wrapper, { amount: '10', description: 'Refund', iban: 'DE89370400440532013000' })
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(create.mock.calls[0]![0].direction).toBe('CREDIT')

    await wrapper.findAll('button').find((button) => button.text() === 'Cancel')!.trigger('click')
    expect(wrapper.emitted('cancel')).toHaveLength(1)
  })
})
