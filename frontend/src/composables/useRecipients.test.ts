import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { recipientsApi, transactionsApi } from '@/api/endpoints'
import type { Page, Recipient, Transaction, User } from '@/api/types'
import { resetRecipients, useRecipients } from '@/composables/useRecipients'
import { useAuth } from '@/stores/auth'
import { useNewTransaction } from '@/stores/newTransaction'

const user = (id: string): User => ({ id, email: `${id}@example.com`, fullName: 'Jane Doe', createdAt: '2026-01-01T00:00:00Z' })
const recipient = (iban: string): Recipient => ({ id: iban, name: 'Saved', iban, createdAt: '2026-01-01T00:00:00Z' })
const tx = (iban: string): Transaction =>
  ({ id: iban, counterpartyIban: iban, counterpartyName: null, amount: '1.00' }) as unknown as Transaction
const page = (content: Transaction[]): Page<Transaction> =>
  ({ content, page: 0, size: 20, totalElements: content.length, totalPages: 1, first: true, last: true })

function deferred<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>((done) => (resolve = done))
  return { promise, resolve }
}

beforeEach(() => {
  setActivePinia(createPinia())
  resetRecipients()
  useAuth().user = user('alice')
})

afterEach(() => vi.restoreAllMocks())

describe('useRecipients', () => {
  it('reads the latest 20 transactions once and again only after a new one is recorded', async () => {
    vi.spyOn(recipientsApi, 'list').mockResolvedValue([recipient('SAVED')])
    const list = vi.spyOn(transactionsApi, 'list').mockResolvedValue(page([tx('SAVED'), tx('NEW1'), tx('NEW1'), tx('NEW2')]))
    const recipients = useRecipients()

    await recipients.load()
    await recipients.load()
    expect(list).toHaveBeenCalledTimes(1)
    expect(list).toHaveBeenCalledWith({ page: 0, size: 20, sort: 'createdAt,desc' })
    expect(recipients.recent.value.map((counterparty) => counterparty.iban)).toEqual(['NEW1', 'NEW2'])

    useNewTransaction().markRecorded()
    await recipients.load()
    expect(list).toHaveBeenCalledTimes(2)
  })

  it('shows the recipients without waiting for the transactions, which fail silently', async () => {
    vi.spyOn(recipientsApi, 'list').mockResolvedValue([recipient('SAVED')])
    const slow = deferred<Page<Transaction>>()
    const list = vi
      .spyOn(transactionsApi, 'list')
      .mockResolvedValue(page([]))
      .mockReturnValueOnce(slow.promise)
      .mockRejectedValueOnce(new Error('down'))
    const recipients = useRecipients()

    await recipients.load()
    expect(recipients.saved.value).toHaveLength(1)
    expect(recipients.loading.value).toBe(false)

    useNewTransaction().markRecorded()
    await recipients.load()
    expect(recipients.error.value).toBe('')
    await recipients.load() // the failed read is retried
    expect(list).toHaveBeenCalledTimes(3)
    slow.resolve(page([tx('OLD')]))
  })

  it("never shows the previous account's data after another account signs in", async () => {
    const aliceRecipients = deferred<Recipient[]>()
    const aliceLatest = deferred<Page<Transaction>>()
    vi.spyOn(recipientsApi, 'list').mockReturnValueOnce(aliceRecipients.promise).mockResolvedValueOnce([])
    vi.spyOn(transactionsApi, 'list').mockReturnValueOnce(aliceLatest.promise).mockResolvedValueOnce(page([]))
    const recipients = useRecipients()

    const aliceLoad = recipients.load()
    useAuth().user = user('bob')
    await recipients.load()
    aliceRecipients.resolve([recipient('ALICE')])
    aliceLatest.resolve(page([tx('ALICE-PAYEE')]))
    await aliceLoad

    expect(recipients.saved.value).toEqual([])
    expect(recipients.recent.value).toEqual([])
  })
})
