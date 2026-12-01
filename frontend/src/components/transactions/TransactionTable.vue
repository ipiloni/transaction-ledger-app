<script setup lang="ts">
/** The ledger: rows grouped by day like a bank statement when sorted by date, in the shared table format. */
import { computed } from 'vue'
import type { SortOption, Transaction } from '@/api/types'
import BaseTable, { type Column, type SortState } from '@/components/ui/BaseTable.vue'
import { dayLabel, formatAmount, formatTime, groupIban } from '@/utils/format'

const props = defineProps<{
  rows: Transaction[]
  sort: SortOption
  loading: boolean
  error: string
  filtered: boolean
  highlight: Set<string>
}>()
const emit = defineEmits<{ sort: [sort: SortOption]; retry: [] }>()

const columns: Column[] = [
  { key: 'createdAt', label: 'Date', sortField: 'createdAt' },
  { key: 'description', label: 'Description', cardTitle: true },
  { key: 'counterpartyIban', label: 'Counterparty IBAN' },
  { key: 'currency', label: 'Currency', hideOnCard: true },
  { key: 'amount', label: 'Amount', align: 'right', sortField: 'amount' },
]

const sortState = computed<SortState>(() => {
  const [field = 'createdAt', direction] = props.sort.split(',')
  return { field, direction: direction === 'asc' ? 'asc' : 'desc' }
})

/** Day groups only make sense when rows are in date order. */
const groupBy = computed(() => (sortState.value.field === 'createdAt' ? (row: Transaction) => dayLabel(row.createdAt) : undefined))

function toggle(field: string) {
  const sameField = sortState.value.field === field
  const direction = sameField && sortState.value.direction === 'desc' ? 'asc' : 'desc'
  emit('sort', `${field},${direction}` as SortOption)
}

const emptyText = computed(() =>
  props.filtered ? 'No transactions between these dates.' : 'No transactions yet. Record your first one with “New transaction”.',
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
    @sort="toggle"
    @retry="emit('retry')"
  >
    <template #cell-createdAt="{ row }">
      <span class="num text-muted">{{ groupBy ? formatTime(row.createdAt) : dayLabel(row.createdAt) }}</span>
    </template>
    <template #cell-description="{ row }">
      <span class="line-clamp-2 break-words">{{ row.description }}</span>
    </template>
    <template #cell-counterpartyIban="{ row }">
      <span class="font-mono text-[13px] text-muted md:whitespace-nowrap">{{ groupIban(row.counterpartyIban) }}</span>
    </template>
    <template #cell-currency="{ row }">
      <span class="text-muted">{{ row.currency }}</span>
    </template>
    <template #cell-amount="{ row }">
      <span class="num whitespace-nowrap" :class="row.direction === 'CREDIT' ? 'text-primary' : 'text-ink'">
        <span class="sr-only">{{ row.direction === 'CREDIT' ? 'Incoming' : 'Outgoing' }} </span>
        <span aria-hidden="true">{{ row.direction === 'CREDIT' ? '+' : '−' }}</span>{{ formatAmount(row.amount) }}
        <span class="text-xs text-muted md:hidden"> {{ row.currency }}</span>
      </span>
    </template>
    <template #footer>
      <slot name="footer" />
    </template>
  </BaseTable>
</template>
