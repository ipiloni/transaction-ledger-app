<script setup lang="ts">
/**
 * History filters. The date range (both days inclusive, either may be empty) is applied on submit and
 * cleared in one click; received / sent applies as soon as it is picked.
 */
import { computed, ref, watch } from 'vue'
import type { Direction } from '@/api/types'
import BaseButton from '@/components/ui/BaseButton.vue'
import DatePicker from '@/components/ui/DatePicker.vue'
import SegmentedControl from '@/components/ui/SegmentedControl.vue'
import { dateRange } from '@/validation/rules'

const props = defineProps<{ from: string; to: string; direction: Direction | '' }>()
const emit = defineEmits<{ apply: [range: { from: string; to: string }]; direction: [direction: Direction | ''] }>()

const DIRECTIONS: { value: Direction | ''; label: string }[] = [
  { value: '', label: 'All' },
  { value: 'CREDIT', label: 'Received' },
  { value: 'DEBIT', label: 'Sent' },
]
const direction = computed({ get: () => props.direction, set: (value) => emit('direction', value) })

const from = ref(props.from)
const to = ref(props.to)
watch(
  () => [props.from, props.to],
  ([nextFrom, nextTo]) => {
    from.value = nextFrom ?? ''
    to.value = nextTo ?? ''
  },
)

const error = computed(() => dateRange(from.value, to.value))
const active = computed(() => props.from !== '' || props.to !== '')

function apply() {
  if (!error.value) emit('apply', { from: from.value, to: to.value })
}

function clear() {
  from.value = ''
  to.value = ''
  emit('apply', { from: '', to: '' })
}
</script>

<template>
  <div class="flex flex-wrap items-end justify-between gap-x-6 gap-y-4">
    <form class="flex flex-wrap items-end gap-3" aria-label="Filter by date" novalidate @submit.prevent="apply">
      <DatePicker v-model="from" label="From" :max="to" :range-start="from" :range-end="to" />
      <DatePicker v-model="to" label="To" :min="from" :range-start="from" :range-end="to" align="end" />
      <BaseButton type="submit" :disabled="Boolean(error)">Apply</BaseButton>
      <BaseButton v-if="active" variant="ghost" @click="clear">Clear dates</BaseButton>
      <p id="date-range-error" class="w-full text-xs text-negative empty:hidden" role="alert">{{ error ?? '' }}</p>
    </form>
    <!-- Actions on the list as filtered (the export) sit at the end of the same toolbar. -->
    <div class="flex flex-wrap items-end gap-3">
      <SegmentedControl v-model="direction" label="Show" :options="DIRECTIONS" />
      <slot />
    </div>
  </div>
</template>
