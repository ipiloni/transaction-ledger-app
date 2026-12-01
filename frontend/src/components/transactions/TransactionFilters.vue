<script setup lang="ts">
/** Date range filter. Both days are inclusive; either may be left empty. Applied on submit, cleared in one click. */
import { computed, ref, watch } from 'vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import DatePicker from '@/components/ui/DatePicker.vue'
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
    <DatePicker v-model="from" label="From" :max="to" :range-start="from" :range-end="to" />
    <DatePicker v-model="to" label="To" :min="from" :range-start="from" :range-end="to" align="end" />
    <BaseButton type="submit" :disabled="Boolean(error)">Apply</BaseButton>
    <BaseButton v-if="active" variant="ghost" @click="clear">Clear dates</BaseButton>
    <p id="date-range-error" class="w-full text-xs text-negative empty:hidden" role="alert">{{ error ?? '' }}</p>
  </form>
</template>
