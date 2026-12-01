import { mount } from '@vue/test-utils'
import { afterEach, describe, expect, it } from 'vitest'
import { nextTick } from 'vue'
import TransactionFilters from '@/components/transactions/TransactionFilters.vue'
import PasswordChecklist from '@/components/PasswordChecklist.vue'
import BaseButton from './BaseButton.vue'
import BaseDialog from './BaseDialog.vue'
import BasePagination from './BasePagination.vue'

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
})

describe('TransactionFilters', () => {
  it('applies a valid range and clears it', async () => {
    const wrapper = mount(TransactionFilters, { props: { from: '', to: '' } })
    const [from, to] = wrapper.findAll('input')
    await from!.setValue('2026-01-01')
    await to!.setValue('2026-01-31')
    await wrapper.find('form').trigger('submit')
    expect(wrapper.emitted('apply')).toEqual([[{ from: '2026-01-01', to: '2026-01-31' }]])

    await wrapper.setProps({ from: '2026-01-01', to: '2026-01-31' })
    await wrapper.findAll('button').find((button) => button.text() === 'Clear dates')!.trigger('click')
    expect(wrapper.emitted('apply')![1]).toEqual([{ from: '', to: '' }])
  })

  it('refuses an inverted range', async () => {
    const wrapper = mount(TransactionFilters, { props: { from: '', to: '' } })
    const [from, to] = wrapper.findAll('input')
    await from!.setValue('2026-02-01')
    await to!.setValue('2026-01-01')
    await wrapper.find('form').trigger('submit')
    expect(wrapper.emitted('apply')).toBeUndefined()
    expect(wrapper.find('[role="alert"]').text()).toMatch(/must not be after/)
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
