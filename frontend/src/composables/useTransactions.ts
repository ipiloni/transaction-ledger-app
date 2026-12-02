import { computed, ref, watch } from 'vue'
import { useRoute, useRouter, type LocationQuery } from 'vue-router'
import { ApiError } from '@/api/client'
import { transactionsApi } from '@/api/endpoints'
import type { Direction, Page, SortOption, Transaction, TransactionQuery } from '@/api/types'
import { dayEnd, dayStart } from '@/utils/format'

export const PAGE_SIZES = [10, 20, 50] as const
/** The deepest page the API serves (TransactionApi.MAX_PAGE). */
export const MAX_PAGE = 1000
const SORTS: SortOption[] = ['createdAt,desc', 'createdAt,asc', 'amount,desc', 'amount,asc']
const DEFAULTS = { page: 0, size: 20, sort: 'createdAt,desc' as SortOption, from: '', to: '', direction: '' as const }
/** The URL says "received" / "sent"; the API says CREDIT / DEBIT. */
const TYPES: Record<string, Direction> = { received: 'CREDIT', sent: 'DEBIT' }
const LOCAL_DATE = /^\d{4}-\d{2}-\d{2}$/

/** The list's state as the URL shows it; dates are local calendar days ("2026-01-31"). */
export interface LedgerView {
  page: number
  size: number
  sort: SortOption
  from: string
  to: string
  /** '' for both. */
  direction: Direction | ''
}

/** Reads the URL query defensively: anything hand-edited or invalid falls back to the default. */
export function viewFromQuery(query: LocationQuery): LedgerView {
  const text = (key: string) => (typeof query[key] === 'string' ? (query[key] as string) : '')
  const page = Number.parseInt(text('page'), 10)
  const size = Number.parseInt(text('size'), 10)
  const sort = text('sort') as SortOption
  return {
    page: Number.isInteger(page) && page >= 0 && page <= MAX_PAGE ? page : DEFAULTS.page,
    size: (PAGE_SIZES as readonly number[]).includes(size) ? size : DEFAULTS.size,
    sort: SORTS.includes(sort) ? sort : DEFAULTS.sort,
    from: LOCAL_DATE.test(text('from')) ? text('from') : '',
    to: LOCAL_DATE.test(text('to')) ? text('to') : '',
    direction: TYPES[text('type')] ?? DEFAULTS.direction,
  }
}

/** Only non-default values go into the URL, so a plain /?page=2 stays short. */
export function queryFromView(view: LedgerView): Record<string, string> {
  const query: Record<string, string> = {}
  if (view.page !== DEFAULTS.page) query.page = String(view.page)
  if (view.size !== DEFAULTS.size) query.size = String(view.size)
  if (view.sort !== DEFAULTS.sort) query.sort = view.sort
  if (view.from) query.from = view.from
  if (view.to) query.to = view.to
  if (view.direction) query.type = view.direction === 'CREDIT' ? 'received' : 'sent'
  return query
}

/** Local calendar days → the inclusive instants the API filters on. */
export function apiQuery(view: LedgerView): TransactionQuery {
  return {
    page: view.page,
    size: view.size,
    sort: view.sort,
    from: view.from ? dayStart(view.from) : undefined,
    to: view.to ? dayEnd(view.to) : undefined,
    direction: view.direction || undefined,
  }
}

/**
 * The CSV's file name says what it holds, so several exports never overwrite or get mixed up:
 * ledger-transactions-2026-06-01-to-2026-11-30-received.csv, ledger-transactions-all-as-of-2026-12-02.csv.
 * Only validated values go in (local days, a fixed direction word), so the name is always file-safe.
 */
export function exportFileName(view: LedgerView, today = new Date()): string {
  const day = (date: Date) =>
    `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
  let range = `all-as-of-${day(today)}`
  if (view.from && view.to) range = `${view.from}-to-${view.to}`
  else if (view.from) range = `from-${view.from}`
  else if (view.to) range = `until-${view.to}`
  const direction = { '': '', CREDIT: '-received', DEBIT: '-sent' }[view.direction]
  return `ledger-transactions-${range}${direction}.csv`
}

/**
 * The transaction history: filters, sort and page live in the URL (shareable, survive a reload, work
 * with back/forward); every change refetches from the server, which does the filtering and sorting.
 */
export function useTransactions() {
  const route = useRoute()
  const router = useRouter()

  const view = computed(() => viewFromQuery(route.query))
  const data = ref<Page<Transaction> | null>(null)
  const loading = ref(false)
  const error = ref('')
  /** Ids of rows that just arrived, so the table can highlight them once. */
  const freshIds = ref(new Set<string>())
  let latestRequest = 0

  async function load() {
    const requestId = ++latestRequest
    loading.value = true
    error.value = ''
    try {
      const page = await transactionsApi.list(apiQuery(view.value))
      if (requestId === latestRequest) data.value = page // ignore answers to superseded requests
    } catch (failure) {
      if (requestId !== latestRequest) return
      error.value = failure instanceof ApiError ? failure.message : 'Could not load your transactions.'
    } finally {
      if (requestId === latestRequest) loading.value = false
    }
  }

  function update(changes: Partial<LedgerView>) {
    // Any change other than the page itself starts again from the first page.
    const next = { ...view.value, ...changes, page: 'page' in changes ? (changes.page ?? 0) : 0 }
    return router.replace({ query: queryFromView(next) })
  }

  /** After money moved: reload the current view and mark the rows that were not there before. */
  async function reloadMarkingNew() {
    const before = new Set((data.value?.content ?? []).map((row) => row.id))
    await load()
    freshIds.value = new Set((data.value?.content ?? []).map((row) => row.id).filter((id) => !before.has(id)))
  }

  // React to the URL only while this screen is shown: leaving it changes the query too, and that
  // must not trigger one last pointless request.
  const ownRoute = route.name
  watch(
    () => (route.name === ownRoute ? JSON.stringify(view.value) : null),
    (key) => {
      if (key !== null) void load()
    },
    { immediate: true },
  )

  return { view, data, loading, error, load, update, reloadMarkingNew, freshIds }
}
