<script setup lang="ts">
/**
 * Activity: the full statement. Its question: "What moved in my account in this period?"
 * The filters (dates, direction) and the export of what they select, then the statement (sortable,
 * paged, grouped by day); filters live in the URL, so the export always matches what is on screen.
 */
import { computed, watch } from 'vue'
import ExportButton from '@/components/transactions/ExportButton.vue'
import TransactionFilters from '@/components/transactions/TransactionFilters.vue'
import TransactionTable from '@/components/transactions/TransactionTable.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BasePagination from '@/components/ui/BasePagination.vue'
import { MAX_PAGE, PAGE_SIZES, useTransactions } from '@/composables/useTransactions'
import { useNewTransaction } from '@/stores/newTransaction'
import { dayStart, formatDate } from '@/utils/format'

const { view, data, loading, error, load, update, reloadMarkingNew, freshIds } = useTransactions()
const newTransaction = useNewTransaction()

const filtered = computed(() => view.value.from !== '' || view.value.to !== '' || view.value.direction !== '')
const total = computed(() => data.value?.totalElements ?? 0)

const summary = computed(() => {
  if (!data.value) return ' '
  const noun = { '': 'transaction', CREDIT: 'received transaction', DEBIT: 'sent transaction' }[view.value.direction]
  const count = `${new Intl.NumberFormat('en-GB').format(total.value)} ${noun}${total.value === 1 ? '' : 's'}`
  const { from, to } = view.value
  if (from && to) return `${count} from ${formatDate(dayStart(from))} to ${formatDate(dayStart(to))}`
  if (from) return `${count} since ${formatDate(dayStart(from))}`
  if (to) return `${count} up to ${formatDate(dayStart(to))}`
  return `${count} in total`
})

// A transaction recorded from the dialog shows up here without a reload.
watch(() => newTransaction.recorded, () => void reloadMarkingNew())
</script>

<template>
  <div>
    <div class="flex items-start justify-between gap-4">
      <div>
        <h1 class="text-2xl font-medium tracking-tight">Activity</h1>
        <p class="num mt-1 min-h-5 text-muted" aria-live="polite">{{ summary }}</p>
      </div>
      <!-- On phones the round button of the bottom bar does this. -->
      <div class="hidden lg:block">
        <BaseButton variant="primary" icon="plus" @click="newTransaction.open()">
          New transaction
        </BaseButton>
      </div>
    </div>

    <div class="mt-6 mb-4">
      <TransactionFilters
        :from="view.from"
        :to="view.to"
        :direction="view.direction"
        @apply="update($event)"
        @direction="update({ direction: $event })"
      >
        <ExportButton :view="view" :total="total" :loading="loading" />
      </TransactionFilters>
    </div>

    <TransactionTable
      :rows="data?.content ?? []"
      :sort="view.sort"
      :loading="loading"
      :error="error"
      :filtered="filtered"
      :highlight="freshIds"
      @sort="update({ sort: $event })"
      @retry="load"
    >
      <template v-if="data && total > 0" #footer>
        <BasePagination
          :page="view.page"
          :size="view.size"
          :total="total"
          :sizes="PAGE_SIZES"
          :max-page="MAX_PAGE"
          @page="update({ page: $event })"
          @size="update({ size: $event })"
        />
      </template>
    </TransactionTable>
  </div>
</template>
