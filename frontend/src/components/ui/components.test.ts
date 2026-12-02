import { mount } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { nextTick } from 'vue'
import AmountStep from '@/components/record/AmountStep.vue'
import TransactionFilters from '@/components/transactions/TransactionFilters.vue'
import PasswordChecklist from '@/components/PasswordChecklist.vue'
import BaseButton from './BaseButton.vue'
import BaseDialog from './BaseDialog.vue'
import BaseInput from './BaseInput.vue'
import BasePagination from './BasePagination.vue'
import DatePicker from './DatePicker.vue'
import { currenciesApi } from '@/api/endpoints'
import { resetCurrencies } from '@/composables/useCurrencies'

afterEach(() => {
  document.body.innerHTML = ''
})

describe('BaseDialog', () => {
  it('opens as a labelled modal, focuses inside, closes on Escape and gives focus back', async () => {
    const opener = document.createElement('button')
    document.body.appendChild(opener)
    opener.focus()

    const wrapper = mount(BaseDialog, {
      props: { open: false, title: 'New transaction', 'onUpdate:open': (value: boolean) => wrapper.setProps({ open: value }) },
      slots: { default: '<input id="first" /><button id="last">Save</button>' },
      attachTo: document.body,
    })
    await wrapper.setProps({ open: true })
    await nextTick()
    await nextTick()

    const dialog = document.querySelector('[role="dialog"]')!
    expect(dialog.getAttribute('aria-modal')).toBe('true')
    expect(document.getElementById(dialog.getAttribute('aria-labelledby')!)?.textContent).toBe('New transaction')
    expect(document.body.style.overflow).toBe('hidden')
    expect(dialog.contains(document.activeElement)).toBe(true)

    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    await nextTick()
    expect(wrapper.props('open')).toBe(false)
    expect(document.body.style.overflow).toBe('')
    expect(document.activeElement).toBe(opener)
    wrapper.unmount()
  })

  it('keeps Tab inside the dialog', async () => {
    const wrapper = mount(BaseDialog, {
      props: { open: true, title: 'Trap' },
      slots: { default: '<button id="last">Save</button>' },
      attachTo: document.body,
    })
    await nextTick()
    const last = document.getElementById('last')!
    last.focus()
    last.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true }))
    expect(document.activeElement?.getAttribute('aria-label')).toBe('Close')
    wrapper.unmount()
  })
})

describe('BasePagination', () => {
  it('shows the range and moves between pages', async () => {
    const wrapper = mount(BasePagination, { props: { page: 1, size: 20, total: 45, sizes: [10, 20, 50] } })
    expect(wrapper.text()).toContain('21–40 of 45')
    const [previous, next] = wrapper.findAll('button')
    await previous!.trigger('click')
    await next!.trigger('click')
    expect(wrapper.emitted('page')).toEqual([[0], [2]])
    await wrapper.find('select').setValue('50')
    expect(wrapper.emitted('size')).toEqual([[50]])
  })

  it('disables what cannot be used', () => {
    const first = mount(BasePagination, { props: { page: 0, size: 20, total: 5, sizes: [20] } })
    expect(first.findAll('button').map((button) => button.attributes('disabled'))).toEqual(['', ''])
    expect(mount(BasePagination, { props: { page: 0, size: 20, total: 0, sizes: [20] } }).text()).toContain('0 results')
  })

  it('stops at the deepest page the API serves even when more rows exist', () => {
    const deepest = mount(BasePagination, { props: { page: 1000, size: 10, total: 50_000, sizes: [10], maxPage: 1000 } })
    expect(deepest.text()).toContain('of 50,000')
    expect(deepest.findAll('button')[1]!.attributes('disabled')).toBe('')
  })
})

describe('TransactionFilters', () => {
  /** Sets the From and To pickers the way picking a day does. */
  async function range(wrapper: ReturnType<typeof mount>, from: string, to: string) {
    const [fromPicker, toPicker] = wrapper.findAllComponents(DatePicker)
    fromPicker!.vm.$emit('update:modelValue', from)
    toPicker!.vm.$emit('update:modelValue', to)
    await nextTick()
  }

  it('applies a valid range and clears it', async () => {
    const wrapper = mount(TransactionFilters, { props: { from: '', to: '', direction: '' } })
    await range(wrapper, '2026-01-01', '2026-01-31')
    await wrapper.find('form').trigger('submit')
    expect(wrapper.emitted('apply')).toEqual([[{ from: '2026-01-01', to: '2026-01-31' }]])

    await wrapper.setProps({ from: '2026-01-01', to: '2026-01-31' })
    await wrapper.findAll('button').find((button) => button.text() === 'Clear dates')!.trigger('click')
    expect(wrapper.emitted('apply')![1]).toEqual([{ from: '', to: '' }])
  })

  it('refuses an inverted range', async () => {
    const wrapper = mount(TransactionFilters, { props: { from: '', to: '', direction: '' } })
    await range(wrapper, '2026-02-01', '2026-01-01')
    await wrapper.find('form').trigger('submit')
    expect(wrapper.emitted('apply')).toBeUndefined()
    expect(wrapper.find('#date-range-error').text()).toMatch(/must not be after/)
  })
})

describe('DatePicker', () => {
  const open = async (wrapper: ReturnType<typeof mount>) => {
    await wrapper.find('button[aria-haspopup="dialog"]').trigger('click')
    await nextTick()
  }
  const day = (wrapper: ReturnType<typeof mount>, value: string) => wrapper.find(`[data-date="${value}"]`)

  it('shows the chosen day, opens on its month and picks another day', async () => {
    const wrapper = mount(DatePicker, { props: { label: 'From', modelValue: '2026-03-10' }, attachTo: document.body })
    expect(wrapper.text()).toContain('10 Mar 2026')
    await open(wrapper)
    expect(wrapper.text()).toContain('March 2026')
    expect(day(wrapper, '2026-03-10').attributes('aria-pressed')).toBe('true')
    expect(document.activeElement).toBe(day(wrapper, '2026-03-10').element)

    await day(wrapper, '2026-03-14').trigger('click')
    expect(wrapper.emitted('update:modelValue')).toEqual([['2026-03-14']])
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    wrapper.unmount()
  })

  it('starts weeks on Monday and moves between months', async () => {
    const wrapper = mount(DatePicker, { props: { label: 'From', modelValue: '2026-03-10' } })
    await open(wrapper)
    // 1 March 2026 is a Sunday: six blanks come before it.
    const cells = wrapper.findAll('[role="group"] > *')
    expect(cells.slice(0, 7).filter((cell) => cell.element.tagName === 'SPAN')).toHaveLength(6)
    await wrapper.find('[aria-label="Next month"]').trigger('click')
    expect(wrapper.text()).toContain('April 2026')
    await wrapper.find('[aria-label="Previous month"]').trigger('click')
    await wrapper.find('[aria-label="Previous month"]').trigger('click')
    expect(wrapper.text()).toContain('February 2026')
  })

  it('disables days outside min and max and shades the range', async () => {
    const wrapper = mount(DatePicker, {
      props: { label: 'To', modelValue: '', min: '2026-03-05', max: '2026-03-20', rangeStart: '2026-03-05', rangeEnd: '2026-03-08' },
    })
    await open(wrapper)
    expect(wrapper.text()).toContain('March 2026') // opens on the month of `max` when empty
    expect(day(wrapper, '2026-03-04').attributes('disabled')).toBeDefined()
    expect(day(wrapper, '2026-03-21').attributes('disabled')).toBeDefined()
    expect(day(wrapper, '2026-03-06').classes()).toContain('bg-tint')
    await day(wrapper, '2026-03-04').trigger('click')
    expect(wrapper.emitted('update:modelValue')).toBeUndefined()
  })

  it('opens on the first month that can be picked when the range starts later', async () => {
    const wrapper = mount(DatePicker, { props: { label: 'To', modelValue: '', min: '2099-05-20' } })
    await open(wrapper)
    expect(wrapper.text()).toContain('May 2099')
    expect(day(wrapper, '2099-05-21').attributes('disabled')).toBeUndefined()
  })

  it('moves with the keyboard and closes on Escape', async () => {
    const wrapper = mount(DatePicker, { props: { label: 'From', modelValue: '2026-03-31' }, attachTo: document.body })
    await open(wrapper)
    const grid = wrapper.find('[role="group"]')
    await grid.trigger('keydown', { key: 'ArrowRight' })
    expect(wrapper.text()).toContain('April 2026')
    for (const key of ['ArrowUp', 'PageDown', 'Home', 'End', 'ArrowLeft', 'ArrowDown', 'PageUp', 'x']) {
      await grid.trigger('keydown', { key })
    }
    expect(document.activeElement?.getAttribute('data-date')).toMatch(/^2026-0[34]-/)

    await wrapper.trigger('keydown', { key: 'Escape' })
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    expect(document.activeElement).toBe(wrapper.find('button[aria-haspopup="dialog"]').element)
    wrapper.unmount()
  })

  it('offers Today and Clear, and closes on an outside click', async () => {
    const wrapper = mount(DatePicker, { props: { label: 'From', modelValue: '2020-01-01' }, attachTo: document.body })
    await open(wrapper)
    await wrapper.findAll('button').find((button) => button.text() === 'Clear')!.trigger('click')
    expect(wrapper.emitted('update:modelValue')![0]).toEqual([''])

    await open(wrapper)
    await wrapper.findAll('button').find((button) => button.text() === 'Today')!.trigger('click')
    expect(wrapper.emitted('update:modelValue')![1]![0]).toMatch(/^\d{4}-\d{2}-\d{2}$/)

    await open(wrapper)
    document.body.click()
    await nextTick()
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    wrapper.unmount()
  })
})

describe('BaseInput', () => {
  it('shows and hides a password with the eye button', async () => {
    const wrapper = mount(BaseInput, { props: { label: 'Password', modelValue: 'secret' }, attrs: { type: 'password' } })
    expect(wrapper.find('input').attributes('type')).toBe('password')
    await wrapper.find('button[aria-label="Show password"]').trigger('click')
    expect(wrapper.find('input').attributes('type')).toBe('text')
    expect(wrapper.find('button').attributes('aria-label')).toBe('Hide password')
    expect(wrapper.find('button').attributes('aria-pressed')).toBe('true')
  })

  it('has no eye button on other inputs', () => {
    const wrapper = mount(BaseInput, { props: { label: 'Email', modelValue: '' }, attrs: { type: 'email' } })
    expect(wrapper.find('button').exists()).toBe(false)
    expect(wrapper.find('input').attributes('type')).toBe('email')
  })
})

describe('AmountStep', () => {
  async function mountStep() {
    resetCurrencies()
    vi.spyOn(currenciesApi, 'list').mockResolvedValue([{ code: 'EUR', minorUnits: 2 }, { code: 'JPY', minorUnits: 0 }])
    const wrapper = mount(AmountStep, {
      props: { initial: { direction: 'DEBIT', amount: '', currency: 'EUR' } },
      attachTo: document.body,
    })
    await new Promise((resolve) => setTimeout(resolve))
    return wrapper
  }
  /** What a keyboard sends: a cancelable beforeinput per key. */
  async function press(wrapper: ReturnType<typeof mount>, data: string | null, inputType = 'insertText') {
    const input = wrapper.find('input[inputmode="decimal"]').element as HTMLInputElement
    input.dispatchEvent(new InputEvent('beforeinput', { data, inputType, cancelable: true, bubbles: true }))
    await nextTick()
  }
  const figure = (wrapper: ReturnType<typeof mount>) => wrapper.find('[aria-hidden="true"].num').text().replace(/\s+/g, '')

  it('groups thousands, raises the decimals and jumps to them on "." or ","', async () => {
    const wrapper = await mountStep()
    expect(figure(wrapper)).toBe('0.00')
    for (const key of '1234567') await press(wrapper, key)
    expect(figure(wrapper)).toBe('1,234,567.00')
    await press(wrapper, ',')
    await press(wrapper, '5')
    expect(figure(wrapper)).toBe('1,234,567.50')
    expect((wrapper.find('input[inputmode="decimal"]').element as HTMLInputElement).value).toBe('1,234,567.5')
    await press(wrapper, null, 'deleteContentBackward')
    await press(wrapper, null, 'deleteContentBackward')
    await press(wrapper, '8')
    expect(figure(wrapper)).toBe('12,345,678.00')

    await wrapper.find('form').trigger('submit')
    expect(wrapper.emitted('submit')![0]).toEqual([{ direction: 'DEBIT', amount: '12345678', currency: 'EUR' }])
    wrapper.unmount()
  })

  it('says why a key was not typed, and pastes a formatted amount', async () => {
    const wrapper = await mountStep()
    for (const key of '9'.repeat(16)) await press(wrapper, key)
    expect(wrapper.text()).toContain('Maximum amount reached')
    expect(figure(wrapper)).toBe('999,999,999,999,999.00')
    await press(wrapper, '1.250,75', 'insertFromPaste')
    expect(figure(wrapper)).toBe('1,250.75')
    expect(wrapper.text()).not.toContain('Maximum amount reached')
    await press(wrapper, '1')
    expect(wrapper.text()).toContain('EUR allows 2 decimal places')

    await wrapper.find('select').setValue('JPY')
    expect(figure(wrapper)).toBe('1,250')
    await press(wrapper, '.')
    expect(wrapper.text()).toContain('JPY has no decimals')
    wrapper.unmount()
  })

  it('asks for an amount before going on', async () => {
    const wrapper = await mountStep()
    await wrapper.find('form').trigger('submit')
    expect(wrapper.text()).toContain('Amount is required')
    expect(wrapper.emitted('submit')).toBeUndefined()
    wrapper.unmount()
  })
})

describe('small pieces', () => {
  it('the checklist reflects the rules as the password is typed', () => {
    const wrapper = mount(PasswordChecklist, { props: { password: 'harbour-lantern-7319', email: 'jane@example.com' } })
    expect(wrapper.findAll('li.text-positive')).toHaveLength(2)
    const weak = mount(PasswordChecklist, { props: { password: 'jane', email: 'jane@example.com' } })
    expect(weak.findAll('li.text-positive')).toHaveLength(0)
  })

  it('a loading button is busy and cannot be pressed twice', () => {
    const wrapper = mount(BaseButton, { props: { loading: true, variant: 'primary' }, slots: { default: 'Save' } })
    expect(wrapper.attributes('aria-busy')).toBe('true')
    expect(wrapper.attributes('disabled')).toBeDefined()
  })
})
