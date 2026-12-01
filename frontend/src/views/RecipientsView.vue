<script setup lang="ts">
/**
 * Recipients. Its question: "Who do I deal with, and how do I record a movement with them again?"
 * The saved counterparties in the shared table format; each row starts a new transaction in one tap or
 * is removed after an inline confirmation (never a browser dialog).
 */
import { computed, onMounted, ref } from 'vue'
import { ApiError } from '@/api/client'
import type { Recipient } from '@/api/types'
import AddRecipientDialog from '@/components/recipients/AddRecipientDialog.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BaseTable, { type Column } from '@/components/ui/BaseTable.vue'
import { useRecipients } from '@/composables/useRecipients'
import AppLayout from '@/layouts/AppLayout.vue'
import { useNewTransaction } from '@/stores/newTransaction'
import { useToasts } from '@/stores/toasts'
import { formatDate, groupIban } from '@/utils/format'

const recipients = useRecipients()
const newTransaction = useNewTransaction()
const toasts = useToasts()
const adding = ref(false)
const confirming = ref<string | null>(null)
const deleting = ref<string | null>(null)

const columns: Column[] = [
  { key: 'name', label: 'Name', cardTitle: true },
  { key: 'iban', label: 'IBAN' },
  { key: 'createdAt', label: 'Added' },
  { key: 'actions', label: 'Actions', align: 'right', cardAside: true },
]

const rows = computed(() => recipients.saved.value)
const summary = computed(() => {
  const count = recipients.saved.value.length
  return count === 1 ? '1 saved recipient' : `${count} saved recipients`
})

async function remove(recipient: Recipient) {
  deleting.value = recipient.id
  try {
    await recipients.remove(recipient.id)
    toasts.success(`${recipient.name} removed.`)
  } catch (failure) {
    toasts.error(failure instanceof ApiError ? failure.message : 'Could not remove the recipient.')
  } finally {
    deleting.value = null
    confirming.value = null
  }
}

onMounted(() => void recipients.load())
</script>

<template>
  <AppLayout>
    <div class="max-w-4xl">
      <div class="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 class="text-2xl font-medium tracking-tight">Recipients</h1>
          <p class="num mt-1 min-h-5 text-muted">{{ recipients.loading.value && !rows.length ? ' ' : summary }}</p>
        </div>
        <BaseButton @click="adding = true">
          <AppIcon name="plus" :size="18" />
          Add recipient
        </BaseButton>
      </div>

      <div class="mt-6">
        <BaseTable
          caption="Your saved recipients"
          :columns="columns"
          :rows="rows"
          row-key="id"
          :loading="recipients.loading.value && !rows.length"
          :error="recipients.error.value"
          empty-text="No recipients yet. Save the people and companies you deal with often."
          :skeleton-rows="4"
          @retry="recipients.load"
        >
          <template #cell-name="{ row }">
            <span class="flex items-center gap-3">
              <span class="hidden size-8 shrink-0 place-items-center rounded-full bg-tint text-xs font-semibold md:grid" aria-hidden="true">
                {{ row.name.slice(0, 1).toUpperCase() }}
              </span>
              <span class="truncate">{{ row.name }}</span>
            </span>
          </template>
          <template #cell-iban="{ row }">
            <span class="font-mono text-[13px] text-muted md:whitespace-nowrap">{{ groupIban(row.iban) }}</span>
          </template>
          <template #cell-createdAt="{ row }">
            <span class="num text-muted">{{ formatDate(row.createdAt) }}</span>
          </template>
          <template #cell-actions="{ row }">
            <span class="inline-flex items-center justify-end gap-1">
              <template v-if="confirming === row.id">
                <span class="mr-1 text-muted">Remove?</span>
                <BaseButton variant="ghost" @click="confirming = null">Keep</BaseButton>
                <BaseButton variant="danger" :loading="deleting === row.id" @click="remove(row)">Remove</BaseButton>
              </template>
              <template v-else>
                <BaseButton variant="ghost" @click="newTransaction.open({ iban: row.iban, name: row.name })">
                  <AppIcon name="plus" :size="16" />
                  Record
                </BaseButton>
                <button
                  type="button"
                  class="grid size-9 place-items-center rounded-control text-muted transition-colors duration-(--duration-fast) hover:bg-negative-bg hover:text-negative"
                  :aria-label="`Remove ${row.name}`"
                  @click="confirming = row.id"
                >
                  <AppIcon name="trash" :size="18" />
                </button>
              </template>
            </span>
          </template>
        </BaseTable>
      </div>
    </div>

    <AddRecipientDialog v-model:open="adding" />
  </AppLayout>
</template>
