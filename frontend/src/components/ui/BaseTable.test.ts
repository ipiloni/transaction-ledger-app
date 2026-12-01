import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import BaseTable, { type Column } from './BaseTable.vue'

const columns: Column[] = [
  { key: 'day', label: 'Date', sortField: 'createdAt' },
  { key: 'name', label: 'Description', cardTitle: true },
  { key: 'amount', label: 'Amount', align: 'right', sortField: 'amount' },
]
const rows = [
  { id: 'a', day: 'Mon', name: 'Rent', amount: '1,250.00' },
  { id: 'b', day: 'Mon', name: 'Coffee', amount: '3.20' },
  { id: 'c', day: 'Tue', name: 'Salary', amount: '3,480.00' },
]

function mountTable(props: Record<string, unknown> = {}) {
  return mount(BaseTable, {
    props: { caption: 'Test table', columns, rows, rowKey: 'id', sort: { field: 'createdAt', direction: 'desc' }, ...props },
  })
}

describe('BaseTable', () => {
  it('renders headers with aria-sort and right-aligned numeric columns', () => {
    const table = mountTable()
    const headers = table.findAll('thead th')
    expect(headers.map((header) => header.attributes('aria-sort'))).toEqual(['descending', undefined, 'none'])
    expect(headers[2]!.classes()).toContain('text-right')
    expect(table.find('caption').text()).toBe('Test table')
  })

  it('asks the parent to sort; it never sorts the rows itself', async () => {
    const table = mountTable()
    await table.findAll('thead button')[1]!.trigger('click')
    expect(table.emitted('sort')).toEqual([['amount']])
    expect(table.findAll('tbody tr').map((row) => row.text())[0]).toContain('Rent')
  })

  it('groups consecutive rows under one header per group', () => {
    const table = mountTable({ groupBy: (row: { day: string }) => row.day })
    const groupHeaders = table.findAll('th[scope="rowgroup"]').map((header) => header.text())
    expect(groupHeaders).toEqual(['Mon', 'Tue'])
  })

  it('keeps the frame for loading, empty and error states', async () => {
    const loading = mountTable({ rows: [], loading: true })
    expect(loading.findAll('tbody tr')).toHaveLength(6)
    expect(loading.attributes('aria-busy')).toBe('true')

    const empty = mountTable({ rows: [], emptyText: 'No transactions yet.' })
    expect(empty.text()).toContain('No transactions yet.')

    const failed = mountTable({ rows: [], error: 'Could not load.' })
    expect(failed.find('[role="alert"]').text()).toContain('Could not load.')
    await failed.find('[role="alert"] button').trigger('click')
    expect(failed.emitted('retry')).toHaveLength(1)
  })

  it('shows the same rows as labelled cards for phones, with sort chips', async () => {
    const table = mountTable()
    const cards = table.findAll('li')
    expect(cards).toHaveLength(3)
    expect(cards[0]!.find('dl').text()).toContain('Amount')
    const chips = table.findAll('[role="group"] button')
    expect(chips.map((chip) => chip.attributes('aria-pressed'))).toEqual(['true', 'false'])
    await chips[1]!.trigger('click')
    expect(table.emitted('sort')).toEqual([['amount']])
  })

  it('marks highlighted rows', () => {
    const table = mountTable({ highlight: new Set(['c']) })
    expect(table.findAll('tbody tr')[2]!.classes()).toContain('bg-tint/40')
  })
})
