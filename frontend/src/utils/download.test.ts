import { afterEach, describe, expect, it, vi } from 'vitest'
import { saveFile } from './download'

afterEach(() => vi.useRealTimers())

describe('saveFile', () => {
  it('downloads through a temporary link and releases the object URL afterwards', () => {
    vi.useFakeTimers()
    const create = vi.fn(() => 'blob:ledger/1')
    const revoke = vi.fn()
    Object.assign(URL, { createObjectURL: create, revokeObjectURL: revoke })
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})

    const file = new Blob(['date\r\n'], { type: 'text/csv' })
    saveFile(file, 'ledger-transactions-all.csv')

    expect(create).toHaveBeenCalledWith(file)
    expect(click).toHaveBeenCalledTimes(1)
    const clicked = click.mock.contexts[0] as HTMLAnchorElement
    expect(clicked.download).toBe('ledger-transactions-all.csv')
    expect(clicked.href).toBe('blob:ledger/1')
    expect(document.querySelector('a[download]')).toBeNull() // the link does not stay in the page
    expect(revoke).not.toHaveBeenCalled()
    vi.runAllTimers()
    expect(revoke).toHaveBeenCalledWith('blob:ledger/1')
  })
})
