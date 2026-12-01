<script setup lang="ts">
/** Date range filter. Both days are inclusive; either may be left empty. Applied on submit, cleared in one click. */
import { computed, ref, watch } from 'vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import { dateRange } from '@/validation/rules'

const props = defineProps<{ from: string; to: string }>()
const emit = defineEmits<{ apply: [range: { from: string; to: string }] }>()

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
  <form class="flex flex-wrap items-end gap-3" aria-label="Filter by date" novalidate @submit.prevent="apply">
    <label class="flex flex-col gap-2">
      <span class="text-sm font-medium">From</span>
      <input
        v-model="from"
        type="date"
        :max="to || undefined"
        class="h-9 rounded-control border border-control bg-surface px-3 text-ink"
        :aria-invalid="Boolean(error) || undefined"
        aria-describedby="date-range-error"
      />
    </label>
    <label class="flex flex-col gap-2">
      <span class="text-sm font-medium">To</span>
      <input
        v-model="to"
        type="date"
        :min="from || undefined"
        class="h-9 rounded-control border border-control bg-surface px-3 text-ink"
        :aria-invalid="Boolean(error) || undefined"
        aria-describedby="date-range-error"
      />
    </label>
    <BaseButton type="submit" :disabled="Boolean(error)">Apply</BaseButton>
    <BaseButton v-if="active" variant="ghost" @click="clear">Clear dates</BaseButton>
    <p id="date-range-error" class="w-full text-xs text-negative empty:hidden" role="alert">{{ error ?? '' }}</p>
  </form>
</template>
