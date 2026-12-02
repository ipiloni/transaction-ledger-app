import { describe, expect, it } from 'vitest'
import { apiQuery, exportFileName, queryFromView, viewFromQuery, type LedgerView } from './useTransactions'

const DEFAULT_VIEW: LedgerView = { page: 0, size: 20, sort: 'createdAt,desc', from: '', to: '', direction: '' }

describe('ledger view <-> URL', () => {
  it('uses defaults for an empty or hand-edited query', () => {
    expect(viewFromQuery({})).toEqual(DEFAULT_VIEW)
    expect(
      viewFromQuery({ page: '-3', size: '1000', sort: 'password,asc', from: 'yesterday', to: '2026-13', type: 'CREDIT' }),
    ).toEqual(DEFAULT_VIEW)
    expect(viewFromQuery({ page: '1001' }).page).toBe(0) // deeper than the API serves
    expect(viewFromQuery({ page: '1000' }).page).toBe(1000)
  })

  it('reads valid values', () => {
    expect(
      viewFromQuery({ page: '2', size: '50', sort: 'amount,asc', from: '2026-01-01', to: '2026-01-31', type: 'received' }),
    ).toEqual({ page: 2, size: 50, sort: 'amount,asc', from: '2026-01-01', to: '2026-01-31', direction: 'CREDIT' })
    expect(viewFromQuery({ type: 'sent' }).direction).toBe('DEBIT')
  })

  it('writes only non-default values, and round-trips', () => {
    expect(queryFromView(DEFAULT_VIEW)).toEqual({})
    const view: LedgerView = { page: 3, size: 10, sort: 'amount,desc', from: '2026-01-01', to: '', direction: 'DEBIT' }
    expect(queryFromView(view)).toMatchObject({ type: 'sent' })
    expect(viewFromQuery(queryFromView(view))).toEqual(view)
  })

  it('sends inclusive instants for the chosen local days, and the direction only when set', () => {
    const query = apiQuery({ ...DEFAULT_VIEW, page: 1, from: '2026-01-01', to: '2026-01-31', direction: 'CREDIT' })
    expect(new Date(query.from!).getTime()).toBe(new Date(2026, 0, 1).getTime())
    expect(new Date(query.to!).getTime()).toBe(new Date(2026, 0, 31, 23, 59, 59, 999).getTime())
    expect(query.direction).toBe('CREDIT')
    const plain = apiQuery(DEFAULT_VIEW)
    expect(plain.from).toBeUndefined()
    expect(plain.direction).toBeUndefined()
  })

  it('names the export after what it holds', () => {
    const today = new Date(2026, 11, 2)
    expect(exportFileName(DEFAULT_VIEW, today)).toBe('ledger-transactions-all-as-of-2026-12-02.csv')
    expect(exportFileName({ ...DEFAULT_VIEW, from: '2026-06-01', to: '2026-11-30', direction: 'CREDIT' }, today)).toBe(
      'ledger-transactions-2026-06-01-to-2026-11-30-received.csv',
    )
    expect(exportFileName({ ...DEFAULT_VIEW, from: '2026-06-01', direction: 'DEBIT' }, today)).toBe('ledger-transactions-from-2026-06-01-sent.csv')
    expect(exportFileName({ ...DEFAULT_VIEW, to: '2026-11-30' }, today)).toBe('ledger-transactions-until-2026-11-30.csv')
  })
})
