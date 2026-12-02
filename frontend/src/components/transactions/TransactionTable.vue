<script setup lang="ts">
/** The ledger: rows grouped by day like a bank statement when sorted by date, in the shared table format. */
import { computed } from 'vue'
import type { SortOption, Transaction } from '@/api/types'
import BaseTable, { type Column, type SortState } from '@/components/ui/BaseTable.vue'
import { dayLabel, formatAmount, formatTime, groupIban } from '@/utils/format'

const props = withDefaults(
  defineProps<{
    rows: Transaction[]
    sort?: SortOption
    loading: boolean
    error: string
    filtered?: boolean
    highlight?: Set<string>
    /** Fixed newest-first list (Home): no sorting controls, fewer skeleton rows. */
    compact?: boolean
  }>(),
  { sort: 'createdAt,desc', filtered: false, highlight: () => new Set<string>(), compact: false },
)
const emit = defineEmits<{ sort: [sort: SortOption]; retry: [] }>()
const DEFAULT_SORT: SortOption = 'createdAt,desc'

const columns = computed<Column[]>(() => [
  { key: 'createdAt', label: 'Date', sortField: props.compact ? undefined : 'createdAt', hideOnCard: props.compact },
  { key: 'description', label: 'Description', cardTitle: true },
  { key: 'counterpartyIban', label: 'Counterparty IBAN', cardLabel: 'IBAN', hideOnCard: props.compact },
  { key: 'currency', label: 'Currency', hideOnCard: true },
  { key: 'amount', label: 'Amount', align: 'right', sortField: props.compact ? undefined : 'amount', cardAside: true },
])

/** "Sent to Northside Lettings", "Received from Ledger", or just the direction for an unnamed account. */
function party(row: Transaction): string {
  const verb = row.direction === 'CREDIT' ? 'Received' : 'Sent'
  if (!row.counterpartyName) return verb
  return `${verb} ${row.direction === 'CREDIT' ? 'from' : 'to'} ${row.counterpartyName}`
}

const sortState = computed<SortState>(() => {
  const [field = 'createdAt', direction] = props.sort.split(',')
  return { field, direction: direction === 'asc' ? 'asc' : 'desc' }
})

/**
 * In date order rows group by day, like a statement. In amount order the server sorts within each
 * currency (amounts in different currencies are not comparable), so rows group by currency.
 */
const groupBy = computed(() =>
  sortState.value.field === 'createdAt' ? (row: Transaction) => dayLabel(row.createdAt) : (row: Transaction) => row.currency,
)

/**
 * Each click on a column: ascending, then descending, then back to the normal order (newest first).
 * Date's descending order is the normal order itself, so on Date the cycle is just ascending/normal.
 */
function toggle(field: string) {
  const { field: current, direction } = sortState.value
  let next: SortOption
  if (current !== field) next = `${field},asc` as SortOption
  else if (direction === 'asc') next = `${field},desc` as SortOption
  else next = DEFAULT_SORT
  if (next === props.sort) next = `${field},asc` as SortOption
  emit('sort', next)
}

const emptyText = computed(() =>
  props.filtered ? 'No transactions match these filters.' : 'No transactions yet. Money you send or receive shows up here.',
)
</script>

<template>
  <BaseTable
    caption="Your transactions"
    :columns="columns"
    :rows="rows"
    row-key="id"
    :loading="loading"
    :error="error"
    :empty-text="emptyText"
    :sort="sortState"
    :group-by="groupBy"
    :highlight="highlight"
    :skeleton-rows="compact ? 5 : 6"
    @sort="toggle"
    @retry="emit('retry')"
  >
    <template #cell-createdAt="{ row }">
      <span class="num text-muted">{{ sortState.field === 'createdAt' ? formatTime(row.createdAt) : dayLabel(row.createdAt) }}</span>
    </template>
    <template #cell-description="{ row }">
      <span class="block min-w-0">
        <span class="line-clamp-2 break-words">{{ row.description }}</span>
        <span class="block truncate text-xs font-normal text-muted">{{ party(row) }}</span>
      </span>
    </template>
    <template #cell-counterpartyIban="{ row }">
      <span class="font-mono text-[13px] text-muted md:whitespace-nowrap">{{ groupIban(row.counterpartyIban) }}</span>
    </template>
    <template #cell-currency="{ row }">
      <span class="text-muted">{{ row.currency }}</span>
    </template>
    <template #cell-amount="{ row }">
      <span class="num whitespace-nowrap" :class="row.direction === 'CREDIT' ? 'text-primary' : 'text-ink'">
        <span class="sr-only">{{ row.direction === 'CREDIT' ? 'Received' : 'Sent' }} </span>
        <span aria-hidden="true">{{ row.direction === 'CREDIT' ? '+' : '−' }}</span>{{ formatAmount(row.amount) }}
        <span class="text-xs text-muted md:hidden"> {{ row.currency }}</span>
      </span>
    </template>
    <template v-if="$slots.footer" #footer>
      <slot name="footer" />
    </template>
  </BaseTable>
</template>
