import { describe, expect, it } from 'vitest'
import { apiQuery, queryFromView, viewFromQuery } from './useTransactions'

describe('ledger view <-> URL', () => {
  it('uses defaults for an empty or hand-edited query', () => {
    expect(viewFromQuery({})).toEqual({ page: 0, size: 20, sort: 'createdAt,desc', from: '', to: '' })
    expect(viewFromQuery({ page: '-3', size: '1000', sort: 'password,asc', from: 'yesterday', to: '2026-13' })).toEqual({
      page: 0,
      size: 20,
      sort: 'createdAt,desc',
      from: '',
      to: '',
    })
  })

  it('reads valid values', () => {
    expect(viewFromQuery({ page: '2', size: '50', sort: 'amount,asc', from: '2026-01-01', to: '2026-01-31' })).toEqual({
      page: 2,
      size: 50,
      sort: 'amount,asc',
      from: '2026-01-01',
      to: '2026-01-31',
    })
  })

  it('writes only non-default values, and round-trips', () => {
    expect(queryFromView({ page: 0, size: 20, sort: 'createdAt,desc', from: '', to: '' })).toEqual({})
    const view = { page: 3, size: 10, sort: 'amount,desc' as const, from: '2026-01-01', to: '' }
    expect(viewFromQuery(queryFromView(view))).toEqual(view)
  })

  it('sends inclusive instants for the chosen local days', () => {
    const query = apiQuery({ page: 1, size: 20, sort: 'createdAt,desc', from: '2026-01-01', to: '2026-01-31' })
    expect(new Date(query.from!).getTime()).toBe(new Date(2026, 0, 1).getTime())
    expect(new Date(query.to!).getTime()).toBe(new Date(2026, 0, 31, 23, 59, 59, 999).getTime())
    expect(apiQuery({ page: 0, size: 20, sort: 'createdAt,desc', from: '', to: '' }).from).toBeUndefined()
  })
})
