<script setup lang="ts">
/**
 * Money in and out over a recent period, as KPIs: for each currency, received, sent and the net, with
 * a thin bar below that splits what moved into money in and money out.
 *
 * Chart choices:
 * - Figures first (stat tiles); the bar only shows the split, so it carries no text of its own.
 * - Each figure is labelled with a swatch, so identity never rests on colour alone: received in the
 *   brand blue (as in the ledger), sent in a neutral grey (--color-outflow).
 * - Currencies are never added together; each one gets its own row.
 * - The totals are summed by the database (GET /transactions/summary), and the net is computed in
 *   minor units with BigInt, never with floats.
 */
import { computed, onMounted, ref, watch } from 'vue'
import { ApiError } from '@/api/client'
import { transactionsApi } from '@/api/endpoints'
import type { CurrencyTotals } from '@/api/types'
import SegmentedControl from '@/components/ui/SegmentedControl.vue'
import { useNewTransaction } from '@/stores/newTransaction'
import { formatAmount } from '@/utils/format'

type Period = '30' | '90' | '365'
const PERIODS: { value: Period; label: string }[] = [
  { value: '30', label: '30 days' },
  { value: '90', label: '90 days' },
  { value: '365', label: '12 months' },
]
/** More than this many currencies fold into one line, so the card keeps its size. */
const SHOWN = 3

const newTransaction = useNewTransaction()
const period = ref<Period>('30')
const totals = ref<CurrencyTotals[]>([])
const loading = ref(true)
const error = ref('')
let latestRequest = 0

async function load() {
  const requestId = ++latestRequest
  loading.value = true
  error.value = ''
  try {
    const from = new Date()
    from.setDate(from.getDate() - Number(period.value))
    const summary = await transactionsApi.summary({ from: from.toISOString() })
    if (requestId === latestRequest) totals.value = summary.currencies
  } catch (failure) {
    if (requestId === latestRequest) error.value = failure instanceof ApiError ? failure.message : 'Could not load the totals.'
  } finally {
    if (requestId === latestRequest) loading.value = false
  }
}

onMounted(load)
watch(period, load)
watch(() => newTransaction.recorded, load)

/** "1250.50" → 125050n with scale 2: exact arithmetic on decimal text. */
function toMinor(amount: string): { value: bigint; scale: number } {
  const [whole = '0', fraction = ''] = amount.split('.')
  return { value: BigInt(whole + fraction), scale: fraction.length }
}

function net(row: CurrencyTotals): { sign: '+' | '−' | ''; text: string } {
  const received = toMinor(row.received)
  const sent = toMinor(row.sent)
  const scale = Math.max(received.scale, sent.scale)
  const difference = received.value * 10n ** BigInt(scale - received.scale) - sent.value * 10n ** BigInt(scale - sent.scale)
  const absolute = (difference < 0n ? -difference : difference).toString().padStart(scale + 1, '0')
  const text = scale === 0 ? absolute : `${absolute.slice(0, -scale)}.${absolute.slice(-scale)}`
  return { sign: difference > 0n ? '+' : difference < 0n ? '−' : '', text: formatAmount(text) }
}

/** A segment's share of everything that moved (the visual only; no money maths). */
function share(value: string, row: CurrencyTotals): number {
  const total = Number(row.received) + Number(row.sent)
  return total > 0 ? (Number(value) / total) * 100 : 0
}

const blocks = computed(() =>
  totals.value.slice(0, SHOWN).map((row) => ({
    row,
    net: net(row),
    lines: [
      { key: 'received', label: 'Received', amount: row.received, count: row.receivedCount, swatch: 'bg-primary', share: share(row.received, row) },
      { key: 'sent', label: 'Sent', amount: row.sent, count: row.sentCount, swatch: 'bg-outflow', share: share(row.sent, row) },
    ],
  })),
)
const hidden = computed(() => totals.value.slice(SHOWN).map((row) => row.currency))
const periodLabel = computed(() => PERIODS.find((option) => option.value === period.value)!.label)
</script>

<template>
  <section class="rounded-card border border-line bg-surface p-5" aria-labelledby="flow-title" :aria-busy="loading">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 id="flow-title" class="text-base font-medium">Money in and out</h2>
        <p class="text-muted">Last {{ periodLabel }}, per currency</p>
      </div>
      <SegmentedControl v-model="period" label="Period" :options="PERIODS" />
    </div>

    <p v-if="error" class="mt-4 text-negative" role="alert">
      {{ error }}
      <button type="button" class="ml-2 font-medium text-ink underline-offset-4 hover:underline" @click="load">Try again</button>
    </p>
    <div v-else-if="loading && !totals.length" class="mt-5 space-y-3" aria-hidden="true">
      <span class="block h-6 w-40 rounded-chip bg-rule" />
      <span class="block h-2.5 w-4/5 rounded-chip bg-rule" />
      <span class="block h-2.5 w-2/5 rounded-chip bg-rule" />
    </div>
    <p v-else-if="!totals.length" class="mt-5 text-muted">Nothing moved in the last {{ periodLabel }}.</p>

    <div v-else class="mt-5 divide-y divide-rule" :class="loading && 'opacity-60'">
      <div v-for="block in blocks" :key="block.row.currency" class="py-4 first:pt-0 last:pb-0">
        <dl class="grid grid-cols-2 gap-x-6 gap-y-3 sm:grid-cols-[3.5rem_repeat(3,minmax(0,1fr))]">
          <div class="col-span-2 sm:col-span-1">
            <dt class="sr-only">Currency</dt>
            <dd class="inline-flex h-6 items-center rounded-chip bg-ink/5 px-2 text-xs font-semibold">{{ block.row.currency }}</dd>
          </div>
          <div v-for="line in block.lines" :key="line.key">
            <dt class="flex items-center gap-1.5 text-muted">
              <span class="size-2 rounded-[2px]" :class="line.swatch" aria-hidden="true" />{{ line.label }}
            </dt>
            <dd class="num mt-1 text-xl font-medium tracking-tight sm:text-2xl">{{ formatAmount(line.amount) }}</dd>
            <dd class="text-xs text-muted">{{ line.count }} {{ line.count === 1 ? 'transaction' : 'transactions' }}</dd>
          </div>
          <div class="col-span-2 sm:col-span-1">
            <dt class="text-muted">Net</dt>
            <dd class="num mt-1 text-xl font-medium tracking-tight sm:text-2xl" :class="block.net.sign === '+' ? 'text-primary' : 'text-ink'">
              {{ block.net.sign }}{{ block.net.text }}
            </dd>
          </div>
        </dl>
        <!-- The split of what moved: in (blue) and out (grey), a 2px gap between them. Hover shows the detail. -->
        <div class="mt-4 flex h-2 gap-0.5 sm:ml-[calc(3.5rem+1.5rem)]" aria-hidden="true">
          <div
            v-for="line in block.lines.filter((candidate) => candidate.share > 0)"
            :key="line.key"
            class="group relative h-full min-w-0.5 basis-0 first:rounded-l-[4px] last:rounded-r-[4px]"
            :class="line.swatch"
            :style="{ flexGrow: line.share }"
          >
            <span
              class="pointer-events-none absolute bottom-4 left-0 z-10 rounded-control bg-ink px-2 py-1 text-xs whitespace-nowrap text-surface opacity-0 shadow-float transition-opacity duration-(--duration-fast) group-hover:opacity-100"
            >
              {{ line.label }}: {{ formatAmount(line.amount) }} {{ block.row.currency }} · {{ Math.round(line.share) }}% of what moved
            </span>
          </div>
        </div>
      </div>
    </div>
    <p v-if="hidden.length" class="mt-4 text-sm text-muted">Also moved: {{ hidden.join(', ') }}. See them in Activity.</p>
  </section>
</template>
