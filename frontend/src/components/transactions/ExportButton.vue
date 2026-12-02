<script setup lang="ts">
/**
 * "Export CSV": downloads exactly what Activity shows (the same dates, direction and order), every
 * page and not only the visible one. The server builds the file from one consistent read; the button
 * names it after the filters and reports how it went. It is off when there is nothing to export, and
 * a refusal (too many rows, service down) comes back as the server's own message.
 */
import { computed, ref } from 'vue'
import { ApiError } from '@/api/client'
import { transactionsApi } from '@/api/endpoints'
import BaseButton from '@/components/ui/BaseButton.vue'
import { apiQuery, exportFileName, type LedgerView } from '@/composables/useTransactions'
import { useToasts } from '@/stores/toasts'
import { saveFile } from '@/utils/download'

const props = defineProps<{ view: LedgerView; total: number; loading?: boolean }>()

const toasts = useToasts()
const exporting = ref(false)
const count = computed(() => `${new Intl.NumberFormat('en-GB').format(props.total)} ${props.total === 1 ? 'transaction' : 'transactions'}`)
const hint = computed(() => (props.total > 0 ? `Download the ${count.value} shown, all pages, as a CSV file` : 'Nothing to export'))

async function exportCsv() {
  exporting.value = true
  try {
    const { from, to, direction, sort } = apiQuery(props.view)
    const file = await transactionsApi.export({ from, to, direction, sort })
    const name = exportFileName(props.view)
    saveFile(file, name)
    toasts.success(`Exported ${count.value} to ${name}`)
  } catch (failure) {
    toasts.error(failure instanceof ApiError ? failure.message : 'The export could not be created. Please try again.')
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <BaseButton icon="download" :loading="exporting" :disabled="total === 0 || loading" :title="hint" @click="exportCsv">
    Export CSV<span class="sr-only">: {{ hint }}</span>
  </BaseButton>
</template>
