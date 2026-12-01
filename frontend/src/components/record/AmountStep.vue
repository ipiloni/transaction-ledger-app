<script setup lang="ts">
/**
 * Step 2: what moved. Whether the user paid or received it, the amount as a large figure, and the
 * currency (the decimals each one allows come from the backend's list).
 */
import { computed, ref, useId, watch } from 'vue'
import type { Direction } from '@/api/types'
import BaseButton from '@/components/ui/BaseButton.vue'
import { useCurrencies } from '@/composables/useCurrencies'
import { amount as amountRule, filterAmountInput, normalizeAmount } from '@/validation/rules'

export interface AmountChoice {
  direction: Direction
  amount: string
  currency: string
}

const props = defineProps<{ initial: AmountChoice; error?: string }>()
const emit = defineEmits<{ submit: [choice: AmountChoice] }>()

const { currencies, minorUnits } = useCurrencies()
const direction = ref<Direction>(props.initial.direction)
const value = ref(props.initial.amount)
const currency = ref(props.initial.currency)
const localError = ref('')
const id = useId()

// Only digits and one decimal separator can be typed.
watch(value, (typed) => {
  const filtered = filterAmountInput(typed)
  if (filtered !== typed) value.value = filtered
})

const shownError = computed(() => localError.value || props.error || '')
const codes = computed(() => (currencies.value.length ? currencies.value.map((entry) => entry.code) : ['EUR']))
const hint = computed(() => {
  const units = minorUnits(currency.value)
  if (units === undefined) return ''
  return units === 0 ? `${currency.value} has no decimals` : `Up to ${units} decimals in ${currency.value}`
})

const DIRECTIONS: { value: Direction; label: string }[] = [
  { value: 'DEBIT', label: 'I paid' },
  { value: 'CREDIT', label: 'I received' },
]

function onSubmit() {
  const message = amountRule(minorUnits(currency.value))(value.value)
  localError.value = message ? `Amount ${message}` : ''
  if (!message) emit('submit', { direction: direction.value, amount: normalizeAmount(value.value), currency: currency.value })
}
</script>

<template>
  <form class="flex flex-1 flex-col gap-6" novalidate @submit.prevent="onSubmit">
    <fieldset class="flex justify-center">
      <legend class="sr-only">Type of movement</legend>
      <div class="inline-flex rounded-control bg-ink/5 p-1" role="radiogroup">
        <label
          v-for="option in DIRECTIONS"
          :key="option.value"
          class="cursor-pointer rounded-[4px] px-4 py-1.5 font-medium transition-colors duration-(--duration-fast) has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-primary"
          :class="direction === option.value ? 'bg-surface text-ink shadow-sm' : 'text-muted hover:text-ink'"
        >
          <input v-model="direction" type="radio" name="direction" :value="option.value" class="sr-only" />
          {{ option.label }}
        </label>
      </div>
    </fieldset>

    <div class="flex flex-col items-center gap-3">
      <label :for="id" class="text-muted">Amount</label>
      <div
        class="flex items-baseline justify-center gap-2 border-b-2 px-2 pb-1 transition-colors duration-(--duration-fast) focus-within:border-primary"
        :class="shownError ? 'border-negative' : 'border-line'"
      >
        <input
          :id="id"
          v-model="value"
          autofocus
          inputmode="decimal"
          autocomplete="off"
          placeholder="0.00"
          :aria-invalid="Boolean(shownError) || undefined"
          :aria-describedby="`${id}-help`"
          class="num max-w-[11ch] min-w-0 bg-transparent text-right text-5xl font-medium tracking-tight text-ink placeholder:text-line focus:outline-none"
          :style="{ width: `${Math.max(value.length, 4) + 0.5}ch` }"
          @input="localError = ''"
        />
        <select
          v-model="currency"
          aria-label="Currency"
          class="rounded-control bg-transparent py-1 text-2xl font-medium text-muted hover:text-ink focus-visible:outline-2 focus-visible:outline-primary"
          @change="localError = ''"
        >
          <option v-for="code in codes" :key="code" :value="code">{{ code }}</option>
        </select>
      </div>
      <p :id="`${id}-help`" class="min-h-4 text-center text-sm" aria-live="polite">
        <span v-if="shownError" class="text-negative" role="alert">{{ shownError }}</span>
        <span v-else class="text-muted">{{ hint }}</span>
      </p>
    </div>
    <BaseButton type="submit" variant="primary" class="mt-auto" block>Continue</BaseButton>
  </form>
</template>
