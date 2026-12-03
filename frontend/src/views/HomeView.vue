<script setup lang="ts">
/**
 * Home. Its question: "How is money moving, what moved last, and who do I deal with?"
 * Money in and out over a recent period, then the latest movements next to the saved and recent
 * counterparties, each one tap away from recording a new transaction with them.
 */
import { computed, onMounted, ref, watch } from 'vue'
import { ApiError } from '@/api/client'
import { transactionsApi } from '@/api/endpoints'
import type { Transaction } from '@/api/types'
import MoneyFlowCard from '@/components/home/MoneyFlowCard.vue'
import AddRecipientDialog from '@/components/recipients/AddRecipientDialog.vue'
import PayeeRow from '@/components/record/PayeeRow.vue'
import TransactionTable from '@/components/transactions/TransactionTable.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import { useRecipients } from '@/composables/useRecipients'
import { useAuth } from '@/stores/auth'
import { useNewTransaction } from '@/stores/newTransaction'

const LATEST = 5

const auth = useAuth()
const newTransaction = useNewTransaction()
const recipients = useRecipients()

const latest = ref<Transaction[]>([])
const loading = ref(true)
const error = ref('')
const fresh = ref(new Set<string>())
const adding = ref(false)

const firstName = computed(() => auth.user?.fullName.split(/\s+/)[0] ?? '')
/** Saved recipients first, then recent counterparties not saved yet; one fewer than the movements beside them,
 * so with the "Add recipient" row both cards end level. */
const shortcuts = computed(() =>
  [
    ...recipients.saved.value.map((recipient) => ({ key: recipient.id, name: recipient.name, iban: recipient.iban, tag: undefined })),
    ...recipients.recent.value.map((payee) => ({ key: payee.iban, name: payee.name, iban: payee.iban, tag: 'Recent' })),
  ].slice(0, LATEST - 1),
)

async function loadLatest() {
  error.value = ''
  try {
    const before = new Set(latest.value.map((row) => row.id))
    const page = await transactionsApi.list({ page: 0, size: LATEST, sort: 'createdAt,desc' })
    latest.value = page.content
    if (before.size) fresh.value = new Set(page.content.map((row) => row.id).filter((id) => !before.has(id)))
  } catch (failure) {
    error.value = failure instanceof ApiError ? failure.message : 'Could not load your activity.'
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadLatest()
  void recipients.load()
})

watch(
  () => newTransaction.recorded,
  () => {
    void loadLatest()
    void recipients.load()
  },
)
</script>

<template>
  <div>
    <h1 class="text-2xl font-medium tracking-tight">Hi, {{ firstName }}</h1>
    <p class="mt-1 text-muted">Your ledger at a glance</p>

    <div class="mt-6">
      <MoneyFlowCard />
    </div>

    <div class="mt-6 grid grid-cols-1 gap-6 lg:grid-cols-[minmax(0,1fr)_22rem]">
      <section aria-labelledby="latest-title">
        <div class="mb-3 flex h-9 items-center justify-between gap-4">
          <h2 id="latest-title" class="text-base font-medium">Recent activity</h2>
          <div class="flex items-center gap-4">
            <RouterLink :to="{ name: 'activity' }" class="flex items-center gap-1 font-medium text-muted hover:text-ink">
              <span class="text-trim">See all</span> <AppIcon name="chevron-right" :size="16" />
            </RouterLink>
            <!-- On phones the round button of the bottom bar does this. -->
            <div class="hidden lg:block">
              <BaseButton variant="primary" icon="plus" @click="newTransaction.open()">
                New transaction
              </BaseButton>
            </div>
          </div>
        </div>
        <TransactionTable compact :rows="latest" :loading="loading && !latest.length" :error="error" :highlight="fresh" @retry="loadLatest" />
      </section>

      <section class="flex flex-col" aria-labelledby="recipients-title">
        <div class="mb-3 flex h-9 items-center justify-between">
          <h2 id="recipients-title" class="text-base font-medium">Recipients</h2>
          <RouterLink :to="{ name: 'recipients' }" class="flex items-center gap-1 font-medium text-muted hover:text-ink">
            <span class="text-trim">Manage</span> <AppIcon name="chevron-right" :size="16" />
          </RouterLink>
        </div>
        <div class="flex flex-1 flex-col rounded-card border border-line bg-surface">
          <ul v-if="shortcuts.length" class="p-2">
            <li v-for="payee in shortcuts" :key="payee.key">
              <PayeeRow :name="payee.name" :iban="payee.iban" :tag="payee.tag" @select="newTransaction.open({ iban: payee.iban, name: payee.name })" />
            </li>
          </ul>
          <p v-else class="p-4 text-muted">Save the people and companies you deal with often.</p>
          <div class="mt-auto border-t border-rule p-2">
            <button
              type="button"
              class="flex w-full items-center gap-3 rounded-control px-2 py-2 font-medium transition-colors duration-(--duration-fast) hover:bg-hover"
              @click="adding = true"
            >
              <span class="grid size-9 place-items-center rounded-full border border-dashed border-control text-muted">
                <AppIcon name="plus" :size="18" />
              </span>
              Add recipient
            </button>
          </div>
        </div>
      </section>
    </div>

    <AddRecipientDialog v-model:open="adding" />
  </div>
</template>
