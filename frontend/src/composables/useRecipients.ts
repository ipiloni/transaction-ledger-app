import { computed, ref } from 'vue'
import { ApiError } from '@/api/client'
import { recipientsApi, transactionsApi } from '@/api/endpoints'
import type { Recipient, Transaction } from '@/api/types'
import type { Counterparty } from '@/stores/newTransaction'

/** Shared by Home, Recipients and the new-transaction form, so a recipient saved anywhere shows everywhere. */
const saved = ref<Recipient[]>([])
const latest = ref<Transaction[]>([])
const loading = ref(false)
const error = ref('')

const RECENT_WINDOW = 30
const RECENT_MAX = 5

/**
 * Saved recipients and recent counterparties. "Recent" is derived from the latest transactions (no extra
 * endpoint): their IBANs, newest first, without the ones already saved.
 */
export function useRecipients() {
  const recent = computed<Counterparty[]>(() => {
    const savedIbans = new Set(saved.value.map((recipient) => recipient.iban))
    const seen = new Set<string>()
    const result: Counterparty[] = []
    for (const transaction of latest.value) {
      const iban = transaction.counterpartyIban
      if (savedIbans.has(iban) || seen.has(iban)) continue
      seen.add(iban)
      result.push({ iban, name: transaction.counterpartyName ?? '' })
      if (result.length === RECENT_MAX) break
    }
    return result
  })

  async function load() {
    loading.value = true
    error.value = ''
    try {
      const [recipients, page] = await Promise.all([
        recipientsApi.list(),
        transactionsApi.list({ page: 0, size: RECENT_WINDOW, sort: 'createdAt,desc' }),
      ])
      saved.value = recipients
      latest.value = page.content
    } catch (failure) {
      error.value = failure instanceof ApiError ? failure.message : 'Could not load your recipients.'
    } finally {
      loading.value = false
    }
  }

  async function add(name: string, iban: string): Promise<Recipient> {
    const recipient = await recipientsApi.create(name, iban)
    saved.value = [...saved.value, recipient].sort((a, b) => a.name.localeCompare(b.name))
    return recipient
  }

  async function remove(id: string) {
    await recipientsApi.remove(id)
    saved.value = saved.value.filter((recipient) => recipient.id !== id)
  }

  return { saved, recent, loading, error, load, add, remove }
}

/** Test helper: forget the shared state between tests. */
export function resetRecipients() {
  saved.value = []
  latest.value = []
  loading.value = false
  error.value = ''
}
