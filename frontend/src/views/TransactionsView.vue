<script setup lang="ts">
/**
 * The ledger screen. Its question: "What moved in my account in this period?"
 * Title row with the main job (record a transaction), the date filter, then the statement.
 */
import { computed, ref } from 'vue'
import type { Transaction } from '@/api/types'
import TransactionFilters from '@/components/transactions/TransactionFilters.vue'
import TransactionForm from '@/components/transactions/TransactionForm.vue'
import TransactionTable from '@/components/transactions/TransactionTable.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BaseDialog from '@/components/ui/BaseDialog.vue'
import BasePagination from '@/components/ui/BasePagination.vue'
import { PAGE_SIZES, useTransactions } from '@/composables/useTransactions'
import AppLayout from '@/layouts/AppLayout.vue'
import { useToasts } from '@/stores/toasts'
import { dayStart, formatDate } from '@/utils/format'

const { view, data, loading, error, load, update, showCreated, freshIds } = useTransactions()
const toasts = useToasts()
const creating = ref(false)
/** Re-mounting the form each time it opens gives every new transaction a fresh Idempotency-Key. */
const formKey = ref(0)

const filtered = computed(() => view.value.from !== '' || view.value.to !== '')
const total = computed(() => data.value?.totalElements ?? 0)

const summary = computed(() => {
  if (!data.value) return ' '
  const count = `${new Intl.NumberFormat('en-GB').format(total.value)} ${total.value === 1 ? 'transaction' : 'transactions'}`
  const { from, to } = view.value
  if (from && to) return `${count} from ${formatDate(dayStart(from))} to ${formatDate(dayStart(to))}`
  if (from) return `${count} since ${formatDate(dayStart(from))}`
  if (to) return `${count} up to ${formatDate(dayStart(to))}`
  return `${count} in total`
})

function openForm() {
  formKey.value++
  creating.value = true
}

async function onCreated(transaction: Transaction) {
  creating.value = false
  toasts.success('Transaction recorded.')
  await showCreated(transaction)
}
</script>

<template>
  <AppLayout>
    <div class="flex flex-wrap items-start justify-between gap-4">
      <div>
        <h1 class="text-2xl font-medium tracking-tight">Transactions</h1>
        <p class="num mt-1 min-h-5 text-muted" aria-live="polite">{{ summary }}</p>
      </div>
      <BaseButton variant="primary" @click="openForm">
        <svg viewBox="0 0 16 16" class="size-4" fill="none" stroke="currentColor" stroke-width="1.75" aria-hidden="true">
          <path d="M8 3v10M3 8h10" stroke-linecap="round" />
        </svg>
        New transaction
      </BaseButton>
    </div>

    <div class="mt-6 mb-4">
      <TransactionFilters :from="view.from" :to="view.to" @apply="update($event)" />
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
          @page="update({ page: $event })"
          @size="update({ size: $event })"
        />
      </template>
    </TransactionTable>

    <BaseDialog v-model:open="creating" title="New transaction" description="Record a payment you made or received.">
      <TransactionForm :key="formKey" @created="onCreated" @cancel="creating = false" />
    </BaseDialog>
  </AppLayout>
</template>
