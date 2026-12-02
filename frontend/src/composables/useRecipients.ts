import { computed, ref } from 'vue'
import { ApiError } from '@/api/client'
import { recipientsApi, transactionsApi } from '@/api/endpoints'
import type { Recipient, Transaction } from '@/api/types'
import { useAuth } from '@/stores/auth'
import { useNewTransaction, type Counterparty } from '@/stores/newTransaction'

/** Shared by Home, Recipients and the new-transaction form, so a recipient saved anywhere shows everywhere. */
const saved = ref<Recipient[]>([])
const latest = ref<Transaction[]>([])
const loading = ref(false)
const error = ref('')

/** Whose data is cached; answers to requests made before the last reset are dropped. */
let cachedOwner: string | undefined
let generation = 0
/** The `recorded` count the cached transactions were read at; null when they must be read again. */
let latestAt: number | null = null

const RECENT_WINDOW = 20
const RECENT_MAX = 5

/**
 * Saved recipients and recent counterparties. "Recent" is derived from the latest transactions (no extra
 * endpoint): their IBANs, newest first, without the ones already saved. Those transactions are cached and
 * read again only after a new one is recorded, in the background: they never hold up the recipients list
 * nor show an error of their own.
 */
export function useRecipients() {
  const auth = useAuth()
  const newTransaction = useNewTransaction()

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
    const owner = auth.user?.id
    if (owner !== cachedOwner) {
      // Another account signed in on this tab: nothing of the previous one may show.
      resetRecipients()
      cachedOwner = owner
    }
    void loadLatest()
    const asked = generation
    loading.value = true
    error.value = ''
    try {
      const recipients = await recipientsApi.list()
      if (asked === generation) saved.value = recipients
    } catch (failure) {
      if (asked === generation) {
        error.value = failure instanceof ApiError ? failure.message : 'Could not load your recipients.'
      }
    } finally {
      if (asked === generation) loading.value = false
    }
  }

  async function loadLatest() {
    const recorded = newTransaction.recorded
    if (latestAt === recorded) return
    latestAt = recorded
    const asked = generation
    try {
      const page = await transactionsApi.list({ page: 0, size: RECENT_WINDOW, sort: 'createdAt,desc' })
      if (asked === generation && latestAt === recorded) latest.value = page.content
    } catch {
      if (asked === generation && latestAt === recorded) latestAt = null // only a shortcut: retry next time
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

/** Forgets the shared state: on a change of account, and between tests. */
export function resetRecipients() {
  saved.value = []
  latest.value = []
  loading.value = false
  error.value = ''
  cachedOwner = undefined
  latestAt = null
  generation++
}
